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

    public void sendFailureAlert(String pipelineType, String projectId, String errorMessage) {
        if (!emailEnabled || toEmail.isEmpty()) {
            log.warn("이메일 알림 비활성화 상태");
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(toEmail);
            message.setSubject("[60초만] " + pipelineType + " 파이프라인 실패 알림");
            message.setText(String.format("""
                파이프라인 실패 알림
                
                타입: %s
                프로젝트 ID: %s
                시간: %s
                
                에러 내용:
                %s
                
                확인 후 조치해주세요.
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
            message.setTo(toEmail);
            message.setSubject("[60초만] " + pipelineType + " 업로드 완료");
            message.setText(String.format("""
                업로드 완료 알림
                
                타입: %s
                프로젝트 ID: %s
                시간: %s
                영상 URL: %s
                """,
                pipelineType,
                projectId,
                java.time.LocalDateTime.now(),
                videoUrl
            ));

            mailSender.send(message);

        } catch (Exception e) {
            log.error("이메일 발송 실패", e);
        }
    }
}