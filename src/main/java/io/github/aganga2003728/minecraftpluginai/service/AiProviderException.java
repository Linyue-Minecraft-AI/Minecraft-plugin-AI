package io.github.aganga2003728.minecraftpluginai.service;

public class AiProviderException extends RuntimeException {
    private final int httpStatus;

    public AiProviderException(int httpStatus, String message) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public int httpStatus() {
        return httpStatus;
    }
}
