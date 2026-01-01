package com.shortnews.domain;

public enum VideoStatus {
    COLLECTING("뉴스 수집 중"),
    SCRIPTING("스크립트 생성 중"),
    AUDIO_GENERATING("음성 생성 중"),
    VIDEO_CREATING("영상 생성 중"),
    COMPLETED("완료"),
    FAILED("실패"),
    UPLOADING("업로드 중");
    
    private final String description;
    
    VideoStatus(String description) {
        this.description = description;
    }
    
    public String getDescription() {
        return description;
    }
}
