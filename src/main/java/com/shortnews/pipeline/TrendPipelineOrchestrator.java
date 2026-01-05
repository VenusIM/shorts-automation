package com.shortnews.pipeline;

import com.shortnews.audio.TtsService;
import com.shortnews.domain.*;
import com.shortnews.notification.NotificationService;
import com.shortnews.script.TrendScriptService;
import com.shortnews.script.TrendScriptService.TrendContent;
import com.shortnews.script.TrendScriptService.TrendSegment;
import com.shortnews.trend.TrendVideoCreatorService;
import com.shortnews.upload.YouTubeUploadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class TrendPipelineOrchestrator {

    private final TrendScriptService trendScriptService;
    private final TtsService ttsService;
    private final TrendVideoCreatorService trendVideoCreator;
    private final YouTubeUploadService youtubeUploader;
    private final NotificationService notificationService;

    @Value("${youtube.upload.enabled:false}")
    private boolean uploadEnabled;

    private TrendContent currentContent;

    public VideoProject execute() {
        String projectId = UUID.randomUUID().toString().substring(0, 8);
        log.info("========================================");
        log.info("트렌드 파이프라인 시작 - 프로젝트 ID: {}", projectId);
        log.info("========================================");

        VideoProject project = VideoProject.init(projectId);

        try {
            // Step 1: 스크립트 생성
            log.info("[Step 1/4] 트렌드 스크립트 생성 중...");
            project = project.withStatus(VideoStatus.SCRIPTING);
            currentContent = trendScriptService.generate();
            logScript(currentContent);

            // TrendContent를 Script로 변환
            Script script = convertToScript(currentContent);

            // Step 2: 음성 생성
            log.info("[Step 2/4] 음성 생성 중...");
            project = project.withStatus(VideoStatus.AUDIO_GENERATING);
            Script scriptWithAudio = ttsService.generateSegmentAudios(script, projectId);
            project = project.withScript(scriptWithAudio);
            project = project.withAudioPath(scriptWithAudio.fullAudioPath());

            // Step 3: 영상 생성 (이미지 기반)
            log.info("[Step 3/4] 트렌드 영상 생성 중...");
            project = project.withStatus(VideoStatus.VIDEO_CREATING);
            Path videoPath = trendVideoCreator.createVideo(project, currentContent);
            project = project.withVideoPath(videoPath);

            // Step 4: YouTube 업로드
            if (uploadEnabled) {
                log.info("[Step 4/4] YouTube 업로드 중...");
                project = project.withStatus(VideoStatus.UPLOADING);

                String title = currentContent.title() + " #Shorts";
                String description = generateDescription(currentContent);
                List<String> tags = generateTags(currentContent);

                try {
                    String videoUrl = youtubeUploader.uploadShort(
                            project.videoPath(),
                            title,
                            description,
                            tags
                    );
                    log.info("YouTube 업로드 완료: {}", videoUrl);
                } catch (Exception e) {
                    log.error("YouTube 업로드 실패 - 수동 업로드 필요", e);
                    notificationService.sendManualUploadAlert(
                            "TREND",
                            projectId,
                            videoPath.toAbsolutePath().toString(),
                            title,
                            description,
                            e.getMessage()
                    );
                    project = project.withStatus(VideoStatus.COMPLETED);
                    return project;
                }
            } else {
                log.info("[Step 4/4] YouTube 업로드 건너뜀 (비활성화)");
            }

            // 완료
            project = project.withStatus(VideoStatus.COMPLETED);

            log.info("========================================");
            log.info("트렌드 파이프라인 완료!");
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

    public TrendContent generateScriptOnly() {
        log.info("트렌드 스크립트만 생성 (테스트용)");
        return trendScriptService.generate();
    }

    /**
     * TrendContent를 기존 Script 형식으로 변환
     */
    private Script convertToScript(TrendContent content) {
        List<NewsSegment> segments = new ArrayList<>();
        
        for (TrendSegment trendSeg : content.segments()) {
            // imageKeywords를 keywords로 사용 (기존 호환성)
            segments.add(new NewsSegment(
                trendSeg.id(),
                trendSeg.narration(),
                trendSeg.imageKeywords()
            ));
        }

        return Script.from(content.hook(), segments, content.outro());
    }

    private String generateDescription(TrendContent content) {
        StringBuilder description = new StringBuilder();
        description.append("🔥 ").append(content.topic()).append("\n\n");
        description.append("📌 ").append(content.trendKeyword()).append(" 관련 핫이슈!\n\n");
        description.append("🔔 트렌드 소식을 빠르게 전해드립니다.\n");
        description.append("구독과 좋아요 부탁드려요!\n\n");

        // 출처 추가
        if (content.sources() != null && !content.sources().isEmpty()) {
            description.append("📎 ").append(String.join(", ", content.sources())).append("\n\n");
        }

        description.append("#shorts #트렌드 #핫이슈 #").append(content.trendKeyword().replace(" ", ""));

        if (content.tags() != null) {
            for (String tag : content.tags()) {
                description.append(" #").append(tag.replace(" ", ""));
            }
        }

        return description.toString();
    }

    private List<String> generateTags(TrendContent content) {
        List<String> tags = new ArrayList<>();
        tags.add("트렌드");
        tags.add("핫이슈");
        tags.add("화제");
        tags.add(content.trendKeyword());
        tags.add("shorts");

        if (content.tags() != null) {
            tags.addAll(content.tags());
        }

        return tags;
    }

    private void logScript(TrendContent content) {
        log.info("생성된 트렌드 컨텐츠:");
        log.info("  주제: {}", content.topic());
        log.info("  트렌드 키워드: {}", content.trendKeyword());
        log.info("  제목: {}", content.title());
        log.info("  훅: {}", content.hook());
        log.info("  세그먼트 수: {}", content.segments().size());
        for (int i = 0; i < content.segments().size(); i++) {
            TrendSegment seg = content.segments().get(i);
            log.info("    세그먼트 {}: 이미지 키워드={}", i + 1, seg.imageKeywords());
        }
        log.info("  아웃트로: {}", content.outro());
        log.info("  출처: {}", content.sources());
    }
}