package com.example.news;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class ResearchAgentController {

    private final ResearchAgentService researchAgentService;
    private final SearchResultRepository repository;

    public ResearchAgentController(ResearchAgentService researchAgentService, SearchResultRepository repository) {
        this.researchAgentService = researchAgentService;
        this.repository = repository;
    }

    @PostMapping(path = "/search", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> search(@RequestBody Map<String, Object> body) {
        try {
            String resp = researchAgentService.searchAndSave(body);
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(resp);
        } catch (Exception e) {
            String err = String.format("{\"error\":\"%s\"}", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).contentType(MediaType.APPLICATION_JSON).body(err);
        }
    }

    @GetMapping(path = "/results", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<SearchResult>> listAllResults(@RequestParam(value = "category", required = false) String category) {
        List<SearchResult> all;
        if (category != null && !category.isBlank()) {
            all = repository.findByCategoryOrderByCreatedAtDesc(category);
        } else {
            all = repository.findAllByOrderByCreatedAtDesc();
        }
        return ResponseEntity.ok(all);
    }

    @GetMapping(path = "/results/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SearchResult> getResultById(@PathVariable("id") Long id) {
        return repository.findById(id)
                .map(r -> ResponseEntity.ok(r))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping(path = "/results/by-url", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SearchResult> getResultByUrl(@RequestParam("url") String url) {
        return repository.findByUrl(url)
                .map(r -> ResponseEntity.ok(r))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping(path = "/results/by-slug", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SearchResult> getResultBySlug(@RequestParam("slug") String slug) {
        return repository.findBySlug(slug)
                .map(r -> ResponseEntity.ok(r))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping(path = "/results/top6", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<SearchResult>> getTop6RecentByScore() {
        Instant cutoff = Instant.now().minus(24, ChronoUnit.HOURS);

        List<SearchResult> top6 = repository.findAll().stream()
                .filter(r -> isWithinLast24Hours(r, cutoff))
                .sorted(Comparator.comparing(SearchResult::getScore, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(6)
                .collect(Collectors.toList());

        return ResponseEntity.ok(top6);
    }

    private boolean isWithinLast24Hours(SearchResult result, Instant cutoff) {
        if (result == null) return false;

        Optional<Instant> published = parsePublishedInstant(result.getPublishedDate());
        if (published.isPresent()) {
            return published.get().isAfter(cutoff);
        }

        // Fallback to createdAt when publishedDate is missing / unparseable
        if (result.getCreatedAt() != null) {
            return result.getCreatedAt().isAfter(cutoff);
        }

        return false;
    }

    private Optional<Instant> parsePublishedInstant(String publishedDate) {
        if (publishedDate == null || publishedDate.isBlank()) {
            return Optional.empty();
        }
        // Try ISO instant first
        try {
            return Optional.of(Instant.parse(publishedDate));
        } catch (DateTimeParseException ignored) {
        }

        // Try local date-time formats
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd"
        };

        for (String pattern : patterns) {
            try {
                LocalDateTime ldt = LocalDateTime.parse(publishedDate, DateTimeFormatter.ofPattern(pattern));
                return Optional.of(ldt.toInstant(ZoneOffset.UTC));
            } catch (DateTimeParseException ignored) {
            }
        }

        return Optional.empty();
    }
}
