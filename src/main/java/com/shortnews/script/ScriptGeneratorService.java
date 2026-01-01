package com.shortnews.script;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortnews.domain.NewsItem;
import com.shortnews.domain.NewsSegment;
import com.shortnews.domain.Script;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScriptGeneratorService {

    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;

    public Script generate(List<NewsItem> topNews) {
        log.info("스크립트 생성 시작 - {}개 뉴스", topNews.size());

        String prompt = buildPrompt(topNews);
        String response = llmClient.generate(prompt);

        Script script = parseScriptResponse(response, topNews);
        log.info("스크립트 생성 완료 - 예상 {}초", script.estimatedSeconds());

        return script;
    }

    private String buildPrompt(List<NewsItem> news) {
        StringBuilder newsSection = new StringBuilder();
        for (int i = 0; i < news.size(); i++) {
            NewsItem item = news.get(i);
            newsSection.append(String.format("""
            [뉴스 %d]
            ID: %s
            제목: %s
            요약: %s
            
            """, i + 1, item.id(), item.title(), item.summary()));
        }

        return String.format("""
        당신은 60초 뉴스 숏폼 영상의 스크립트 작가입니다.
        
        아래 뉴스 3개를 기반으로 60초 분량의 스크립트를 작성하세요.
        
        ## 형식
        - 훅 (0-5초): 시청자를 사로잡는 한 문장, 질문 형태 권장
        - 뉴스1 (5-20초): 첫 번째 뉴스 핵심 요약
        - 뉴스2 (20-35초): 두 번째 뉴스 핵심 요약
        - 뉴스3 (35-50초): 세 번째 뉴스 핵심 요약
        - 아웃트로 (50-60초): 마무리 멘트 + 구독 유도
        
        ## 규칙
        - 자연스러운 구어체로 작성
        - 각 뉴스당 정확히 15초 분량 (약 45-50자)
        - 전문 용어는 쉽게 풀어서 설명
        
        ## 뉴스 목록
        %s
        
        ## 출력 형식 (반드시 JSON으로만 응답)
        {
          "hook": "시청자를 사로잡는 훅 문장",
          "segments": [
            {
              "newsId": "뉴스ID",
              "narration": "15초 분량의 내레이션",
              "keywords": ["english keyword 1", "english keyword 2", "english keyword 3"]
            }
          ],
          "outro": "마무리 멘트와 구독 유도"
        }
        
        ## 키워드 작성 규칙 (매우 중요!)
        keywords는 Pexels 스톡 영상 검색용입니다. 반드시 아래 규칙을 따르세요:
        
        1. 반드시 영어로 작성
        2. 뉴스 내용과 시각적으로 연관된 장면 키워드 사용
        3. 폭력적/자극적 단어 금지 (crime, attack, death, blood, violence, knife, gun 등)
        4. 일반적이고 검색 결과가 많은 키워드 사용
        
        키워드 변환 예시:
        - 흉기/폭력 사건 → "police car lights", "city street night", "emergency response"
        - 아파트/부동산 → "apartment building", "city skyline", "real estate sign"  
        - 정치 뉴스 → "government building", "parliament", "press conference"
        - 경제 뉴스 → "stock market graph", "business office", "money currency"
        - 기술 뉴스 → "computer technology", "smartphone screen", "data center"
        - 사고/재해 → "fire truck", "ambulance lights", "rescue helicopter"
        - 국제 뉴스 → "world map", "airplane flying", "international flags"
        - 스포츠 → "stadium crowd", "soccer field", "athletes running"
        - 법률/재판 → "courthouse building", "justice scale", "lawyer office"
        """, newsSection);
    }

    private Script parseScriptResponse(String response, List<NewsItem> news) {
        try {
            String json = extractJson(response);
            JsonNode root = objectMapper.readTree(json);

            String hook = root.get("hook").asText();
            String outro = root.get("outro").asText();

            List<NewsSegment> segments = new ArrayList<>();
            JsonNode segmentsNode = root.get("segments");
            
            for (JsonNode segNode : segmentsNode) {
                String newsId = segNode.get("newsId").asText();
                String narration = segNode.get("narration").asText();
                
                List<String> keywords = new ArrayList<>();
                for (JsonNode kw : segNode.get("keywords")) {
                    keywords.add(kw.asText());
                }
                
                segments.add(new NewsSegment(newsId, narration, keywords));
            }

            return Script.from(hook, segments, outro);

        } catch (Exception e) {
            log.error("스크립트 파싱 실패, 기본 스크립트 생성", e);
            return createFallbackScript(news);
        }
    }

    private Script createFallbackScript(List<NewsItem> news) {
        String hook = "오늘의 핫뉴스 3가지를 알려드립니다!";
        String outro = "이상 오늘의 뉴스였습니다. 구독과 좋아요 부탁드립니다!";

        List<NewsSegment> segments = news.stream()
            .map(item -> new NewsSegment(
                item.id(),
                item.title() + ". " + truncate(item.summary(), 30),
                List.of("뉴스", "오늘", item.source())
            ))
            .toList();

        return Script.from(hook, segments, outro);
    }

    private String extractJson(String text) {
        int start = text.indexOf("{");
        int end = text.lastIndexOf("}") + 1;
        if (start >= 0 && end > start) {
            return text.substring(start, end);
        }
        return text;
    }

    private String truncate(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }
}
