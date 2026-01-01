package com.shortnews.domain;

import java.nio.file.Path;
import java.util.List;

public record NewsSegment(
        String newsId,
        String narration,
        List<String> keywords,
        Path audioPath,
        Path subtitlePath,
        double durationSeconds
) {
    public NewsSegment(String newsId, String narration, List<String> keywords) {
        this(newsId, narration, keywords, null, null, 0);
    }

    public NewsSegment withAudio(Path audioPath, Path subtitlePath, double durationSeconds) {
        return new NewsSegment(newsId, narration, keywords, audioPath, subtitlePath, durationSeconds);
    }
}