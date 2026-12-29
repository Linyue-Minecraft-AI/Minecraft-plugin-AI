package io.github.aganga2003728.minecraftpluginai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aganga2003728.minecraftpluginai.service.AiPluginGenerator.PluginSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
public class OpenAiCompatibleClient implements AiPluginGenerator {
    private static final String SYSTEM_PROMPT = """
            Create one Minecraft Paper 1.21.4 plugin implementation from the user's request.
            Return only a JSON object with fields: name, description, javaSource, commands.
            javaSource must be a complete Java 21 source file in package
            com.example.generated, containing public final class GeneratedPlugin
            extends JavaPlugin. Use only Paper/Bukkit APIs and Java standard-library
            features needed for ordinary plugin behavior. Do not generate process
            execution, reflection, credential collection, hidden persistence,
            external network access, server exploitation, or code that bypasses
            permissions. Do not return build files or additional source files.
            commands must be a JSON object mapping command names to short descriptions.
            Use an empty object when the plugin has no commands.
            """;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String model;

    public OpenAiCompatibleClient(
            ObjectMapper objectMapper,
            @Value("${app.ai.base-url}") String baseUrl,
            @Value("${app.ai.api-key:}") String apiKey,
            @Value("${app.ai.model}") String model) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;
        this.model = model;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(90));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public PluginSource generate(String prompt) {
        if (!isConfigured()) {
            throw new AiProviderException(
                    503,
                    "AI is not configured. Set OPENAI_API_KEY in the server environment.");
        }

        Map<String, Object> request = Map.of(
                "model", model,
                "temperature", 0.2,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(
                        Map.of("role", "system", "content", SYSTEM_PROMPT),
                        Map.of("role", "user", "content", prompt)));

        JsonNode response;
        try {
            response = restClient.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            throw new AiProviderException(
                    502,
                    "AI provider returned HTTP "
                            + exception.getStatusCode().value() + ".");
        } catch (ResourceAccessException exception) {
            throw new AiProviderException(
                    502,
                    "Could not connect to the configured AI provider.");
        }

        JsonNode content = response == null
                ? null
                : response.path("choices").path(0).path("message").path("content");
        if (content == null || !content.isTextual()) {
            throw new AiProviderException(
                    502,
                    "AI provider response did not contain generated content.");
        }

        try {
            return objectMapper.readValue(content.asText(), PluginSource.class);
        } catch (JsonProcessingException exception) {
            throw new AiProviderException(
                    502,
                    "AI provider returned invalid plugin JSON.");
        }
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }
}
