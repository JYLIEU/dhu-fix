-- H2 memory fixtures only. Loaded after schema-worker-directory-h2.sql.
CREATE TABLE sys_user_campus (
    user_id BIGINT NOT NULL REFERENCES sys_user(id),
    campus_id BIGINT NOT NULL REFERENCES campus_location(id),
    created_by BIGINT NOT NULL REFERENCES sys_user(id),
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (user_id, campus_id)
);
INSERT INTO sys_user (id, status) VALUES (1,'ENABLED'),(11,'ENABLED'),(12,'ENABLED'),(13,'DISABLED'),
    (14,'ENABLED'),(15,'ENABLED'),(2001,'DISABLED');
INSERT INTO sys_role VALUES (1,'SYS_ADMIN'),(2,'LOGISTICS_ADMIN'),(3,'REPORTER'),(4,'WORKER');
INSERT INTO sys_user_role VALUES (1,1),(11,2),(12,2),(13,2),(14,3),(15,2),(2001,4);
INSERT INTO worker_profile(id,user_id,on_duty,capacity) VALUES (101,2001,FALSE,2);
INSERT INTO campus_location(id,parent_id,level,name,status) VALUES
    (10,NULL,1,'A','ENABLED'),(20,NULL,1,'B','ENABLED'),(30,NULL,1,'C','ENABLED'),
    (40,NULL,1,'Old','DISABLED'),(21,20,2,'Building','ENABLED'),(22,21,3,'Room','ENABLED'),
    (23,22,4,'Extra','ENABLED'),(24,23,5,'Deep','ENABLED'),(25,21,3,'Closed','DISABLED'),
    (26,40,2,'Historical','DISABLED'),(31,999,2,'Missing','ENABLED'),(32,33,3,'Cycle','ENABLED'),
    (33,32,2,'Cycle','ENABLED'),(34,20,3,'Gap','ENABLED'),(35,NULL,2,'NoParent','ENABLED'),
    (36,20,1,'FalseRoot','ENABLED'),(37,37,2,'Self','ENABLED'),(38,20,0,'BadLevel','ENABLED');
