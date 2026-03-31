package com.example.news;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/anthropic")
public class AnthropicController {

    @Value("${anthropic.api.key:}")
    private String configuredKey;

    private final Logger log = LoggerFactory.getLogger(AnthropicController.class);

    private final WebClient client = WebClient.builder()
            .baseUrl("https://api.anthropic.com")
            .build();

    @PostMapping(value = "/ask", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Map<String, Object>>> ask(@RequestBody AskRequest req) {
        if (req == null || req.getQuestion() == null || req.getQuestion().isBlank()) {
            return Mono.just(ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "'question' is required")));
        }

        String apiKey = (req.getApiKey() != null && !req.getApiKey().isBlank()) ? req.getApiKey() : configuredKey;
        if (apiKey == null || apiKey.isBlank()) {
            return Mono.just(ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "API key not provided in request or application.properties")));
        }

        String model = (req.getModel() != null && !req.getModel().isBlank()) ? req.getModel() : "claude-haiku-4-5-20251001";
        int maxTokens = (req.getMaxTokens() != null) ? req.getMaxTokens() : 3000;

        Map<String, Object> body = Map.of(
                "model", model,
                "max_tokens", maxTokens,
                "messages", List.of(Map.of("role", "user", "content", req.getQuestion()))
        );

        return client.post()
                .uri("/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .header("content-type", "application/json")
                .bodyValue(body)
                .retrieve()
                .onStatus(status -> !status.is2xxSuccessful(), resp -> handleErrorResponse(resp))
                .bodyToMono(Map.class)
                .map(resp -> {
                    String answer = extractText(resp);
                    return ResponseEntity.ok(Map.<String, Object>of("answer", answer, "raw", resp));
                })
                .timeout(Duration.ofSeconds(30))
                .onErrorResume(throwable -> {
                    log.error("Error calling Anthropic API", throwable);
                    String msg = throwable instanceof WebClientResponseException
                            ? ((WebClientResponseException) throwable).getResponseBodyAsString()
                            : throwable.getMessage();
                    return Mono.just(ResponseEntity
                            .status(HttpStatus.BAD_GATEWAY)
                            .body(Map.of("error", "upstream_error", "message", msg)));
                });
    }

    private Mono<Throwable> handleErrorResponse(ClientResponse resp) {
        return resp.bodyToMono(Map.class)
                .defaultIfEmpty(Map.of())
                .flatMap(body -> {
                    String detail = body.toString();
                    return Mono.error(new RuntimeException("Anthropic API returned " + resp.statusCode() + ": " + detail));
                });
    }

    @SuppressWarnings("unchecked")
    private String extractText(Map<String, Object> resp) {
        Object content = resp.get("content");
        if (content instanceof List<?> list && !list.isEmpty()) {
            Object first = list.get(0);
            if (first instanceof Map<?, ?> block) {
                Object text = block.get("text");
                if (text instanceof String s) return s;
            }
        }
        Object v = resp.get("completion");
        if (v instanceof String) return (String) v;
        v = resp.get("text");
        if (v instanceof String) return (String) v;
        return resp.toString();
    }
}
