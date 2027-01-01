package io.github.aganga2003728.minecraftpluginai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aganga2003728.minecraftpluginai.api.BuildRequest;
import io.github.aganga2003728.minecraftpluginai.api.BuildResponse;
import io.github.aganga2003728.minecraftpluginai.api.GenerateRequest;
import io.github.aganga2003728.minecraftpluginai.api.GenerateResponse;
import io.github.aganga2003728.minecraftpluginai.api.ProjectSummary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ProjectService {
    private static final String SUPPORTED_VERSION = "1.21.4";
    private static final String MAIN_CLASS =
            "com.example.generated.GeneratedPlugin";
    private static final Pattern PROJECT_ID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern PLUGIN_NAME =
            Pattern.compile("[A-Za-z][A-Za-z0-9_-]{0,39}");
    private static final Pattern COMMAND_NAME =
            Pattern.compile("[a-z][a-z0-9_-]{0,31}");
    private static final Pattern FORBIDDEN_SOURCE = Pattern.compile(
            "Runtime\\s*\\.\\s*getRuntime|ProcessBuilder|System\\s*\\.\\s*exit|"
                    + "java\\.lang\\.reflect|java\\.net\\.|ClassLoader|"
                    + "Class\\s*\\.\\s*forName");

    private final Path projectRoot;
    private final AiPluginGenerator aiClient;
    private final PluginBuilder pluginBuilder;
    private final ObjectMapper objectMapper;

    public ProjectService(
            AiPluginGenerator aiClient,
            PluginBuilder pluginBuilder,
            ObjectMapper objectMapper,
            @Value("${app.project-root:data/projects}") String projectRoot) {
        this.projectRoot = Path.of(projectRoot).toAbsolutePath().normalize();
        this.aiClient = aiClient;
        this.pluginBuilder = pluginBuilder;
        this.objectMapper = objectMapper;
    }

    public GenerateResponse generate(GenerateRequest request) {
        if (request == null || request.prompt() == null
                || request.prompt().isBlank()) {
            throw new IllegalArgumentException("prompt is required");
        }

        if (request.prompt().length() > 4000) {
            throw new IllegalArgumentException(
                    "prompt must be 4000 characters or fewer");
        }

        validateVersion(request.minimumVersion());
        validateVersion(request.maximumVersion());

        AiPluginGenerator.PluginSource plugin =
                aiClient.generate(request.prompt().trim());
        validatePlugin(plugin);

        String projectId = UUID.randomUUID().toString();
        Path projectDir = projectRoot.resolve(projectId).normalize();
        ensureInsideProjectRoot(projectDir);
        Path stagingDir = projectRoot.resolve(".tmp-" + projectId).normalize();
        ensureInsideProjectRoot(stagingDir);

        try {
            Path javaDir = stagingDir.resolve(
                    "src/main/java/com/example/generated");
            Path resourcesDir = stagingDir.resolve("src/main/resources");

            Files.createDirectories(javaDir);
            Files.createDirectories(resourcesDir);

            Files.writeString(
                    resourcesDir.resolve("plugin.yml"),
                    pluginYml(plugin),
                    StandardCharsets.UTF_8);

            Files.writeString(
                    javaDir.resolve("GeneratedPlugin.java"),
                    plugin.javaSource(),
                    StandardCharsets.UTF_8);

            Files.writeString(
                    stagingDir.resolve("pom.xml"),
                    pomXml(),
                    StandardCharsets.UTF_8);

            Files.writeString(
                    stagingDir.resolve("REQUEST.txt"),
                    request.prompt(),
                    StandardCharsets.UTF_8);

            Files.writeString(
                    stagingDir.resolve("metadata.json"),
                    metadataJson(request, plugin),
                    StandardCharsets.UTF_8);
            Files.move(stagingDir, projectDir, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            deleteTree(stagingDir);
            throw new IllegalStateException(
                    "Could not create project files", exception);
        }

        return new GenerateResponse(
                projectId,
                List.of(SUPPORTED_VERSION),
                List.of(
                        "pom.xml",
                        "src/main/resources/plugin.yml",
                        "src/main/java/com/example/generated/GeneratedPlugin.java",
                        "REQUEST.txt",
                        "metadata.json"));
    }

    public BuildResponse build(BuildRequest request) {
        if (request == null || request.projectId() == null
                || request.projectId().isBlank()) {
            throw new IllegalArgumentException("projectId is required");
        }

        if (!PROJECT_ID.matcher(request.projectId()).matches()) {
            throw new IllegalArgumentException("Invalid project id");
        }

        if (request.versions() != null
                && request.versions().stream()
                .anyMatch(version -> !SUPPORTED_VERSION.equals(version))) {
            throw new IllegalArgumentException(
                    "Only Paper " + SUPPORTED_VERSION + " is supported currently");
        }

        Path projectDir = requireProjectDirectory(request.projectId());
        BuildResponse result = pluginBuilder.build(projectDir);
        if (!"SUCCESS".equals(result.status())) {
            return result;
        }

        Path jar = projectDir.resolve("target/plugin.jar").normalize();
        if (!Files.isRegularFile(jar)) {
            return new BuildResponse(
                    result.buildId(),
                    "BUILD_FAILED",
                    result.log() + "\nBuild completed without producing target/plugin.jar.",
                    List.of());
        }
        return new BuildResponse(
                result.buildId(),
                result.status(),
                result.log(),
                List.of("/api/projects/" + request.projectId()
                        + "/artifacts/plugin.jar"));
    }

    public Map<String, String> files(String projectId) {
        Path projectDir = requireProjectDirectory(projectId);

        List<String> filePaths = List.of(
                "pom.xml",
                "src/main/resources/plugin.yml",
                "src/main/java/com/example/generated/GeneratedPlugin.java",
                "REQUEST.txt",
                "metadata.json");
        Map<String, String> result = new LinkedHashMap<>();

        for (String relativePath : filePaths) {
            Path file = projectDir.resolve(relativePath).normalize();
            ensureInsideProjectRoot(file);

            try {
                if (Files.isRegularFile(file)) {
                    result.put(
                            relativePath,
                            Files.readString(file, StandardCharsets.UTF_8));
                }
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not read project file: " + relativePath,
                        exception);
            }
        }
        return result;
    }

    public List<ProjectSummary> listProjects() {
        if (!Files.isDirectory(projectRoot)) {
            return List.of();
        }

        try (var directories = Files.list(projectRoot)) {
            List<Path> projectDirectories = directories
                    .filter(Files::isDirectory)
                    .filter(path -> PROJECT_ID.matcher(
                            path.getFileName().toString()).matches())
                    .sorted(Comparator.comparingLong(
                            this::lastModifiedMillis).reversed())
                    .toList();
            List<ProjectSummary> result = new ArrayList<>();
            for (Path directory : projectDirectories) {
                result.add(projectSummary(directory));
            }
            return result;
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not list project files", exception);
        }
    }

    public Path artifact(String projectId, String fileName) {
        Path projectDir = requireProjectDirectory(projectId);
        if (!"plugin.jar".equals(fileName)) {
            throw new IllegalArgumentException("Invalid artifact name");
        }

        Path jar = projectDir.resolve("target").resolve(fileName).normalize();
        ensureInsideProjectRoot(jar);
        if (!Files.isRegularFile(jar)) {
            throw new IllegalArgumentException("Artifact not found");
        }
        return jar;
    }

    public Map<String, Object> status() {
        return Map.of(
                "aiConfigured", aiClient.isConfigured(),
                "targetVersion", SUPPORTED_VERSION,
                "buildIsolation", "docker");
    }

    private Path requireProjectDirectory(String projectId) {
        if (projectId == null || !PROJECT_ID.matcher(projectId).matches()) {
            throw new IllegalArgumentException("Invalid project id");
        }

        Path projectDir = projectRoot.resolve(projectId).normalize();
        ensureInsideProjectRoot(projectDir);
        if (!Files.isDirectory(projectDir)) {
            throw new IllegalArgumentException("Project not found");
        }
        return projectDir;
    }

    private void validateVersion(String version) {
        if (version != null
                && !version.isBlank()
                && !SUPPORTED_VERSION.equals(version)) {
            throw new IllegalArgumentException(
                    "Only Paper " + SUPPORTED_VERSION + " is supported currently");
        }
    }

    private void validatePlugin(AiPluginGenerator.PluginSource plugin) {
        if (plugin == null
                || plugin.name() == null
                || !PLUGIN_NAME.matcher(plugin.name()).matches()) {
            throw invalidPlugin("plugin name");
        }
        if (plugin.description() == null
                || plugin.description().isBlank()
                || plugin.description().length() > 120
                || containsControlCharacter(plugin.description())) {
            throw invalidPlugin("plugin description");
        }
        if (plugin.javaSource() == null
                || plugin.javaSource().isBlank()
                || plugin.javaSource().length() > 50_000
                || !plugin.javaSource().contains(
                "package com.example.generated;")
                || !plugin.javaSource().contains(
                "public final class GeneratedPlugin extends JavaPlugin")
                || FORBIDDEN_SOURCE.matcher(plugin.javaSource()).find()) {
            throw invalidPlugin("Java source");
        }
        if (plugin.commands() != null) {
            if (plugin.commands().size() > 20) {
                throw invalidPlugin("command metadata");
            }
            plugin.commands().forEach((name, description) -> {
                if (name == null || !COMMAND_NAME.matcher(name).matches()
                        || description == null
                        || description.isBlank()
                        || description.length() > 100
                        || containsControlCharacter(description)) {
                    throw invalidPlugin("command metadata");
                }
            });
        }
    }

    private AiProviderException invalidPlugin(String field) {
        return new AiProviderException(
                502,
                "AI provider returned invalid " + field
                        + "; try a more specific plugin request.");
    }

    private boolean containsControlCharacter(String value) {
        return value.chars().anyMatch(Character::isISOControl);
    }

    private void ensureInsideProjectRoot(Path path) {
        if (!path.normalize().startsWith(projectRoot)) {
            throw new IllegalArgumentException("Invalid project path");
        }
    }

    private String pluginYml(AiPluginGenerator.PluginSource plugin) {
        StringBuilder yaml = new StringBuilder()
                .append("name: ").append(plugin.name()).append('\n')
                .append("version: 0.1.0\n")
                .append("main: ").append(MAIN_CLASS).append('\n')
                .append("api-version: '1.21'\n")
                .append("description: ").append(yamlString(plugin.description()))
                .append('\n');

        if (plugin.commands() != null && !plugin.commands().isEmpty()) {
            yaml.append("commands:\n");
            plugin.commands().forEach((name, description) -> yaml
                    .append("  ").append(name).append(":\n")
                    .append("    description: ")
                    .append(yamlString(description)).append('\n'));
        }
        return yaml.toString();
    }

    private String pomXml() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <project xmlns="http://maven.apache.org/POM/4.0.0"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>com.example.generated</groupId>
                  <artifactId>generated-plugin</artifactId>
                  <version>1.0.0</version>
                  <repositories>
                    <repository>
                      <id>papermc</id>
                      <url>https://repo.papermc.io/repository/maven-public/</url>
                    </repository>
                  </repositories>
                  <dependencies>
                    <dependency>
                      <groupId>io.papermc.paper</groupId>
                      <artifactId>paper-api</artifactId>
                      <version>1.21.4-R0.1-SNAPSHOT</version>
                      <scope>provided</scope>
                    </dependency>
                  </dependencies>
                  <build>
                    <finalName>plugin</finalName>
                    <plugins>
                      <plugin>
                        <groupId>org.apache.maven.plugins</groupId>
                        <artifactId>maven-compiler-plugin</artifactId>
                        <version>3.13.0</version>
                        <configuration>
                          <release>21</release>
                          <proc>none</proc>
                        </configuration>
                      </plugin>
                    </plugins>
                  </build>
                </project>
                """;
    }

    private String metadataJson(
            GenerateRequest request,
            AiPluginGenerator.PluginSource plugin) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "prompt", request.prompt(),
                    "targetVersion", SUPPORTED_VERSION,
                    "pluginName", plugin.name(),
                    "createdAt", Instant.now().toString()));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                    "Could not serialize project metadata", exception);
        }
    }

    private ProjectSummary projectSummary(Path directory) {
        Path metadataFile = directory.resolve("metadata.json");
        try {
            JsonNode metadata = Files.isRegularFile(metadataFile)
                    ? objectMapper.readTree(metadataFile.toFile())
                    : objectMapper.createObjectNode();
            String createdAt = metadata.path("createdAt").asText("");
            if (createdAt.isBlank()) {
                createdAt = Files.getLastModifiedTime(directory)
                        .toInstant().toString();
            }
            Path artifact = directory.resolve("target/plugin.jar");
            return new ProjectSummary(
                    directory.getFileName().toString(),
                    metadata.path("pluginName").asText("Minecraft Plugin Project"),
                    metadata.path("prompt").asText(""),
                    metadata.path("targetVersion").asText(SUPPORTED_VERSION),
                    createdAt,
                    Files.isRegularFile(artifact) ? "SUCCESS" : "NOT_BUILT");
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not read project metadata: "
                            + directory.getFileName(),
                    exception);
        }
    }

    private long lastModifiedMillis(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not read project timestamp: " + path.getFileName(),
                    exception);
        }
    }

    private String yamlString(String value) {
        return "\"" + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"") + "\"";
    }

    private void deleteTree(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try (var paths = Files.walk(path)) {
            paths.sorted(Comparator.reverseOrder())
                    .forEach(candidate -> {
                        try {
                            Files.deleteIfExists(candidate);
                        } catch (IOException exception) {
                            throw new IllegalStateException(
                                    "Could not clean incomplete project files",
                                    exception);
                        }
                    });
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not clean incomplete project files", exception);
        }
    }
}