package io.github.aganga2003728.minecraftpluginai.service;

import io.github.aganga2003728.minecraftpluginai.api.BuildResponse;

import java.nio.file.Path;

public interface PluginBuilder {
    BuildResponse build(Path projectDir);
}
