package com.bidguard.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class PythonAiClient {

    private final WebClient webClient;
    private final HmacSigner hmacSigner;
    private final ObjectMapper objectMapper;

    public PythonAiClient(WebClient.Builder builder, AiProperties properties, HmacSigner hmacSigner,
                          ObjectMapper objectMapper) {
        this.webClient = builder.baseUrl(properties.getPythonBaseUrl()).build();
        this.hmacSigner = hmacSigner;
        this.objectMapper = objectMapper;
    }

    public Mono<Map> parse(long documentId, String filePath, String fileName) {
        return postJson("/v1/parse", Map.of(
            "document_id", documentId,
            "file_path", filePath,
            "file_name", fileName));
    }

    public Mono<Map> review(long documentId, List<Map<String, Object>> rules) {
        return postJson("/v1/review", Map.of("document_id", documentId, "rules", rules));
    }

    public Mono<Map> retrieve(String query, int topK) {
        return postJson("/v1/retrieve", Map.of("query", query, "top_k", topK));
    }

    public Mono<Map> syncKnowledge(List<Map<String, Object>> documents) {
        return postJson("/v1/knowledge/sync", Map.of("documents", documents));
    }

    public Mono<byte[]> report(Map<String, Object> payload) {
        byte[] body = serialize(payload);
        return webClient.post()
            .uri("/v1/report")
            .contentType(MediaType.APPLICATION_JSON)
            .headers(headers -> sign(headers, body))
            .bodyValue(body)
            .retrieve()
            .bodyToMono(byte[].class);
    }

    public Flux<ServerSentEvent<String>> chatStream(String jsonBody) {
        byte[] body = jsonBody.getBytes(StandardCharsets.UTF_8);
        return webClient.post()
            .uri("/v1/chat/stream")
            .contentType(MediaType.APPLICATION_JSON)
            .headers(headers -> sign(headers, body))
            .bodyValue(body)
            .retrieve()
            .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {
            });
    }

    private Mono<Map> postJson(String uri, Map<String, Object> payload) {
        byte[] body = serialize(payload);
        return webClient.post()
            .uri(uri)
            .contentType(MediaType.APPLICATION_JSON)
            .headers(headers -> sign(headers, body))
            .bodyValue(body)
            .retrieve()
            .bodyToMono(Map.class);
    }

    private byte[] serialize(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsBytes(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化内部请求失败", e);
        }
    }

    private void sign(HttpHeaders headers, byte[] body) {
        long timestamp = Instant.now().getEpochSecond();
        headers.set("X-Internal-Token", hmacSigner.sign(body, timestamp));
        headers.set("X-Timestamp", String.valueOf(timestamp));
        headers.set("X-Trace-Id", UUID.randomUUID().toString());
    }
}
