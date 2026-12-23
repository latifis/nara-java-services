package id.bni.nara.module.notification.service;

import id.bni.nara.common.config.NotificationProperties;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.auth.model.entity.AppUser;
import id.bni.nara.module.auth.repository.AppUserRepository;
import id.bni.nara.module.notification.client.ResendEmailClient;
import id.bni.nara.module.notification.model.constants.NotificationEventTypeEnum;
import id.bni.nara.module.notification.model.constants.NotificationStatusEnum;
import id.bni.nara.module.notification.model.entity.NotificationOutbox;
import id.bni.nara.module.notification.repository.NotificationOutboxRepository;
import id.bni.nara.module.notification.template.NotificationTemplates;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Background job: picks due PENDING outbox rows and sends them through Resend.
 * Only created when nara.notification.enabled=true, so the rest of the app is untouched otherwise.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "nara.notification", name = "enabled", havingValue = "true")
public class NotificationDispatcher {

    private static final int MAX_ERROR_LENGTH = 500;

    private final NotificationOutboxRepository outboxRepository;
    private final AppUserRepository appUserRepository;
    private final ResendEmailClient resendEmailClient;
    private final NotificationProperties properties;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public NotificationDispatcher(
            NotificationOutboxRepository outboxRepository,
            AppUserRepository appUserRepository,
            ResendEmailClient resendEmailClient,
            NotificationProperties properties,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.outboxRepository = outboxRepository;
        this.appUserRepository = appUserRepository;
        this.resendEmailClient = resendEmailClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Scheduled(
            fixedDelayString = "${nara.notification.poll-interval-seconds:30}",
            initialDelayString = "${nara.notification.poll-interval-seconds:30}",
            timeUnit = TimeUnit.SECONDS
    )
    public void dispatchDueNotifications() {
        try {
            transactionTemplate.executeWithoutResult(status -> processBatch());
        } catch (RuntimeException ex) {
            log.error("[Notification] Dispatch batch failed: {}", ex.getMessage());
        }
    }

    void processBatch() {
        List<NotificationOutbox> batch = outboxRepository.lockDueBatch(properties.batchSize());
        if (batch.isEmpty()) {
            return;
        }
        int sent = 0;
        for (NotificationOutbox row : batch) {
            if (processRow(row)) {
                sent++;
            }
        }
        log.info("[Notification] Processed {} outbox rows, {} sent", batch.size(), sent);
    }

    private boolean processRow(NotificationOutbox row) {
        OffsetDateTime now = WibTimeUtil.nowWib();
        try {
            NotificationEventTypeEnum eventType = NotificationEventTypeEnum.valueOf(row.getEventType());
            String email = appUserRepository.findById(row.getUserId())
                    .map(AppUser::getEmail)
                    .filter(value -> !value.isBlank())
                    .orElseThrow(() -> new IllegalStateException("User has no email"));
            Map<String, Object> payload = row.getPayloadJson() == null
                    ? Map.of()
                    : objectMapper.readValue(row.getPayloadJson(), new TypeReference<Map<String, Object>>() { });

            NotificationTemplates.RenderedEmail rendered = NotificationTemplates.render(eventType, payload);
            String messageId = resendEmailClient.send(
                    email,
                    rendered.subject(),
                    rendered.html(),
                    row.getEventType() + "-" + row.getReferenceId()
            );

            row.setStatus(NotificationStatusEnum.SENT.name());
            row.setAttempts(row.getAttempts() + 1);
            row.setSentAt(now);
            row.setProviderMsgId(messageId);
            row.setLastError(null);
            outboxRepository.save(row);
            return true;
        } catch (RuntimeException ex) {
            int attempts = row.getAttempts() + 1;
            row.setAttempts(attempts);
            row.setLastError(truncate(ex.getClass().getSimpleName() + ": " + ex.getMessage()));
            if (attempts >= properties.maxAttempts()) {
                row.setStatus(NotificationStatusEnum.FAILED.name());
            } else {
                row.setNextAttemptAt(now.plusMinutes(properties.retryDelayMinutes()));
            }
            outboxRepository.save(row);
            log.warn("[Notification] Send failed outboxId={}, eventType={}, attempt={}/{}: {}",
                    row.getId(), row.getEventType(), attempts, properties.maxAttempts(), ex.getClass().getSimpleName());
            return false;
        }
    }

    private static String truncate(String value) {
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
