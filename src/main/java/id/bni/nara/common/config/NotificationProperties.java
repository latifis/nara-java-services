package id.bni.nara.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binds nara.notification.* (email notification outbox + Resend).
 */
@ConfigurationProperties(prefix = "nara.notification")
public record NotificationProperties(
        boolean enabled,
        int pollIntervalSeconds,
        int batchSize,
        int maxAttempts,
        int retryDelayMinutes,
        Resend resend
) {
    public NotificationProperties {
        if (pollIntervalSeconds <= 0) pollIntervalSeconds = 30;
        if (batchSize <= 0) batchSize = 20;
        if (maxAttempts <= 0) maxAttempts = 5;
        if (retryDelayMinutes <= 0) retryDelayMinutes = 5;
        if (resend == null) resend = new Resend(null, null, null);
    }

    public record Resend(String baseUrl, String apiKey, String from) {
        public Resend {
            if (baseUrl == null || baseUrl.isBlank()) baseUrl = "https://api.resend.com";
            if (from == null || from.isBlank()) from = "NARA <onboarding@resend.dev>";
        }
    }
}
