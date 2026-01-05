package com.shortnews.image;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class ImageSearchClient {

    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    @Value("${image.output.dir:output/images}")
    private String outputDir;

    @Value("${google.api.key:}")
    private String googleApiKey;

    @Value("${google.search.cx:}")
    private String googleSearchCx;

    /**
     * 키워드로 이미지 검색 (Wikimedia -> Google CCL 순서)
     */
    public ImageResult searchAndDownload(List<String> keywords) {
        for (String keyword : keywords) {
            // 1. Wikimedia Commons 검색
            ImageResult result = searchWikimedia(keyword);
            if (result != null) {
                return result;
            }

            // 2. Google CCL 이미지 검색
            result = searchGoogleCCL(keyword);
            if (result != null) {
                return result;
            }
        }

        log.warn("모든 키워드에서 이미지를 찾지 못함: {}", keywords);
        return null;
    }

    /**
     * Wikimedia Commons API로 이미지 검색
     */
    private ImageResult searchWikimedia(String keyword) {
        try {
            String encodedKeyword = URLEncoder.encode(keyword, StandardCharsets.UTF_8);
            String apiUrl = String.format(
                "https://commons.wikimedia.org/w/api.php?action=query&list=search&srsearch=%s+filetype:bitmap&srnamespace=6&srlimit=5&format=json",
                encodedKeyword
            );

            log.debug("Wikimedia 검색: {}", keyword);

            String response = webClient.get()
                .uri(apiUrl)
                .header("User-Agent", "ShortNewsBot/1.0")
                .retrieve()
                .bodyToMono(String.class)
                .block();

            JsonNode root = objectMapper.readTree(response);
            JsonNode searchResults = root.path("query").path("search");

            if (searchResults.isEmpty()) {
                log.debug("Wikimedia 검색 결과 없음: {}", keyword);
                return null;
            }

            // 첫 번째 결과의 이미지 URL 가져오기
            for (JsonNode result : searchResults) {
                String title = result.get("title").asText();
                String imageUrl = getWikimediaImageUrl(title);
                
                if (imageUrl != null) {
                    Path downloaded = downloadImage(imageUrl, keyword);
                    if (downloaded != null) {
                        return new ImageResult(
                            downloaded,
                            "Wikimedia Commons",
                            title,
                            imageUrl
                        );
                    }
                }
            }

            return null;

        } catch (Exception e) {
            log.error("Wikimedia 검색 실패: {}", keyword, e);
            return null;
        }
    }

    /**
     * Wikimedia 파일 제목으로 실제 이미지 URL 조회
     */
    private String getWikimediaImageUrl(String fileTitle) {
        try {
            String encodedTitle = URLEncoder.encode(fileTitle, StandardCharsets.UTF_8);
            String apiUrl = String.format(
                "https://commons.wikimedia.org/w/api.php?action=query&titles=%s&prop=imageinfo&iiprop=url&format=json",
                encodedTitle
            );

            String response = webClient.get()
                .uri(apiUrl)
                .header("User-Agent", "ShortNewsBot/1.0")
                .retrieve()
                .bodyToMono(String.class)
                .block();

            JsonNode root = objectMapper.readTree(response);
            JsonNode pages = root.path("query").path("pages");

            for (JsonNode page : pages) {
                JsonNode imageInfo = page.path("imageinfo");
                if (!imageInfo.isEmpty()) {
                    return imageInfo.get(0).path("url").asText();
                }
            }

            return null;

        } catch (Exception e) {
            log.error("Wikimedia 이미지 URL 조회 실패: {}", fileTitle, e);
            return null;
        }
    }

    /**
     * Google Custom Search API로 CCL 이미지 검색
     */
    private ImageResult searchGoogleCCL(String keyword) {
        if (googleApiKey.isEmpty() || googleSearchCx.isEmpty()) {
            log.debug("Google API 키 미설정, 건너뜀");
            return null;
        }

        try {
            String encodedKeyword = URLEncoder.encode(keyword, StandardCharsets.UTF_8);
            String apiUrl = String.format(
                "https://www.googleapis.com/customsearch/v1?key=%s&cx=%s&q=%s&searchType=image&rights=cc_publicdomain,cc_attribute,cc_sharealike&num=5",
                googleApiKey, googleSearchCx, encodedKeyword
            );

            log.debug("Google CCL 검색: {}", keyword);

            String response = webClient.get()
                .uri(apiUrl)
                .retrieve()
                .bodyToMono(String.class)
                .block();

            JsonNode root = objectMapper.readTree(response);
            JsonNode items = root.path("items");

            if (items.isEmpty()) {
                log.debug("Google CCL 검색 결과 없음: {}", keyword);
                return null;
            }

            for (JsonNode item : items) {
                String imageUrl = item.path("link").asText();
                String title = item.path("title").asText();
                String source = item.path("displayLink").asText();

                Path downloaded = downloadImage(imageUrl, keyword);
                if (downloaded != null) {
                    return new ImageResult(
                        downloaded,
                        source,
                        title,
                        imageUrl
                    );
                }
            }

            return null;

        } catch (Exception e) {
            log.error("Google CCL 검색 실패: {}", keyword, e);
            return null;
        }
    }

    /**
     * 이미지 다운로드
     */
    private Path downloadImage(String imageUrl, String keyword) {
        try {
            Path imageDir = Path.of(outputDir);
            Files.createDirectories(imageDir);

            String extension = getExtension(imageUrl);
            String filename = sanitizeFilename(keyword) + "_" + 
                UUID.randomUUID().toString().substring(0, 8) + extension;
            Path filePath = imageDir.resolve(filename);

            log.debug("이미지 다운로드: {} -> {}", imageUrl, filePath);

            try (InputStream in = new URL(imageUrl).openStream()) {
                Files.copy(in, filePath, StandardCopyOption.REPLACE_EXISTING);
            }

            // 파일 크기 체크 (너무 작으면 무효)
            if (Files.size(filePath) < 10000) { // 10KB 미만
                Files.deleteIfExists(filePath);
                log.debug("이미지 크기 너무 작음, 스킵: {}", imageUrl);
                return null;
            }

            log.debug("이미지 다운로드 완료: {}", filePath);
            return filePath;

        } catch (Exception e) {
            log.error("이미지 다운로드 실패: {}", imageUrl, e);
            return null;
        }
    }

    private String getExtension(String url) {
        String lower = url.toLowerCase();
        if (lower.contains(".png")) return ".png";
        if (lower.contains(".gif")) return ".gif";
        if (lower.contains(".webp")) return ".webp";
        return ".jpg";
    }

    private String sanitizeFilename(String name) {
        return name.replaceAll("[^a-zA-Z0-9가-힣]", "_").toLowerCase();
    }

    public record ImageResult(
        Path filePath,
        String source,
        String title,
        String originalUrl
    ) {}
}