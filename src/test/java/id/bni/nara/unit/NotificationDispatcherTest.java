package id.bni.nara.unit;

import id.bni.nara.common.config.NotificationProperties;
import id.bni.nara.module.auth.model.entity.AppUser;
import id.bni.nara.module.auth.repository.AppUserRepository;
import id.bni.nara.module.notification.client.ResendEmailClient;
import id.bni.nara.module.notification.model.constants.NotificationEventTypeEnum;
import id.bni.nara.module.notification.model.constants.NotificationStatusEnum;
import id.bni.nara.module.notification.model.entity.NotificationOutbox;
import id.bni.nara.module.notification.repository.NotificationOutboxRepository;
import id.bni.nara.module.notification.service.NotificationDispatcher;
import id.bni.nara.module.notification.template.NotificationTemplates;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationDispatcherTest {

    @Mock
    private NotificationOutboxRepository outboxRepository;
    @Mock
    private AppUserRepository appUserRepository;
    @Mock
    private ResendEmailClient resendEmailClient;

    private NotificationDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        NotificationProperties properties = new NotificationProperties(
                true, 30, 20, 3, 5, new NotificationProperties.Resend(null, "re_test", null));
        dispatcher = new NotificationDispatcher(
                outboxRepository,
                appUserRepository,
                resendEmailClient,
                properties,
                new ObjectMapper(),
                mock(PlatformTransactionManager.class)
        );
    }

    @Test
    void dispatch_sendsPendingRowAndMarksSent() {
        NotificationOutbox row = pendingRow(0);
        when(outboxRepository.lockDueBatch(anyInt())).thenReturn(List.of(row));
        when(appUserRepository.findById("usr_01")).thenReturn(Optional.of(userWithEmail("user@example.com")));
        when(resendEmailClient.send(eq("user@example.com"), anyString(), anyString(), eq("TRANSFER_SUCCESS-trf_01")))
                .thenReturn("msg_123");

        dispatcher.dispatchDueNotifications();

        assertThat(row.getStatus()).isEqualTo(NotificationStatusEnum.SENT.name());
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getProviderMsgId()).isEqualTo("msg_123");
        assertThat(row.getSentAt()).isNotNull();
        verify(outboxRepository).save(row);
    }

    @Test
    void dispatch_keepsRowPendingAndSchedulesRetryWhenSendFails() {
        NotificationOutbox row = pendingRow(0);
        OffsetDateTime originalNextAttempt = row.getNextAttemptAt();
        when(outboxRepository.lockDueBatch(anyInt())).thenReturn(List.of(row));
        when(appUserRepository.findById("usr_01")).thenReturn(Optional.of(userWithEmail("user@example.com")));
        when(resendEmailClient.send(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("resend down"));

        dispatcher.dispatchDueNotifications();

        assertThat(row.getStatus()).isEqualTo(NotificationStatusEnum.PENDING.name());
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getLastError()).contains("resend down");
        assertThat(row.getNextAttemptAt()).isAfter(originalNextAttempt);
        verify(outboxRepository).save(row);
    }

    @Test
    void dispatch_marksFailedAfterMaxAttempts() {
        NotificationOutbox row = pendingRow(2);
        when(outboxRepository.lockDueBatch(anyInt())).thenReturn(List.of(row));
        when(appUserRepository.findById("usr_01")).thenReturn(Optional.empty());

        dispatcher.dispatchDueNotifications();

        assertThat(row.getStatus()).isEqualTo(NotificationStatusEnum.FAILED.name());
        assertThat(row.getAttempts()).isEqualTo(3);
        verify(resendEmailClient, never()).send(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void dispatch_doesNothingWhenQueueEmpty() {
        when(outboxRepository.lockDueBatch(anyInt())).thenReturn(List.of());

        dispatcher.dispatchDueNotifications();

        verify(outboxRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void templates_formatRupiahAndEscapeHtml() {
        NotificationTemplates.RenderedEmail email = NotificationTemplates.render(
                NotificationEventTypeEnum.TRANSFER_SUCCESS,
                Map.of("totalAmount", "1002500.00", "recipientName", "<b>Budi</b>")
        );

        assertThat(email.subject()).isEqualTo("Transfer Berhasil - Rp1.002.500");
        assertThat(email.html()).contains("&lt;b&gt;Budi&lt;/b&gt;").doesNotContain("<b>Budi</b>");
    }

    private static NotificationOutbox pendingRow(int attempts) {
        OffsetDateTime now = OffsetDateTime.now();
        return NotificationOutbox.builder()
                .id(1L)
                .eventType(NotificationEventTypeEnum.TRANSFER_SUCCESS.name())
                .referenceId("trf_01")
                .userId("usr_01")
                .payloadJson("{\"refId\":\"REF1\",\"amount\":\"100000\",\"feeAmount\":\"2500\",\"totalAmount\":\"102500\"}")
                .attempts(attempts)
                .nextAttemptAt(now)
                .createdAt(now)
                .build();
    }

    private static AppUser userWithEmail(String email) {
        AppUser user = new AppUser();
        user.setEmail(email);
        return user;
    }
}
