package com.shortnews.trend;

import com.shortnews.domain.Script;
import com.shortnews.domain.VideoProject;
import com.shortnews.trend.ImageSearchClient.ImageResult;
import com.shortnews.script.TrendScriptService.TrendContent;
import com.shortnews.script.TrendScriptService.TrendSegment;
import com.shortnews.video.VideoException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Slf4j
public class TrendVideoCreatorService {

    private final ImageSearchClient imageSearchClient;

    @Value("${video.output.dir:output/video}")
    private String outputDir;

    @Value("${video.resolution.width:1080}")
    private int width;

    @Value("${video.resolution.height:1920}")
    private int height;

    public Path createVideo(VideoProject project, TrendContent content) {
        log.info("트렌드 영상 생성 시작 - 프로젝트: {}", project.id());

        try {
            Path outputPath = Path.of(outputDir);
            Files.createDirectories(outputPath);

            List<ImageSegment> imageSegments = new ArrayList<>();
            List<String> allSources = new ArrayList<>();

            Script script = project.script();

            // 1. 훅 이미지 (트렌드 키워드로 검색)
            log.info("훅 이미지 검색: {}", content.trendKeyword());
            ImageResult hookImage = imageSearchClient.searchAndDownload(
                List.of(content.trendKeyword(), content.topic())
            );
            if (hookImage != null) {
                imageSegments.add(new ImageSegment("hook", hookImage.filePath(), script.hookDuration()));
                allSources.add(hookImage.source() + " - " + hookImage.title());
                log.debug("훅 이미지: {}", hookImage.filePath());
            }

            // 2. 각 세그먼트별 이미지
            for (int i = 0; i < content.segments().size(); i++) {
                TrendSegment seg = content.segments().get(i);
                double duration = script.segments().get(i).durationSeconds();

                log.info("세그먼트 {} 이미지 검색: {}", i, seg.imageKeywords());
                ImageResult segImage = imageSearchClient.searchAndDownload(seg.imageKeywords());
                
                if (segImage != null) {
                    imageSegments.add(new ImageSegment("segment_" + i, segImage.filePath(), duration));
                    allSources.add(segImage.source() + " - " + segImage.title());
                    log.debug("세그먼트 {} 이미지: {}", i, segImage.filePath());
                } else {
                    // 이미지 못 찾으면 이전 이미지 재사용
                    if (!imageSegments.isEmpty()) {
                        ImageSegment prev = imageSegments.get(imageSegments.size() - 1);
                        imageSegments.add(new ImageSegment("segment_" + i, prev.imagePath(), duration));
                        log.warn("세그먼트 {} 이미지 없음, 이전 이미지 재사용", i);
                    }
                }
            }

            // 3. 아웃트로 이미지 (첫 번째 이미지 재사용)
            if (!imageSegments.isEmpty()) {
                imageSegments.add(new ImageSegment("outro", 
                    imageSegments.get(0).imagePath(), 
                    script.outroDuration()));
            }

            if (imageSegments.isEmpty()) {
                throw new VideoException("이미지를 하나도 찾지 못했습니다.");
            }

            log.info("검색된 이미지: {}개", imageSegments.size());

            // 4. FFmpeg로 영상 생성
            Path tempDir = outputPath.resolve("temp_" + System.currentTimeMillis());
            Files.createDirectories(tempDir);

            // 4-1. 각 이미지를 영상으로 변환
            List<Path> segmentVideos = new ArrayList<>();
            for (int i = 0; i < imageSegments.size(); i++) {
                ImageSegment seg = imageSegments.get(i);
                Path segVideo = tempDir.resolve("seg_" + i + ".mp4");
                createImageVideo(seg.imagePath(), segVideo, seg.durationSeconds());
                segmentVideos.add(segVideo);
            }

            // 4-2. 영상 연결
            Path concatenated = tempDir.resolve("concatenated.mp4");
            concatenateVideos(segmentVideos, concatenated, tempDir);

            // 4-3. 오디오 + 자막 + 출처 합성
            Path finalOutput = outputPath.resolve(project.id() + "_final.mp4");
            composeWithAudioAndSubtitle(
                concatenated, 
                project.audioPath(), 
                script.fullSubtitlePath(),
                buildSourceText(allSources, content.sources()),
                finalOutput,
                tempDir
            );

            // 임시 파일 정리
            cleanupTempDir(tempDir);

            log.info("트렌드 영상 생성 완료: {}", finalOutput);
            return finalOutput;

        } catch (Exception e) {
            throw new VideoException("트렌드 영상 생성 실패", e);
        }
    }

