package com.shortnews.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final JavaMailSender mailSender;

    @Value("${notification.email.enabled:false}")
    private boolean emailEnabled;

    @Value("${notification.email.to:}")
    private String toEmail;

    @Value("${spring.mail.username:}")
    private String fromEmail;

    public void sendFailureAlert(String pipelineType, String projectId, String errorMessage) {
        if (!emailEnabled || toEmail.isEmpty()) {
            log.warn("이메일 알림 비활성화 상태");
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("[60초만] " + pipelineType + " 파이프라인 실패");
            message.setText(String.format("""
                파이프라인 실패 알림
                
                타입: %s
                프로젝트 ID: %s
                시간: %s
                
                에러: %s
                """,
                    pipelineType,
                    projectId,
                    java.time.LocalDateTime.now(),
                    errorMessage
            ));

            mailSender.send(message);
            log.info("실패 알림 이메일 발송 완료: {}", toEmail);

        } catch (Exception e) {
            log.error("이메일 발송 실패", e);
        }
    }

    public void sendSuccessAlert(String pipelineType, String projectId, String videoUrl) {
        if (!emailEnabled || toEmail.isEmpty()) {
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("[60초만] " + pipelineType + " 업로드 완료");
            message.setText(String.format("""
                업로드 완료
                
                타입: %s
                프로젝트 ID: %s
                영상: %s
                """,
                    pipelineType,
                    projectId,
                    videoUrl
            ));

            mailSender.send(message);

        } catch (Exception e) {
            log.error("이메일 발송 실패", e);
        }
    }

    public void sendManualUploadAlert(String pipelineType, String projectId, String filePath, String title, String description, String errorMessage) {
        if (!emailEnabled || toEmail.isEmpty()) {
            log.warn("이메일 알림 비활성화 상태");
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject("[60초만] " + pipelineType + " 수동 업로드 필요");
            message.setText(String.format("""
            YouTube 자동 업로드 실패 - 수동 업로드 필요
            
            타입: %s
            프로젝트 ID: %s
            시간: %s
            
            ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            📁 파일 위치:
            %s
            ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            
            📝 제목 (복사해서 사용):
            %s
            
            ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            📄 설명 (복사해서 사용):
            %s
            ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            
            ❌ 에러:
            %s
            """,
                    pipelineType,
                    projectId,
                    java.time.LocalDateTime.now(),
                    filePath,
                    title,
                    description,
                    errorMessage
            ));

            mailSender.send(message);
            log.info("수동 업로드 알림 이메일 발송 완료: {}", toEmail);

        } catch (Exception e) {
            log.error("이메일 발송 실패", e);
        }
    }
}