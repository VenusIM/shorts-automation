package com.shortnews.collector;

import com.shortnews.config.NewsProperties;
import com.shortnews.domain.NewsItem;
import com.shortnews.script.TopicHistory;
import com.shortnews.script.LlmClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class NewsCollectorService {

    private final RssParser rssParser;
    private final LlmClient llmClient;
    private final NewsProperties newsProperties;
    private final TopicHistory topicHistory;

    public List<NewsItem> collectTodayNews() {
        List<String> feeds = newsProperties.getRss().getFeeds();
        log.info("뉴스 수집 시작 - {} 피드", feeds.size());

        // 1. 모든 RSS 피드에서 뉴스 수집
        List<NewsItem> allNews = feeds.stream()
                .flatMap(feed -> rssParser.parse(feed).stream())
                .filter(this::isRecent)
                .toList();

        log.info("수집된 전체 뉴스: {}개", allNews.size());

        // 2. 중복 제거 (URL 기준)
        List<NewsItem> deduplicated = deduplicateNews(allNews);
        log.info("중복 제거 후: {}개", deduplicated.size());

        // 3. 이미 사용한 뉴스 제외
        List<NewsItem> filtered = filterUsedNews(deduplicated);
        log.info("기존 사용 뉴스 제외 후: {}개", filtered.size());

        // 4. LLM으로 중요도 평가 + 상위 3개 선정
        List<NewsItem> topNews = selectTopNews(filtered, 3);
        log.info("선정된 뉴스: {}개", topNews.size());

        // 5. 선정된 뉴스 히스토리에 저장
        for (NewsItem news : topNews) {
            topicHistory.addTopic("news", news.title());
        }

        return topNews;
    }

    private boolean isRecent(NewsItem news) {
        int filterHours = newsProperties.getCollect().getFilterHours();
        LocalDateTime cutoff = LocalDateTime.now().minusHours(filterHours);
        return news.publishedAt().isAfter(cutoff);
    }

    private List<NewsItem> deduplicateNews(List<NewsItem> news) {
        Map<String, NewsItem> uniqueByUrl = news.stream()
                .collect(Collectors.toMap(
                        NewsItem::url,
                        item -> item,
                        (existing, replacement) -> existing
                ));
        return List.copyOf(uniqueByUrl.values());
    }

    private List<NewsItem> filterUsedNews(List<NewsItem> news) {
        // 최근 사용한 뉴스 제목 가져오기
        Set<String> usedTitles = topicHistory.getRecentTopics("news").stream()
                .map(entry -> {
                    String[] parts = entry.split("\\|", 2);
                    return parts.length == 2 ? parts[1].toLowerCase() : "";
                })
                .collect(Collectors.toSet());

        return news.stream()
                .filter(item -> !usedTitles.contains(item.title().toLowerCase()))
                .filter(item -> usedTitles.stream().noneMatch(used ->
                        isSimilar(item.title().toLowerCase(), used)))
                .toList();
    }

    private boolean isSimilar(String title1, String title2) {
        if (title1.isEmpty() || title2.isEmpty()) return false;

        // Set.of() 대신 HashSet 사용 (중복 허용)
        Set<String> words1 = new HashSet<>(Arrays.asList(title1.split("\\s+")));
        Set<String> words2 = new HashSet<>(Arrays.asList(title2.split("\\s+")));

        long commonWords = words1.stream().filter(words2::contains).count();
        double similarity = (double) commonWords / Math.min(words1.size(), words2.size());

        return similarity > 0.5;
    }

    private List<NewsItem> selectTopNews(List<NewsItem> news, int count) {
        if (news.size() <= count) {
            return news;
        }

        try {
            List<NewsItem> rankedNews = llmClient.rankNewsByRelevance(news);

            return rankedNews.stream()
                    .sorted(Comparator.comparing(NewsItem::relevanceScore).reversed())
                    .limit(count)
                    .toList();

        } catch (Exception e) {
            log.warn("LLM 랭킹 실패, 최신순으로 대체", e);
            return news.stream()
                    .sorted(Comparator.comparing(NewsItem::publishedAt).reversed())
                    .limit(count)
                    .toList();
        }
    }
}