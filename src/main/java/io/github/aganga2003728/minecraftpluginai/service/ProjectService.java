package io.github.aganga2003728.minecraftpluginai.service;

import io.github.aganga2003728.minecraftpluginai.api.BuildRequest;
import io.github.aganga2003728.minecraftpluginai.api.BuildResponse;
import io.github.aganga2003728.minecraftpluginai.api.GenerateRequest;
import io.github.aganga2003728.minecraftpluginai.api.GenerateResponse;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ProjectService {
    private final Path projectRoot =
            Path.of("data", "projects").toAbsolutePath().normalize();

    public GenerateResponse generate(GenerateRequest request) {
        if (request == null || request.prompt() == null
                || request.prompt().isBlank()) {
            throw new IllegalArgumentException("prompt is required");
        }

        if (request.prompt().length() > 4000) {
            throw new IllegalArgumentException(
                    "prompt must be 4000 characters or fewer");
        }

        String projectId = UUID.randomUUID().toString();
        Path projectDir = projectRoot.resolve(projectId).normalize();

        ensureInsideProjectRoot(projectDir);

        try {
            Path javaDir = projectDir.resolve(
                    "src/main/java/com/example/generated");
            Path resourcesDir = projectDir.resolve("src/main/resources");

            Files.createDirectories(javaDir);
            Files.createDirectories(resourcesDir);

            Files.writeString(
                    resourcesDir.resolve("plugin.yml"),
                    pluginYml(),
                    StandardCharsets.UTF_8);

            Files.writeString(
                    javaDir.resolve("GeneratedPlugin.java"),
                    pluginJava(),
                    StandardCharsets.UTF_8);

            Files.writeString(
                    projectDir.resolve("REQUEST.txt"),
                    request.prompt(),
                    StandardCharsets.UTF_8);

            Files.writeString(
                    projectDir.resolve("metadata.json"),
                    metadataJson(request),
                    StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not create project files", exception);
        }

        String selectedMaximum = request.maximumVersion();
        if (selectedMaximum == null || selectedMaximum.isBlank()) {
            selectedMaximum = "1.21.x";
        }

        return new GenerateResponse(
                projectId,
                "TEMPLATE_ONLY",
                List.of(selectedMaximum),
                List.of(
                        "src/main/resources/plugin.yml",
                        "src/main/java/com/example/generated/GeneratedPlugin.java",
                        "REQUEST.txt",
                        "metadata.json"),
                "已创建模板。当前尚未接入 AI、版本清单或实际构建器。");
    }

    public BuildResponse build(BuildRequest request) {
        if (request == null || request.projectId() == null
                || request.projectId().isBlank()) {
            throw new IllegalArgumentException("projectId is required");
        }

        if (!request.projectId().matches("[0-9a-fA-F-]{36}")) {
            throw new IllegalArgumentException("Invalid project id");
        }

        Path projectDir =
                projectRoot.resolve(request.projectId()).normalize();

        ensureInsideProjectRoot(projectDir);

        if (!Files.isDirectory(projectDir)) {
            throw new IllegalArgumentException("Project not found");
        }

        // 暂无隔离构建器：明确返回未配置，不伪称已经生成 JAR。
        return new BuildResponse(
                "not-created",
                "NOT_CONFIGURED",
                List.of(),
                "尚未运行构建，也没有生成 JAR。请先配置隔离构建 Worker。");
    }

    public Map<String, String> files(String projectId) {
        if (projectId == null
                || !projectId.matches("[0-9a-fA-F-]{36}")) {
            throw new IllegalArgumentException("Invalid project id");
        }

        Path projectDir = projectRoot.resolve(projectId).normalize();
        ensureInsideProjectRoot(projectDir);

        if (!Files.isDirectory(projectDir)) {
            throw new IllegalArgumentException("Project not found");
        }

        List<String> filePaths = List.of(
                "src/main/resources/plugin.yml",
                "src/main/java/com/example/generated/GeneratedPlugin.java",
                "REQUEST.txt",
                "metadata.json");

        Map<String, String> result = new LinkedHashMap<>();

        for (String relativePath : filePaths) {
            Path file = projectDir.resolve(relativePath).normalize();
            ensureInsideProjectRoot(file);

            try {
                if (Files.exists(file)) {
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

    private void ensureInsideProjectRoot(Path path) {
        if (!path.normalize().startsWith(projectRoot)) {
            throw new IllegalArgumentException("Invalid project path");
        }
    }

    private String pluginYml() {
        // 这是模板文件，不代表已经验证兼容 1.7.10–1.21.x。
        return """
                name: GeneratedPlugin
                version: 0.1.0
                main: com.example.generated.GeneratedPlugin
                description: Generated plugin starter template
                """;
    }

    private String pluginJava() {
        return """
                package com.example.generated;

                import org.bukkit.plugin.java.JavaPlugin;

                public final class GeneratedPlugin extends JavaPlugin {
                    @Override
                    public void onEnable() {
                        getLogger().info("GeneratedPlugin enabled");
                    }

                    @Override
                    public void onDisable() {
                        getLogger().info("GeneratedPlugin disabled");
                    }
                }
                """;
    }

    private String metadataJson(GenerateRequest request) {
        String minimum = request.minimumVersion() == null
                ? ""
                : request.minimumVersion();

        String maximum = request.maximumVersion() == null
                ? ""
                : request.maximumVersion();

        return "{"
                + "\"prompt\":" + jsonString(request.prompt()) + ","
                + "\"minimumVersion\":" + jsonString(minimum) + ","
                + "\"maximumVersion\":" + jsonString(maximum)
                + "}";
    }

    private String jsonString(String value) {
        String escaped = value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");

        return "\"" + escaped + "\"";
    }
}