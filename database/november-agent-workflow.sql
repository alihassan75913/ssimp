-- Run the WHOLE file in MySQL Workbench as your database administrator.
-- Use the same local server as SSIMP (your connection previously used port 3307).
-- This updates the existing ssimp database. It does not delete tickets or accounts.
USE ssimp;

DELIMITER $$
DROP PROCEDURE IF EXISTS ssimp_add_agent_workflow_202611$$
CREATE PROCEDURE ssimp_add_agent_workflow_202611()
BEGIN
    DECLARE ssimp_user_id_type VARCHAR(64);
    DECLARE ssimp_ticket_id_type VARCHAR(64);

    -- Match the existing ID types, including UNSIGNED if your tables use it.
    SELECT COLUMN_TYPE INTO ssimp_user_id_type
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
       AND COLUMN_NAME = 'user_id' AND DATA_TYPE IN ('int', 'bigint');
    SELECT COLUMN_TYPE INTO ssimp_ticket_id_type
      FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
       AND COLUMN_NAME = 'ticket_id' AND DATA_TYPE IN ('int', 'bigint');

    IF ssimp_user_id_type IS NULL OR ssimp_ticket_id_type IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Expected users.user_id and tickets.ticket_id were not found. Check the selected SSIMP database.';
    END IF;
    IF (SELECT COUNT(*) FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('users', 'tickets')
           AND ENGINE = 'InnoDB') <> 2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The users and tickets tables need InnoDB. Stop here and check their definitions.';
    END IF;

    -- Stop before altering anything if an earlier notes table uses another layout.
    IF EXISTS (SELECT 1 FROM information_schema.TABLES
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes') THEN
        IF (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
               AND COLUMN_NAME IN ('note_id', 'ticket_id', 'author_id', 'note_text', 'visible_to_user', 'created_at')) <> 6 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'ticket_notes already has another layout. Send SHOW CREATE TABLE ticket_notes before continuing.';
        END IF;
        IF (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
               AND ((COLUMN_NAME = 'note_id' AND DATA_TYPE IN ('int', 'bigint') AND COLUMN_KEY = 'PRI' AND EXTRA LIKE '%auto_increment%')
                 OR (COLUMN_NAME = 'ticket_id' AND COLUMN_TYPE = ssimp_ticket_id_type AND IS_NULLABLE = 'NO')
                 OR (COLUMN_NAME = 'author_id' AND COLUMN_TYPE = ssimp_user_id_type AND IS_NULLABLE = 'NO')
                 OR (COLUMN_NAME = 'note_text' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext') AND IS_NULLABLE = 'NO')
                 OR (COLUMN_NAME = 'visible_to_user' AND DATA_TYPE IN ('tinyint', 'bit') AND IS_NULLABLE = 'NO')
                 OR (COLUMN_NAME = 'created_at' AND DATA_TYPE IN ('datetime', 'timestamp') AND IS_NULLABLE = 'NO'))) <> 6 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'ticket_notes has different column types. Send SHOW CREATE TABLE ticket_notes before continuing.';
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.TABLES
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes' AND ENGINE = 'InnoDB') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'ticket_notes needs InnoDB. Send SHOW CREATE TABLE ticket_notes before continuing.';
        END IF;
        IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
                      AND COLUMN_NAME NOT IN ('note_id', 'ticket_id', 'author_id', 'note_text', 'visible_to_user', 'created_at')
                      AND IS_NULLABLE = 'NO' AND COLUMN_DEFAULT IS NULL
                      AND EXTRA NOT LIKE '%auto_increment%' AND EXTRA NOT LIKE '%GENERATED%') THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'ticket_notes has extra required columns. Send SHOW CREATE TABLE ticket_notes before continuing.';
        END IF;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
                  AND COLUMN_NAME = 'assigned_agent_id'
                  AND (COLUMN_TYPE <> ssimp_user_id_type OR IS_NULLABLE <> 'YES')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'assigned_agent_id has an unexpected type. Send SHOW CREATE TABLE tickets before continuing.';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
                  AND COLUMN_NAME = 'solution'
                  AND (DATA_TYPE NOT IN ('text', 'mediumtext', 'longtext') OR IS_NULLABLE <> 'YES')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'solution has an unexpected type. Send SHOW CREATE TABLE tickets before continuing.';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
                  AND COLUMN_NAME = 'version'
                  AND (DATA_TYPE <> 'bigint' OR IS_NULLABLE <> 'NO')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'version has an unexpected type. Send SHOW CREATE TABLE tickets before continuing.';
    END IF;

    -- Existing tickets start unassigned, without a solution, at version 0.
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
                      AND COLUMN_NAME = 'assigned_agent_id') THEN
        SET @ssimp_schema_sql = CONCAT('ALTER TABLE tickets ADD COLUMN assigned_agent_id ', ssimp_user_id_type, ' NULL');
        PREPARE ssimp_schema_statement FROM @ssimp_schema_sql;
        EXECUTE ssimp_schema_statement;
        DEALLOCATE PREPARE ssimp_schema_statement;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
                      AND COLUMN_NAME = 'assigned_agent_id'
                      AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'user_id') THEN
        ALTER TABLE tickets ADD CONSTRAINT fk_ssimp_ticket_agent
            FOREIGN KEY (assigned_agent_id) REFERENCES users(user_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
                      AND COLUMN_NAME = 'solution') THEN
        ALTER TABLE tickets ADD COLUMN solution TEXT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tickets'
                      AND COLUMN_NAME = 'version') THEN
        ALTER TABLE tickets ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
    END IF;

    -- Each note belongs to a ticket and records which agent wrote it.
    SET @ssimp_schema_sql = CONCAT(
        'CREATE TABLE IF NOT EXISTS ticket_notes (',
        'note_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, ',
        'ticket_id ', ssimp_ticket_id_type, ' NOT NULL, ',
        'author_id ', ssimp_user_id_type, ' NOT NULL, ',
        'note_text TEXT NOT NULL, ',
        'visible_to_user BOOLEAN NOT NULL DEFAULT FALSE, ',
        'created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), ',
        'INDEX idx_ssimp_notes_ticket (ticket_id, created_at, note_id), ',
        'CONSTRAINT fk_ssimp_note_ticket FOREIGN KEY (ticket_id) REFERENCES tickets(ticket_id), ',
        'CONSTRAINT fk_ssimp_note_author FOREIGN KEY (author_id) REFERENCES users(user_id)',
        ') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4'
    );
    PREPARE ssimp_schema_statement FROM @ssimp_schema_sql;
    EXECUTE ssimp_schema_statement;
    DEALLOCATE PREPARE ssimp_schema_statement;

    IF NOT EXISTS (SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
                      AND COLUMN_NAME = 'ticket_id'
                      AND REFERENCED_TABLE_NAME = 'tickets' AND REFERENCED_COLUMN_NAME = 'ticket_id') THEN
        ALTER TABLE ticket_notes ADD CONSTRAINT fk_ssimp_note_ticket
            FOREIGN KEY (ticket_id) REFERENCES tickets(ticket_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_notes'
                      AND COLUMN_NAME = 'author_id'
                      AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'user_id') THEN
        ALTER TABLE ticket_notes ADD CONSTRAINT fk_ssimp_note_author
            FOREIGN KEY (author_id) REFERENCES users(user_id);
    END IF;

    SELECT 'Agent workflow database update finished.' AS result;
END$$
CALL ssimp_add_agent_workflow_202611()$$
DROP PROCEDURE ssimp_add_agent_workflow_202611$$
DELIMITER ;
