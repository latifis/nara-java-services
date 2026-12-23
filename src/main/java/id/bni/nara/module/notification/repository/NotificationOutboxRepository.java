package id.bni.nara.module.notification.repository;

import id.bni.nara.module.notification.model.entity.NotificationOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, Long> {

    /**
     * Locks a batch of due PENDING rows. SKIP LOCKED lets several app instances poll safely.
     * ROWNUM is used because Oracle rejects FETCH FIRST combined with FOR UPDATE.
     * Must run inside a transaction.
     */
    @Query(value = """
            SELECT * FROM NOTIFICATION_OUTBOX
            WHERE status = 'PENDING'
              AND next_attempt_at <= SYSTIMESTAMP
              AND ROWNUM <= :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<NotificationOutbox> lockDueBatch(@Param("limit") int limit);
}
