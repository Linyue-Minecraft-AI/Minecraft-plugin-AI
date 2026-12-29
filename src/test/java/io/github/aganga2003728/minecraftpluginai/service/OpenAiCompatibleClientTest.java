package io.github.aganga2003728.minecraftpluginai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OpenAiCompatibleClientTest {
    @Test
    void missingApiKeyFailsWithActionableServiceError() {
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(
                new ObjectMapper(),
                "http://127.0.0.1:1/v1",
                "",
                "test-model");

        AiProviderException exception = assertThrows(
                AiProviderException.class,
                () -> client.generate("Generate a greeting plugin"));

        assertEquals(503, exception.httpStatus());
        assertEquals(
                "AI is not configured. Set OPENAI_API_KEY in the server environment.",
                exception.getMessage());
    }
}
