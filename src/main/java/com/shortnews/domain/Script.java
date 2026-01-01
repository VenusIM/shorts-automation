package com.shortnews.domain;

import java.nio.file.Path;
import java.util.List;

public record Script(
        String hook,
        List<NewsSegment> segments,
        String outro,
        String fullText,
        int estimatedSeconds,
        Path hookAudioPath,
        Path hookSubtitlePath,
        double hookDuration,
        Path outroAudioPath,
        Path outroSubtitlePath,
        double outroDuration,
        Path fullAudioPath,
        Path fullSubtitlePath
) {
    public static Script from(String hook, List<NewsSegment> segments, String outro) {
        String fullText = buildFullText(hook, segments, outro);
        return new Script(hook, segments, outro, fullText, 60,
                null, null, 0, null, null, 0, null, null);
    }

    private static String buildFullText(String hook, List<NewsSegment> segments, String outro) {
        StringBuilder sb = new StringBuilder();
        sb.append(hook).append(" ");
        segments.forEach(seg -> sb.append(seg.narration()).append(" "));
        sb.append(outro);
        return sb.toString().trim();
    }
}