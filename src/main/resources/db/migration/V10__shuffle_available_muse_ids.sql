CREATE TABLE muse_id_pool (
    draw_order INTEGER NOT NULL PRIMARY KEY CHECK (draw_order BETWEEN 1 AND 99999),
    serial_number INTEGER NOT NULL UNIQUE CHECK (serial_number BETWEEN 1 AND 99999)
);

INSERT INTO muse_id_pool (draw_order, serial_number)
WITH digits AS (
    SELECT 0 AS digit UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3
    UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7
    UNION ALL SELECT 8 UNION ALL SELECT 9
), candidates AS (
    SELECT a.digit * 10000 + b.digit * 1000 + c.digit * 100 + d.digit * 10 + e.digit AS serial_number
    FROM digits a
    CROSS JOIN digits b
    CROSS JOIN digits c
    CROSS JOIN digits d
    CROSS JOIN digits e
)
SELECT sequence_state.next_serial - 1
           + ROW_NUMBER() OVER (ORDER BY RAND(), candidates.serial_number),
       candidates.serial_number
FROM candidates
CROSS JOIN muse_id_sequence sequence_state
WHERE candidates.serial_number >= sequence_state.next_serial;
