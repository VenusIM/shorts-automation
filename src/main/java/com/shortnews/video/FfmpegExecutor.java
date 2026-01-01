package com.shortnews.video;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
@Slf4j
public class FfmpegExecutor {

    @Value("${video.resolution.width:1080}")
    private int width;

    @Value("${video.resolution.height:1920}")
    private int height;

    public void composeWithSegments(List<VideoCreatorService.VideoSegment> segments, Path audio, Path subtitle, Path output) {
        log.info("FFmpeg 세그먼트별 영상 합성 시작");

        try {
            Path tempDir = output.getParent().resolve("temp_" + System.currentTimeMillis());
            Files.createDirectories(tempDir);

            List<Path> processedVideos = new ArrayList<>();

            // 1. 각 세그먼트를 정확한 길이로 처리
            for (int i = 0; i < segments.size(); i++) {
                VideoCreatorService.VideoSegment seg = segments.get(i);
                Path processedVideo = tempDir.resolve("seg_" + i + ".mp4");

                processVideoSegment(seg.videoPath(), processedVideo, seg.durationSeconds());
                processedVideos.add(processedVideo);

                log.debug("세그먼트 {} 처리 완료: {}초", seg.name(), seg.durationSeconds());
            }

            // 2. 모든 세그먼트 연결
            Path concatenated = tempDir.resolve("concatenated.mp4");
            concatenateVideos(processedVideos, concatenated);

            // 3. 오디오 + 자막 합성
            composeWithAudioAndSubtitle(concatenated, audio, subtitle, output);

            // 임시 파일 정리
            for (Path p : processedVideos) {
                Files.deleteIfExists(p);
            }
            Files.deleteIfExists(concatenated);
            deleteDirectory(tempDir);

            log.info("FFmpeg 영상 합성 완료: {}", output);

        } catch (Exception e) {
            throw new VideoException("FFmpeg 합성 실패", e);
        }
    }

    private void processVideoSegment(Path input, Path output, double duration) throws Exception {
        List<String> command = List.of(
                "ffmpeg", "-y",
                "-stream_loop", "-1",
                "-i", input.toString(),
                "-vf", String.format("scale=%d:%d:force_original_aspect_ratio=decrease,pad=%d:%d:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30",
                        width, height, width, height),
                "-c:v", "libx264",
                "-preset", "fast",
                "-crf", "23",
                "-t", String.format("%.3f", duration),
                "-an",
                output.toString()
        );

        executeCommand(command);
    }

    private void concatenateVideos(List<Path> videos, Path output) throws Exception {
        Path listFile = output.getParent().resolve("concat_list.txt");

        StringBuilder listContent = new StringBuilder();
        for (Path video : videos) {
            listContent.append("file '").append(video.toAbsolutePath()).append("'\n");
        }
        Files.writeString(listFile, listContent.toString());

        List<String> command = List.of(
                "ffmpeg", "-y",
                "-f", "concat",
                "-safe", "0",
                "-i", listFile.toString(),
                "-c", "copy",
                output.toString()
        );

        executeCommand(command);
        Files.deleteIfExists(listFile);
    }

    private void composeWithAudioAndSubtitle(Path video, Path audio, Path subtitle, Path output) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("ffmpeg");
        command.add("-y");
        command.add("-i");
        command.add(video.toAbsolutePath().toString());
        command.add("-i");
        command.add(audio.toAbsolutePath().toString());

        Path workDir = video.getParent();

        if (subtitle != null && Files.exists(subtitle)) {
            Path tempSubtitle = workDir.resolve("subtitle.srt");
            Files.copy(subtitle, tempSubtitle, java.nio.file.StandardCopyOption.REPLACE_EXISTING);

            command.addAll(List.of(
                    "-vf", "subtitles=subtitle.srt:force_style='FontName=Gmarket Sans TTF Medium,FontSize=14,PrimaryColour=&HFFFFFF,OutlineColour=&H000000,BackColour=&H60000000,Outline=2,Shadow=0,MarginV=25,Alignment=2,BorderStyle=4,Spacing=1'"
            ));
        }

        command.addAll(List.of(
                "-c:v", "libx264",
                "-preset", "fast",
                "-crf", "23",
                "-c:a", "aac",
                "-b:a", "192k",
                "-map", "0:v:0",
                "-map", "1:a:0",
                "-shortest",
                output.toAbsolutePath().toString()
        ));

        executeCommandInDir(command, workDir);
    }

    private void executeCommandInDir(List<String> command, Path workDir) throws Exception {
        log.debug("FFmpeg 명령: {}", String.join(" ", command));

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(workDir.toFile());
        pb.redirectErrorStream(true);
        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.trace("ffmpeg: {}", line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new VideoException("FFmpeg 실행 실패 - exit code: " + exitCode);
        }
    }

    private void executeCommand(List<String> command) throws Exception {
        log.debug("FFmpeg 명령: {}", String.join(" ", command));

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.trace("ffmpeg: {}", line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new VideoException("FFmpeg 실행 실패 - exit code: " + exitCode);
        }
    }

    private void deleteDirectory(Path dir) {
        try {
            Files.walk(dir)
                    .sorted((a, b) -> -a.compareTo(b))
                    .forEach(p -> {
                        try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                    });
        } catch (Exception ignored) {}
    }

    public boolean isAvailable() {
        try {
            ProcessBuilder pb = new ProcessBuilder("ffmpeg", "-version");
            Process process = pb.start();
            int exitCode = process.waitFor();
            return exitCode == 0;
        } catch (Exception e) {
            log.warn("FFmpeg가 설치되어 있지 않습니다.");
            return false;
        }
    }
}