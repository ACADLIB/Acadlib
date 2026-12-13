USE acadlib_db;

SET @has_profile_image_path = (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'users'
      AND COLUMN_NAME = 'profile_image_path'
);
SET @sql_profile_image_path = IF(
    @has_profile_image_path = 0,
    'ALTER TABLE users ADD COLUMN profile_image_path VARCHAR(500) NULL',
    'SELECT ''profile_image_path already exists'' AS migration_note'
);
PREPARE stmt_profile_image_path FROM @sql_profile_image_path;
EXECUTE stmt_profile_image_path;
DEALLOCATE PREPARE stmt_profile_image_path;

-- Add reservation_time only when it is missing.
SET @has_reservation_time = (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'reservations'
      AND COLUMN_NAME = 'reservation_time'
);
SET @sql_reservation_time = IF(
    @has_reservation_time = 0,
    'ALTER TABLE reservations ADD COLUMN reservation_time TIME NULL',
    'SELECT ''reservation_time already exists'' AS migration_note'
);
PREPARE stmt_reservation_time FROM @sql_reservation_time;
EXECUTE stmt_reservation_time;
DEALLOCATE PREPARE stmt_reservation_time;

-- Keep all status values used by the AcadLib GUI.
ALTER TABLE reservations
    MODIFY COLUMN status ENUM(
        'PENDING', 'APPROVED', 'CANCELLED', 'COMPLETED',
        'ACCEPTED', 'BORROWED', 'TO RETURN', 'RETURNED', 'REJECTED'
    ) NOT NULL DEFAULT 'PENDING';

-- Store every admin Accepted/Rejected decision for the student's History tab.
CREATE TABLE IF NOT EXISTS reservation_status_history (
    history_id INT NOT NULL AUTO_INCREMENT,
    reservation_id INT NOT NULL,
    user_id INT NOT NULL,
    book_id INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (history_id),
    INDEX idx_reservation_history_user (user_id),
    INDEX idx_reservation_history_reservation (reservation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- The existing transactions table is the borrowing/return history table.
-- Do NOT create borrowing_history: the old attempted script used the wrong
-- foreign-key column names (users.id/books.id) for this database.

-- Verify the database structure.
SHOW TABLES;
DESCRIBE users;
DESCRIBE books;
DESCRIBE reservations;
DESCRIBE transactions;
DESCRIBE reservation_status_history;
