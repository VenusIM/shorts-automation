package com.shortnews.collector;

import com.shortnews.config.NewsProperties;
import com.shortnews.domain.NewsItem;
import com.shortnews.script.LlmClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class NewsCollectorService {

    private final RssParser rssParser;
    private final LlmClient llmClient;
    private final NewsProperties newsProperties;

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

        // 3. LLM으로 중요도 평가 + 상위 3개 선정
        List<NewsItem> topNews = selectTopNews(deduplicated, 3);
        log.info("선정된 뉴스: {}개", topNews.size());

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

    private List<NewsItem> selectTopNews(List<NewsItem> news, int count) {
        if (news.size() <= count) {
            return news;
        }

        try {
            // LLM에게 중요도 점수 매기게 함
            List<NewsItem> rankedNews = llmClient.rankNewsByRelevance(news);

            return rankedNews.stream()
                    .sorted(Comparator.comparing(NewsItem::relevanceScore).reversed())
                    .limit(count)
                    .toList();

        } catch (Exception e) {
            log.warn("LLM 랭킹 실패, 최신순으로 대체", e);
            // 폴백: 최신순 정렬
            return news.stream()
                    .sorted(Comparator.comparing(NewsItem::publishedAt).reversed())
                    .limit(count)
                    .toList();
        }
    }
}