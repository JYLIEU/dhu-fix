-- Extend the test profile's M2/M4 tables for M1's real eligibility and reservation queries.
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS base_location_id BIGINT;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE campus_location ADD COLUMN IF NOT EXISTS status VARCHAR(16) NOT NULL DEFAULT 'ENABLED';
ALTER TABLE fault_category ADD COLUMN IF NOT EXISTS status VARCHAR(16) NOT NULL DEFAULT 'ENABLED';

CREATE TABLE IF NOT EXISTS sys_user (id BIGINT PRIMARY KEY, status VARCHAR(16) NOT NULL, display_name VARCHAR(100));
CREATE TABLE IF NOT EXISTS sys_role (id BIGINT PRIMARY KEY, role_code VARCHAR(32) NOT NULL UNIQUE);
CREATE TABLE IF NOT EXISTS sys_user_role (
    user_id BIGINT NOT NULL REFERENCES sys_user(id),
    role_id BIGINT NOT NULL REFERENCES sys_role(id),
    PRIMARY KEY (user_id, role_id)
);
CREATE TABLE IF NOT EXISTS worker_skill (
    worker_id BIGINT NOT NULL REFERENCES worker_profile(id),
    category_id BIGINT NOT NULL REFERENCES fault_category(id),
    proficiency INT NOT NULL CHECK (proficiency BETWEEN 0 AND 100),
    PRIMARY KEY (worker_id, category_id)
);
CREATE TABLE IF NOT EXISTS worker_area (
    worker_id BIGINT NOT NULL REFERENCES worker_profile(id),
    location_id BIGINT NOT NULL REFERENCES campus_location(id),
    PRIMARY KEY (worker_id, location_id)
);

INSERT INTO sys_user (id, status) VALUES (101, 'ENABLED'), (102, 'ENABLED'), (2, 'ENABLED');
INSERT INTO sys_role (id, role_code) VALUES (1, 'WORKER');
INSERT INTO sys_user_role (user_id, role_id) VALUES (101, 1), (102, 1), (2, 1);
INSERT INTO fault_category (id, name, status) VALUES (1, 'Repair', 'ENABLED');
INSERT INTO campus_location (id, parent_id, level, name, status) VALUES
    (3, NULL, 1, 'Campus', 'ENABLED'),
    (2, 3, 2, 'Building', 'ENABLED'),
    (1, 2, 3, 'Room', 'ENABLED');
