package com.example.news;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class WriterAgentService {

    @Value("${anthropic.api.url}")
    private String anthropicApiUrl;

    @Value("${anthropic.api.key}")
    private String anthropicApiKey;

    @Value("${anthropic.model.default:claude-haiku-4-5-20251001}")
    private String anthropicModelDefault;

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public String refineArticle(String url, String updatedTitle, String updatedContent) throws Exception {
        if (anthropicApiUrl == null || anthropicApiUrl.isBlank()) {
            throw new IllegalStateException("Anthropic API URL is not configured");
        }

        String articleText = (updatedContent == null || updatedContent.isBlank()) ? "" : updatedContent;
        String titleText = (updatedTitle == null || updatedTitle.isBlank()) ? "" : updatedTitle;

        String article = "URL: " + (url == null ? "" : url) + "\n" +
                "Title: " + titleText + "\n\n" +
                articleText;

        String prompt = "You are a professional news editor.\n\n" +
                "Improve the following article.\n\n" +
                "TASKS:\n" +
                "- Fix grammar and spelling mistakes\n" +
                "- Improve sentence clarity\n" +
                "- Ensure proper paragraph structure\n" +
                "- Maintain a professional journalistic tone\n" +
                "- Do NOT change facts\n" +
                "- Do NOT add new information\n\n" +
                "FORMAT:\n" +
                "- Keep paragraphs short and readable\n" +
                "- Add spacing between paragraphs\n\n" +
                "IMPORTANT:\n" +
                "- Return ONLY clean text\n" +
                "- Do NOT return JSON\n" +
                "- Do NOT use markdown\n\n" +
                "ARTICLE:\n" +
                article;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (anthropicApiKey != null && !anthropicApiKey.isBlank()) {
            headers.set("x-api-key", anthropicApiKey);
            headers.setBearerAuth(anthropicApiKey);
        }
        headers.set("anthropic-version", "2023-06-01");

        String target = anthropicApiUrl;
        if (target.endsWith("/v1/complete")) {
            target = target.replace("/v1/complete", "/v1/messages");
        } else if (!target.endsWith("/v1/messages")) {
            if (target.endsWith("/")) {
                target = target.substring(0, target.length() - 1);
            }
            target = target + "/v1/messages";
        }

        var payload = java.util.Map.of(
                "model", anthropicModelDefault == null ? "" : anthropicModelDefault,
                "max_tokens", 1200,
                "messages", java.util.List.of(java.util.Map.of("role", "user", "content", prompt))
        );

        String body = objectMapper.writeValueAsString(payload);
        ResponseEntity<String> response = restTemplate.postForEntity(target, new HttpEntity<>(body, headers), String.class);
        String respBody = response.getBody();
        if (respBody == null) {
            throw new RuntimeException("Empty response from Anthropic writer agent");
        }

        JsonNode root = objectMapper.readTree(respBody);

        // Try to read text from expected output shapes
        String finalText = null;
        if (root.has("content") && root.path("content").isArray() && root.path("content").size() > 0) {
            JsonNode first = root.path("content").get(0);
            if (first != null && first.has("text")) {
                finalText = first.path("text").asText(null);
            }
        }

        if (finalText == null && root.has("completion")) {
            finalText = root.path("completion").asText(null);
        }
        if (finalText == null && root.has("text")) {
            finalText = root.path("text").asText(null);
        }

        // If system returns raw JSON in a string field or unknown shape, use string body
        if (finalText == null) {
            finalText = respBody;
        }

        // Ensure minimum 2000 words in refined output by requesting expansion if needed
        int wordCount = countWords(finalText);
        int retry = 0;
        while (wordCount < 2000 && retry < 2) {
            retry++;
            String expandPrompt = "Continue expanding the article to exceed 2000 words.\n\n" + finalText;
            String expanded = expandContent(expandPrompt);
            if (expanded == null || expanded.isBlank()) break;
            finalText = expanded;
            wordCount = countWords(finalText);
        }

        return finalText;
    }

    public String expandContent(String prompt) throws Exception {
        String target = getAnthropicTarget();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (anthropicApiKey != null && !anthropicApiKey.isBlank()) {
            headers.set("x-api-key", anthropicApiKey);
            headers.setBearerAuth(anthropicApiKey);
        }
        headers.set("anthropic-version", "2023-06-01");

        var payload = java.util.Map.of(
                "model", anthropicModelDefault == null ? "" : anthropicModelDefault,
                "max_tokens", 3000,
                "messages", java.util.List.of(java.util.Map.of("role", "user", "content", prompt))
        );

        String body = objectMapper.writeValueAsString(payload);
        ResponseEntity<String> response = restTemplate.postForEntity(target, new HttpEntity<>(body, headers), String.class);
        String respBody = response.getBody();
        if (respBody == null) return null;

        JsonNode root = objectMapper.readTree(respBody);
        String expandedText = null;

        if (root.has("content") && root.path("content").isArray() && root.path("content").size() > 0) {
            JsonNode first = root.path("content").get(0);
            if (first != null && first.has("text")) {
                expandedText = first.path("text").asText(null);
            }
        }

        if (expandedText == null && root.has("completion")) expandedText = root.path("completion").asText(null);
        if (expandedText == null && root.has("text")) expandedText = root.path("text").asText(null);
        if (expandedText == null) expandedText = respBody;

        return expandedText;
    }

    private String getAnthropicTarget() {
        String target = anthropicApiUrl;
        if (target == null) return null;

        if (target.endsWith("/v1/complete")) {
            target = target.replace("/v1/complete", "/v1/messages");
        } else if (!target.endsWith("/v1/messages")) {
            if (target.endsWith("/")) {
                target = target.substring(0, target.length() - 1);
            }
            target = target + "/v1/messages";
        }
        return target;
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }

    public String generateKeyPoints(String url, String content) throws Exception {
        String context = "URL: " + (url == null ? "" : url) + "\n\nContent: " + (content == null ? "" : content);

        String prompt = "You are a professional news editor.\n\n" +
                "Extract exactly 6 concise key points from the following news content. " +
                "Each key point must be one complete sentence. " +
                "Each sentence must be 12 to 20 words (maximum 20 words). " +
                "Return as plain text bullet points, each starting with '-' and separated by new lines. " +
                "Do NOT return JSON.\n\n" +
                context;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (anthropicApiKey != null && !anthropicApiKey.isBlank()) {
            headers.set("x-api-key", anthropicApiKey);
            headers.setBearerAuth(anthropicApiKey);
        }
        headers.set("anthropic-version", "2023-06-01");

        String target = anthropicApiUrl;
        if (target.endsWith("/v1/complete")) {
            target = target.replace("/v1/complete", "/v1/messages");
        } else if (!target.endsWith("/v1/messages")) {
            if (target.endsWith("/")) {
                target = target.substring(0, target.length() - 1);
            }
            target = target + "/v1/messages";
        }

        var payload = java.util.Map.of(
                "model", anthropicModelDefault == null ? "" : anthropicModelDefault,
                "max_tokens", 500,
                "messages", java.util.List.of(java.util.Map.of("role", "user", "content", prompt))
        );

        String body = objectMapper.writeValueAsString(payload);
        ResponseEntity<String> response = restTemplate.postForEntity(target, new HttpEntity<>(body, headers), String.class);
        String respBody = response.getBody();
        if (respBody == null) {
            return "";
        }

        JsonNode root = objectMapper.readTree(respBody);
        String keyPoints = null;

        if (root.has("content") && root.path("content").isArray() && root.path("content").size() > 0) {
            JsonNode first = root.path("content").get(0);
            if (first != null && first.has("text")) {
                keyPoints = first.path("text").asText(null);
            }
        }

        if (keyPoints == null && root.has("completion")) {
            keyPoints = root.path("completion").asText(null);
        }
        if (keyPoints == null && root.has("text")) {
            keyPoints = root.path("text").asText(null);
        }

        if (keyPoints == null) {
            keyPoints = respBody;
        }

        return normalizeBulletPoints(keyPoints, 6);
    }

    private String normalizeBulletPoints(String text, int maxPoints) {
        if (text == null || text.isBlank()) {
            return "";
        }

        // Split lines and pick bullet-like entries first
        String[] lines = text.split("\\r?\\n");
        java.util.List<String> points = new java.util.ArrayList<>();

        for (String line : lines) {
            String s = line.strip();
            if (s.isEmpty()) continue;
            s = s.replaceAll("^[-*•\\s]+", "").strip();
            if (s.isEmpty()) continue;

            // Ensure sentence ends with punctuation
            if (!s.matches(".*[.!?]$")) {
                s = s + ".";
            }

            int wc = countWords(s);
            if (wc >= 12 && wc <= 20) {
                points.add("- " + s);
            }
            if (points.size() >= maxPoints) break;
        }

        if (points.isEmpty()) {
            // Fallback from raw sentences if response is not bullets
            String[] sentences = text.trim().split("(?<=[.!?])\\s+");
            for (String s : sentences) {
                s = s.strip();
                if (s.isEmpty()) continue;
                int wc = countWords(s);
                if (wc < 12 || wc > 20) continue;
                points.add("- " + s.replaceAll("[\\r\\n]+", " ").trim());
                if (points.size() >= maxPoints) break;
            }
        }

        return String.join("\n", points);
    }

    private String formatKeyPointsAsSentences(String text, int maxSentences) {
        if (text == null || text.isBlank()) {
            return "";
        }

        // Normalize potential bullet lists
        String cleaned = text.replaceAll("[-*•]\\s*", "");

        // Split into sentences and keep at most maxSentences
        String[] candidates = cleaned.trim().split("(?<=[.!?])\\s+");
        java.util.List<String> sentences = new java.util.ArrayList<>();

        for (String candidate : candidates) {
            String sentence = candidate.strip();
            if (sentence.isEmpty()) continue;
            sentences.add(sentence);
            if (sentences.size() >= maxSentences) break;
        }

        // If summary is still empty (e.g., no punctuation), split by line breaks
        if (sentences.isEmpty()) {
            String[] lines = cleaned.split("\\r?\\n");
            for (String line : lines) {
                String s = line.strip();
                if (s.isEmpty()) continue;
                sentences.add(s);
                if (sentences.size() >= maxSentences) break;
            }
        }

        return String.join("\n", sentences);
    }
}
