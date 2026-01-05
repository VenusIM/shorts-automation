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
public class MoneyScriptService {

    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;
    private final TopicHistory topicHistory;

    public MoneyContent generate() {
        log.info("돈/재테크 컨텐츠 생성 시작");

        String prompt = buildPrompt();
        String response = llmClient.generate(prompt);

        MoneyContent content = parseResponse(response);

        topicHistory.addTopic("money", content.topic());

        log.info("돈/재테크 컨텐츠 생성 완료 - 주제: {}", content.topic());

        return content;
    }

    private String buildPrompt() {
        String recentTopics = topicHistory.getRecentTopicsForPrompt("money", 20);

        return String.format("""
            너는 유튜브 숏츠 전문 작가야.
            "돈/재테크" 관련 진짜 꿀팁 주제 1개를 정하고, 60초 분량 스크립트를 작성해.
            
            ## 중요: 아래 주제들은 이미 사용했으니 절대 중복하지 마!
            %s
            
            ## 핵심 규칙 (매우 중요!)
            - "저축해라", "절약해라" 같은 당연한 소리 금지
            - 사람들이 실제로 모르는 구체적인 정보만
            - 숫자가 들어간 구체적인 사례 필수 (예: 월 30만원 절약, 연 120만원 환급)
            - "이거 몰랐으면 손해였다" 느낌
            
            ## 좋은 주제 예시
            - 연말정산 숨은 공제 항목
            - 카드사별 숨겨진 혜택/할인
            - 정부 지원금 신청 방법 (실제로 받을 수 있는 것)
            - 통신비/보험료/구독료 줄이는 구체적 방법
            - 연봉별 실수령액 계산 (세금 구조)
            - 전월세 관련 세액공제/대출 꿀팁
            - 신용점수 올리는 실제 방법
            - 무료로 받을 수 있는 혜택들
            - 2025년 바뀌는 제도/정책
            
            ## 나쁜 주제 예시 (이런 거 하지 마)
            - 돈 모으는 습관
            - 부자들의 마인드
            - 저축의 중요성
            - 충동구매 줄이기
            - 가계부 쓰기
            
            ## 형식
            - 훅: 궁금증 유발 (5초) - 구체적 숫자 포함
            - 본문: 실제 꿀팁 3개, 각각 15초 (총 45초)
            - 마무리: 댓글 유도 + 구독 유도 (10초)
            
            ## 세그먼트 작성 규칙
            - 각 세그먼트 시작에 "첫 번째,", "두 번째,", "세 번째," 전환 멘트 필수
            - 구체적인 숫자, 기관명, 제도명 포함
            - 예시: "첫 번째, 국민건강보험공단에서 연 최대 오십만원까지..."
            
            ## 발음 주의사항
            - 숫자는 한글로 (5만원 → 오만원, 100만원 → 백만원)
            - "이십대 삼십대" (2030 금지)
            - 영어 약자는 한글 발음 (ETF → 이티에프)
            
            ## JSON 형식으로만 응답
            {
              "topic": "주제 한줄 설명",
              "subCategory": "세부 주제명",
              "hook": "훅 멘트 - 구체적 숫자 포함 (5초, 약 20자)",
              "segments": [
                {
                  "narration": "첫 번째 꿀팁 - 구체적 정보 (15초, 약 50자)",
                  "keywords": ["english keyword1", "english keyword2"]
                },
                {
                  "narration": "두 번째 꿀팁 - 구체적 정보 (15초, 약 50자)",
                  "keywords": ["english keyword1", "english keyword2"]
                },
                {
                  "narration": "세 번째 꿀팁 - 구체적 정보 (15초, 약 50자)",
                  "keywords": ["english keyword1", "english keyword2"]
                }
              ],
              "outro": "마무리 + 댓글 유도 (10초, 약 35자)",
              "title": "유튜브 제목 (구체적 숫자 포함, 이모지, #Shorts 제외)",
              "tags": ["태그1", "태그2", "태그3", "태그4", "태그5"]
            }
            
            ## keywords 규칙
            - 영어로 작성 (Pexels 검색용)
            - 추상적 키워드 금지
            
            ## 키워드 추천
            돈: money, cash, dollars, coins, wallet, piggy bank
            세금: tax form, tax refund, calculator, documents
            카드: credit card, debit card, card payment, shopping
            정부: government building, official document, application form
            은행: bank, atm, banking app, loan
            직장: office, salary, payday, business
            부동산: apartment, house, real estate, rent
            """, recentTopics);
    }

    private MoneyContent parseResponse(String response) {
        try {
            String json = extractJson(response);
            JsonNode root = objectMapper.readTree(json);

            String topic = root.get("topic").asText();
            String subCategory = root.get("subCategory").asText();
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

                segments.add(new NewsSegment("money_" + i, narration, keywords));
            }

            Script script = Script.from(hook, segments, outro);

            return new MoneyContent(topic, subCategory, title, tags, script);

        } catch (Exception e) {
            log.error("돈/재테크 컨텐츠 파싱 실패", e);
            throw new RuntimeException("돈/재테크 컨텐츠 파싱 실패", e);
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

    public record MoneyContent(
            String topic,
            String subCategory,
            String title,
            List<String> tags,
            Script script
    ) {}
}