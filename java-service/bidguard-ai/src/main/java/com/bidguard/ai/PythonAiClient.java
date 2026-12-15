package com.bidguard.ai;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;

@Component
public class PythonAiClient {

    private final WebClient webClient;

    public PythonAiClient(WebClient.Builder builder, AiProperties properties) {
        this.webClient = builder.baseUrl(properties.getPythonBaseUrl()).build();
    }

    public Mono<Map> parse(String objectPath) {
        return post("/v1/parse", Map.of("objectPath", objectPath));
    }

    public Mono<Map> review(Map<String, Object> payload) {
        return post("/v1/review", payload);
    }

    public Mono<Map> retrieve(String query, int topK) {
        return post("/v1/retrieve", Map.of("query", query, "topK", topK));
    }

    public Flux<String> chatStream(Map<String, Object> payload) {
        return webClient.post()
            .uri("/v1/chat/stream")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(payload)
            .retrieve()
            .bodyToFlux(String.class);
    }

    private Mono<Map> post(String uri, Map<String, Object> payload) {
        return webClient.post()
            .uri(uri)
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(payload)
            .retrieve()
            .bodyToMono(Map.class);
    }
}
