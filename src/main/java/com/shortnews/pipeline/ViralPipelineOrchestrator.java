package com.shortnews.pipeline;

import com.shortnews.audio.TtsService;
import com.shortnews.domain.*;
import com.shortnews.notification.NotificationService;
import com.shortnews.script.ViralScriptService;
import com.shortnews.script.ViralScriptService.ViralContent;
import com.shortnews.upload.YouTubeUploadService;
import com.shortnews.video.VideoCreatorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ViralPipelineOrchestrator {

    private final ViralScriptService viralScriptService;
    private final TtsService ttsService;
    private final VideoCreatorService videoCreator;
    private final YouTubeUploadService youtubeUploader;
    private final NotificationService notificationService;

    @Value("${youtube.upload.enabled:false}")
    private boolean uploadEnabled;

    public VideoProject execute() {
        String projectId = UUID.randomUUID().toString().substring(0, 8);
        log.info("========================================");
        log.info("바이럴 파이프라인 시작 - 프로젝트 ID: {}", projectId);
        log.info("========================================");

        VideoProject project = VideoProject.init(projectId);
        ViralContent content = null;

        try {
            // Step 1: 바이럴 컨텐츠 생성
            log.info("[Step 1/4] 바이럴 컨텐츠 생성 중...");
            project = project.withStatus(VideoStatus.SCRIPTING);
            content = viralScriptService.generate();

            log.info("주제: {}", content.topic());
            log.info("카테고리: {}", content.category());
            log.info("제목: {}", content.title());

            // Step 2: 음성 생성
            log.info("[Step 2/4] 음성 생성 중...");
            project = project.withStatus(VideoStatus.AUDIO_GENERATING);
            Script scriptWithAudio = ttsService.generateSegmentAudios(content.script(), projectId);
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

                String title = content.title() + " #Shorts";
                String description = generateDescription(content);

                try {
                    String videoUrl = youtubeUploader.uploadShort(videoPath, title, description, content.tags());
                    log.info("YouTube 업로드 완료: {}", videoUrl);
                } catch (Exception e) {
                    log.error("YouTube 업로드 실패 - 수동 업로드 필요", e);
                    notificationService.sendManualUploadAlert(
                            "VIRAL",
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
            log.info("바이럴 파이프라인 완료!");
            log.info("주제: {}", content.topic());
            log.info("최종 영상: {}", videoPath);
            log.info("========================================");

            return project;

        } catch (Exception e) {
            log.error("========================================");
            log.error("바이럴 파이프라인 실패 - 프로젝트: {}", projectId, e);
            log.error("========================================");
            return project.withStatus(VideoStatus.FAILED);
        }
    }

    private String uploadToYouTube(ViralContent content, Path videoPath) {
        String title = content.title() + " #Shorts";

        StringBuilder description = new StringBuilder();
        description.append("📌 ").append(content.topic()).append("\n\n");
        description.append("🔔 매일 새로운 흥미로운 이야기를 전해드립니다!\n");
        description.append("구독과 좋아요 부탁드려요!\n\n");
        description.append("#shorts #").append(content.category());

        for (String tag : content.tags()) {
            description.append(" #").append(tag);
        }

        return youtubeUploader.uploadShort(videoPath, title, description.toString(), content.tags());
    }

    private String generateDescription(ViralContent content) {
        StringBuilder description = new StringBuilder();
        description.append("📌 ").append(content.topic()).append("\n\n");
        description.append("🔔 매일 새로운 흥미로운 이야기를 전해드립니다!\n");
        description.append("구독과 좋아요 부탁드려요!\n\n");
        description.append("#shorts #").append(content.category());

        for (String tag : content.tags()) {
            description.append(" #").append(tag);
        }

        return description.toString();
    }
}