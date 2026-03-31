package com.example.news;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

import java.util.List;

public interface SearchResultRepository extends JpaRepository<SearchResult, Long> {
    Optional<SearchResult> findByUrl(String url);
    Optional<SearchResult> findBySlug(String slug);
    List<SearchResult> findAllByOrderByCreatedAtDesc();
    List<SearchResult> findByCategoryOrderByCreatedAtDesc(String category);
}
