-- QueueLess Appointment Service Baseline Schema (queueless_appointment_db)
-- Covers Phase 1-3 entities: services, appointments, queue_tokens, queue_counters, customer_notifications.

CREATE TABLE IF NOT EXISTS services (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    description VARCHAR(500) NOT NULL,
    duration_minutes INT NOT NULL,
    is_active BIT(1) NOT NULL,
    name VARCHAR(120) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_services_name (name),
    KEY idx_services_active (is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS appointments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appointment_date DATE NOT NULL,
    appointment_reference VARCHAR(32) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    customer_id BIGINT NOT NULL,
    preferred_time TIME(6) NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    status ENUM('BOOKED', 'CANCELLED', 'COMPLETED', 'CONFIRMED') NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    service_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_appointments_reference (appointment_reference),
    KEY idx_appointments_customer_date (customer_id, appointment_date),
    KEY idx_appointments_date_status (appointment_date, status),
    KEY idx_appointments_service (service_id),
    CONSTRAINT fk_appointments_service FOREIGN KEY (service_id) REFERENCES services (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS queue_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appointment_date DATE NOT NULL,
    created_at DATETIME(6) NOT NULL,
    sequence_number INT NOT NULL,
    status ENUM('CALLED', 'CANCELLED', 'COMPLETED', 'SERVING', 'WAITING') NOT NULL,
    token_number VARCHAR(16) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    appointment_id BIGINT NOT NULL,
    service_id BIGINT NOT NULL,
    called_at DATETIME(6) DEFAULT NULL,
    completed_at DATETIME(6) DEFAULT NULL,
    serving_started_at DATETIME(6) DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_queue_tokens_appointment (appointment_id),
    UNIQUE KEY uk_queue_tokens_service_date_seq (service_id, appointment_date, sequence_number),
    UNIQUE KEY uk_queue_tokens_service_date_number (service_id, appointment_date, token_number),
    KEY idx_queue_tokens_service_date_status (service_id, appointment_date, status),
    CONSTRAINT fk_queue_tokens_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id),
    CONSTRAINT fk_queue_tokens_service FOREIGN KEY (service_id) REFERENCES services (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS queue_counters (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appointment_date DATE NOT NULL,
    created_at DATETIME(6) NOT NULL,
    service_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_queue_counters_service_date (service_id, appointment_date),
    CONSTRAINT fk_queue_counters_service FOREIGN KEY (service_id) REFERENCES services (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS customer_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appointment_id BIGINT NOT NULL,
    appointment_reference VARCHAR(32) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    customer_id BIGINT NOT NULL,
    is_read BIT(1) NOT NULL,
    message VARCHAR(500) NOT NULL,
    read_at DATETIME(6) DEFAULT NULL,
    service_name VARCHAR(120) NOT NULL,
    title VARCHAR(150) NOT NULL,
    token_id BIGINT DEFAULT NULL,
    token_number VARCHAR(16) DEFAULT NULL,
    type ENUM('APPOINTMENT_CANCELLED', 'APPOINTMENT_COMPLETED', 'TOKEN_CALLED', 'TOKEN_SERVING') NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_notifications_appointment_type (appointment_id, type),
    KEY idx_notifications_customer_created (customer_id, created_at),
    KEY idx_notifications_customer_unread (customer_id, is_read)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
