package com.shortnews.upload;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp;
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.InputStreamContent;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.youtube.YouTube;
import com.google.api.services.youtube.model.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;

@Service
@Slf4j
public class YouTubeUploadService {

    private static final String APPLICATION_NAME = "60초 뉴스";
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();
    private static final List<String> SCOPES = Arrays.asList(
        "https://www.googleapis.com/auth/youtube.upload",
        "https://www.googleapis.com/auth/youtube"
    );

    @Value("${youtube.credentials.path}")
    private String credentialsPath;

    @Value("${youtube.tokens.path}")
    private String tokensPath;

    public String uploadShort(Path videoPath, String title, String description, List<String> tags) {
        log.info("YouTube Shorts 업로드 시작: {}", title);

        try {
            YouTube youtube = getYouTubeService();

            // 비디오 메타데이터 설정
            Video video = new Video();
            
            VideoStatus status = new VideoStatus();
            status.setPrivacyStatus("public"); // public, private, unlisted
            status.setSelfDeclaredMadeForKids(false);
            video.setStatus(status);

            VideoSnippet snippet = new VideoSnippet();
            snippet.setTitle(title + " #Shorts");
            snippet.setDescription(description + "\n\n#shorts #뉴스 #60초뉴스 #오늘의뉴스");
            snippet.setTags(tags);
            snippet.setCategoryId("25"); // News & Politics
            video.setSnippet(snippet);

            // 파일 업로드
            InputStreamContent mediaContent = new InputStreamContent(
                "video/mp4",
                new BufferedInputStream(new FileInputStream(videoPath.toFile()))
            );
            mediaContent.setLength(Files.size(videoPath));

            YouTube.Videos.Insert request = youtube.videos()
                .insert(Arrays.asList("snippet", "status"), video, mediaContent);

            Video response = request.execute();
            String videoId = response.getId();
            String videoUrl = "https://youtube.com/shorts/" + videoId;

            log.info("YouTube 업로드 완료: {}", videoUrl);
            return videoUrl;

        } catch (Exception e) {
            log.error("YouTube 업로드 실패", e);
            throw new RuntimeException("YouTube 업로드 실패", e);
        }
    }

    private YouTube getYouTubeService() throws GeneralSecurityException, IOException {
        NetHttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();
        Credential credential = authorize(httpTransport);
        
        return new YouTube.Builder(httpTransport, JSON_FACTORY, credential)
            .setApplicationName(APPLICATION_NAME)
            .build();
    }

    private Credential authorize(NetHttpTransport httpTransport) throws IOException {
        File credentialsFile = new File(credentialsPath);
        
        if (!credentialsFile.exists()) {
            throw new FileNotFoundException(
                "YouTube credentials 파일이 없습니다: " + credentialsPath + 
                "\nGoogle Cloud Console에서 OAuth 2.0 클라이언트 ID를 다운로드하세요."
            );
        }

        GoogleClientSecrets clientSecrets = GoogleClientSecrets.load(
            JSON_FACTORY, 
            new FileReader(credentialsFile)
        );

        GoogleAuthorizationCodeFlow flow = new GoogleAuthorizationCodeFlow.Builder(
            httpTransport, JSON_FACTORY, clientSecrets, SCOPES)
            .setDataStoreFactory(new FileDataStoreFactory(new File(tokensPath)))
            .setAccessType("offline")
            .build();

        LocalServerReceiver receiver = new LocalServerReceiver.Builder()
            .setPort(8888)
            .build();

        return new AuthorizationCodeInstalledApp(flow, receiver).authorize("user");
    }
}