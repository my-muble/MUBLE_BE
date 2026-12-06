CREATE TABLE muse_id_backfill (
    user_id BIGINT NOT NULL PRIMARY KEY,
    serial_number INTEGER NOT NULL CHECK (serial_number BETWEEN 1 AND 99999)
);

INSERT INTO muse_id_backfill (user_id, serial_number)
SELECT id, ROW_NUMBER() OVER (ORDER BY id)
FROM users;

ALTER TABLE users ADD COLUMN muse_id VARCHAR(10) NULL;

UPDATE users
SET muse_id = (
    SELECT CONCAT('MUSE-', LPAD(CAST(serial_number AS CHAR(5)), 5, '0'))
    FROM muse_id_backfill
    WHERE user_id = users.id
), updated_at = updated_at
WHERE EXISTS (SELECT 1 FROM muse_id_backfill WHERE user_id = users.id);

ALTER TABLE users ADD CONSTRAINT uk_users_muse_id UNIQUE (muse_id);

CREATE TABLE muse_id_sequence (
    id INTEGER NOT NULL PRIMARY KEY CHECK (id = 1),
    next_serial INTEGER NOT NULL CHECK (next_serial BETWEEN 1 AND 100000)
);

INSERT INTO muse_id_sequence (id, next_serial)
SELECT 1, COALESCE(MAX(serial_number), 0) + 1
FROM muse_id_backfill;

DROP TABLE muse_id_backfill;
