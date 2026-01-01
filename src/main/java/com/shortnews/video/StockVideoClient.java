package com.shortnews.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class StockVideoClient {

    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    @Value("${pexels.api.key}")
    private String apiKey;

    @Value("${pexels.api.base-url}")
    private String baseUrl;

    @Value("${video.output.dir}")
    private String outputDir;

    public Path downloadByKeyword(String keyword) {
        log.debug("스톡 영상 검색: {}", keyword);

        try {
            // Pexels API로 영상 검색
            String response = webClient.get()
                .uri(baseUrl + "/videos/search?query=" + keyword + "&per_page=1&orientation=portrait")
                .header("Authorization", apiKey)
                .retrieve()
                .bodyToMono(String.class)
                .block();

            String videoUrl = extractVideoUrl(response);
            
            if (videoUrl == null) {
                log.warn("영상을 찾을 수 없음: {}", keyword);
                return null;
            }

            return downloadFile(videoUrl, keyword);

        } catch (Exception e) {
            log.error("스톡 영상 다운로드 실패: {}", keyword, e);
            return null;
        }
    }

    private String extractVideoUrl(String response) {
        try {
            JsonNode root = objectMapper.readTree(response);
            JsonNode videos = root.get("videos");
            
            if (videos == null || videos.isEmpty()) {
                return null;
            }

            JsonNode videoFiles = videos.get(0).get("video_files");
            
            // HD 품질 선호
            for (JsonNode file : videoFiles) {
                String quality = file.get("quality").asText();
                if ("hd".equals(quality)) {
                    return file.get("link").asText();
                }
            }
            
            // HD 없으면 첫 번째 파일
            return videoFiles.get(0).get("link").asText();

        } catch (Exception e) {
            log.error("영상 URL 추출 실패", e);
            return null;
        }
    }

    private Path downloadFile(String url, String keyword) {
        try {
            Path stockDir = Path.of(outputDir, "stock");
            Files.createDirectories(stockDir);

            String filename = sanitizeFilename(keyword) + "_" + UUID.randomUUID().toString().substring(0, 8) + ".mp4";
            Path filePath = stockDir.resolve(filename);

            log.debug("영상 다운로드: {} -> {}", url, filePath);

            try (InputStream in = new URL(url).openStream()) {
                Files.copy(in, filePath, StandardCopyOption.REPLACE_EXISTING);
            }

            log.debug("영상 다운로드 완료: {}", filePath);
            return filePath;

        } catch (Exception e) {
            log.error("파일 다운로드 실패: {}", url, e);
            return null;
        }
    }

    private String sanitizeFilename(String name) {
        return name.replaceAll("[^a-zA-Z0-9가-힣]", "_").toLowerCase();
    }
}
