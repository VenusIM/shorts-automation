package com.shortnews.script;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.Client;
import com.google.genai.types.GenerateContentResponse;
import com.shortnews.domain.NewsItem;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;

@Component
@Slf4j
public class LlmClient {

    private final ObjectMapper objectMapper;
    private Client client;

    @Value("${gemini.api.model:gemini-2.0-flash}")
    private String model;

    public LlmClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        try {
            this.client = new Client(); // GEMINI_API_KEY 필요
            log.info("Gemini 클라이언트 초기화 완료 - 모델: {}", model);
        } catch (Exception e) {
            this.client = null;
            log.error("Gemini 클라이언트 초기화 실패 - LLM 기능 비활성화", e);
        }
    }

    public String generate(String prompt) {
        if (client == null) {
            throw new IllegalStateException("LLM 클라이언트가 초기화되지 않았습니다. GEMINI_API_KEY 또는 의존성을 확인하세요.");
        }

        log.debug("LLM 요청 시작");

        try {
            GenerateContentResponse response = client.models.generateContent(model, prompt, null);
            String text = response.text();
            log.debug("LLM 응답 수신: {}자", text != null ? text.length() : 0);
            return text;

        } catch (Exception e) {
            log.error("LLM 요청 실패", e);
            throw new RuntimeException("LLM 요청 실패", e);
        }
    }

    public List<NewsItem> rankNewsByRelevance(List<NewsItem> news) {
        String prompt = buildRankingPrompt(news);
        String response = generate(prompt);
        return parseRankingResponse(news, response);
    }

    private String buildRankingPrompt(List<NewsItem> news) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
            아래 뉴스 목록을 보고 각 뉴스의 중요도를 1-100 점수로 평가해주세요.
            
            평가 기준:
            - 사회적 영향력
            - 시의성
            - 대중의 관심도
            
            JSON 형식으로만 응답하세요:
            {"scores": [{"id": "뉴스ID", "score": 점수}, ...]}
            
            뉴스 목록:
            """);

        for (int i = 0; i < news.size(); i++) {
            NewsItem item = news.get(i);
            sb.append(String.format("%d. [ID: %s] %s - %s\n",
                    i + 1, item.id(), item.title(), item.summary()));
        }

        return sb.toString();
    }

    private List<NewsItem> parseRankingResponse(List<NewsItem> news, String response) {
        try {
            String json = extractJson(response);
            JsonNode root = objectMapper.readTree(json);
            JsonNode scores = root.get("scores");

            List<NewsItem> result = new ArrayList<>();
            for (NewsItem item : news) {
                int score = 50;
                for (JsonNode scoreNode : scores) {
                    if (scoreNode.get("id").asText().equals(item.id())) {
                        score = scoreNode.get("score").asInt();
                        break;
                    }
                }
                result.add(item.withRelevanceScore(score));
            }
            return result;

        } catch (Exception e) {
            log.warn("랭킹 응답 파싱 실패, 기본값 사용", e);
            return news.stream()
                    .map(item -> item.withRelevanceScore(50))
                    .toList();
        }
    }

    private String extractJson(String text) {
        int start = text.indexOf("{");
        int end = text.lastIndexOf("}") + 1;
        if (start >= 0 && end > start) {
            return text.substring(start, end);
        }
        return text;
    }
}