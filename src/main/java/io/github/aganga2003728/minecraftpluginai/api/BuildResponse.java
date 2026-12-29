package io.github.aganga2003728.minecraftpluginai.api;

import java.util.List;

public record BuildResponse(
        String buildId,
        String status,
        String log,
        List<String> artifacts
) {}
