USE acadlib_db;

-- Add persistent profile-picture path without changing existing users or data.
ALTER TABLE users
    ADD COLUMN profile_image_path VARCHAR(500) NULL;

-- The Java reservation form stores both the selected date and selected time.
ALTER TABLE reservations
    ADD COLUMN reservation_time TIME NULL;

-- Allow the status names used by both the console program and GUI.
ALTER TABLE reservations
    MODIFY COLUMN status ENUM(
        'PENDING','APPROVED','CANCELLED','COMPLETED',
        'ACCEPTED','BORROWED','TO RETURN','RETURNED','REJECTED'
    ) DEFAULT 'PENDING';

-- Existing book image_path already stores the local cover-image path.
-- Existing transactions table already provides borrowing and return history.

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


-- Verify that the table was created
SHOW TABLES LIKE 'reservation_status_history';


-- Check its columns
DESCRIBE reservation_status_history;


-- Check saved history
SELECT *
FROM reservation_status_history
ORDER BY changed_at DESC;
