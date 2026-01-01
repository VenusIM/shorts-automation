# Short News - AI 기반 60초 뉴스 숏폼 자동 생성기

Java Spring Boot 기반의 자동화된 뉴스 숏폼 영상 생성 파이프라인입니다.

## 기능

- RSS 피드에서 최신 뉴스 자동 수집
- LLM(Gemini)을 활용한 뉴스 중요도 평가 및 스크립트 생성
- Edge TTS를 통한 한국어 음성 생성
- Pexels API로 무료 스톡 영상 수집
- FFmpeg를 통한 영상 합성 및 자막 추가

## 기술 스택

- Java 17
- Spring Boot 3.2
- Rome (RSS 파싱)
- Jsoup (웹 크롤링)
- WebClient (HTTP 클라이언트)
- Edge TTS (음성 합성)
- FFmpeg (영상 편집)

## 사전 요구사항

1. **Java 17+**
2. **FFmpeg 설치**
   ```bash
   # Ubuntu/Debian
   sudo apt install ffmpeg
   
   # macOS
   brew install ffmpeg
   
   # Windows
   # https://ffmpeg.org/download.html 에서 다운로드
   ```

3. **Edge TTS 설치**
   ```bash
   pip install edge-tts
   ```

4. **API 키 발급**
   - Gemini API: https://makersuite.google.com/app/apikey
   - Pexels API: https://www.pexels.com/api/ (무료)

## 설정

`src/main/resources/application.yml` 또는 환경변수 설정:

```bash
export GEMINI_API_KEY=your-gemini-api-key
export PEXELS_API_KEY=your-pexels-api-key
```

## 실행

### 빌드
```bash
./gradlew build
```

### 실행
```bash
./gradlew bootRun
```

### API 호출 (수동 실행)
```bash
# 파이프라인 실행
curl -X POST http://localhost:8080/api/pipeline/run

# 헬스 체크
curl http://localhost:8080/api/pipeline/health
```

## 프로젝트 구조

```
src/main/java/com/shortnews/
├── ShortNewsApplication.java    # 메인 클래스
├── collector/                   # 뉴스 수집
│   ├── NewsCollectorService.java
│   └── RssParser.java
├── script/                      # 스크립트 생성
│   ├── ScriptGeneratorService.java
│   └── LlmClient.java
├── audio/                       # 음성 생성
│   ├── TtsService.java
│   └── TtsException.java
├── video/                       # 영상 생성
│   ├── VideoCreatorService.java
│   ├── StockVideoClient.java
│   ├── FfmpegExecutor.java
│   └── VideoException.java
├── pipeline/                    # 파이프라인 오케스트레이션
│   ├── PipelineOrchestrator.java
│   └── PipelineController.java
├── scheduler/                   # 스케줄러
│   └── DailyNewsScheduler.java
├── domain/                      # 도메인 모델
│   ├── NewsItem.java
│   ├── Script.java
│   ├── NewsSegment.java
│   ├── VideoProject.java
│   └── VideoStatus.java
└── config/                      # 설정
    └── AppConfig.java
```

## 파이프라인 흐름

```
1. 뉴스 수집 (RSS)
      ↓
2. 중요도 평가 + 상위 3개 선정 (Gemini)
      ↓
3. 60초 스크립트 생성 (Gemini)
      ↓
4. 음성 생성 (Edge TTS)
      ↓
5. 스톡 영상 다운로드 (Pexels)
      ↓
6. 영상 합성 + 자막 (FFmpeg)
      ↓
7. 최종 영상 출력
```

## 스케줄 설정

기본값: 매일 오전 8시 자동 실행

```yaml
scheduler:
  daily:
    cron: "0 0 8 * * *"
    enabled: true
```

## 출력물

- 오디오: `./output/audio/{projectId}.mp3`
- 영상: `./output/video/{projectId}_final.mp4`
- 자막: `./output/video/{projectId}.srt`

## 확장 아이디어

- [ ] 유튜브 자동 업로드 연동
- [ ] 썸네일 자동 생성
- [ ] 다양한 뉴스 카테고리 지원
- [ ] 영상 템플릿 시스템
- [ ] 관리자 대시보드

## 라이선스

MIT License
