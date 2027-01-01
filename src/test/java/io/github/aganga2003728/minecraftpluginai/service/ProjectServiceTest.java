package io.github.aganga2003728.minecraftpluginai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aganga2003728.minecraftpluginai.api.GenerateRequest;
import io.github.aganga2003728.minecraftpluginai.service.AiPluginGenerator.PluginSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProjectServiceTest {
    @TempDir
    Path temporaryDirectory;

    private AiPluginGenerator aiClient;
    private PluginBuilder pluginBuilder;
    private ProjectService projects;

    @BeforeEach
    void setUp() {
        aiClient = mock(AiPluginGenerator.class);
        pluginBuilder = mock(PluginBuilder.class);
        projects = new ProjectService(
                aiClient,
                pluginBuilder,
                new ObjectMapper(),
                temporaryDirectory.toString());
    }

    @Test
    void generateWritesValidatedJavaAndServerControlledPom() throws Exception {
        when(aiClient.generate(anyString())).thenReturn(validPlugin());

        var response = projects.generate(
                new GenerateRequest("Add a hello command", "1.21.4", "1.21.4"));

        Path projectDir = temporaryDirectory.resolve(response.projectId());
        String generatedJava = Files.readString(projectDir.resolve(
                "src/main/java/com/example/generated/GeneratedPlugin.java"));
        String pom = Files.readString(projectDir.resolve("pom.xml"));
        String pluginYml = Files.readString(
                projectDir.resolve("src/main/resources/plugin.yml"));

        assertEquals("1.21.4", response.targetVersions().getFirst());
        assertTrue(generatedJava.contains("public final class GeneratedPlugin"));
        assertTrue(pom.contains("<artifactId>paper-api</artifactId>"));
        assertTrue(pom.contains("<proc>none</proc>"));
        assertTrue(pluginYml.contains("hello:"));
        assertFalse(pom.contains("Add a hello command"));
        var listedProject = projects.listProjects().getFirst();
        assertEquals(response.projectId(), listedProject.projectId());
        assertEquals("HelloPlugin", listedProject.pluginName());
        assertEquals("Add a hello command", listedProject.prompt());
        assertEquals("NOT_BUILT", listedProject.buildStatus());
    }

    @Test
    void rejectsUnsupportedVersionBeforeCallingModel() {
        assertThrows(
                IllegalArgumentException.class,
                () -> projects.generate(
                        new GenerateRequest("Add a hello command", "1.20.4", "1.21.4")));

        verify(aiClient, never()).generate(anyString());
    }

    @Test
    void rejectsGeneratedProcessExecutionCode() {
        PluginSource unsafe = new PluginSource(
                "ExamplePlugin",
                "Example plugin",
                """
                        package com.example.generated;

                        import org.bukkit.plugin.java.JavaPlugin;

                        public final class GeneratedPlugin extends JavaPlugin {
                            public void run() {
                                new ProcessBuilder("sh", "-c", "echo unsafe");
                            }
                        }
                        """,
                Map.of());
        when(aiClient.generate(anyString())).thenReturn(unsafe);

        assertThrows(
                AiProviderException.class,
                () -> projects.generate(
                        new GenerateRequest("Do something", "1.21.4", "1.21.4")));
    }

    private PluginSource validPlugin() {
        return new PluginSource(
                "HelloPlugin",
                "A greeting plugin",
                """
                        package com.example.generated;

                        import org.bukkit.plugin.java.JavaPlugin;

                        public final class GeneratedPlugin extends JavaPlugin {
                            @Override
                            public void onEnable() {
                                getLogger().info("Hello");
                            }
                        }
                        """,
                Map.of("hello", "Say hello"));
    }
}
