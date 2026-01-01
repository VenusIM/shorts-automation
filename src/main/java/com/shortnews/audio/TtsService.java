package com.shortnews.audio;

import com.shortnews.domain.NewsSegment;
import com.shortnews.domain.Script;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Service
@Slf4j
public class TtsService {

    @Value("${tts.voice}")
    private String voice;

    @Value("${tts.output.dir}")
    private String outputDir;

    public Script generateSegmentAudios(Script script, String projectId) {
        log.info("TTS 세그먼트별 생성 시작 - 프로젝트: {}", projectId);

        try {
            Path projectPath = Path.of(outputDir, projectId);
            Files.createDirectories(projectPath);

            // 1. 훅 오디오 생성
            AudioResult hookResult = generateSingleAudio(script.hook(), projectPath, "hook");
            log.debug("훅 TTS 완료: {}초", hookResult.duration);

            // 2. 각 뉴스 세그먼트 오디오 생성
            List<NewsSegment> updatedSegments = new ArrayList<>();
            for (int i = 0; i < script.segments().size(); i++) {
                NewsSegment seg = script.segments().get(i);
                AudioResult segResult = generateSingleAudio(seg.narration(), projectPath, "segment_" + i);
                updatedSegments.add(seg.withAudio(segResult.audioPath, segResult.subtitlePath, segResult.duration));
                log.debug("세그먼트 {} TTS 완료: {}초", i, segResult.duration);
            }

            // 3. 아웃트로 오디오 생성
            AudioResult outroResult = generateSingleAudio(script.outro(), projectPath, "outro");
            log.debug("아웃트로 TTS 완료: {}초", outroResult.duration);

            // 4. 전체 오디오 합치기
            Path fullAudio = mergeAudios(projectPath, hookResult.audioPath, updatedSegments, outroResult.audioPath, projectId);

            // 5. 전체 자막 합치기
            Path fullSubtitle = mergeSubtitles(projectPath, hookResult, updatedSegments, outroResult, projectId);

            log.info("TTS 생성 완료 - 세그먼트: {}개", updatedSegments.size());

            return new Script(
                    script.hook(),
                    updatedSegments,
                    script.outro(),
                    script.fullText(),
                    script.estimatedSeconds(),
                    hookResult.audioPath,
                    hookResult.subtitlePath,
                    hookResult.duration,
                    outroResult.audioPath,
                    outroResult.subtitlePath,
                    outroResult.duration,
                    fullAudio,
                    fullSubtitle
            );

        } catch (Exception e) {
            throw new TtsException("TTS 세그먼트 생성 실패", e);
        }
    }

    private AudioResult generateSingleAudio(String text, Path outputPath, String name) throws Exception {
        Path audioFile = outputPath.resolve(name + ".mp3");
        Path subtitleFile = outputPath.resolve(name + ".vtt");

        ProcessBuilder pb = new ProcessBuilder(
                "edge-tts",
                "--voice", voice,
                "--text", text,
                "--write-media", audioFile.toString(),
                "--write-subtitles", subtitleFile.toString()
        );

        pb.redirectErrorStream(true);
        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.trace("edge-tts: {}", line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new TtsException("TTS 생성 실패: " + name);
        }

        double duration = getAudioDuration(audioFile);
        return new AudioResult(audioFile, subtitleFile, duration);
    }

