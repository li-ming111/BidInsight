package com.bidguard.ai;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Component
public class PythonAiClient {

    private final WebClient webClient;
    private final HmacSigner hmacSigner;

    public PythonAiClient(WebClient.Builder builder, AiProperties properties, HmacSigner hmacSigner) {
        this.webClient = builder.baseUrl(properties.getPythonBaseUrl()).build();
        this.hmacSigner = hmacSigner;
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

    public Flux<String> chatStream(String jsonBody) {
        byte[] body = jsonBody.getBytes(StandardCharsets.UTF_8);
        long timestamp = Instant.now().getEpochSecond();
        return webClient.post()
            .uri("/v1/chat/stream")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Internal-Token", hmacSigner.sign(body, timestamp))
            .header("X-Timestamp", String.valueOf(timestamp))
            .header("X-Trace-Id", UUID.randomUUID().toString())
            .bodyValue(body)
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
