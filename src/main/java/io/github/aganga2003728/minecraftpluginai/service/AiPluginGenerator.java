package io.github.aganga2003728.minecraftpluginai.service;

import java.util.Map;

public interface AiPluginGenerator {
    PluginSource generate(String prompt);

    boolean isConfigured();

    record PluginSource(
            String name,
            String description,
            String javaSource,
            Map<String, String> commands
    ) {}
}
