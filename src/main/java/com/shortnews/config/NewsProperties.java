package com.shortnews.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@ConfigurationProperties(prefix = "news")
@Getter
@Setter
public class NewsProperties {
    
    private Rss rss = new Rss();
    private Collect collect = new Collect();
    
    @Getter
    @Setter
    public static class Rss {
        private List<String> feeds;
    }
    
    @Getter
    @Setter
    public static class Collect {
        private int maxItemsPerFeed = 20;
        private int filterHours = 24;
    }
}