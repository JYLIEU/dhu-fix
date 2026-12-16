CREATE TABLE worker_profile(id BIGINT AUTO_INCREMENT PRIMARY KEY,user_id BIGINT NOT NULL UNIQUE,
 base_location_id BIGINT,on_duty BOOLEAN,capacity INT,active_count INT,last_assigned_at TIMESTAMP,created_at TIMESTAMP,updated_at TIMESTAMP);
CREATE TABLE repair_order(id BIGINT PRIMARY KEY,worker_id BIGINT,reporter_id BIGINT NOT NULL,status VARCHAR(32) NOT NULL);
CREATE TABLE campus_location(id BIGINT PRIMARY KEY,level INT,parent_id BIGINT,status VARCHAR(16));
CREATE TABLE sys_user_campus(user_id BIGINT,campus_id BIGINT,created_by BIGINT,created_at TIMESTAMP,PRIMARY KEY(user_id,campus_id));
