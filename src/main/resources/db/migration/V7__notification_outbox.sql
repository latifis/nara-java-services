-- =============================================================================
-- V7__notification_outbox.sql
-- Transactional outbox untuk notifikasi email (transfer & topup e-wallet).
-- Baris di-insert dalam transaksi yang sama dengan transaksi bisnis, lalu
-- dikirim oleh NotificationDispatcher (job terjadwal) lewat Resend.
-- =============================================================================

CREATE TABLE NOTIFICATION_OUTBOX (
    id              NUMBER(19) GENERATED ALWAYS AS IDENTITY NOT NULL,
    event_type      VARCHAR2(40)                NOT NULL,
    reference_id    VARCHAR2(36)                NOT NULL,
    user_id         VARCHAR2(36)                NOT NULL,
    payload_json    CLOB,
    status          VARCHAR2(10) DEFAULT 'PENDING' NOT NULL,
    attempts        NUMBER(3)    DEFAULT 0      NOT NULL,
    next_attempt_at TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    last_error      VARCHAR2(500 CHAR),
    provider_msg_id VARCHAR2(64),
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    sent_at         TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_notification_outbox PRIMARY KEY (id),
    CONSTRAINT uq_notif_event_ref UNIQUE (event_type, reference_id),
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES USERS(id),
    CONSTRAINT chk_notif_payload CHECK (payload_json IS JSON),
    CONSTRAINT chk_notif_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);

CREATE INDEX ix_notif_pending ON NOTIFICATION_OUTBOX (status, next_attempt_at);
