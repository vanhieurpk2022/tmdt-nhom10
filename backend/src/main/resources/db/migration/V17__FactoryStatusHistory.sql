CREATE TABLE IF NOT EXISTS factory_status_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    factory_id BIGINT NOT NULL,
    previous_status VARCHAR(32),
    status VARCHAR(32) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_by VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    INDEX ix_factory_status_history (factory_id, id),
    CONSTRAINT fk_factory_status_history_factory FOREIGN KEY (factory_id) REFERENCES factory(id)
);
