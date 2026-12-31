package cn.campus.competition;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class VerificationMailer {
    private final String sender;
    private final String brevoKey;
    private final JavaMailSenderImpl smtp;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    final boolean testMode;

    VerificationMailer(@Value("${CAMPUS_MAIL_USERNAME:}") String sender,
                       @Value("${CAMPUS_MAIL_PASSWORD:}") String password,
                       @Value("${CAMPUS_BREVO_API_KEY:}") String brevoKey,
                       @Value("${campus.registration.test-mode:false}") boolean testMode,
                       @Value("${server.address:}") String address,
                       @Value("${spring.datasource.url:}") String datasource,
                       ObjectMapper json) {
        if (testMode && (!"127.0.0.1".equals(address) || !datasource.startsWith("jdbc:h2:mem:"))) {
            throw new IllegalStateException("邮件测试模式只支持本机 H2 内存库");
        }
        this.testMode = testMode;
        this.sender = sender.strip();
        this.brevoKey = brevoKey.strip();
        this.json = json;
        this.smtp = new JavaMailSenderImpl();
        smtp.setHost("smtp.qq.com");
        smtp.setPort(465);
        smtp.setUsername(this.sender);
        smtp.setPassword(password.strip());
        smtp.setDefaultEncoding("UTF-8");
        var properties = smtp.getJavaMailProperties();
        properties.setProperty("mail.smtp.auth", "true");
        properties.setProperty("mail.smtp.ssl.enable", "true");
        properties.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        properties.setProperty("mail.smtp.connectiontimeout", "5000");
        properties.setProperty("mail.smtp.timeout", "10000");
        properties.setProperty("mail.smtp.writetimeout", "10000");
    }

    void send(String recipient, String code) {
        if (testMode) return;
        if (sender.isBlank() || (brevoKey.isEmpty() && smtp.getPassword().isEmpty())) {
            throw unavailable("邮件服务尚未配置，请联系管理员");
        }
        String subject = "云竞校园竞赛组队平台邮箱验证码";
        String content = "你的邮箱验证码为 " + code + "，5 分钟内有效，仅可使用一次。请勿向他人提供验证码。";
        try {
            if (brevoKey.isEmpty()) {
                var message = new SimpleMailMessage();
                message.setFrom(sender);
                message.setTo(recipient);
                message.setSubject(subject);
                message.setText(content);
                smtp.send(message);
                return;
            }
            var payload = Map.of("sender", Map.of("email", sender, "name", "云竞"),
                    "to", List.of(Map.of("email", recipient)), "subject", subject, "textContent", content);
            var request = HttpRequest.newBuilder(URI.create("https://api.brevo.com/v3/smtp/email"))
                    .timeout(Duration.ofSeconds(15)).header("api-key", brevoKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build();
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) return;
        } catch (MailException | IOException ignored) {
            // Do not expose provider diagnostics or credentials to clients.
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        throw unavailable("验证码发送失败，请稍后重试或联系管理员");
    }

    private static ResponseStatusException unavailable(String message) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
