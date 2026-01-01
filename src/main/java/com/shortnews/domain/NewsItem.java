package com.shortnews.domain;

import java.time.LocalDateTime;

public record NewsItem(
    String id,
    String title,
    String summary,
    String source,
    String url,
    String imageUrl,
    LocalDateTime publishedAt,
    int relevanceScore
) {
    public NewsItem withRelevanceScore(int score) {
        return new NewsItem(id, title, summary, source, url, imageUrl, publishedAt, score);
    }
}
