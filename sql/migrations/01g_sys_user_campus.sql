-- M1. Requires 01_system and 01b_dictionary. No default grants.
-- Root level and enabled state are checked under lock by AdminScopeManagementService
-- and again on both effective-scope reads. Existing user and location tables are unchanged.
CREATE TABLE sys_user_campus (
    user_id BIGINT NOT NULL,
    campus_id BIGINT NOT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (user_id, campus_id),
    KEY idx_user_campus_reverse (campus_id, user_id),
    KEY idx_user_campus_creator (created_by),
    CONSTRAINT fk_scope_user FOREIGN KEY (user_id) REFERENCES sys_user(id),
    CONSTRAINT fk_scope_campus FOREIGN KEY (campus_id) REFERENCES campus_location(id),
    CONSTRAINT fk_scope_creator FOREIGN KEY (created_by) REFERENCES sys_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