    private double getAudioDuration(Path audioFile) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "ffprobe",
                    "-v", "error",
                    "-show_entries", "format=duration",
                    "-of", "default=noprint_wrappers=1:nokey=1",
                    audioFile.toString()
            );

            Process process = pb.start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                process.waitFor();
                return line != null ? Double.parseDouble(line.trim()) : 0;
            }
        } catch (Exception e) {
            log.warn("오디오 길이 측정 실패: {}", audioFile, e);
            return 10.0;
        }
    }

    private Path mergeAudios(Path outputPath, Path hook, List<NewsSegment> segments, Path outro, String projectId) throws Exception {
        Path listFile = outputPath.resolve("audio_list.txt");
        Path mergedFile = Path.of(outputDir, projectId + ".mp3");

        StringBuilder listContent = new StringBuilder();
        listContent.append("file '").append(hook.toAbsolutePath()).append("'\n");
        for (NewsSegment seg : segments) {
            listContent.append("file '").append(seg.audioPath().toAbsolutePath()).append("'\n");
        }
        listContent.append("file '").append(outro.toAbsolutePath()).append("'\n");

        Files.writeString(listFile, listContent.toString());

        ProcessBuilder pb = new ProcessBuilder(
                "ffmpeg", "-y",
                "-f", "concat",
                "-safe", "0",
                "-i", listFile.toString(),
                "-c", "copy",
                mergedFile.toString()
        );

        pb.redirectErrorStream(true);
        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.trace("ffmpeg: {}", line);
            }
        }

        process.waitFor();
        Files.deleteIfExists(listFile);

        log.debug("오디오 병합 완료: {}", mergedFile);
        return mergedFile;
    }

    private Path mergeSubtitles(Path outputPath, AudioResult hook, List<NewsSegment> segments, AudioResult outro, String projectId) throws Exception {
        Path mergedFile = Path.of(outputDir, projectId + ".srt");
        StringBuilder srt = new StringBuilder();

        int index = 1;
        double timeOffset = 0;

        // 훅 자막
        index = appendVttToSrt(srt, hook.subtitlePath, index, timeOffset);
        timeOffset += hook.duration;

        // 세그먼트 자막
        for (NewsSegment seg : segments) {
            index = appendVttToSrt(srt, seg.subtitlePath(), index, timeOffset);
            timeOffset += seg.durationSeconds();
        }

        // 아웃트로 자막
        appendVttToSrt(srt, outro.subtitlePath, index, timeOffset);

        Files.writeString(mergedFile, srt.toString());
        log.debug("자막 병합 완료: {}", mergedFile);
        return mergedFile;
    }

    private int appendVttToSrt(StringBuilder srt, Path vttFile, int startIndex, double timeOffset) {
        try {
            List<String> lines = Files.readAllLines(vttFile);
            int index = startIndex;

            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).trim();

                // 타임코드 라인 찾기 (00:00:00,000 --> 00:00:00,000)
                if (line.contains("-->")) {
                    String[] times = line.split("-->");
                    double startTime = parseVttTime(times[0].trim()) + timeOffset;
                    double endTime = parseVttTime(times[1].trim()) + timeOffset;

                    // 다음 줄에서 자막 텍스트 수집
                    StringBuilder text = new StringBuilder();
                    i++;
                    while (i < lines.size()) {
                        String textLine = lines.get(i).trim();
                        // 빈 줄이거나 숫자만 있는 줄(인덱스)이면 종료
                        if (textLine.isEmpty() || textLine.matches("^\\d+$")) {
                            break;
                        }
                        // 다음 타임코드면 종료
                        if (textLine.contains("-->")) {
                            i--; // 다시 처리하도록
                            break;
                        }
                        if (text.length() > 0) text.append(" ");
                        text.append(textLine);
                        i++;
                    }

                    if (text.length() > 0) {
                        srt.append(index++).append("\n");
                        srt.append(formatSrtTime(startTime)).append(" --> ").append(formatSrtTime(endTime)).append("\n");
                        srt.append(text.toString()).append("\n\n");
                    }
                }
            }

            return index;
        } catch (Exception e) {
            log.warn("VTT 파싱 실패: {}", vttFile, e);
            return startIndex;
        }
    }

    private double parseVttTime(String time) {
        try {
            // 00:00:00.000 또는 00:00.000 형식
            String[] parts = time.replace(",", ".").split("[:.]");

            if (parts.length == 4) {
                // HH:MM:SS.mmm
                int h = Integer.parseInt(parts[0]);
                int m = Integer.parseInt(parts[1]);
                int s = Integer.parseInt(parts[2]);
                int ms = Integer.parseInt(parts[3]);
                return h * 3600 + m * 60 + s + ms / 1000.0;
            } else if (parts.length == 3) {
                // MM:SS.mmm
                int m = Integer.parseInt(parts[0]);
                int s = Integer.parseInt(parts[1]);
                int ms = Integer.parseInt(parts[2]);
                return m * 60 + s + ms / 1000.0;
            }
        } catch (Exception e) {
            log.warn("시간 파싱 실패: {}", time);
        }
        return 0;
    }

    private String formatSrtTime(double seconds) {
        int h = (int) (seconds / 3600);
        int m = (int) ((seconds % 3600) / 60);
        int s = (int) (seconds % 60);
        int ms = (int) ((seconds - Math.floor(seconds)) * 1000);
        return String.format("%02d:%02d:%02d,%03d", h, m, s, ms);
    }

    public boolean isAvailable() {
        try {
            ProcessBuilder pb = new ProcessBuilder("edge-tts", "--version");
            Process process = pb.start();
            int exitCode = process.waitFor();
            return exitCode == 0;
        } catch (Exception e) {
            log.warn("Edge TTS가 설치되어 있지 않습니다.");
            return false;
        }
    }

    private record AudioResult(Path audioPath, Path subtitlePath, double duration) {}
}