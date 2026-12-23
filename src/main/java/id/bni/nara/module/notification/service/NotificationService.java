package id.bni.nara.module.notification.service;

import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.notification.model.constants.NotificationEventTypeEnum;
import id.bni.nara.module.notification.model.entity.NotificationOutbox;
import id.bni.nara.module.notification.repository.NotificationOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * Writes one row to NOTIFICATION_OUTBOX. It never sends anything itself: it joins the caller's
 * transaction (MANDATORY), so the row commits or rolls back together with the transfer/top-up.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationOutboxRepository notificationOutboxRepository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(
            NotificationEventTypeEnum eventType,
            String referenceId,
            String userId,
            Map<String, ?> payload
    ) {
        OffsetDateTime now = WibTimeUtil.nowWib();
        notificationOutboxRepository.save(NotificationOutbox.builder()
                .eventType(eventType.name())
                .referenceId(referenceId)
                .userId(userId)
                .payloadJson(objectMapper.writeValueAsString(payload))
                .nextAttemptAt(now)
                .createdAt(now)
                .build());
    }
}
