package com.shortnews.cleanup;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

@Service
@Slf4j
public class FileCleanupService {

    @Value("${video.output.dir}")
    private String videoOutputDir;

    @Value("${tts.output.dir}")
    private String audioOutputDir;

    public void cleanupProject(String projectId) {
        log.info("프로젝트 파일 정리 시작: {}", projectId);

        try {
            // 1. 최종 영상 삭제
            Path finalVideo = Path.of(videoOutputDir, projectId + "_final.mp4");
            if (Files.deleteIfExists(finalVideo)) {
                log.debug("최종 영상 삭제: {}", finalVideo);
            }

            // 2. 최종 오디오 삭제
            Path finalAudio = Path.of(audioOutputDir, projectId + ".mp3");
            if (Files.deleteIfExists(finalAudio)) {
                log.debug("최종 오디오 삭제: {}", finalAudio);
            }

            // 3. 자막 파일 삭제
            Path srtFile = Path.of(audioOutputDir, projectId + ".srt");
            if (Files.deleteIfExists(srtFile)) {
                log.debug("자막 파일 삭제: {}", srtFile);
            }

            // 4. 오디오 세그먼트 폴더 삭제
            Path audioSegmentDir = Path.of(audioOutputDir, projectId);
            if (Files.exists(audioSegmentDir)) {
                deleteDirectory(audioSegmentDir);
                log.debug("오디오 세그먼트 폴더 삭제: {}", audioSegmentDir);
            }

            // 5. stock 폴더 정리
            Path stockDir = Path.of(videoOutputDir, "stock");
            if (Files.exists(stockDir)) {
                deleteDirectory(stockDir);
                log.debug("스톡 영상 폴더 삭제: {}", stockDir);
            }

            // 6. temp 폴더들 정리
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(Path.of(videoOutputDir), "temp_*")) {
                for (Path tempDir : stream) {
                    deleteDirectory(tempDir);
                    log.debug("임시 폴더 삭제: {}", tempDir);
                }
            }

            log.info("프로젝트 파일 정리 완료: {}", projectId);

        } catch (Exception e) {
            log.error("파일 정리 실패: {}", projectId, e);
        }
    }

    private void deleteDirectory(Path dir) throws IOException {
        if (!Files.exists(dir)) return;

        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException exc) throws IOException {
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}