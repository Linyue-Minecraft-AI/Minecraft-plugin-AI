package io.github.aganga2003728.minecraftpluginai.api;

public record ProjectSummary(
        String projectId,
        String pluginName,
        String prompt,
        String targetVersion,
        String createdAt,
        String buildStatus
) {}
