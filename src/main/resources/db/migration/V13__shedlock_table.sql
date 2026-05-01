-- V13__shedlock_table.sql
-- ShedLock coordination table — required for distributed @Scheduled lock across multiple pods.
-- One row per named lock. lock_until auto-expires so crashed nodes never permanently hold a lock.
CREATE TABLE IF NOT EXISTS shedlock (
    name        VARCHAR(64)  NOT NULL,
    lock_until  TIMESTAMP    NOT NULL,
    locked_at   TIMESTAMP    NOT NULL,
    locked_by   VARCHAR(255) NOT NULL,
    CONSTRAINT pk_shedlock PRIMARY KEY (name)
);
