USE ssimp;

SELECT DATABASE() AS database_name, @@hostname AS server_name, @@port AS server_port;

SET @ssimp_user_id_type = (
    SELECT COLUMN_TYPE
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
      AND COLUMN_NAME = 'user_id' AND DATA_TYPE IN ('int', 'bigint')
);

SET @ssimp_ticket_id_type = (
    SELECT COLUMN_TYPE
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
      AND COLUMN_NAME = 'ticket_id' AND DATA_TYPE IN ('int', 'bigint')
);

SET @ssimp_sql = IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
             AND COLUMN_NAME = 'assigned_agent_id'),
    'SELECT ''assigned_agent_id already exists'' AS result',
    CONCAT('ALTER TABLE tickets ADD COLUMN assigned_agent_id ', @ssimp_user_id_type, ' NULL')
);
PREPARE ssimp_statement FROM @ssimp_sql;
EXECUTE ssimp_statement;
DEALLOCATE PREPARE ssimp_statement;

SET @ssimp_sql = IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
             AND COLUMN_NAME = 'solution'),
    'SELECT ''solution already exists'' AS result',
    'ALTER TABLE tickets ADD COLUMN solution TEXT NULL'
);
PREPARE ssimp_statement FROM @ssimp_sql;
EXECUTE ssimp_statement;
DEALLOCATE PREPARE ssimp_statement;

SET @ssimp_sql = IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
             AND COLUMN_NAME = 'version'),
    'SELECT ''version already exists'' AS result',
    'ALTER TABLE tickets ADD COLUMN version BIGINT NOT NULL DEFAULT 0'
);
PREPARE ssimp_statement FROM @ssimp_sql;
EXECUTE ssimp_statement;
DEALLOCATE PREPARE ssimp_statement;

SET @ssimp_sql = IF(
    EXISTS(SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
             AND COLUMN_NAME = 'assigned_agent_id'
             AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'user_id'),
    'SELECT ''Agent foreign key already exists'' AS result',
    'ALTER TABLE tickets ADD CONSTRAINT fk_ssimp_ticket_agent FOREIGN KEY (assigned_agent_id) REFERENCES users(user_id)'
);
PREPARE ssimp_statement FROM @ssimp_sql;
EXECUTE ssimp_statement;
DEALLOCATE PREPARE ssimp_statement;

SET @ssimp_sql = CONCAT(
    'CREATE TABLE IF NOT EXISTS ticket_notes (',
    'note_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, ',
    'ticket_id ', @ssimp_ticket_id_type, ' NOT NULL, ',
    'author_id ', @ssimp_user_id_type, ' NOT NULL, ',
    'note_text TEXT NOT NULL, ',
    'visible_to_user BOOLEAN NOT NULL DEFAULT FALSE, ',
    'created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), ',
    'INDEX idx_ssimp_notes_ticket (ticket_id, created_at, note_id), ',
    'CONSTRAINT fk_ssimp_note_ticket FOREIGN KEY (ticket_id) REFERENCES tickets(ticket_id), ',
    'CONSTRAINT fk_ssimp_note_author FOREIGN KEY (author_id) REFERENCES users(user_id)',
    ') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4'
);
PREPARE ssimp_statement FROM @ssimp_sql;
EXECUTE ssimp_statement;
DEALLOCATE PREPARE ssimp_statement;

SET @ssimp_notes_match = (
    SELECT COUNT(*) = 6
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
      AND ((COLUMN_NAME = 'note_id' AND DATA_TYPE IN ('int', 'bigint')
            AND COLUMN_KEY = 'PRI' AND EXTRA LIKE '%auto_increment%')
        OR (COLUMN_NAME = 'ticket_id' AND COLUMN_TYPE = @ssimp_ticket_id_type AND IS_NULLABLE = 'NO')
        OR (COLUMN_NAME = 'author_id' AND COLUMN_TYPE = @ssimp_user_id_type AND IS_NULLABLE = 'NO')
        OR (COLUMN_NAME = 'note_text' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext') AND IS_NULLABLE = 'NO')
        OR (COLUMN_NAME = 'visible_to_user' AND DATA_TYPE IN ('tinyint', 'bit') AND IS_NULLABLE = 'NO')
        OR (COLUMN_NAME = 'created_at' AND DATA_TYPE IN ('datetime', 'timestamp') AND IS_NULLABLE = 'NO'))
);

SET @ssimp_notes_match = @ssimp_notes_match AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
      AND COLUMN_NAME NOT IN ('note_id', 'ticket_id', 'author_id', 'note_text', 'visible_to_user', 'created_at')
      AND IS_NULLABLE = 'NO' AND COLUMN_DEFAULT IS NULL
      AND EXTRA NOT LIKE '%auto_increment%' AND EXTRA NOT LIKE '%GENERATED%'
);

SET @ssimp_sql = IF(
    @ssimp_notes_match AND NOT EXISTS(
        SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
          AND COLUMN_NAME = 'ticket_id'
          AND REFERENCED_TABLE_NAME = 'tickets' AND REFERENCED_COLUMN_NAME = 'ticket_id'),
    'ALTER TABLE ticket_notes ADD CONSTRAINT fk_ssimp_note_ticket FOREIGN KEY (ticket_id) REFERENCES tickets(ticket_id)',
    'SELECT ''Notes table checked'' AS result'
);
PREPARE ssimp_statement FROM @ssimp_sql;
EXECUTE ssimp_statement;
DEALLOCATE PREPARE ssimp_statement;

SET @ssimp_sql = IF(
    @ssimp_notes_match AND NOT EXISTS(
        SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
          AND COLUMN_NAME = 'author_id'
          AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'user_id'),
    'ALTER TABLE ticket_notes ADD CONSTRAINT fk_ssimp_note_author FOREIGN KEY (author_id) REFERENCES users(user_id)',
    'SELECT ''Note author checked'' AS result'
);
PREPARE ssimp_statement FROM @ssimp_sql;
EXECUTE ssimp_statement;
DEALLOCATE PREPARE ssimp_statement;

SET @ssimp_tickets_match = (
    SELECT COUNT(*) = 3
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
      AND ((COLUMN_NAME = 'assigned_agent_id' AND COLUMN_TYPE = @ssimp_user_id_type AND IS_NULLABLE = 'YES')
        OR (COLUMN_NAME = 'solution' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext') AND IS_NULLABLE = 'YES')
        OR (COLUMN_NAME = 'version' AND DATA_TYPE = 'bigint' AND IS_NULLABLE = 'NO'))
);

SET @ssimp_keys_match = (
    EXISTS(SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
             AND COLUMN_NAME = 'assigned_agent_id'
             AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'user_id')
    AND EXISTS(SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
                 AND COLUMN_NAME = 'ticket_id'
                 AND REFERENCED_TABLE_NAME = 'tickets' AND REFERENCED_COLUMN_NAME = 'ticket_id')
    AND EXISTS(SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
                 AND COLUMN_NAME = 'author_id'
                 AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'user_id')
);

SELECT IF(
    @ssimp_tickets_match AND @ssimp_notes_match AND @ssimp_keys_match,
    'READY: Agent workflow database update finished.',
    'TABLE CHECK NEEDED: Send the results of SHOW CREATE TABLE ssimp.tickets and SHOW CREATE TABLE ssimp.ticket_notes.'
) AS result;

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND ((TABLE_NAME = 'tickets' AND COLUMN_NAME IN ('assigned_agent_id', 'solution', 'version'))
       OR TABLE_NAME = 'ticket_notes')
ORDER BY TABLE_NAME, ORDINAL_POSITION;
