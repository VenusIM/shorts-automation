package com.shortnews.script;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
public class TrendScriptService {

    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;
    private final TopicHistory topicHistory;

    public TrendContent generate() {
        log.info("트렌드 컨텐츠 생성 시작");

        String prompt = buildPrompt();
        String response = llmClient.generate(prompt);

        TrendContent content = parseResponse(response);

        topicHistory.addTopic("trend", content.topic());

        log.info("트렌드 컨텐츠 생성 완료 - 주제: {}", content.topic());

        return content;
    }

    private String buildPrompt() {
        String recentTopics = topicHistory.getRecentTopicsForPrompt("trend", 20);

        return String.format("""
            너는 유튜브 숏츠 전문 작가야.
            현재 한국에서 핫한 트렌드/이슈 1개를 정하고, 60초 분량 스크립트를 작성해.
            
            ## 중요: 아래 주제들은 이미 사용했으니 절대 중복하지 마!
            %s
            
            ## 트렌드 주제 예시 (최신 핫이슈 위주)
            - 넷플릭스/OTT 인기 콘텐츠 (흑백요리사, 오징어게임, 더글로리 등)
            - 화제의 예능/드라마
            - SNS 밈/유행어
            - 핫한 연예인/인플루언서 이슈
            - 사회적 이슈/논란
            - 스포츠 이슈 (손흥민, MLB, 올림픽 등)
            - 신제품/브랜드 이슈
            
            ## 규칙
            - 훅: 궁금증 유발하는 질문이나 충격적인 문장 (5초)
            - 본문: 흥미로운 정보 3개, 각각 15초 분량 (총 45초)
            - 마무리: 댓글 유도 + 구독 유도 (10초)
            - 팩트 기반, 거짓 정보 절대 X
            - 한국인 타겟
            
            ## 세그먼트 작성 규칙
            - 각 세그먼트 시작에 "첫 번째,", "두 번째,", "세 번째," 전환 멘트 필수
            - 세그먼트끼리 자연스럽게 연결
            
            ## 발음 주의사항
            - 숫자는 한글로 (예: 100만 → 백만)
            - 영어는 한글 발음 병기 (예: OTT → 오티티)
            
            ## JSON 형식으로만 응답
            {
              "topic": "주제 한줄 설명",
              "trendKeyword": "핵심 트렌드 키워드 (예: 흑백요리사, 손흥민)",
              "hook": "훅 멘트 (5초 분량, 약 20자)",
              "segments": [
                {
                  "narration": "첫 번째 정보 (15초 분량, 약 50자)",
                  "imageKeywords": ["위키미디어/구글 검색용 키워드1", "키워드2", "키워드3"]
                },
                {
                  "narration": "두 번째 정보 (15초 분량, 약 50자)",
                  "imageKeywords": ["키워드1", "키워드2", "키워드3"]
                },
                {
                  "narration": "세 번째 정보 (15초 분량, 약 50자)",
                  "imageKeywords": ["키워드1", "키워드2", "키워드3"]
                }
              ],
              "outro": "마무리 멘트 + 댓글/구독 유도 (10초 분량, 약 35자)",
              "title": "유튜브 제목 (어그로성, 이모지 포함, #Shorts 제외)",
              "tags": ["태그1", "태그2", "태그3", "태그4", "태그5"],
              "sources": ["출처 표기용 문구1", "출처2"]
            }
            
            ## imageKeywords 규칙 (매우 중요!)
            - 위키미디어 커먼즈, 구글 이미지 검색용
            - 검색 결과가 잘 나오는 키워드 사용
            - 한글 + 영어 혼용 가능
            - 구체적인 키워드 우선 (인물명, 프로그램명, 장소명, 로고 등)
            - 예: ["흑백요리사 로고", "넷플릭스", "요리 대회"]
            - 예: ["손흥민", "Tottenham", "프리미어리그"]
            - 예: ["아이폰16", "Apple", "스마트폰"]
            
            ## sources 규칙
            - 영상 마지막에 표시할 출처
            - 예: ["이미지 출처: Wikimedia Commons", "자료: 넷플릭스 공식"]
            """, recentTopics);
    }

    private TrendContent parseResponse(String response) {
        try {
            String json = extractJson(response);
            JsonNode root = objectMapper.readTree(json);

            String topic = root.get("topic").asText();
            String trendKeyword = root.get("trendKeyword").asText();
            String hook = root.get("hook").asText();
            String outro = root.get("outro").asText();
            String title = root.get("title").asText();

            List<String> tags = new ArrayList<>();
            for (JsonNode tag : root.get("tags")) {
                tags.add(tag.asText());
            }

            List<String> sources = new ArrayList<>();
            if (root.has("sources")) {
                for (JsonNode source : root.get("sources")) {
                    sources.add(source.asText());
                }
            }

            List<TrendSegment> segments = new ArrayList<>();
            JsonNode segmentsNode = root.get("segments");
            for (int i = 0; i < segmentsNode.size(); i++) {
                JsonNode seg = segmentsNode.get(i);
                String narration = seg.get("narration").asText();

                List<String> imageKeywords = new ArrayList<>();
                if (seg.has("imageKeywords")) {
                    for (JsonNode kw : seg.get("imageKeywords")) {
                        imageKeywords.add(kw.asText());
                    }
                }

                segments.add(new TrendSegment(
                    "trend_" + i,
                    narration,
                    imageKeywords
                ));
            }

            return new TrendContent(topic, trendKeyword, title, tags, sources, hook, outro, segments);

        } catch (Exception e) {
            log.error("트렌드 컨텐츠 파싱 실패", e);
            throw new RuntimeException("트렌드 컨텐츠 파싱 실패", e);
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

    public record TrendSegment(
            String id,
            String narration,
            List<String> imageKeywords
    ) {}

    public record TrendContent(
            String topic,
            String trendKeyword,
            String title,
            List<String> tags,
            List<String> sources,
            String hook,
            String outro,
            List<TrendSegment> segments
    ) {}
}