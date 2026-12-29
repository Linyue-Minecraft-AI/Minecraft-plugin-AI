package io.github.aganga2003728.minecraftpluginai.api;

import java.util.List;

public record GenerateResponse(
        String projectId,
        List<String> targetVersions,
        List<String> files
) {}
