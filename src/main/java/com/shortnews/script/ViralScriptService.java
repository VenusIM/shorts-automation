package com.shortnews.script;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortnews.domain.NewsSegment;
import com.shortnews.domain.Script;
import com.shortnews.script.TopicHistory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ViralScriptService {

    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;
    private final TopicHistory topicHistory;

    public ViralContent generate() {
        log.info("바이럴 컨텐츠 생성 시작");

        String prompt = buildPrompt();
        String response = llmClient.generate(prompt);

        ViralContent content = parseResponse(response);

        // 주제 히스토리에 저장
        topicHistory.addTopic("viral", content.topic());

        log.info("바이럴 컨텐츠 생성 완료 - 주제: {}", content.topic());

        return content;
    }

    private String buildPrompt() {
        String recentTopics = topicHistory.getRecentTopicsForPrompt("viral", 20);

        return String.format("""
            너는 유튜브 숏츠 전문 작가야.
            조회수 잘 나오는 어그로성 주제 1개를 정하고, 60초 분량 스크립트를 작성해.
            
            ## 중요: 아래 주제들은 이미 사용했으니 절대 중복하지 마!
            %s
            
            ## 규칙
            - 훅: 궁금증 유발하는 질문이나 충격적인 문장 (5초)
            - 본문: 흥미로운 정보 3개, 각각 15초 분량 (총 45초)
            - 마무리: 댓글 유도 + 구독 유도 (10초)
            - 자극적이지만 거짓 정보는 절대 X
            - 한국인 타겟
            - 이전에 사용한 주제와 비슷한 것도 피해!
            
            ## 주제 카테고리 (하나 선택)
            - 건강/음식
            - 돈/재테크
            - 심리/관계
            - 한국 vs 외국
            - 직장/취업
            - 충격 사실
            - 역사/상식
            - IT/기술
            - 과학
            
            ## JSON 형식으로만 응답
            {
              "topic": "주제 한줄 설명",
              "category": "카테고리명",
              "hook": "훅 멘트 (5초 분량, 약 20자)",
              "segments": [
                {
                  "narration": "첫 번째 정보 (15초 분량, 약 50자)",
                  "keywords": ["english keyword1", "english keyword2"]
                },
                {
                  "narration": "두 번째 정보 (15초 분량, 약 50자)",
                  "keywords": ["english keyword1", "english keyword2"]
                },
                {
                  "narration": "세 번째 정보 (15초 분량, 약 50자)",
                  "keywords": ["english keyword1", "english keyword2"]
                }
              ],
              "outro": "마무리 멘트 + 댓글/구독 유도 (10초 분량, 약 35자)",
              "title": "유튜브 제목 (어그로성, #Shorts 제외)",
              "tags": ["태그1", "태그2", "태그3", "태그4", "태그5"]
            }
            
            ## keywords 규칙
            - 반드시 영어로
            - Pexels 스톡 영상 검색용
            - 폭력적 단어 금지
            """, recentTopics);
    }

    private ViralContent parseResponse(String response) {
        try {
            String json = extractJson(response);
            JsonNode root = objectMapper.readTree(json);

            String topic = root.get("topic").asText();
            String category = root.get("category").asText();
            String hook = root.get("hook").asText();
            String outro = root.get("outro").asText();
            String title = root.get("title").asText();

            List<String> tags = new ArrayList<>();
            for (JsonNode tag : root.get("tags")) {
                tags.add(tag.asText());
            }

            List<NewsSegment> segments = new ArrayList<>();
            JsonNode segmentsNode = root.get("segments");
            for (int i = 0; i < segmentsNode.size(); i++) {
                JsonNode seg = segmentsNode.get(i);
                String narration = seg.get("narration").asText();

                List<String> keywords = new ArrayList<>();
                for (JsonNode kw : seg.get("keywords")) {
                    keywords.add(kw.asText());
                }

                segments.add(new NewsSegment("viral_" + i, narration, keywords));
            }

            Script script = Script.from(hook, segments, outro);

            return new ViralContent(topic, category, title, tags, script);

        } catch (Exception e) {
            log.error("바이럴 컨텐츠 파싱 실패", e);
            throw new RuntimeException("바이럴 컨텐츠 파싱 실패", e);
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

    public record ViralContent(
            String topic,
            String category,
            String title,
            List<String> tags,
            Script script
    ) {}
}