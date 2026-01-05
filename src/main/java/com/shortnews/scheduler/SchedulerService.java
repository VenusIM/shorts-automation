package com.shortnews.scheduler;

import com.shortnews.cleanup.FileCleanupService;
import com.shortnews.domain.VideoProject;
import com.shortnews.domain.VideoStatus;
import com.shortnews.notification.NotificationService;
import com.shortnews.pipeline.PipelineOrchestrator;
import com.shortnews.pipeline.ViralPipelineOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class SchedulerService {

    private final PipelineOrchestrator newsOrchestrator;
    private final ViralPipelineOrchestrator viralOrchestrator;
    private final NotificationService notificationService;
    private final FileCleanupService fileCleanupService;

    @Value("${scheduler.news.enabled:false}")
    private boolean newsEnabled;

    @Value("${scheduler.viral.enabled:false}")
    private boolean viralEnabled;

    @Scheduled(cron = "${scheduler.news.cron:0 0 */6 * * *}")
    public void runNewsSchedule() {
        if (!newsEnabled) {
            log.debug("뉴스 스케줄러 비활성화 상태");
            return;
        }

        log.info("========================================");
        log.info("스케줄러: 뉴스 파이프라인 시작");
        log.info("========================================");

        VideoProject result = null;
        try {
            result = newsOrchestrator.execute();

            if (result.status() == VideoStatus.COMPLETED) {
                log.info("뉴스 파이프라인 성공");
                // 업로드 성공 시에만 파일 정리 (videoPath가 null이면 업로드 실패)
                // 수동 업로드 필요한 경우 파일 유지
            } else if (result.status() == VideoStatus.FAILED) {
                throw new RuntimeException("파이프라인 상태: " + result.status());
            }

        } catch (Exception e) {
            log.error("뉴스 파이프라인 실패", e);
            notificationService.sendFailureAlert(
                    "NEWS",
                    result != null ? result.id() : "unknown",
                    e.getMessage()
            );
            // 실패 시에만 파일 정리
            if (result != null) {
                fileCleanupService.cleanupProject(result.id());
            }
        }
    }

    @Scheduled(cron = "${scheduler.viral.cron:0 0 */4 * * *}")
    public void runViralSchedule() {
        if (!viralEnabled) {
            log.debug("바이럴 스케줄러 비활성화 상태");
            return;
        }

        log.info("========================================");
        log.info("스케줄러: 바이럴 파이프라인 시작");
        log.info("========================================");

        VideoProject result = null;
        try {
            result = viralOrchestrator.execute();

            if (result.status() == VideoStatus.COMPLETED) {
                log.info("바이럴 파이프라인 성공");
            } else if (result.status() == VideoStatus.FAILED) {
                throw new RuntimeException("파이프라인 상태: " + result.status());
            }

        } catch (Exception e) {
            log.error("바이럴 파이프라인 실패", e);
            notificationService.sendFailureAlert(
                    "VIRAL",
                    result != null ? result.id() : "unknown",
                    e.getMessage()
            );
            if (result != null) {
                fileCleanupService.cleanupProject(result.id());
            }
        }
    }
}