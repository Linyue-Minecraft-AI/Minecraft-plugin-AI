package io.github.aganga2003728.minecraftpluginai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aganga2003728.minecraftpluginai.api.BuildRequest;
import io.github.aganga2003728.minecraftpluginai.api.GenerateRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "docker.integration", matches = "true")
class DockerBuildIntegrationTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void generatesAndBuildsPaperPluginInsideDocker() {
        AiPluginGenerator model = new AiPluginGenerator() {
            @Override
            public PluginSource generate(String prompt) {
                return new PluginSource(
                        "IntegrationPlugin",
                        "Docker build integration test",
                        """
                                package com.example.generated;

                                import org.bukkit.plugin.java.JavaPlugin;

                                public final class GeneratedPlugin extends JavaPlugin {
                                    @Override
                                    public void onEnable() {
                                        getLogger().info("Integration test plugin enabled");
                                    }
                                }
                                """,
                        Map.of());
            }

            @Override
            public boolean isConfigured() {
                return true;
            }
        };
        DockerBuildService builder = new DockerBuildService(
                "docker",
                "maven:3.9.9-eclipse-temurin-21",
                300);
        ProjectService projects = new ProjectService(
                model,
                builder,
                new ObjectMapper(),
                temporaryDirectory.toString());

        var generated = projects.generate(
                new GenerateRequest("Create a minimal plugin", "1.21.4", "1.21.4"));
        var result = projects.build(new BuildRequest(
                generated.projectId(),
                generated.targetVersions()));

        assertEquals("SUCCESS", result.status(), result.log());
        assertEquals(1, result.artifacts().size());
        assertTrue(projects.artifact(generated.projectId(), "plugin.jar").toFile().isFile());
    }
}
