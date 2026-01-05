package com.shortnews.pipeline;

import com.shortnews.cleanup.FileCleanupService;
import com.shortnews.domain.VideoProject;
import com.shortnews.domain.VideoStatus;
import com.shortnews.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/pipeline")
@RequiredArgsConstructor
@Slf4j
public class PipelineController {

    private final PipelineOrchestrator orchestrator;
    private final ViralPipelineOrchestrator viralOrchestrator;
    private final MoneyPipelineOrchestrator moneyOrchestrator;
    private final TrendPipelineOrchestrator trendOrchestrator;
    private final NotificationService notificationService;
    private final FileCleanupService fileCleanupService;

    @RequestMapping("/news")
    public ResponseEntity<Map<String, Object>> runNewsPipeline() {
        log.info("API 호출: 뉴스 파이프라인 실행");

        VideoProject result = orchestrator.execute();

        if (result.status() == VideoStatus.FAILED) {
            notificationService.sendFailureAlert("NEWS", result.id(), "파이프라인 실패");
        }

        // 파일 정리
        fileCleanupService.cleanupProject(result.id());

        return ResponseEntity.ok(Map.of(
                "type", "news",
                "projectId", result.id(),
                "status", result.status().name()
        ));
    }

    @RequestMapping("/viral")
    public ResponseEntity<Map<String, Object>> runViralPipeline() {
        log.info("API 호출: 바이럴 파이프라인 실행");

        VideoProject result = viralOrchestrator.execute();

        if (result.status() == VideoStatus.FAILED) {
            notificationService.sendFailureAlert("VIRAL", result.id(), "파이프라인 실패");
        }

        // 파일 정리
        fileCleanupService.cleanupProject(result.id());

        return ResponseEntity.ok(Map.of(
                "type", "viral",
                "projectId", result.id(),
                "status", result.status().name()
        ));
    }

    @RequestMapping("/money")
    public ResponseEntity<Map<String, Object>> runMoneyPipeline() {
        log.info("API 호출: 돈 파이프라인 실행");

        VideoProject result = moneyOrchestrator.execute();

        if (result.status() == VideoStatus.FAILED) {
            notificationService.sendFailureAlert("MONEY", result.id(), "파이프라인 실패");
        }

        // 파일 정리
        fileCleanupService.cleanupProject(result.id());

        return ResponseEntity.ok(Map.of(
                "type", "money",
                "projectId", result.id(),
                "status", result.status().name()
        ));
    }

    @RequestMapping("/trend")
    public ResponseEntity<Map<String, Object>> runTrendPipeline() {
        log.info("API 호출: 트렌드 파이프라인 실행");

        VideoProject result = trendOrchestrator.execute();

        if (result.status() == VideoStatus.FAILED) {
            notificationService.sendFailureAlert("MONEY", result.id(), "파이프라인 실패");
        }

        // 파일 정리
        fileCleanupService.cleanupProject(result.id());

        return ResponseEntity.ok(Map.of(
                "type", "money",
                "projectId", result.id(),
                "status", result.status().name()
        ));
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "short-news-pipeline"
        ));
    }
}