    /**
     * 이미지를 지정 시간 영상으로 변환 (Ken Burns 효과 적용)
     */
    private void createImageVideo(Path image, Path output, double duration) throws Exception {
        // Ken Burns 효과: 줌인하면서 살짝 패닝
        String filter = String.format(
            "loop=loop=-1:size=1:start=0,scale=%d:%d:force_original_aspect_ratio=increase," +
            "crop=%d:%d,zoompan=z='min(zoom+0.0015,1.2)':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':d=%d:s=%dx%d:fps=30",
            width * 2, height * 2,
            width, height,
            (int)(duration * 30),
            width, height
        );

        List<String> command = List.of(
            "ffmpeg", "-y",
            "-i", image.toString(),
            "-vf", filter,
            "-c:v", "libx264",
            "-preset", "fast",
            "-crf", "23",
            "-t", String.format("%.3f", duration),
            "-pix_fmt", "yuv420p",
            output.toString()
        );

        executeCommand(command);
    }

    /**
     * 영상 연결
     */
    private void concatenateVideos(List<Path> videos, Path output, Path workDir) throws Exception {
        Path listFile = workDir.resolve("concat_list.txt");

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
    }

    /**
     * 오디오, 자막, 출처 합성
     */
    private void composeWithAudioAndSubtitle(Path video, Path audio, Path subtitle, 
            String sourceText, Path output, Path workDir) throws Exception {
        
        List<String> command = new ArrayList<>();
        command.add("ffmpeg");
        command.add("-y");
        command.add("-i");
        command.add(video.toAbsolutePath().toString());
        command.add("-i");
        command.add(audio.toAbsolutePath().toString());

        // 자막 + 출처 텍스트 필터
        StringBuilder filterComplex = new StringBuilder();
        
        if (subtitle != null && Files.exists(subtitle)) {
            Path tempSubtitle = workDir.resolve("subtitle.srt");
            Files.copy(subtitle, tempSubtitle, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            
            filterComplex.append("subtitles=subtitle.srt:force_style='FontName=Gmarket Sans TTF Medium,FontSize=14,PrimaryColour=&HFFFFFF,OutlineColour=&H000000,BackColour=&H60000000,Outline=2,Shadow=0,MarginV=25,Alignment=2,BorderStyle=4'");
        }

        // 출처 텍스트 추가 (하단에 작게)
        if (sourceText != null && !sourceText.isEmpty()) {
            if (!filterComplex.isEmpty()) {
                filterComplex.append(",");
            }
            String escapedSource = sourceText.replace("'", "\\'").replace(":", "\\:");
            filterComplex.append(String.format(
                "drawtext=text='%s':fontsize=10:fontcolor=white@0.7:x=(w-text_w)/2:y=h-30",
                escapedSource
            ));
        }

        if (!filterComplex.isEmpty()) {
            command.add("-vf");
            command.add(filterComplex.toString());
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

    private String buildSourceText(List<String> imageSources, List<String> contentSources) {
        StringBuilder sb = new StringBuilder("출처: ");
        
        if (contentSources != null && !contentSources.isEmpty()) {
            sb.append(String.join(", ", contentSources));
        } else if (!imageSources.isEmpty()) {
            // 중복 제거하고 첫 2개만
            List<String> unique = imageSources.stream().distinct().limit(2).toList();
            sb.append(String.join(", ", unique));
        }
        
        return sb.toString();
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

    private void cleanupTempDir(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted((a, b) -> -a.compareTo(b))
                .forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
        } catch (Exception ignored) {}
    }

    public record ImageSegment(String name, Path imagePath, double durationSeconds) {}
}