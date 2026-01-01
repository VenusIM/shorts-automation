package com.shortnews.video;

import com.shortnews.domain.NewsSegment;
import com.shortnews.domain.Script;
import com.shortnews.domain.VideoProject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoCreatorService {

    private final StockVideoClient stockVideoClient;
    private final FfmpegExecutor ffmpegExecutor;

    @Value("${video.output.dir}")
    private String outputDir;

    public Path createVideo(VideoProject project) {
        log.info("영상 생성 시작 - 프로젝트: {}", project.id());

        try {
            Path outputPath = Path.of(outputDir);
            Files.createDirectories(outputPath);

            Script script = project.script();
            List<VideoSegment> videoSegments = new ArrayList<>();

            // 1. 훅 영상
            Path hookVideo = downloadForKeywords(List.of("news studio", "breaking news", "news anchor"));
            if (hookVideo != null) {
                videoSegments.add(new VideoSegment("hook", hookVideo, script.hookDuration()));
                log.debug("훅 영상 준비: {}초", script.hookDuration());
            }

            // 2. 각 뉴스 세그먼트별 영상
            for (int i = 0; i < script.segments().size(); i++) {
                NewsSegment seg = script.segments().get(i);
                Path segVideo = downloadForKeywords(seg.keywords());
                if (segVideo != null) {
                    videoSegments.add(new VideoSegment("segment_" + i, segVideo, seg.durationSeconds()));
                    log.debug("세그먼트 {} 영상 준비: {}초, 키워드: {}", i, seg.durationSeconds(), seg.keywords());
                }
            }

            // 3. 아웃트로 영상
            Path outroVideo = downloadForKeywords(List.of("subscribe button", "social media", "thumbs up"));
            if (outroVideo != null) {
                videoSegments.add(new VideoSegment("outro", outroVideo, script.outroDuration()));
                log.debug("아웃트로 영상 준비: {}초", script.outroDuration());
            }

            if (videoSegments.isEmpty()) {
                throw new VideoException("영상을 다운로드하지 못했습니다.");
            }

            log.info("다운로드된 영상 세그먼트: {}개", videoSegments.size());

            // 4. FFmpeg로 합성
            Path finalOutput = outputPath.resolve(project.id() + "_final.mp4");
            ffmpegExecutor.composeWithSegments(
                    videoSegments,
                    project.audioPath(),
                    script.fullSubtitlePath(),
                    finalOutput
            );

            log.info("영상 생성 완료: {}", finalOutput);
            return finalOutput;

        } catch (Exception e) {
            throw new VideoException("영상 생성 실패", e);
        }
    }

    private Path downloadForKeywords(List<String> keywords) {
        for (String keyword : keywords) {
            Path video = stockVideoClient.downloadByKeyword(keyword);
            if (video != null) {
                return video;
            }
        }
        // 모든 키워드 실패 시 기본 영상
        return stockVideoClient.downloadByKeyword("news background");
    }

    public record VideoSegment(String name, Path videoPath, double durationSeconds) {}
}