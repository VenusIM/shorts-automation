package com.shortnews.pipeline;

import com.shortnews.audio.TtsService;
import com.shortnews.collector.NewsCollectorService;
import com.shortnews.domain.*;
import com.shortnews.notification.NotificationService;
import com.shortnews.script.ScriptGeneratorService;
import com.shortnews.upload.YouTubeUploadService;
import com.shortnews.video.VideoCreatorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PipelineOrchestrator {

    private final NewsCollectorService newsCollector;
    private final ScriptGeneratorService scriptGenerator;
    private final TtsService ttsService;
    private final VideoCreatorService videoCreator;
    private final YouTubeUploadService youtubeUploader;
    private final NotificationService notificationService;

    @Value("${youtube.upload.enabled:false}")
    private boolean uploadEnabled;

    public VideoProject execute() {
        String projectId = UUID.randomUUID().toString().substring(0, 8);
        log.info("========================================");
        log.info("파이프라인 시작 - 프로젝트 ID: {}", projectId);
        log.info("========================================");

        VideoProject project = VideoProject.init(projectId);

        try {
            // Step 1: 뉴스 수집
            log.info("[Step 1/5] 뉴스 수집 중...");
            project = project.withStatus(VideoStatus.COLLECTING);
            List<NewsItem> topNews = newsCollector.collectTodayNews();
            project = project.withSelectedNews(topNews);
            logNewsSelection(topNews);

            // Step 2: 스크립트 생성
            log.info("[Step 2/5] 스크립트 생성 중...");
            project = project.withStatus(VideoStatus.SCRIPTING);
            Script script = scriptGenerator.generate(topNews);
            logScript(script);

            // Step 3: 음성 생성
            log.info("[Step 3/5] 음성 생성 중...");
            project = project.withStatus(VideoStatus.AUDIO_GENERATING);
            Script scriptWithAudio = ttsService.generateSegmentAudios(script, projectId);
            project = project.withScript(scriptWithAudio);
            project = project.withAudioPath(scriptWithAudio.fullAudioPath());

            // Step 4: 영상 생성
            log.info("[Step 4/5] 영상 생성 중...");
            project = project.withStatus(VideoStatus.VIDEO_CREATING);
            Path videoPath = videoCreator.createVideo(project);
            project = project.withVideoPath(videoPath);

            // Step 5: YouTube 업로드
            if (uploadEnabled) {
                log.info("[Step 5/5] YouTube 업로드 중...");
                project = project.withStatus(VideoStatus.UPLOADING);

                String title = generateTitle();
                String description = generateDescription(project, title);

                try {
                    String videoUrl = youtubeUploader.uploadShort(
                            project.videoPath(),
                            title,
                            description,
                            generateTags()
                    );
                    log.info("YouTube 업로드 완료: {}", videoUrl);
                } catch (Exception e) {
                    log.error("YouTube 업로드 실패 - 수동 업로드 필요", e);
                    notificationService.sendManualUploadAlert(
                            "NEWS",
                            projectId,
                            videoPath.toAbsolutePath().toString(),
                            title + " #Shorts",
                            description,
                            e.getMessage()
                    );
                    project = project.withStatus(VideoStatus.COMPLETED);
                    return project;
                }
            } else {
                log.info("[Step 5/5] YouTube 업로드 건너뜀 (비활성화)");
            }

            // 완료
            project = project.withStatus(VideoStatus.COMPLETED);

            log.info("========================================");
            log.info("파이프라인 완료!");
            log.info("최종 영상: {}", videoPath);
            log.info("========================================");

            return project;

        } catch (Exception e) {
            log.error("========================================");
            log.error("파이프라인 실패 - 프로젝트: {}", projectId, e);
            log.error("========================================");
            return project.withStatus(VideoStatus.FAILED);
        }
    }

    private String generateTitle() {
        LocalDate today = LocalDate.now();
        LocalTime time = LocalTime.now();
        int hour = (time.getHour() / 6) * 6;
        String timeStr = hour + "시";
        String date = today.format(DateTimeFormatter.ofPattern("M월 d일"));
        return date + " " + timeStr + " 오늘의 뉴스 60초 요약";
    }

    private String generateDescription(VideoProject project, String title) {
        StringBuilder description = new StringBuilder();
        description.append("📰 ").append(title).append("\n\n");
        description.append("📌 오늘의 뉴스:\n");

        for (int i = 0; i < project.selectedNews().size(); i++) {
            NewsItem news = project.selectedNews().get(i);
            description.append(i + 1).append(". ").append(news.title()).append("\n");
        }

        description.append("\n🔔 매일 새로운 뉴스를 빠르게 전해드립니다. 구독과 좋아요 부탁드려요!");
        description.append("\n\n#shorts #뉴스 #60초뉴스 #오늘의뉴스 #뉴스요약");

        return description.toString();
    }

    private List<String> generateTags() {
        return List.of("뉴스", "60초뉴스", "오늘의뉴스", "뉴스요약", "shorts");
    }

    private String uploadToYouTube(VideoProject project) {
        String title = generateTitle();

        StringBuilder description = new StringBuilder();
        description.append("📰 ").append(title).append("\n\n");
        description.append("📌 오늘의 뉴스:\n");

        List<String> tags = new ArrayList<>();
        tags.add("뉴스");
        tags.add("60초뉴스");
        tags.add("오늘의뉴스");
        tags.add("뉴스요약");
        tags.add("shorts");

        for (int i = 0; i < project.selectedNews().size(); i++) {
            NewsItem news = project.selectedNews().get(i);
            description.append(i + 1).append(". ").append(news.title()).append("\n");
        }

        description.append("\n🔔 매일 새로운 뉴스를 빠르게 전해드립니다. 구독과 좋아요 부탁드려요!");

        return youtubeUploader.uploadShort(
                project.videoPath(),
                title,
                description.toString(),
                tags
        );
    }

    private void logNewsSelection(List<NewsItem> news) {
        log.info("선정된 뉴스 {}개:", news.size());
        for (int i = 0; i < news.size(); i++) {
            NewsItem item = news.get(i);
            log.info("  {}. [{}점] {}", i + 1, item.relevanceScore(), item.title());
        }
    }

    private void logScript(Script script) {
        log.info("생성된 스크립트:");
        log.info("  훅: {}", script.hook());
        log.info("  세그먼트 수: {}", script.segments().size());
        log.info("  아웃트로: {}", script.outro());
    }
}