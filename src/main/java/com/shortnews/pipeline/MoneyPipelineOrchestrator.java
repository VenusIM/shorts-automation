package com.shortnews.pipeline;

import com.shortnews.audio.TtsService;
import com.shortnews.domain.*;
import com.shortnews.notification.NotificationService;
import com.shortnews.script.MoneyScriptService;
import com.shortnews.script.MoneyScriptService.MoneyContent;
import com.shortnews.upload.YouTubeUploadService;
import com.shortnews.video.VideoCreatorService;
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
public class MoneyPipelineOrchestrator {

    private final MoneyScriptService moneyScriptService;
    private final TtsService ttsService;
    private final VideoCreatorService videoCreator;
    private final YouTubeUploadService youtubeUploader;
    private final NotificationService notificationService;

    @Value("${youtube.upload.enabled:false}")
    private boolean uploadEnabled;

    private MoneyContent currentContent;

    public VideoProject execute() {
        String projectId = UUID.randomUUID().toString().substring(0, 8);
        log.info("========================================");
        log.info("돈/재테크 파이프라인 시작 - 프로젝트 ID: {}", projectId);
        log.info("========================================");

        VideoProject project = VideoProject.init(projectId);

        try {
            // Step 1: 스크립트 생성
            log.info("[Step 1/4] 스크립트 생성 중...");
            project = project.withStatus(VideoStatus.SCRIPTING);
            currentContent = moneyScriptService.generate();
            Script script = currentContent.script();
            logScript(currentContent, script);

            // Step 2: 음성 생성
            log.info("[Step 2/4] 음성 생성 중...");
            project = project.withStatus(VideoStatus.AUDIO_GENERATING);
            Script scriptWithAudio = ttsService.generateSegmentAudios(script, projectId);
            project = project.withScript(scriptWithAudio);
            project = project.withAudioPath(scriptWithAudio.fullAudioPath());

            // Step 3: 영상 생성
            log.info("[Step 3/4] 영상 생성 중...");
            project = project.withStatus(VideoStatus.VIDEO_CREATING);
            Path videoPath = videoCreator.createVideo(project);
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
                            "MONEY",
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
            log.info("돈/재테크 파이프라인 완료!");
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

    public MoneyContent generateScriptOnly() {
        log.info("스크립트만 생성 (테스트용)");
        return moneyScriptService.generate();
    }

    private String generateDescription(MoneyContent content) {
        StringBuilder description = new StringBuilder();
        description.append("💰 ").append(content.topic()).append("\n\n");
        description.append("📌 ").append(content.subCategory()).append(" 관련 정보\n\n");
        description.append("🔔 돈 관련 유용한 정보를 매일 전해드립니다.\n");
        description.append("구독과 좋아요 부탁드려요!\n\n");
        description.append("#shorts #돈 #재테크 #짠테크 #월급 #부자 #투자 #절약");

        if (content.tags() != null) {
            for (String tag : content.tags()) {
                description.append(" #").append(tag.replace(" ", ""));
            }
        }

        return description.toString();
    }

    private List<String> generateTags(MoneyContent content) {
        List<String> tags = new ArrayList<>();
        tags.add("돈");
        tags.add("재테크");
        tags.add("짠테크");
        tags.add("월급");
        tags.add("부자");
        tags.add("투자");
        tags.add("절약");
        tags.add("shorts");

        if (content.tags() != null) {
            tags.addAll(content.tags());
        }

        return tags;
    }

    private void logScript(MoneyContent content, Script script) {
        log.info("생성된 컨텐츠:");
        log.info("  주제: {}", content.topic());
        log.info("  세부 카테고리: {}", content.subCategory());
        log.info("  제목: {}", content.title());
        log.info("  훅: {}", script.hook());
        log.info("  세그먼트 수: {}", script.segments().size());
        for (int i = 0; i < script.segments().size(); i++) {
            NewsSegment seg = script.segments().get(i);
            log.info("    세그먼트 {}: 키워드={}", i + 1, seg.keywords());
        }
        log.info("  아웃트로: {}", script.outro());
    }
}