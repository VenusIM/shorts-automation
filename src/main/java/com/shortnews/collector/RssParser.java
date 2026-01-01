package com.shortnews.collector;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import com.shortnews.domain.NewsItem;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URL;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class RssParser {

    public List<NewsItem> parse(String feedUrl) {
        try {
            log.debug("RSS 피드 파싱 시작: {}", feedUrl);
            SyndFeed feed = new SyndFeedInput().build(new XmlReader(new URL(feedUrl)));
            
            List<NewsItem> items = feed.getEntries().stream()
                .map(this::toNewsItem)
                .toList();
            
            log.debug("RSS 피드 파싱 완료: {} - {}개 항목", feedUrl, items.size());
            return items;
            
        } catch (Exception e) {
            log.error("RSS 파싱 실패: {}", feedUrl, e);
            return List.of();
        }
    }

    private NewsItem toNewsItem(SyndEntry entry) {
        return new NewsItem(
            generateId(entry.getLink()),
            entry.getTitle(),
            extractSummary(entry),
            extractSource(entry),
            entry.getLink(),
            extractImage(entry),
            toLocalDateTime(entry.getPublishedDate()),
            0
        );
    }

    private String generateId(String url) {
        return UUID.nameUUIDFromBytes(url.getBytes()).toString();
    }

    private String extractSummary(SyndEntry entry) {
        if (entry.getDescription() != null) {
            String summary = entry.getDescription().getValue();
            // HTML 태그 제거
            return summary.replaceAll("<[^>]*>", "").trim();
        }
        return "";
    }

    private String extractSource(SyndEntry entry) {
        if (entry.getSource() != null) {
            return entry.getSource().getTitle();
        }
        // URL에서 도메인 추출
        try {
            URL url = new URL(entry.getLink());
            return url.getHost();
        } catch (Exception e) {
            return "Unknown";
        }
    }

    private String extractImage(SyndEntry entry) {
        // 미디어 콘텐츠에서 이미지 추출 시도
        if (entry.getEnclosures() != null && !entry.getEnclosures().isEmpty()) {
            return entry.getEnclosures().stream()
                .filter(enc -> enc.getType() != null && enc.getType().startsWith("image"))
                .map(enc -> enc.getUrl())
                .findFirst()
                .orElse(null);
        }
        return null;
    }

    private LocalDateTime toLocalDateTime(Date date) {
        if (date == null) {
            return LocalDateTime.now();
        }
        return date.toInstant()
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime();
    }
}
