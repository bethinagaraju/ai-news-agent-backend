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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.Map;

@Service
public class ResearchAgentService {

    private static final Logger log = LoggerFactory.getLogger(ResearchAgentService.class);

    @Value("${tavily.api.url}")
    private String apiUrl;

    @Value("${tavily.api.key}")
    private String apiKey;

    @Value("${anthropic.api.url}")
    private String anthropicApiUrl;

    @Value("${anthropic.api.key}")
    private String anthropicApiKey;

    @Value("${anthropic.model.default:claude-2}")
    private String anthropicModelDefault;

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SearchResultRepository repository;
    private final WriterAgentService writerAgentService;

    public ResearchAgentService(SearchResultRepository repository, WriterAgentService writerAgentService) {
        this.repository = repository;
        this.writerAgentService = writerAgentService;
    }

    public String searchAndSave(Map<String, Object> payload) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        String body = objectMapper.writeValueAsString(payload);
        HttpEntity<String> request = new HttpEntity<>(body, headers);

        ResponseEntity<String> response = restTemplate.postForEntity(apiUrl, request, String.class);
        String respBody = response.getBody();

        if (respBody != null) {
            JsonNode root = objectMapper.readTree(respBody);
            saveResults(root, payload);
        }

        return respBody;
    }

    private void saveResults(JsonNode root, Map<String, Object> payload) {
        String query = root.path("query").asText(null);
        String category = payload.getOrDefault("category", null) == null ? null : payload.get("category").toString();
        JsonNode results = root.path("results");
        if (results.isArray()) {
            Iterator<JsonNode> it = results.elements();
            while (it.hasNext()) {
                JsonNode r = it.next();
                String url = r.path("url").asText(null);
                if (url == null || url.isBlank()) continue;

                String title = r.path("title").asText(null);
                double score = r.path("score").asDouble(0.0);
                String publishedDate = r.path("published_date").asText(null);
                String content = r.path("content").asText(null);

                SearchResult saved;
                var opt = repository.findByUrl(url);
                if (opt.isPresent()) {
                    saved = opt.get();
                    saved.setQuery(query);
                    saved.setTitle(title);
                    saved.setScore(score);
                    saved.setPublishedDate(publishedDate);
                    saved.setContent(content);
                    saved.setCategory(category);
                    repository.save(saved);
                } else {
                    SearchResult s = new SearchResult();
                    s.setQuery(query);
                    s.setUrl(url);
                    s.setTitle(title);
                    s.setScore(score);
                    s.setPublishedDate(publishedDate);
                    s.setContent(content);
                    s.setCategory(category);
                    saved = repository.save(s);
                }

                // call writer agent (Anthropic) to get updated title/content and save
                try {
                    var updated = callWriterAgent(saved.getUrl(), saved.getTitle(), saved.getContent());
                    if (updated != null) {
                        String updatedTitle = updated.get("updated_title");
                        String updatedContent = updated.get("updated_content");
                        saved.setUpdatedTitle(updatedTitle);
                        saved.setUpdatedContent(updatedContent);

                        // Call second writer agent stage to produce final text output
                        String finalSourceTitle = updatedTitle != null ? updatedTitle : saved.getTitle();
                        String finalSourceContent = updatedContent != null ? updatedContent : saved.getContent();
                        String finalContent = writerAgentService.refineArticle(saved.getUrl(), finalSourceTitle, finalSourceContent);

                        // Ensure finalContent meets minimum 2000 words; request further expansion if too short
                        if (countWords(finalContent) < 2000) {
                            String continuePrompt = "Continue expanding the article to exceed 2000 words.\n\n" + finalContent;
                            String expanded = writerAgentService.expandContent(continuePrompt);
                            if (expanded != null && !expanded.isBlank()) {
                                finalContent = expanded;
                            }
                        }

                        String keyPoints = writerAgentService.generateKeyPoints(saved.getUrl(), finalContent);

                        saved.setFinalTitle(finalSourceTitle);
                        saved.setFinalContent(finalContent);
                        saved.setKeyPoints(keyPoints);

                        repository.save(saved);
                    }
                } catch (Exception ex) {
                    log.error("Writer agent failed for url={}", url, ex);
                    saved.setUpdatedContent("writer_error: " + (ex.getMessage() == null ? "unknown" : ex.getMessage()));
                    saved.setFinalContent("writer_error: " + (ex.getMessage() == null ? "unknown" : ex.getMessage()));
                    repository.save(saved);
                }
            }
        }
    }

    private java.util.Map<String, String> callWriterAgent(String url, String title, String content) throws Exception {
        if (anthropicApiUrl == null || anthropicApiUrl.isBlank()) return null;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // prefer x-api-key header as in your working project, but set Authorization as fallback
        if (anthropicApiKey != null && !anthropicApiKey.isBlank()) {
            headers.set("x-api-key", anthropicApiKey);
            headers.setBearerAuth(anthropicApiKey);
        }
        // Anthropic recommended version header (matching your example)
        headers.set("anthropic-version", "2023-06-01");

        // Build a prompt for the writer agent: include clear instructions
        // String prompt = "You are a professional news writer. Rewrite the following item into a well-structured news article.\n\n" +
        //         "URL: " + (url == null ? "" : url) + "\n" +
        //         "Title: " + (title == null ? "" : title) + "\n\n" +
        //         "Content: " + (content == null ? "" : content) + "\n\n" +
        //         "Return a JSON object with fields updated_title and updated_content only.";

String prompt = "You are a professional senior news journalist.\n\n" +

"Your task is to generate a high-quality, in-depth news article using the provided URL, title, and content.\n\n" +

"Instructions:\n" +
"- Use the URL, title, and content to fully understand the topic.\n" +
"- Expand the content into a detailed and informative article of AT LEAST 2000 words.\n" +
"- Do NOT just rewrite — add meaningful insights, background context, and clarity.\n" +
"- Maintain a professional, engaging, and factual news tone.\n" +
"- Ensure the content flows naturally like a real news article.\n" +
"- Avoid repetition and unnecessary filler.\n\n" +

"Content Guidelines:\n" +
"- Start with a strong introduction.\n" +
"- Provide complete coverage of the topic.\n" +
"- Include context, significance, and possible implications.\n" +
"- End with a clear concluding paragraph.\n\n" +

"Formatting Rules:\n" +
"- Return plain text content only (no markdown, no headings formatting).\n" +
"- Keep paragraphs well-separated.\n\n" +

"Output Requirements:\n" +
"- Return ONLY a valid JSON object.\n" +
"- Do NOT include any explanation or extra text.\n\n" +


"{\n" +
"  \"updated_title\": \"...\",\n" +
"  \"updated_content\": \"...\"\n" +
"}\n\n" +

"- Before returning, internally verify the article length is at least 2000 words.\n" +

"Input Data:\n" +
"URL: " + (url == null ? "" : url) + "\n" +
"Title: " + (title == null ? "" : title) + "\n\n" +
"Content: " + (content == null ? "" : content);

        var payload = java.util.Map.of(
                "model", anthropicModelDefault == null ? "" : anthropicModelDefault,
                "max_tokens", 1200,
                "messages", java.util.List.of(java.util.Map.of("role", "user", "content", prompt))
        );

        String body = objectMapper.writeValueAsString(payload);
        HttpEntity<String> request = new HttpEntity<>(body, headers);

        // Determine messages endpoint (use /v1/messages even if property points elsewhere)
        String target = anthropicApiUrl;
        if (target.endsWith("/v1/complete")) {
            target = target.replace("/v1/complete", "/v1/messages");
        } else if (!target.endsWith("/v1/messages")) {
            if (target.endsWith("/")) target = target.substring(0, target.length() - 1);
            target = target + "/v1/messages";
        }

        ResponseEntity<String> response = restTemplate.postForEntity(target, request, String.class);
        String respBody = response.getBody();
        if (respBody == null) return null;

        JsonNode root = objectMapper.readTree(respBody);
        String updatedTitle = null;
        String updatedContent = null;


        // Try structured updated_* fields
        if (root.has("updated_title")) updatedTitle = root.path("updated_title").asText(null);
        if (root.has("updatedTitle")) updatedTitle = root.path("updatedTitle").asText(updatedTitle);
        if (root.has("updated_content")) updatedContent = root.path("updated_content").asText(null);
        if (root.has("updatedContent")) updatedContent = root.path("updatedContent").asText(updatedContent);

        // If response follows /v1/messages schema: { content: [ { type: "text", text: "..." } ] }
        if (updatedContent == null && root.has("content") && root.path("content").isArray()) {
            JsonNode first = root.path("content").get(0);
            if (first != null && first.has("text")) updatedContent = first.path("text").asText(null);
        }

        // Fallbacks for common fields
        if (updatedContent == null && root.has("completion")) updatedContent = root.path("completion").asText(null);
        if (updatedContent == null && root.has("text")) updatedContent = root.path("text").asText(null);

        // as last resort, use full response as content
        if (updatedContent == null) updatedContent = respBody;

        // Retry expansion if output is shorter than 2000 words
        int wordCount = countWords(updatedContent);
        int retry = 0;
        while (wordCount < 2000 && retry < 2) {
            retry++;
            String continuationPrompt = "Continue expanding the article. Make it more detailed and exceed 2000 words.\n\n" + updatedContent;
            String expandedContent = callAnthropicForContent(target, headers, continuationPrompt);
            if (expandedContent == null || expandedContent.isBlank()) break;
            updatedContent = expandedContent;
            wordCount = countWords(updatedContent);
        }

        String finalTitle = updatedTitle == null ? title : updatedTitle;
        finalTitle = sanitizeTitle(finalTitle);

        return java.util.Map.of(
                "updated_title", finalTitle,
                "updated_content", updatedContent
        );
    }

    private String sanitizeTitle(String title) {
        if (title == null || title.isBlank()) {
            return title;
        }

        // remove trailing publisher/company suffix, e.g. " - Financial Times" or " | Company"
        String cleaned = title.replaceAll("\\s*[-–|]\\s*[^-–|]+$", "").trim();
        if (cleaned.isBlank()) {
            return title;
        }
        return cleaned;
    }

    private String callAnthropicForContent(String target, HttpHeaders headers, String prompt) throws Exception {
        var payload = java.util.Map.of(
                "model", anthropicModelDefault == null ? "" : anthropicModelDefault,
                "max_tokens", 3000,
                "messages", java.util.List.of(java.util.Map.of("role", "user", "content", prompt))
        );
        String body = objectMapper.writeValueAsString(payload);
        HttpEntity<String> request = new HttpEntity<>(body, headers);

        ResponseEntity<String> response = restTemplate.postForEntity(target, request, String.class);
        String respBody = response.getBody();
        if (respBody == null) return null;

        JsonNode root = objectMapper.readTree(respBody);
        String updatedContent = null;

        if (root.has("updated_content")) updatedContent = root.path("updated_content").asText(null);
        if (updatedContent == null && root.has("updatedContent")) updatedContent = root.path("updatedContent").asText(null);
        if (updatedContent == null && root.has("content") && root.path("content").isArray()) {
            JsonNode first = root.path("content").get(0);
            if (first != null && first.has("text")) updatedContent = first.path("text").asText(null);
        }
        if (updatedContent == null && root.has("completion")) updatedContent = root.path("completion").asText(null);
        if (updatedContent == null && root.has("text")) updatedContent = root.path("text").asText(null);

        if (updatedContent == null) updatedContent = respBody;

        return updatedContent;
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        String[] words = text.trim().split("\\s+");
        return words.length;
    }
}
