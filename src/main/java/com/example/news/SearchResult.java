package com.example.news;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "search_results", uniqueConstraints = {@UniqueConstraint(columnNames = {"url"})})
public class SearchResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String query;

    @Column(nullable = false)
    private String url;

    private String title;

    private Double score;

    private String publishedDate;

    @Lob
    private String content;

    @Lob
    private String updatedTitle;

    @Lob
    private String updatedContent;

    @Lob
    private String finalTitle;

    private String slug;

    private String category;

    @Lob
    private String finalContent;

    // estimated time to read finalContent in seconds (200 WPM baseline)
    private Long readTimeSeconds;

    @Lob
    private String keyPoints;

    private Instant createdAt;

    public SearchResult() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Double getScore() {
        return score;
    }

    public void setScore(Double score) {
        this.score = score;
    }

    public String getPublishedDate() {
        return publishedDate;
    }

    public void setPublishedDate(String publishedDate) {
        this.publishedDate = publishedDate;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getUpdatedTitle() {
        return updatedTitle;
    }

    public void setUpdatedTitle(String updatedTitle) {
        this.updatedTitle = updatedTitle;
    }

    public String getUpdatedContent() {
        return updatedContent;
    }

    public void setUpdatedContent(String updatedContent) {
        this.updatedContent = updatedContent;
    }

    public String getFinalTitle() {
        return finalTitle;
    }

    public void setFinalTitle(String finalTitle) {
        this.finalTitle = finalTitle;
        this.slug = generateSlug(finalTitle);
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getFinalContent() {
        return finalContent;
    }

    public void setFinalContent(String finalContent) {
        this.finalContent = finalContent;
        this.readTimeSeconds = calculateReadTimeSeconds(finalContent);
    }

    public Long getReadTimeSeconds() {
        return readTimeSeconds;
    }

    public void setReadTimeSeconds(Long readTimeSeconds) {
        this.readTimeSeconds = readTimeSeconds;
    }

    public String getKeyPoints() {
        return keyPoints;
    }

    public void setKeyPoints(String keyPoints) {
        this.keyPoints = keyPoints;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    private Long calculateReadTimeSeconds(String text) {
        if (text == null || text.isBlank()) {
            return 0L;
        }
        // 200 words per minute -> 60/200 = 0.3 sec per word
        String[] words = text.trim().split("\\s+");
        int wordCount = words.length;
        long seconds = Math.max(1L, Math.round(Math.ceil(wordCount * 60.0 / 200.0)));
        return seconds;
    }

    private String generateSlug(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        String slugText = source.trim().toLowerCase();
        slugText = slugText.replaceAll("[^a-z0-9\\s-]", "");
        slugText = slugText.replaceAll("[\\s-]+", "-");
        if (slugText.startsWith("-")) slugText = slugText.substring(1);
        if (slugText.endsWith("-")) slugText = slugText.substring(0, slugText.length() - 1);
        return slugText.isEmpty() ? null : slugText;
    }
}
