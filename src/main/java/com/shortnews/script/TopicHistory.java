package com.shortnews.script;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

@Component
@Slf4j
public class TopicHistory {

    private static final String DATA_DIR = "./data";
    private static final int MAX_HISTORY = 100;

    public List<String> getRecentTopics(String type) {
        try {
            Path path = Path.of(DATA_DIR, type + "_history.txt");
            if (!Files.exists(path)) {
                return new ArrayList<>();
            }
            return new ArrayList<>(Files.readAllLines(path));
        } catch (Exception e) {
            log.warn("{} 히스토리 로드 실패", type, e);
            return new ArrayList<>();
        }
    }

    public void addTopic(String type, String topic) {
        try {
            Path path = Path.of(DATA_DIR, type + "_history.txt");
            Files.createDirectories(path.getParent());

            List<String> history = getRecentTopics(type);

            String entry = LocalDate.now() + "|" + topic;
            history.add(0, entry);

            if (history.size() > MAX_HISTORY) {
                history = history.subList(0, MAX_HISTORY);
            }

            Files.write(path, history);
            log.debug("{} 히스토리 저장: {}", type, topic);

        } catch (Exception e) {
            log.warn("{} 히스토리 저장 실패", type, e);
        }
    }

    public String getRecentTopicsForPrompt(String type, int count) {
        List<String> topics = getRecentTopics(type);
        if (topics.isEmpty()) {
            return "없음";
        }

        StringBuilder sb = new StringBuilder();
        int limit = Math.min(topics.size(), count);
        for (int i = 0; i < limit; i++) {
            String[] parts = topics.get(i).split("\\|", 2);
            if (parts.length == 2) {
                sb.append("- ").append(parts[1]).append("\n");
            }
        }
        return sb.toString();
    }
}