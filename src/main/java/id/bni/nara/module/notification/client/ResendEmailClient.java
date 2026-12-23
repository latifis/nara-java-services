package id.bni.nara.module.notification.client;

import id.bni.nara.common.config.NotificationProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Minimal client for Resend's HTTP API (POST /emails). See https://resend.com/docs/api-reference/emails/send-email
 */
@Component
public class ResendEmailClient {

    private final RestClient restClient;
    private final NotificationProperties.Resend config;

    public ResendEmailClient(RestClient.Builder restClientBuilder, NotificationProperties properties) {
        this.config = properties.resend();
        this.restClient = restClientBuilder.clone()
                .baseUrl(config.baseUrl())
                .build();
    }

    /**
     * Sends one email and returns Resend's message id.
     *
     * @param idempotencyKey same key on retry means Resend will not send the email twice
     */
    public String send(String to, String subject, String html, String idempotencyKey) {
        if (config.apiKey() == null || config.apiKey().isBlank()) {
            throw new IllegalStateException("RESEND_API_KEY is not configured");
        }
        Map<?, ?> response = restClient.post()
                .uri("/emails")
                .header("Authorization", "Bearer " + config.apiKey())
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "from", config.from(),
                        "to", List.of(to),
                        "subject", subject,
                        "html", html
                ))
                .retrieve()
                .body(Map.class);
        Object id = response != null ? response.get("id") : null;
        return id != null ? id.toString() : null;
    }
}
