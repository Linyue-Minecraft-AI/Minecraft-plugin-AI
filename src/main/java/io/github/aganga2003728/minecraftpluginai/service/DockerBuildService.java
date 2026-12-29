package io.github.aganga2003728.minecraftpluginai.service;

import io.github.aganga2003728.minecraftpluginai.api.BuildResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class DockerBuildService implements PluginBuilder {
    private static final int MAX_LOG_BYTES = 48_000;

    private final String dockerCommand;
    private final String image;
    private final long timeoutSeconds;

    public DockerBuildService(
            @Value("${app.build.docker-command:docker}") String dockerCommand,
            @Value("${app.build.docker-image}") String image,
            @Value("${app.build.timeout-seconds}") long timeoutSeconds) {
        if (timeoutSeconds < 1 || timeoutSeconds > 900) {
            throw new IllegalArgumentException(
                    "Build timeout must be between 1 and 900 seconds");
        }
        this.dockerCommand = dockerCommand;
        this.image = image;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public BuildResponse build(Path projectDir) {
        String buildId = UUID.randomUUID().toString();
        String containerName = "minecraft-plugin-build-" + buildId;
        List<String> command;
        try {
            command = buildCommand(projectDir, containerName);
        } catch (IOException exception) {
            return new BuildResponse(
                    buildId,
                    "BUILD_FAILED",
                    "Could not prepare Docker workspace: "
                            + exception.getMessage(),
                    List.of());
        }

        Process process;
        try {
            process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
        } catch (IOException exception) {
            return new BuildResponse(
                    buildId,
                    "BUILD_FAILED",
                    "Could not start Docker: " + exception.getMessage(),
                    List.of());
        }

        BoundedLog output = new BoundedLog(MAX_LOG_BYTES);
        AtomicReference<IOException> readFailure = new AtomicReference<>();
        Thread outputReader = Thread.ofVirtual()
                .name("plugin-build-output-" + buildId)
                .start(() -> readOutput(process.getInputStream(), output, readFailure));

        boolean finished;
        try {
            finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            String cleanupLog = "";
            try {
                stopContainer(containerName);
            } catch (InterruptedException cleanupException) {
                cleanupLog = " Docker cleanup was interrupted.";
            } catch (IllegalStateException cleanupException) {
                cleanupLog = " Docker cleanup failed: "
                        + cleanupException.getMessage();
            } finally {
                process.destroyForcibly();
            }
            Thread.currentThread().interrupt();
            return new BuildResponse(
                    buildId,
                    "INTERRUPTED",
                    "Build was interrupted before completion." + cleanupLog,
                    List.of());
        }

        if (!finished) {
            try {
                stopContainer(containerName);
                process.waitFor(10, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                process.destroyForcibly();
            }
        }

        try {
            outputReader.join(5_000);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        IOException outputException = readFailure.get();
        if (outputException != null) {
            return new BuildResponse(
                    buildId,
                    "BUILD_FAILED",
                    "Could not read Docker build output: "
                            + outputException.getMessage(),
                    List.of());
        }

        String log = output.text();
        if (output.isTruncated()) {
            log += "\n[build output truncated]";
        }

        if (!finished) {
            return new BuildResponse(
                    buildId,
                    "TIMEOUT",
                    log + "\nBuild exceeded the " + timeoutSeconds
                            + "-second time limit.",
                    List.of());
        }

        try {
            if (process.exitValue() != 0) {
                return new BuildResponse(
                        buildId,
                        "BUILD_FAILED",
                        log,
                        List.of());
            }
        } catch (IllegalThreadStateException exception) {
            return new BuildResponse(
                    buildId,
                    "BUILD_FAILED",
                    log + "\nDocker build process did not terminate.",
                    List.of());
        }

        return new BuildResponse(buildId, "SUCCESS", log, List.of());
    }

    private List<String> buildCommand(Path projectDir, String containerName)
            throws IOException {
        String owner = Files.getAttribute(projectDir, "unix:uid").toString();
        String group = Files.getAttribute(projectDir, "unix:gid").toString();
        List<String> command = new ArrayList<>(List.of(
                dockerCommand,
                "run",
                "--rm",
                "--pull=missing",
                "--name", containerName,
                "--network=bridge",
                "--memory=1g",
                "--cpus=2",
                "--pids-limit=128",
                "--user", owner + ":" + group,
                "--cap-drop=ALL",
                "--security-opt=no-new-privileges",
                "--read-only",
                "--tmpfs", "/tmp:rw,nosuid,nodev,exec,size=512m",
                "--env", "HOME=/tmp",
                "--env", "MAVEN_CONFIG=/tmp/.m2",
                "--env", "MAVEN_OPTS=-Djansi.tmpdir=/tmp",
                "--volume", projectDir.toAbsolutePath() + ":/workspace:rw",
                "--workdir", "/workspace",
                image,
                "mvn",
                "--batch-mode",
                "--no-transfer-progress",
                "-DskipTests",
                "-Dmaven.repo.local=/tmp/.m2/repository",
                "-Dmaven.compiler.proc=none",
                "package"));
        return List.copyOf(command);
    }

    private void stopContainer(String containerName) throws InterruptedException {
        Process stop;
        try {
            stop = new ProcessBuilder(
                    dockerCommand, "kill", containerName)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not stop timed-out build container", exception);
        }
        if (!stop.waitFor(10, TimeUnit.SECONDS)) {
            stop.destroyForcibly();
            throw new IllegalStateException(
                    "Timed out stopping build container " + containerName);
        }
        if (stop.exitValue() != 0) {
            throw new IllegalStateException(
                    "Docker could not stop build container " + containerName);
        }
    }

    private void readOutput(
            InputStream input,
            BoundedLog output,
            AtomicReference<IOException> readFailure) {
        try (input) {
            byte[] buffer = new byte[8_192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.append(buffer, count);
            }
        } catch (IOException exception) {
            readFailure.set(exception);
        }
    }

    private static final class BoundedLog {
        private final int limit;
        private final ByteArrayOutputStream bytes;
        private boolean truncated;

        private BoundedLog(int limit) {
            this.limit = limit;
            this.bytes = new ByteArrayOutputStream(limit);
        }

        private synchronized void append(byte[] buffer, int count) {
            int remaining = limit - bytes.size();
            if (remaining > 0) {
                bytes.write(buffer, 0, Math.min(remaining, count));
            }
            if (count > remaining) {
                truncated = true;
            }
        }

        private synchronized String text() {
            return bytes.toString(StandardCharsets.UTF_8);
        }

        private synchronized boolean isTruncated() {
            return truncated;
        }
    }
}
