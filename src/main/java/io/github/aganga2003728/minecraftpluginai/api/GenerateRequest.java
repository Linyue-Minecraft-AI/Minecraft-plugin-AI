package io.github.aganga2003728.minecraftpluginai.api;

public record GenerateRequest(
        String prompt,
        String minimumVersion,
        String maximumVersion
) {}
