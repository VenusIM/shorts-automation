package com.shortnews.domain;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record VideoProject(
    String id,
    LocalDate targetDate,
    List<NewsItem> selectedNews,
    Script script,
    Path audioPath,
    Path videoPath,
    VideoStatus status,
    LocalDateTime createdAt
) {
    public static VideoProject init(String id) {
        return new VideoProject(
            id,
            LocalDate.now(),
            List.of(),
            null,
            null,
            null,
            VideoStatus.COLLECTING,
            LocalDateTime.now()
        );
    }
    
    public VideoProject withSelectedNews(List<NewsItem> news) {
        return new VideoProject(id, targetDate, news, script, audioPath, videoPath, status, createdAt);
    }
    
    public VideoProject withScript(Script script) {
        return new VideoProject(id, targetDate, selectedNews, script, audioPath, videoPath, status, createdAt);
    }
    
    public VideoProject withAudioPath(Path audioPath) {
        return new VideoProject(id, targetDate, selectedNews, script, audioPath, videoPath, status, createdAt);
    }
    
    public VideoProject withVideoPath(Path videoPath) {
        return new VideoProject(id, targetDate, selectedNews, script, audioPath, videoPath, status, createdAt);
    }
    
    public VideoProject withStatus(VideoStatus status) {
        return new VideoProject(id, targetDate, selectedNews, script, audioPath, videoPath, status, createdAt);
    }
}
