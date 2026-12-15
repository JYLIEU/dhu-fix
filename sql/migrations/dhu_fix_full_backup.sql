-- MySQL dump 10.13  Distrib 8.0.44, for Win64 (x86_64)
--
-- Host: 127.0.0.1    Database: dhu_fix
-- ------------------------------------------------------
-- Server version	8.0.44

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `campus_location`
--

DROP TABLE IF EXISTS `campus_location`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `campus_location` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `parent_id` bigint DEFAULT NULL,
  `level` int NOT NULL,
  `name` varchar(64) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `x_meter` decimal(12,2) DEFAULT NULL,
  `y_meter` decimal(12,2) DEFAULT NULL,
  `status` varchar(16) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `created_at` datetime(3) NOT NULL,
  `updated_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_location_parent` (`parent_id`),
  CONSTRAINT `chk_location_level` CHECK ((`level` in (1,2,3))),
  CONSTRAINT `chk_location_parent` CHECK ((((`level` = 1) and (`parent_id` is null)) or ((`level` in (2,3)) and (`parent_id` is not null)))),
  CONSTRAINT `chk_location_status` CHECK ((`status` in (_utf8mb4'ENABLED',_utf8mb4'DISABLED')))
) ENGINE=InnoDB AUTO_INCREMENT=13 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `campus_location`
--

LOCK TABLES `campus_location` WRITE;
/*!40000 ALTER TABLE `campus_location` DISABLE KEYS */;
INSERT INTO `campus_location` VALUES (1,NULL,1,'松江校区',NULL,NULL,'ENABLED','2026-12-14 02:05:40.974','2026-12-14 02:05:40.974'),(2,NULL,1,'延安路校区',NULL,NULL,'ENABLED','2026-12-14 02:05:41.019','2026-12-14 02:05:41.019'),(3,1,2,'第一教学楼',100.00,100.00,'ENABLED','2026-12-14 02:05:41.059','2026-12-14 02:05:41.059'),(4,1,2,'第一宿舍楼',300.00,200.00,'ENABLED','2026-12-14 02:05:41.103','2026-12-14 02:05:41.103'),(5,2,2,'第二教学楼',1000.00,1000.00,'ENABLED','2026-12-14 02:05:41.155','2026-12-14 02:05:41.155'),(6,3,3,'101教室',NULL,NULL,'ENABLED','2026-12-14 02:05:41.198','2026-12-14 02:05:41.198'),(7,3,3,'102教室',NULL,NULL,'ENABLED','2026-12-14 02:05:41.198','2026-12-14 02:05:41.198'),(8,3,3,'103教室',NULL,NULL,'ENABLED','2026-12-14 02:05:41.198','2026-12-14 02:05:41.198'),(9,4,3,'201宿舍',NULL,NULL,'ENABLED','2026-12-14 02:05:41.198','2026-12-14 02:05:41.198'),(10,4,3,'202宿舍',NULL,NULL,'ENABLED','2026-12-14 02:05:41.198','2026-12-14 02:05:41.198'),(11,5,3,'201教室',NULL,NULL,'ENABLED','2026-12-14 02:05:41.198','2026-12-14 02:05:41.198'),(12,5,3,'202教室',NULL,NULL,'ENABLED','2026-12-14 02:05:41.198','2026-12-14 02:05:41.198');
/*!40000 ALTER TABLE `campus_location` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `dispatch_command`
--

DROP TABLE IF EXISTS `dispatch_command`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dispatch_command` (
  `command_id` varchar(128) NOT NULL COMMENT '调用方提供的稳定命令标识',
  `order_id` bigint NOT NULL COMMENT '工单ID',
  `expected_version` bigint DEFAULT NULL COMMENT '首次执行时调用方传入的期望版本',
  `outcome` varchar(32) NOT NULL COMMENT '首次执行结果：ASSIGNED/CONFLICT/ALREADY_ACCEPTED/MAX_RETRY_EXCEEDED/NO_CANDIDATE',
  `result_worker_id` bigint DEFAULT NULL COMMENT '首次执行结果的维修人员档案ID',
  `result_version` bigint DEFAULT NULL COMMENT '首次执行结果的工单版本号',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  PRIMARY KEY (`command_id`),
  KEY `idx_dispatch_command_order` (`order_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-调度命令幂等重放表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `dispatch_command`
--

LOCK TABLES `dispatch_command` WRITE;
/*!40000 ALTER TABLE `dispatch_command` DISABLE KEYS */;
INSERT INTO `dispatch_command` VALUES ('M4-TEST-FINAL-20261215023442-REWORK',39,5,'ASSIGNED',5,7,'2026-12-15 02:34:44.664'),('M4-TEST-R7-20261215040136-REWORK',41,5,'ASSIGNED',5,7,'2026-12-15 04:01:37.137');
/*!40000 ALTER TABLE `dispatch_command` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `dispatch_config`
--

DROP TABLE IF EXISTS `dispatch_config`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dispatch_config` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `strategy` varchar(32) NOT NULL COMMENT '当前策略：ROUND_ROBIN/LEAST_LOAD/WEIGHTED',
  `weight_distance` decimal(5,4) NOT NULL DEFAULT '0.3000' COMMENT '普通工单距离权重',
  `weight_load` decimal(5,4) NOT NULL DEFAULT '0.4000' COMMENT '普通工单负载权重',
  `weight_skill` decimal(5,4) NOT NULL DEFAULT '0.2000' COMMENT '普通工单技能权重',
  `weight_quality` decimal(5,4) NOT NULL DEFAULT '0.1000' COMMENT '普通工单历史质量权重',
  `urgent_weight_distance` decimal(5,4) NOT NULL DEFAULT '0.6000' COMMENT '紧急/特急距离权重',
  `urgent_weight_load` decimal(5,4) NOT NULL DEFAULT '0.2000' COMMENT '紧急/特急负载权重',
  `urgent_weight_skill` decimal(5,4) NOT NULL DEFAULT '0.1500' COMMENT '紧急/特急技能权重',
  `urgent_weight_quality` decimal(5,4) NOT NULL DEFAULT '0.0500' COMMENT '紧急/特急质量权重',
  `version` bigint NOT NULL DEFAULT '1' COMMENT '配置版本号，每次修改 +1',
  `updated_at` datetime(3) NOT NULL COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  CONSTRAINT `chk_config_strategy` CHECK ((`strategy` in (_utf8mb4'ROUND_ROBIN',_utf8mb4'LEAST_LOAD',_utf8mb4'WEIGHTED')))
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-调度策略配置表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `dispatch_config`
--

LOCK TABLES `dispatch_config` WRITE;
/*!40000 ALTER TABLE `dispatch_config` DISABLE KEYS */;
INSERT INTO `dispatch_config` VALUES (1,'ROUND_ROBIN',0.3000,0.4000,0.2000,0.1000,0.6000,0.2000,0.1500,0.0500,5,'2026-12-15 05:33:48.162');
/*!40000 ALTER TABLE `dispatch_config` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `dispatch_record`
--

DROP TABLE IF EXISTS `dispatch_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dispatch_record` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `order_id` bigint NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
  `request_id` varchar(128) DEFAULT NULL COMMENT '派单请求标识，用于自动派单成功率去重（对应调度命令 commandId）',
  `dispatch_mode` varchar(16) NOT NULL DEFAULT 'AUTO' COMMENT '派单方式：AUTO-自动 / MANUAL-人工 / CLAIM-抢单 / REASSIGN-超时重派 / TRANSFER-转派',
  `strategy` varchar(32) DEFAULT NULL COMMENT '派单策略：ROUND_ROBIN/LEAST_LOAD/WEIGHTED（历史人工补录可空）',
  `weights_version` varchar(32) DEFAULT NULL COMMENT '权重配置版本标识',
  `candidate_count` int NOT NULL DEFAULT '0' COMMENT '通过硬约束的候选人数',
  `worker_id` bigint DEFAULT NULL COMMENT '最终选中的维修人员档案ID',
  `score_detail` text COMMENT '评分明细文本（各候选得分与分项）',
  `outcome` varchar(32) NOT NULL COMMENT '结果：ASSIGNED/NO_CANDIDATE/CONFLICT/MANUAL/CLAIM',
  `operator_user_id` bigint DEFAULT NULL COMMENT '操作人用户ID（自动派单为空）',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  PRIMARY KEY (`id`),
  KEY `idx_dispatch_order` (`order_id`,`id`),
  KEY `idx_dispatch_strategy_time` (`strategy`,`created_at`),
  KEY `idx_dispatch_mode_time` (`dispatch_mode`,`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=39 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-调度派单记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `dispatch_record`
--

LOCK TABLES `dispatch_record` WRITE;
/*!40000 ALTER TABLE `dispatch_record` DISABLE KEYS */;
INSERT INTO `dispatch_record` VALUES (1,1,'M4-GOLD-O1-R1','AUTO','WEIGHTED',NULL,0,NULL,NULL,'NO_CANDIDATE',NULL,'2026-12-01 01:59:00.000'),(2,1,'M4-GOLD-O1-R1','AUTO','WEIGHTED',NULL,2,4,NULL,'ASSIGNED',NULL,'2026-12-01 02:00:00.000'),(3,2,'M4-GOLD-O2-R1','AUTO','WEIGHTED',NULL,2,4,NULL,'ASSIGNED',NULL,'2026-12-02 02:00:00.000'),(4,2,'M4-GOLD-O2-R2','AUTO','WEIGHTED',NULL,2,4,NULL,'ASSIGNED',NULL,'2026-12-02 05:00:00.000'),(5,3,'M4-GOLD-O3-R1','MANUAL',NULL,NULL,0,5,NULL,'ASSIGNED',1,'2026-12-03 02:00:00.000'),(6,4,'M4-GOLD-O4-R1','AUTO','WEIGHTED',NULL,2,5,NULL,'ASSIGNED',NULL,'2026-12-04 02:00:00.000'),(7,7,'M4-GOLD-O7-R1','AUTO','WEIGHTED',NULL,0,NULL,NULL,'NO_CANDIDATE',NULL,'2026-12-06 02:02:00.000'),(8,8,'M4-GOLD-O8-R1','AUTO','WEIGHTED',NULL,2,4,NULL,'ASSIGNED',NULL,'2026-12-07 02:00:00.000'),(9,30,'M4-TEST-PASS-R1','MANUAL',NULL,NULL,0,4,NULL,'ASSIGNED',1,'2026-12-14 00:59:04.943'),(10,31,'M4-TEST-FAIL-R1','MANUAL',NULL,NULL,0,5,NULL,'ASSIGNED',1,'2026-12-14 00:59:04.943'),(11,32,'M4-TEST-EVAL-R1','MANUAL',NULL,NULL,0,4,NULL,'ASSIGNED',1,'2026-12-14 00:39:04.943'),(12,33,'M4-TEST-URGE-R1','MANUAL',NULL,NULL,0,4,NULL,'ASSIGNED',1,'2026-12-14 02:24:04.943'),(13,34,'M4-TEST-TIMEOUT-R1','MANUAL',NULL,NULL,0,4,NULL,'ASSIGNED',1,'2026-12-14 01:19:04.943'),(14,35,'M4-TEST-REPAIR-TIMEOUT-R1','MANUAL',NULL,NULL,0,5,NULL,'ASSIGNED',1,'2026-12-13 17:29:04.943'),(15,31,'REWORK-31-2','REWORK','WEIGHTED','v1',2,4,'4=73.00(50.00/80.00/90.00/80.00,dist-est); 5=72.00(50.00/80.00/85.00/80.00,dist-est)','ASSIGNED',6,'2026-12-14 04:23:26.960'),(16,38,'AUTO-38-1','AUTO','WEIGHTED','v1',0,NULL,NULL,'NO_CANDIDATE',1,'2026-12-14 13:13:36.959'),(17,38,'AUTO-38-1','AUTO','WEIGHTED','v1',0,NULL,NULL,'NO_CANDIDATE',1,'2026-12-14 13:13:43.906'),(18,38,'AUTO-38-1','AUTO','WEIGHTED','v1',0,NULL,NULL,'NO_CANDIDATE',1,'2026-12-14 13:15:02.589'),(19,38,'AUTO-38-1','AUTO','WEIGHTED','v1',0,NULL,NULL,'NO_CANDIDATE',1,'2026-12-14 13:17:06.225'),(20,38,'AUTO-38-1','AUTO','WEIGHTED','v2',0,NULL,NULL,'NO_CANDIDATE',1,'2026-12-14 13:19:41.699'),(21,38,'AUTO-38-1','AUTO','WEIGHTED','v2',0,NULL,NULL,'NO_CANDIDATE',1,'2026-12-14 13:19:48.691'),(22,9,'AUTO-9-1','AUTO','WEIGHTED','v2',2,5,'4=65.00(50.00/60.00/90.00/80.00,dist-est); 5=72.00(50.00/80.00/85.00/80.00,dist-est)','ASSIGNED',1,'2026-12-14 13:19:48.709'),(23,36,'AUTO-36-1','AUTO','WEIGHTED','v2',2,4,'4=65.00(50.00/60.00/90.00/80.00,dist-est); 5=64.00(50.00/60.00/85.00/80.00,dist-est)','ASSIGNED',1,'2026-12-14 13:19:48.723'),(24,7,'AUTO-7-1','AUTO','WEIGHTED','v2',0,NULL,NULL,'NO_CANDIDATE',1,'2026-12-14 13:19:48.743'),(25,39,'MANUAL-39-1','MANUAL','MANUAL',NULL,1,4,NULL,'ASSIGNED',1,'2026-12-15 02:34:44.376'),(26,39,'REWORK-39-2','REWORK','WEIGHTED','v2',2,5,'4=57.00(50.00/40.00/90.00/80.00,dist-est); 5=64.00(50.00/60.00/85.00/80.00,dist-est)','ASSIGNED',1,'2026-12-15 02:34:44.664'),(27,40,'MANUAL-40-1','MANUAL','MANUAL',NULL,1,4,NULL,'ASSIGNED',1,'2026-12-15 02:40:05.199'),(28,40,'TRANSFER-40-1','TRANSFER','TRANSFER',NULL,1,5,NULL,'ASSIGNED',1,'2026-12-15 02:40:05.756'),(29,41,'MANUAL-41-1','MANUAL','MANUAL',NULL,1,4,NULL,'ASSIGNED',1,'2026-12-15 04:01:36.551'),(30,41,'REWORK-41-2','REWORK','WEIGHTED','v2',2,5,'4=57.00(50.00/40.00/90.00/80.00,dist-est); 5=65.30(50.00/60.00/85.00/93.00,dist-est)','ASSIGNED',1,'2026-12-15 04:01:37.134'),(31,42,'AUTO-42-1','AUTO','WEIGHTED','v2',2,5,'4=57.00(50.00/40.00/90.00/80.00,dist-est); 5=65.30(50.00/60.00/85.00/93.00,dist-est)','ASSIGNED',6,'2026-12-15 05:23:46.381'),(32,38,'AUTO-38-1','AUTO','WEIGHTED','v4',0,NULL,NULL,'NO_CANDIDATE',6,'2026-12-15 05:33:35.065'),(33,38,'AUTO-38-1','AUTO','WEIGHTED','v4',0,NULL,NULL,'NO_CANDIDATE',6,'2026-12-15 05:33:41.738'),(34,38,'AUTO-38-1','AUTO','ROUND_ROBIN','v5',0,NULL,NULL,'NO_CANDIDATE',6,'2026-12-15 05:33:50.189'),(35,38,'AUTO-38-1','AUTO','ROUND_ROBIN','v5',0,NULL,NULL,'NO_CANDIDATE',6,'2026-12-15 05:34:03.074'),(36,42,'REWORK-42-2','REWORK','ROUND_ROBIN','v5',2,4,'4=57.00(50.00/40.00/90.00/80.00,dist-est); 5=65.30(50.00/60.00/85.00/93.00,dist-est)','ASSIGNED',6,'2026-12-15 05:39:57.825'),(37,43,'AUTO-43-1','AUTO','ROUND_ROBIN','v5',2,5,'4=57.40(50.00/40.00/90.00/84.00,dist-est); 5=65.30(50.00/60.00/85.00/93.00,dist-est)','ASSIGNED',6,'2026-12-15 06:11:37.476'),(38,44,'AUTO-44-1','AUTO','ROUND_ROBIN','v5',2,4,'4=57.40(50.00/40.00/90.00/84.00,dist-est); 5=65.30(50.00/60.00/85.00/93.00,dist-est)','ASSIGNED',6,'2026-12-15 06:22:20.513');
/*!40000 ALTER TABLE `dispatch_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `fault_category`
--

DROP TABLE IF EXISTS `fault_category`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `fault_category` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(64) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `status` varchar(16) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `created_at` datetime(3) NOT NULL,
  `updated_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `chk_category_status` CHECK ((`status` in (_utf8mb4'ENABLED',_utf8mb4'DISABLED')))
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `fault_category`
--

LOCK TABLES `fault_category` WRITE;
/*!40000 ALTER TABLE `fault_category` DISABLE KEYS */;
INSERT INTO `fault_category` VALUES (1,'水电故障','ENABLED','2026-12-14 02:00:13.108','2026-12-14 02:00:13.108'),(2,'空调故障','ENABLED','2026-12-14 02:00:13.108','2026-12-14 02:00:13.108'),(3,'门窗故障','ENABLED','2026-12-14 02:00:13.108','2026-12-14 02:00:13.108'),(4,'网络故障','ENABLED','2026-12-14 02:00:13.108','2026-12-14 02:00:13.108'),(5,'照明故障','ENABLED','2026-12-14 02:00:13.108','2026-12-14 02:00:13.108'),(6,'其他故障','ENABLED','2026-12-14 02:00:13.108','2026-12-14 02:00:13.108');
/*!40000 ALTER TABLE `fault_category` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `file_metadata`
--

DROP TABLE IF EXISTS `file_metadata`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `file_metadata` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `owner_id` bigint NOT NULL,
  `object_key` varchar(128) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `media_type` varchar(32) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `size` bigint NOT NULL,
  `binding_state` varchar(16) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `bound_order_id` bigint DEFAULT NULL,
  `expires_at` datetime(3) NOT NULL COMMENT 'Original unbound deadline, ignored after binding',
  `created_at` datetime(3) NOT NULL,
  `updated_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_file_object_key` (`object_key`),
  KEY `idx_file_expiry` (`binding_state`,`expires_at`,`id`),
  CONSTRAINT `chk_m1_file_binding` CHECK ((((`binding_state` = _utf8mb4'UNBOUND') and (`bound_order_id` is null)) or ((`binding_state` = _utf8mb4'BOUND') and (`bound_order_id` is not null) and (`bound_order_id` > 0)))),
  CONSTRAINT `chk_m1_file_media` CHECK ((`media_type` in (_utf8mb4'image/jpeg',_utf8mb4'image/png'))),
  CONSTRAINT `chk_m1_file_owner` CHECK ((`owner_id` > 0)),
  CONSTRAINT `chk_m1_file_size` CHECK ((`size` > 0))
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `file_metadata`
--

LOCK TABLES `file_metadata` WRITE;
/*!40000 ALTER TABLE `file_metadata` DISABLE KEYS */;
INSERT INTO `file_metadata` VALUES (1,2,'uploads/b2651b26cd8d50857920093bdf2849af92242a3568248e832d54bf046c1adad4.png','image/png',70,'BOUND',39,'2026-12-16 02:34:44.243','2026-12-15 02:34:44.243','2026-12-15 02:34:44.289'),(2,4,'uploads/63611b9a22ce7c6a475c3de91d0ce5e6a2d1577f0a4113aba7094e42732466b4.png','image/png',70,'BOUND',39,'2026-12-16 02:34:44.464','2026-12-15 02:34:44.464','2026-12-15 02:34:44.488'),(3,4,'uploads/509aff8fe418d5983b48a2a44cbc5d6c1d81ad0a1ea5e76568042d6337352215.png','image/png',70,'BOUND',39,'2026-12-16 02:34:44.513','2026-12-15 02:34:44.513','2026-12-15 02:34:44.553'),(4,2,'uploads/230ee9c2bce767afffefe5b6766324db3af524dcd9063fff14c6aa4733ec06a4.png','image/png',70,'BOUND',41,'2026-12-16 04:01:36.308','2026-12-15 04:01:36.308','2026-12-15 04:01:36.450'),(5,4,'uploads/bb08f674eb09b5ddfcd858d43cb5212c69a1d8005db984ee443903770d1e4bec.png','image/png',70,'BOUND',41,'2026-12-16 04:01:36.655','2026-12-15 04:01:36.655','2026-12-15 04:01:36.710'),(6,4,'uploads/33a23c291da1613a37d8d5295b7b94cbfbbc07559f85cd85e9e20c65799e4de5.png','image/png',70,'BOUND',41,'2026-12-16 04:01:36.757','2026-12-15 04:01:36.757','2026-12-15 04:01:36.917'),(7,2,'uploads/ecf0330b7019bb0402406166f6746462ba0c73bfb8de5cd94a95638f421b65a1.jpg','image/jpeg',2743,'BOUND',42,'2026-12-16 05:22:55.582','2026-12-15 05:22:55.582','2026-12-15 05:23:00.585'),(8,5,'uploads/a988157d357908cec6d759c382e2e2eca5b7922235636d15c133436f5adb6f78.jpg','image/jpeg',2743,'BOUND',42,'2026-12-16 05:30:56.356','2026-12-15 05:30:56.356','2026-12-15 05:31:23.693'),(9,4,'uploads/c7db2397deee1e82ceaff7f4cfaa59f71de95169ffb4c88ba720529f3b2ec438.jpg','image/jpeg',2743,'BOUND',42,'2026-12-16 05:51:04.017','2026-12-15 05:51:04.017','2026-12-15 05:51:05.622');
/*!40000 ALTER TABLE `file_metadata` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `file_metadata_m1_before_binding`
--

DROP TABLE IF EXISTS `file_metadata_m1_before_binding`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `file_metadata_m1_before_binding` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `owner_id` bigint NOT NULL,
  `object_key` varchar(128) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `media_type` varchar(32) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `size` bigint NOT NULL,
  `binding_state` varchar(16) COLLATE utf8mb4_0900_as_cs NOT NULL,
  `expires_at` datetime(3) NOT NULL,
  `created_at` datetime(3) NOT NULL,
  `updated_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_file_object_key` (`object_key`),
  CONSTRAINT `chk_file_media` CHECK ((`media_type` in (_utf8mb4'image/jpeg',_utf8mb4'image/png'))),
  CONSTRAINT `chk_file_owner` CHECK ((`owner_id` > 0)),
  CONSTRAINT `chk_file_size` CHECK ((`size` > 0)),
  CONSTRAINT `chk_file_state` CHECK ((`binding_state` = _utf8mb4'UNBOUND'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `file_metadata_m1_before_binding`
--

LOCK TABLES `file_metadata_m1_before_binding` WRITE;
/*!40000 ALTER TABLE `file_metadata_m1_before_binding` DISABLE KEYS */;
/*!40000 ALTER TABLE `file_metadata_m1_before_binding` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `material`
--

DROP TABLE IF EXISTS `material`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `material` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `sku` varchar(64) NOT NULL COMMENT '物料编码，全局唯一',
  `category_id` bigint NOT NULL COMMENT '所属分类，外键 material_category.id',
  `name` varchar(128) NOT NULL COMMENT '物料名称',
  `specification` varchar(128) DEFAULT NULL COMMENT '规格型号，可为空',
  `unit` varchar(16) NOT NULL COMMENT '计量单位，如 个/米/包',
  `unit_price` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '当前参考单价（元），不得用于重算历史成本',
  `stock_quantity` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '当前库存数量，只能经库存事务变更，不得为负',
  `safe_stock` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '安全库存阈值，用于低库存预警',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态：1启用，0停用；停用后不得用于新领料',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，统一 UTC',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_material_sku` (`sku`),
  KEY `idx_material_category_id_status` (`category_id`,`status`),
  KEY `idx_material_status` (`status`),
  CONSTRAINT `fk_material_category` FOREIGN KEY (`category_id`) REFERENCES `material_category` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_material_safe_stock` CHECK ((`safe_stock` >= 0)),
  CONSTRAINT `chk_material_status` CHECK ((`status` in (0,1))),
  CONSTRAINT `chk_material_stock_quantity` CHECK ((`stock_quantity` >= 0)),
  CONSTRAINT `chk_material_unit_price` CHECK ((`unit_price` >= 0))
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='物料基础信息与当前库存余额';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `material`
--

LOCK TABLES `material` WRITE;
/*!40000 ALTER TABLE `material` DISABLE KEYS */;
INSERT INTO `material` VALUES (1,'MAT-001',1,'水龙头','标准型','个',35.00,100.00,10.00,1,'2026-12-14 02:03:08.184','2026-12-14 02:25:37.723'),(2,'MAT-002',1,'密封圈','通用型','个',5.00,200.00,20.00,1,'2026-12-14 02:03:08.184','2026-12-14 02:25:37.723'),(3,'MAT-003',2,'空调滤网','标准型','个',45.00,49.00,5.00,1,'2026-12-14 02:03:08.184','2026-12-14 22:14:14.803'),(4,'MAT-004',3,'门锁','通用型','个',80.00,50.00,5.00,1,'2026-12-14 02:03:08.184','2026-12-14 02:25:37.723'),(5,'MAT-005',4,'网线','CAT6','米',3.00,500.00,20.00,1,'2026-12-14 02:03:08.184','2026-12-14 02:25:37.723'),(6,'MAT-006',5,'LED灯管','18W','个',25.00,100.00,10.00,1,'2026-12-14 02:03:08.184','2026-12-14 02:25:37.723'),(7,'M4-GOLD-VALVE',1,'阀门（历史样本）',NULL,'个',50.00,98.00,5.00,1,'2026-12-01 01:00:00.000','2026-12-01 02:30:00.000'),(8,'M4-GOLD-FORMULA',1,'=公式测试',NULL,'米',25.00,97.00,5.00,1,'2026-12-01 01:00:00.000','2026-12-02 03:10:00.000'),(9,'M4-TEST-INVENTORY-20261215024005',1,'M4-TEST-INVENTORY-20261215024005',NULL,'件',12.00,2.00,0.00,1,'2026-12-14 18:40:05.073','2026-12-14 18:40:05.723');
/*!40000 ALTER TABLE `material` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `material_category`
--

DROP TABLE IF EXISTS `material_category`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `material_category` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，雪花/自增由全局规范确定',
  `name` varchar(64) NOT NULL COMMENT '分类名称，唯一',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态：1启用，0停用；停用不影响历史引用',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，统一 UTC',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_material_category_name` (`name`),
  KEY `idx_material_category_status` (`status`),
  CONSTRAINT `chk_material_category_status` CHECK ((`status` in (0,1)))
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='物料分类';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `material_category`
--

LOCK TABLES `material_category` WRITE;
/*!40000 ALTER TABLE `material_category` DISABLE KEYS */;
INSERT INTO `material_category` VALUES (1,'水电配件',1,'2026-12-14 02:02:52.360','2026-12-14 02:02:52.360'),(2,'空调配件',1,'2026-12-14 02:02:52.360','2026-12-14 02:02:52.360'),(3,'门窗配件',1,'2026-12-14 02:02:52.360','2026-12-14 02:02:52.360'),(4,'网络设备',1,'2026-12-14 02:02:52.360','2026-12-14 02:02:52.360'),(5,'照明配件',1,'2026-12-14 02:02:52.360','2026-12-14 02:02:52.360');
/*!40000 ALTER TABLE `material_category` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `material_request`
--

DROP TABLE IF EXISTS `material_request`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `material_request` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `repair_record_id` bigint NOT NULL COMMENT '维修记录 repair_record.id',
  `requester_id` bigint NOT NULL COMMENT '申请人 sys_user.id，跨模块逻辑外键',
  `status` varchar(20) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/APPROVED/ISSUED/REJECTED/CANCELLED',
  `approver_id` bigint DEFAULT NULL COMMENT '审批人 sys_user.id；未审批为空',
  `approved_at` datetime(3) DEFAULT NULL COMMENT '审批通过时间；驳回时为空',
  `issued_at` datetime(3) DEFAULT NULL COMMENT '确认出库时间；未出库为空',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，统一 UTC',
  PRIMARY KEY (`id`),
  KEY `idx_material_request_record_status` (`repair_record_id`,`status`),
  KEY `idx_material_request_requester_created` (`requester_id`,`created_at`),
  CONSTRAINT `fk_material_request_record` FOREIGN KEY (`repair_record_id`) REFERENCES `repair_record` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_material_request_status` CHECK ((`status` in (_utf8mb4'PENDING',_utf8mb4'APPROVED',_utf8mb4'ISSUED',_utf8mb4'REJECTED',_utf8mb4'CANCELLED')))
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='物料领用单';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `material_request`
--

LOCK TABLES `material_request` WRITE;
/*!40000 ALTER TABLE `material_request` DISABLE KEYS */;
INSERT INTO `material_request` VALUES (1,1,4,'ISSUED',1,'2026-12-01 02:20:00.000','2026-12-01 02:30:00.000','2026-12-01 02:20:00.000','2026-12-01 02:30:00.000'),(2,2,4,'ISSUED',1,'2026-12-02 02:30:00.000','2026-12-02 02:40:00.000','2026-12-02 02:30:00.000','2026-12-02 03:10:00.000'),(3,14,4,'ISSUED',1,'2026-12-15 02:40:05.675','2026-12-15 02:40:05.697','2026-12-14 18:40:05.588','2026-12-14 18:40:05.698'),(4,19,5,'ISSUED',6,'2026-12-15 06:14:10.974','2026-12-15 06:14:14.809','2026-12-14 22:13:16.105','2026-12-14 22:14:14.809');
/*!40000 ALTER TABLE `material_request` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `material_request_detail`
--

DROP TABLE IF EXISTS `material_request_detail`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `material_request_detail` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `request_id` bigint NOT NULL COMMENT '领用单 material_request.id',
  `material_id` bigint NOT NULL COMMENT '物料 material.id',
  `quantity` decimal(12,2) NOT NULL COMMENT '申请领用数量，必须大于0',
  `returned_qty` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '已退库数量',
  `consumed_qty` decimal(12,2) NOT NULL DEFAULT '0.00' COMMENT '净消耗数量 = quantity - returned_qty',
  `issue_unit_price` decimal(12,2) DEFAULT NULL COMMENT '出库时点单价快照（元），未出库为空',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，统一 UTC',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_material_request_detail_request_material` (`request_id`,`material_id`),
  KEY `idx_material_request_detail_material` (`material_id`),
  CONSTRAINT `fk_material_request_detail_material` FOREIGN KEY (`material_id`) REFERENCES `material` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_material_request_detail_request` FOREIGN KEY (`request_id`) REFERENCES `material_request` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_material_request_detail_consumed` CHECK ((`consumed_qty` >= 0)),
  CONSTRAINT `chk_material_request_detail_net` CHECK (((`consumed_qty` + `returned_qty`) <= `quantity`)),
  CONSTRAINT `chk_material_request_detail_price` CHECK (((`issue_unit_price` is null) or (`issue_unit_price` >= 0))),
  CONSTRAINT `chk_material_request_detail_quantity` CHECK ((`quantity` > 0)),
  CONSTRAINT `chk_material_request_detail_returned` CHECK (((`returned_qty` >= 0) and (`returned_qty` <= `quantity`)))
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='物料领用明细';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `material_request_detail`
--

LOCK TABLES `material_request_detail` WRITE;
/*!40000 ALTER TABLE `material_request_detail` DISABLE KEYS */;
INSERT INTO `material_request_detail` VALUES (1,1,7,2.00,0.00,2.00,50.00,'2026-12-01 02:20:00.000','2026-12-01 02:30:00.000'),(2,2,8,4.00,1.00,3.00,25.00,'2026-12-02 02:30:00.000','2026-12-02 03:10:00.000'),(3,3,9,1.00,1.00,0.00,12.00,'2026-12-14 18:40:05.589','2026-12-14 18:40:05.722'),(4,4,3,1.00,0.00,1.00,45.00,'2026-12-14 22:13:16.107','2026-12-14 22:14:14.804');
/*!40000 ALTER TABLE `material_request_detail` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `notification`
--

DROP TABLE IF EXISTS `notification`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `notification` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `receiver_id` bigint NOT NULL COMMENT '接收人用户ID（逻辑关联 sys_user.id）',
  `order_id` bigint DEFAULT NULL COMMENT '关联工单ID（逻辑关联 repair_order.id，系统通知可空）',
  `event_key` varchar(128) NOT NULL COMMENT '全系统统一幂等事件键：order:{orderId}:v{orderVersion}:{action} / sla:{subType}:{slaEventKey} / urge:{orderId}:{windowBucket} / sys:{bizType}:{bizId}',
  `type` varchar(32) NOT NULL COMMENT '通知类型：ORDER_PROGRESS / URGE / SLA_ALERT / SYSTEM',
  `content` varchar(1000) NOT NULL COMMENT '通知正文（经脱敏的安全文本）',
  `read_at` datetime(3) DEFAULT NULL COMMENT '已读时间（UTC，NULL 表示未读）',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  `updated_at` datetime(3) NOT NULL COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_notification_event_receiver` (`event_key`,`receiver_id`),
  KEY `idx_notification_receiver_read_time` (`receiver_id`,`read_at`,`created_at`),
  KEY `idx_notification_order` (`order_id`)
) ENGINE=InnoDB AUTO_INCREMENT=36 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-站内消息通知表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `notification`
--

LOCK TABLES `notification` WRITE;
/*!40000 ALTER TABLE `notification` DISABLE KEYS */;
INSERT INTO `notification` VALUES (1,1,NULL,'sys:m4-manual-unread:1','SYSTEM','dhu_admin，欢迎参加M4系统人工验收。','2026-12-14 02:44:18.217','2026-12-14 02:26:24.831','2026-12-14 02:44:18.217'),(2,2,NULL,'sys:m4-manual-unread:2','SYSTEM','测试报修人一，欢迎参加M4系统人工验收。',NULL,'2026-12-14 02:26:24.831','2026-12-14 02:26:24.831'),(3,3,NULL,'sys:m4-manual-unread:3','SYSTEM','测试报修人二，欢迎参加M4系统人工验收。',NULL,'2026-12-14 02:26:24.831','2026-12-14 02:26:24.831'),(4,4,NULL,'sys:m4-manual-unread:4','SYSTEM','测试维修员一，欢迎参加M4系统人工验收。',NULL,'2026-12-14 02:26:24.831','2026-12-14 02:26:24.831'),(5,5,NULL,'sys:m4-manual-unread:5','SYSTEM','测试维修员二，欢迎参加M4系统人工验收。','2026-12-15 05:30:17.733','2026-12-14 02:26:24.831','2026-12-15 05:30:17.733'),(6,6,NULL,'sys:m4-manual-unread:6','SYSTEM','松江校区管理员，欢迎参加M4系统人工验收。','2026-12-15 05:23:14.559','2026-12-14 02:26:24.831','2026-12-15 05:23:14.559'),(7,7,NULL,'sys:m4-manual-unread:7','SYSTEM','无校区授权管理员，欢迎参加M4系统人工验收。',NULL,'2026-12-14 02:26:24.831','2026-12-14 02:26:24.831'),(8,6,NULL,'sys:m4-manual-read:6','SYSTEM','系统基础数据初始化已完成。','2026-12-14 02:26:24.863','2026-12-13 02:26:24.863','2026-12-14 02:26:24.863'),(9,7,NULL,'sys:m4-manual-read:7','SYSTEM','系统基础数据初始化已完成。','2026-12-14 02:26:24.863','2026-12-13 02:26:24.863','2026-12-14 02:26:24.863'),(10,1,NULL,'sys:m4-manual-read:1','SYSTEM','系统基础数据初始化已完成。','2026-12-14 02:26:24.863','2026-12-13 02:26:24.863','2026-12-14 02:26:24.863'),(11,2,NULL,'sys:m4-manual-read:2','SYSTEM','系统基础数据初始化已完成。','2026-12-14 02:26:24.863','2026-12-13 02:26:24.863','2026-12-14 02:26:24.863'),(12,3,NULL,'sys:m4-manual-read:3','SYSTEM','系统基础数据初始化已完成。','2026-12-14 02:26:24.863','2026-12-13 02:26:24.863','2026-12-14 02:26:24.863'),(13,4,NULL,'sys:m4-manual-read:4','SYSTEM','系统基础数据初始化已完成。','2026-12-14 02:26:24.863','2026-12-13 02:26:24.863','2026-12-14 02:26:24.863'),(14,5,NULL,'sys:m4-manual-read:5','SYSTEM','系统基础数据初始化已完成。','2026-12-14 02:26:24.863','2026-12-13 02:26:24.863','2026-12-14 02:26:24.863'),(15,2,30,'sys:m4-fixture:M4-TEST-PASS','ORDER_PROGRESS','人工测试工单：人工-验收通过',NULL,'2026-12-14 01:54:04.943','2026-12-14 01:54:04.943'),(16,2,31,'sys:m4-fixture:M4-TEST-FAIL','ORDER_PROGRESS','人工测试工单：人工-验收失败返修',NULL,'2026-12-14 01:54:04.943','2026-12-14 01:54:04.943'),(17,2,32,'sys:m4-fixture:M4-TEST-EVAL','ORDER_PROGRESS','人工测试工单：人工-已完成待评价',NULL,'2026-12-14 01:44:04.943','2026-12-14 01:44:04.943'),(18,2,33,'sys:m4-fixture:M4-TEST-URGE','ORDER_PROGRESS','人工测试工单：人工-催办及维修中','2026-12-15 06:18:42.809','2026-12-14 02:29:04.943','2026-12-15 06:18:42.809'),(19,2,34,'sys:m4-fixture:M4-TEST-TIMEOUT','ORDER_PROGRESS','人工测试工单：人工-接单超时扫描',NULL,'2026-12-14 01:19:04.943','2026-12-14 01:19:04.943'),(20,2,35,'sys:m4-fixture:M4-TEST-REPAIR-TIMEOUT','ORDER_PROGRESS','人工测试工单：人工-维修超时扫描',NULL,'2026-12-13 17:34:04.943','2026-12-13 17:34:04.943'),(21,5,31,'order:31:v5:REQUEST_REWORK','ORDER_PROGRESS','工单 #31 第 1 轮验收未通过，原因：R5 人工验收：问题仍可复现，请复查并返修。','2026-12-14 04:19:50.837','2026-12-14 04:13:10.659','2026-12-14 04:19:50.837'),(22,4,33,'urge:33:998456','URGE','报修人催办工单 #33（当前状态：PROCESSING），请尽快处理。','2026-12-14 04:19:47.259','2026-12-14 04:13:15.588','2026-12-14 04:19:47.259'),(23,4,30,'order:30:v5:ACCEPT_RESULT','ORDER_PROGRESS','工单 #30 第 1 轮维修已验收通过。',NULL,'2026-12-14 04:14:20.002','2026-12-14 04:14:20.002'),(24,4,33,'urge:33:998501','URGE','报修人催办工单 #33（当前状态：PROCESSING），请尽快处理。',NULL,'2026-12-15 02:31:33.779','2026-12-15 02:31:33.779'),(25,4,39,'order:39:v5:REQUEST_REWORK','ORDER_PROGRESS','工单 #39 第 1 轮验收未通过，原因：M4-TEST-FINAL-20261215023442','2026-12-15 02:39:05.206','2026-12-15 02:34:44.620','2026-12-15 02:39:05.206'),(26,5,39,'order:39:v10:ACCEPT_RESULT','ORDER_PROGRESS','工单 #39 第 2 轮维修已验收通过。','2026-12-15 05:30:16.933','2026-12-15 02:34:44.778','2026-12-15 05:30:16.933'),(27,5,40,'order:40:v8:ACCEPT_RESULT','ORDER_PROGRESS','工单 #40 第 1 轮维修已验收通过。','2026-12-15 05:30:16.432','2026-12-15 02:40:05.871','2026-12-15 05:30:16.432'),(28,4,33,'urge:33:998504','URGE','报修人催办工单 #33（当前状态：PROCESSING），请尽快处理。','2026-12-15 05:42:13.316','2026-12-15 04:01:32.673','2026-12-15 05:42:13.316'),(29,4,41,'order:41:v5:REQUEST_REWORK','ORDER_PROGRESS','工单 #41 第 1 轮验收未通过，原因：M4-TEST-R7-20261215040136','2026-12-15 04:01:37.619','2026-12-15 04:01:37.055','2026-12-15 04:01:37.619'),(30,5,41,'order:41:v10:ACCEPT_RESULT','ORDER_PROGRESS','工单 #41 第 2 轮维修已验收通过。','2026-12-15 05:30:15.389','2026-12-15 04:01:37.344','2026-12-15 05:30:15.389'),(31,5,42,'order:42:v5:REQUEST_REWORK','ORDER_PROGRESS','工单 #42 第 1 轮验收未通过，原因：还是存在问题','2026-12-15 05:44:28.103','2026-12-15 05:32:54.053','2026-12-15 05:44:28.103'),(32,4,42,'order:42:v10:ACCEPT_RESULT','ORDER_PROGRESS','工单 #42 第 2 轮维修已验收通过。','2026-12-15 06:49:56.730','2026-12-15 05:51:55.539','2026-12-15 06:49:56.730'),(33,6,43,'urge:43:998508','URGE','报修人催办工单 #43（当前状态：PENDING_REVIEW），请尽快处理。','2026-12-15 06:10:55.951','2026-12-15 06:09:58.296','2026-12-15 06:10:55.951'),(34,5,43,'order:43:v5:ACCEPT_RESULT','ORDER_PROGRESS','工单 #43 第 1 轮维修已验收通过。','2026-12-15 06:50:30.791','2026-12-15 06:16:39.976','2026-12-15 06:50:30.791'),(35,4,36,'urge:36:998509','URGE','报修人催办工单 #36（当前状态：ASSIGNED），请尽快处理。','2026-12-15 06:51:39.890','2026-12-15 06:51:20.128','2026-12-15 06:51:39.890');
/*!40000 ALTER TABLE `notification` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `operation_log`
--

DROP TABLE IF EXISTS `operation_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `operation_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `actor_user_id` bigint DEFAULT NULL COMMENT '操作人用户ID（匿名登录或系统定时任务可空）',
  `action` varchar(64) NOT NULL COMMENT '操作动作标识（如 ORDER_ACCEPT / INVENTORY_OUTBOUND）',
  `target_type` varchar(32) NOT NULL COMMENT '目标资源类型（如 REPAIR_ORDER / MATERIAL_REQUEST / SLA_RULE）',
  `target_id` varchar(64) DEFAULT NULL COMMENT '目标资源ID（待 G1 确认是否统一 BIGINT）',
  `outcome` varchar(24) NOT NULL COMMENT '执行结果：SUCCESS / FAILED / ROLLED_BACK',
  `duration_ms` bigint NOT NULL COMMENT '方法执行耗时（毫秒）',
  `trace_id` varchar(64) NOT NULL COMMENT '链路追踪ID（与错误响应体 traceId 对齐）',
  `error_type` varchar(128) DEFAULT NULL COMMENT '异常类名或错误码（成功时为NULL）',
  `summary` varchar(1000) DEFAULT NULL COMMENT '脱敏后的参数/结果摘要（严禁含密钥、Token与个人隐私）',
  `occurred_at` datetime(3) NOT NULL COMMENT '操作发生时间（UTC）',
  PRIMARY KEY (`id`),
  KEY `idx_oplog_actor_occurred` (`actor_user_id`,`occurred_at`),
  KEY `idx_oplog_trace` (`trace_id`),
  KEY `idx_oplog_action_occurred` (`action`,`occurred_at`),
  CONSTRAINT `chk_oplog_duration` CHECK ((`duration_ms` >= 0))
) ENGINE=InnoDB AUTO_INCREMENT=332 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-Spring AOP操作审计日志表（仅追加）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `operation_log`
--

LOCK TABLES `operation_log` WRITE;
/*!40000 ALTER TABLE `operation_log` DISABLE KEYS */;
INSERT INTO `operation_log` VALUES (1,1,'ORDER_INSPECTION','REPAIR_ORDER','1024','ROLLED_BACK',15,'8ff9f06aad064fe1af6ceb6019e40e07','BusinessException','[1024, expectedVersion=3, passed=true, hasReason=false, Actor(unlisted)]','2026-12-10 17:00:44.725'),(2,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',466,'1c091940-a652-4d73-add4-ee20c9309f28',NULL,NULL,'2026-12-14 02:43:42.723'),(3,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',386,'2900055b-cabb-418a-b4bb-72d14a03282a',NULL,NULL,'2026-12-14 02:57:14.915'),(4,1,'ORDER_TRANSITION','REPAIR_ORDER','9','SUCCESS',40,'35fa61ec50194a75a8d88572a9de5a5c',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-14 02:57:34.689'),(5,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',11,'c3bf97becef9412b94b6aae9379167a7',NULL,'[]','2026-12-14 03:03:53.974'),(6,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',144,'d9319222-b99e-42d9-b7bf-e24dbb750e73',NULL,NULL,'2026-12-14 03:04:00.126'),(7,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',432,'ca65f642-8bf5-41a7-9fa4-f5bead080c6e',NULL,NULL,'2026-12-14 03:06:32.819'),(8,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',11,'f14d64bc868f4ce7a509b42dac5215f5',NULL,'[]','2026-12-14 03:13:00.524'),(9,14,'AUTH_REGISTER','SYS_USER','14','SUCCESS',193,'999c56ea-8fd9-4312-a1a5-95d37b10f63f',NULL,NULL,'2026-12-14 03:13:52.607'),(10,14,'AUTH_LOGIN','SYS_USER','14','SUCCESS',132,'e2ba00aa-5fb7-4828-acc2-c68375f326e6',NULL,NULL,'2026-12-14 03:14:00.076'),(11,14,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'5ea7e8ef68254eb2a3d953af9b770524',NULL,'[]','2026-12-14 03:14:27.790'),(12,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',137,'a81caa1c-01be-4986-a127-1d96d63b194b',NULL,NULL,'2026-12-14 03:14:37.643'),(13,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',298,'a3031372-7428-4dfe-8e67-bc4ab42577ff',NULL,NULL,'2026-12-14 04:11:33.030'),(14,3,'AUTH_LOGIN','SYS_USER','3','SUCCESS',67,'8d75d2c8-25fd-49dd-b888-2264d9a96faa',NULL,NULL,'2026-12-14 04:11:37.552'),(15,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',64,'8d3baa90-7a40-484f-b135-f9433f8016ce',NULL,NULL,'2026-12-14 04:11:39.731'),(16,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',77,'57d08688-50f1-4ee4-9018-5715904996ed',NULL,NULL,'2026-12-14 04:11:42.755'),(17,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',88,'cbce7164-2a33-4770-aa97-8e7a134c8891',NULL,NULL,'2026-12-14 04:11:45.556'),(18,NULL,'AUTH_LOGIN','SYS_USER',NULL,'FAILED',0,'6f3b8479-1e77-4ae1-b601-27f0b10abf04','BusinessException',NULL,'2026-12-14 04:11:50.994'),(19,NULL,'AUTH_LOGIN','SYS_USER',NULL,'FAILED',0,'0db754ec-66d0-4a5e-b710-44318911ca34','BusinessException',NULL,'2026-12-14 04:11:53.978'),(20,2,'ORDER_TRANSITION','REPAIR_ORDER','31','SUCCESS',18,'5f34db78cf7144d89e687e196abd9160',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-14 04:13:10.581'),(21,2,'ORDER_INSPECTION','REPAIR_ORDER','31','SUCCESS',112,'6f60868951c649a5a66aa4871ad6d4d5',NULL,'[31, expectedVersion=4, passed=false, hasReason=true, Actor(unlisted)]','2026-12-14 04:13:10.665'),(22,2,'ORDER_EVALUATE','REPAIR_ORDER','32','SUCCESS',10,'5f3dabd076f64a468e2ca1f9a1cfbdd8',NULL,'[32, speed=4, attitude=4, quality=4, Actor(unlisted)]','2026-12-14 04:13:12.539'),(23,2,'ORDER_EVALUATE','REPAIR_ORDER','32','ROLLED_BACK',268,'19b2bb146c7b401992bec7e036cee0eb','BusinessException','[32, speed=4, attitude=4, quality=4, Actor(unlisted)]','2026-12-14 04:13:13.664'),(24,2,'ORDER_URGE','REPAIR_ORDER','33','SUCCESS',12,'ef83d70485f5433b8eaefcd132c486af',NULL,'[33, Actor(unlisted)]','2026-12-14 04:13:15.591'),(25,2,'ORDER_URGE','REPAIR_ORDER','33','FAILED',3,'8c536488e79b4ed9bf21459ac2e8c181','BusinessException','[33, Actor(unlisted)]','2026-12-14 04:13:16.145'),(26,2,'ORDER_TRANSITION','REPAIR_ORDER','30','SUCCESS',9,'143c916e576549ed92435d6f3819201a',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-14 04:14:19.992'),(27,2,'ORDER_INSPECTION','REPAIR_ORDER','30','SUCCESS',28,'1655cb37a9554557a63c275160605615',NULL,'[30, expectedVersion=4, passed=true, hasReason=true, Actor(unlisted)]','2026-12-14 04:14:20.006'),(28,7,'AUTH_LOGIN','SYS_USER','7','SUCCESS',68,'2a9063fa-e111-403b-8f58-d1bb7e3a584f',NULL,NULL,'2026-12-14 04:15:31.961'),(29,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',65,'f1c7daee-1cc2-4f7f-9a09-e89b66c7dec7',NULL,NULL,'2026-12-14 04:15:35.760'),(30,2,'ORDER_INSPECTION','REPAIR_ORDER','30','ROLLED_BACK',6,'264bcd4e73ae4514bc4cdebcc56983b2','BusinessException','[30, expectedVersion=4, passed=true, hasReason=true, Actor(unlisted)]','2026-12-14 04:15:40.839'),(31,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',77,'4ecf149f-e68f-4932-84c1-8894eb74beda',NULL,NULL,'2026-12-14 04:19:49.724'),(32,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',67,'03a929a8-1b1e-46ea-ae7e-968dec85b888',NULL,NULL,'2026-12-14 04:19:52.878'),(33,6,'ORDER_REDISPATCH_REWORK','REPAIR_ORDER','31','SUCCESS',50,'1a36b167b3ae4b4f85110da991cd9105',NULL,'[31, 5, null, Actor(unlisted)]','2026-12-14 04:23:26.963'),(34,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',282,'6c8ff516-e234-46a6-b466-2a1b4a9634fa',NULL,NULL,'2026-12-14 04:31:18.529'),(35,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',66,'713cb5bd-324c-4299-af03-f234867ab801',NULL,NULL,'2026-12-14 04:31:20.221'),(36,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',66,'fb43965f-96cb-44c1-91ce-1291fd9a9b60',NULL,NULL,'2026-12-14 04:31:21.590'),(37,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',574,'d51f27fb-f088-4897-8da7-541e5af6cf5d',NULL,NULL,'2026-12-14 10:30:14.721'),(38,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',448,'492bfaa0-1171-4924-a298-97a7869f0304',NULL,NULL,'2026-12-14 11:31:18.452'),(39,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',474,'84055c0e-b349-496f-bb30-3b25f0873efe',NULL,NULL,'2026-12-14 11:44:47.334'),(40,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',400,'df36465b-8a95-42f6-85a0-2da8c74a294a',NULL,NULL,'2026-12-14 13:04:33.955'),(41,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',20,'16c38c9ac0a64bd2a893357a7e3a44ed',NULL,'[]','2026-12-14 13:05:46.497'),(42,3,'AUTH_LOGIN','SYS_USER','3','SUCCESS',86,'c007ace7-406a-4170-80ab-94bb34c446f7',NULL,NULL,'2026-12-14 13:05:52.697'),(43,3,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',10,'c0078e959a5645a1a0126ff1cd12612e',NULL,'[]','2026-12-14 13:06:05.789'),(44,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',88,'22f3f637-03ea-4c46-bbae-2512a5c8a557',NULL,NULL,'2026-12-14 13:06:24.705'),(45,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',11,'c26702aa3e4b45ffa1cede3c6ca0d261',NULL,'[]','2026-12-14 13:07:34.359'),(46,NULL,'AUTH_LOGIN','SYS_USER',NULL,'FAILED',11,'bad2118f-e61c-44b2-9b32-f9c9f49e8314','HTTP_401',NULL,'2026-12-14 13:07:40.402'),(47,NULL,'AUTH_LOGIN','SYS_USER',NULL,'FAILED',5,'9ac167ad-97f3-419a-ab1b-2d1a26497baa','HTTP_401',NULL,'2026-12-14 13:07:46.669'),(48,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',139,'08cb6ee9-6c7c-4901-9c8c-3f18e8b6102d',NULL,NULL,'2026-12-14 13:07:57.503'),(49,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',10,'23c9203f07b7489788c926fdf9599ada',NULL,'[]','2026-12-14 13:11:45.661'),(50,3,'AUTH_LOGIN','SYS_USER','3','SUCCESS',145,'1487aab3-e453-48db-a41e-2285501987b8',NULL,NULL,'2026-12-14 13:11:49.203'),(51,3,'ORDER_CREATE','REPAIR_ORDER',NULL,'SUCCESS',17,'06b1242e596e42a69af84fde8d1fc22a',NULL,'[CreateOrderDTO(unlisted), Actor(unlisted)]','2026-12-14 13:12:34.786'),(52,3,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'900870b01b134cc8a8429c06140891f5',NULL,'[]','2026-12-14 13:12:44.165'),(53,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',143,'c7f4b678-1c09-4041-97c8-1063bf6e6a9a',NULL,NULL,'2026-12-14 13:12:46.938'),(54,1,'ORDER_TRANSITION','REPAIR_ORDER','38','SUCCESS',40,'7051027c5ca243e1946c6e58aeb6dc39',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-14 13:13:11.654'),(55,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',25,'d840a2ae6f654077ad755aef3efb0b5e',NULL,'[38, 1, Actor(unlisted)]','2026-12-14 13:13:36.959'),(56,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',13,'764f96dc76d141ee8be42c092606b3d2',NULL,'[38, 1, Actor(unlisted)]','2026-12-14 13:13:43.910'),(57,1,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',21,'86acdef825894bd7a92ee6a80dab4c6c',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-14 13:13:43.916'),(58,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'bc4f65dcb8a943ffab855ed24cd3e853',NULL,'[]','2026-12-14 13:14:21.952'),(59,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',157,'8ed1f39b-49e6-48ce-b120-ff5a77be76e9',NULL,NULL,'2026-12-14 13:14:51.120'),(60,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',15,'927a9a483d1d421384c75bce4a81b980',NULL,'[38, 1, Actor(unlisted)]','2026-12-14 13:15:02.604'),(61,1,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',23,'fb6d068ca38e45dd99591b9ea9c650c6',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-14 13:15:02.609'),(62,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',80,'f9b14bf4-5a27-4c97-9f28-cb2fbd25b59c',NULL,NULL,'2026-12-14 13:15:53.141'),(63,1,'WORKER_BASE_LOCATION_CHANGE','WORKER_PROFILE','4','SUCCESS',11,'94b01b60ace04a9586faa1103acfc577',NULL,'[4, WorkerBaseLocationChange(unlisted), Actor(unlisted)]','2026-12-14 13:16:29.449'),(64,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',9,'807784158c5c4568aadbec25e641ed2e',NULL,'[38, 1, Actor(unlisted)]','2026-12-14 13:17:06.231'),(65,1,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',14,'018184c3a4724f3d8ee9148a0482b51b',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-14 13:17:06.233'),(66,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',13,'8b541a4cb59b4f88b2e0f67e5b99324e',NULL,'[]','2026-12-14 13:17:15.031'),(67,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',136,'02701a64-6410-47e7-87ff-68acde737916',NULL,NULL,'2026-12-14 13:17:18.402'),(68,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'6f109198505e4c61b103517008ba761f',NULL,'[]','2026-12-14 13:17:43.848'),(69,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',127,'889fa041-4cc7-4cff-8ccc-6bb8f4467a38',NULL,NULL,'2026-12-14 13:18:45.421'),(70,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',8,'efc546d3647344958f6076e2fedec240',NULL,'[38, 1, Actor(unlisted)]','2026-12-14 13:19:41.704'),(71,1,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',12,'81bd7ef4c9ba4ab8a5be4d50139f28b5',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-14 13:19:41.706'),(72,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',8,'2d51dcc55fce4368b660eb4bcbab5a68',NULL,'[38, 1, Actor(unlisted)]','2026-12-14 13:19:48.693'),(73,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','9','SUCCESS',22,'df3fed418c944bb3810e0305c50bd79e',NULL,'[9, 1, Actor(unlisted)]','2026-12-14 13:19:48.722'),(74,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','36','SUCCESS',15,'e4018b3500294c58ba0fff050c5bb98b',NULL,'[36, 1, Actor(unlisted)]','2026-12-14 13:19:48.741'),(75,1,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','7','SUCCESS',6,'12a783fc6162498da1b2d2b1cedf20f6',NULL,'[7, 1, Actor(unlisted)]','2026-12-14 13:19:48.743'),(76,1,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',71,'344e8edb58cb4507813b33faf958ae74',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-14 13:19:48.754'),(77,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',7,'e1ebb91c52dd4ebabdaa109e18ad772b',NULL,'[]','2026-12-14 13:23:43.941'),(78,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',140,'d7e1ed2a-b0f0-4be5-94e2-8f9a9b85f4ed',NULL,NULL,'2026-12-14 13:23:45.422'),(79,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',465,'c0f2164d-fb49-4d90-b9c8-9e37feda6a99',NULL,NULL,'2026-12-14 13:34:10.569'),(80,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',399,'12353118-d4cc-4198-b46e-a699f7d28135',NULL,NULL,'2026-12-15 02:25:18.393'),(81,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',98,'60114dc2-0b97-4e25-9264-e786a1d68339',NULL,NULL,'2026-12-15 02:25:22.871'),(82,3,'AUTH_LOGIN','SYS_USER','3','SUCCESS',81,'2e9c1c85-ed98-4cee-8395-37de1c97b0e0',NULL,NULL,'2026-12-15 02:25:28.937'),(83,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',185,'bdd8ae45-ca84-480b-8e56-abaf82d5891e',NULL,NULL,'2026-12-15 02:25:29.542'),(84,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',75,'164738d6-39c3-4322-a200-eb16fd2b6ba5',NULL,NULL,'2026-12-15 02:26:20.496'),(85,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',90,'3225699a-7ff9-494a-bee9-641add3198e8',NULL,NULL,'2026-12-15 02:26:21.018'),(86,7,'AUTH_LOGIN','SYS_USER','7','SUCCESS',84,'1278562c-a771-4180-b661-afe97ebd12c3',NULL,NULL,'2026-12-15 02:26:23.305'),(87,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',95,'8be8536f-f8ce-468b-9d2f-d2449ec94769',NULL,NULL,'2026-12-15 02:30:31.126'),(88,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',144,'1756bd24-3a6f-4718-aae0-64228142a6a2',NULL,NULL,'2026-12-15 02:30:31.892'),(89,3,'AUTH_LOGIN','SYS_USER','3','SUCCESS',129,'2fa9d20d-eddd-469e-a4f1-428a4ff235ca',NULL,NULL,'2026-12-15 02:30:32.509'),(90,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',87,'a06a251b-1284-48e2-8525-edec7b0ae364',NULL,NULL,'2026-12-15 02:30:33.003'),(91,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',72,'2360b2c8-f8fe-4c3b-9a36-fe2e650eee9b',NULL,NULL,'2026-12-15 02:31:33.550'),(92,2,'ORDER_URGE','REPAIR_ORDER','33','SUCCESS',10,'5d03df874bb94b25a3d89f1ade684c2f',NULL,'[33, Actor(unlisted)]','2026-12-15 02:31:33.782'),(93,2,'ORDER_URGE','REPAIR_ORDER','33','FAILED',2,'f942cca5922c471aaef6b8f6d6f30fc9','BusinessException','[33, Actor(unlisted)]','2026-12-15 02:31:33.794'),(94,2,'FILE_UPLOAD','FILE_METADATA',NULL,'FAILED',41,'f3f326e2-5b5d-459f-bb8c-613bc169a5d9','BusinessException',NULL,'2026-12-15 02:31:35.309'),(95,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',73,'42bc1001-57bb-472b-a28b-646eb57c7b5f',NULL,NULL,'2026-12-15 02:33:40.018'),(96,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',80,'dfe4240f-0fd3-4321-a2dd-a7ad52b3fb62',NULL,NULL,'2026-12-15 02:33:40.761'),(97,3,'AUTH_LOGIN','SYS_USER','3','SUCCESS',71,'e2f0a0d1-4e94-4c89-bf53-6426e5e044aa',NULL,NULL,'2026-12-15 02:33:41.250'),(98,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',68,'56c24461-7680-4a24-bc13-fa5a5f6809e5',NULL,NULL,'2026-12-15 02:33:41.876'),(99,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',71,'f510eeba-7471-4e82-b139-a2646afa9852',NULL,NULL,'2026-12-15 02:34:42.470'),(100,2,'ORDER_URGE','REPAIR_ORDER','33','FAILED',3,'0c99e1d6da3944c6a067d1546d0927c0','BusinessException','[33, Actor(unlisted)]','2026-12-15 02:34:42.694'),(101,2,'ORDER_URGE','REPAIR_ORDER','33','FAILED',3,'5d1fc06ddb2b40588d64283678831f4c','BusinessException','[33, Actor(unlisted)]','2026-12-15 02:34:42.706'),(102,2,'FILE_UPLOAD','FILE_METADATA','1','SUCCESS',87,'aa7c4568-33bc-4e9c-9da8-ff1095d85c8f',NULL,NULL,'2026-12-15 02:34:44.255'),(103,2,'ORDER_CREATE','REPAIR_ORDER',NULL,'SUCCESS',14,'aaf585b8ec81485dacd560b80121271d',NULL,'[CreateOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.293'),(104,1,'ORDER_TRANSITION','REPAIR_ORDER','39','SUCCESS',13,'d045ea5365144ff38f54713b22650ce2',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.329'),(105,1,'ORDER_MANUAL_DISPATCH','REPAIR_ORDER','39','SUCCESS',32,'69bd438f88ec4d4892d7efc932a8574f',NULL,'[39, 1, 4, Actor(unlisted)]','2026-12-15 02:34:44.380'),(106,4,'ORDER_TRANSITION','REPAIR_ORDER','39','SUCCESS',5,'86e93330aec348c6b1e65b991c079890',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.416'),(107,4,'REPAIR_ACCEPT','REPAIR_ORDER','39','SUCCESS',30,'ac294fc6e5ae4f618f0a4d0f00e4338b',NULL,'[39, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.437'),(108,4,'FILE_UPLOAD','FILE_METADATA','2','SUCCESS',11,'dbb16ad1-454d-432b-a3b8-698cbc978888',NULL,NULL,'2026-12-15 02:34:44.470'),(109,4,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','39','SUCCESS',6,'ce3115b2d57c4900a56844b9e4fd280e',NULL,'[39, 2, 1, REPAIR_BEFORE, Actor(unlisted)]','2026-12-15 02:34:44.488'),(110,4,'REPAIR_PROGRESS','REPAIR_ORDER','39','SUCCESS',14,'2d348fc1de7e4f78b7e76480dbe5aca1',NULL,'[39, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.488'),(111,4,'FILE_UPLOAD','FILE_METADATA','3','SUCCESS',10,'183f28eb-1c48-4455-be17-04234ffb4c5a',NULL,NULL,'2026-12-15 02:34:44.523'),(112,4,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','39','SUCCESS',8,'d2baac9dc3024c968a252e91a545ba5a',NULL,'[39, 3, 1, REPAIR_AFTER, Actor(unlisted)]','2026-12-15 02:34:44.554'),(113,4,'ORDER_TRANSITION','REPAIR_ORDER','39','SUCCESS',4,'afe93cc9f1ef4aef8f517d573f186ed4',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.554'),(114,4,'REPAIR_COMPLETE','REPAIR_ORDER','39','SUCCESS',23,'9b259a590db34a42a2fcbfabdd76848d',NULL,'[39, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.567'),(115,2,'ORDER_INSPECTION','REPAIR_ORDER','39','ROLLED_BACK',3,'0660a748e2ac435f9f65794ac19d9517','BusinessException','[39, expectedVersion=4, passed=false, hasReason=false, Actor(unlisted)]','2026-12-15 02:34:44.589'),(116,2,'ORDER_TRANSITION','REPAIR_ORDER','39','SUCCESS',4,'ea64c5fec22d4b03bfab3c285a0d449f',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.608'),(117,2,'ORDER_INSPECTION','REPAIR_ORDER','39','SUCCESS',22,'6429d7dbaee84b2094f3ed2e577fc143',NULL,'[39, expectedVersion=4, passed=false, hasReason=true, Actor(unlisted)]','2026-12-15 02:34:44.622'),(118,1,'ORDER_REDISPATCH_REWORK','REPAIR_ORDER','39','SUCCESS',30,'b3c620e567684d4a92e8046caa7a2240',NULL,'[39, 5, M4-TEST-FINAL-20261215023442-REWORK, Actor(unlisted)]','2026-12-15 02:34:44.664'),(119,5,'ORDER_TRANSITION','REPAIR_ORDER','39','SUCCESS',13,'f13f5b8a2c234b6c944aa239fddcbccb',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.707'),(120,5,'REPAIR_ACCEPT','REPAIR_ORDER','39','SUCCESS',21,'88f4b45cf4624341ad8d6ff01e87aff2',NULL,'[39, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.714'),(121,5,'REPAIR_PROGRESS','REPAIR_ORDER','39','SUCCESS',3,'57104bc09809481b8753fe8c0cdb6af0',NULL,'[39, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.731'),(122,5,'ORDER_TRANSITION','REPAIR_ORDER','39','SUCCESS',4,'8d99c3738a744f279aab7e9dd63cea27',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.749'),(123,5,'REPAIR_COMPLETE','REPAIR_ORDER','39','SUCCESS',10,'62c4948e230c431dba220c775ef89b2e',NULL,'[39, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.749'),(124,2,'ORDER_TRANSITION','REPAIR_ORDER','39','SUCCESS',3,'0ec33a1e3dd24e4d8c0d211453e2a3ef',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:34:44.776'),(125,2,'ORDER_INSPECTION','REPAIR_ORDER','39','ROLLED_BACK',9,'f2d0836dbea7489ba6d5d77e7ea89f2a','BusinessException','[39, expectedVersion=9, passed=true, hasReason=false, Actor(unlisted)]','2026-12-15 02:34:44.778'),(126,2,'ORDER_INSPECTION','REPAIR_ORDER','39','SUCCESS',13,'4975e81ad2e64f1386e3e509542fae00',NULL,'[39, expectedVersion=9, passed=true, hasReason=false, Actor(unlisted)]','2026-12-15 02:34:44.778'),(127,2,'ORDER_EVALUATE','REPAIR_ORDER','39','SUCCESS',10,'79f61dceaeb349f0941d918ef1bdccbc',NULL,'[39, speed=4, attitude=5, quality=5, Actor(unlisted)]','2026-12-15 02:34:44.832'),(128,2,'ORDER_EVALUATE','REPAIR_ORDER','39','ROLLED_BACK',133,'6593e40c4505406c81e0e210d6b7dfc7','BusinessException','[39, speed=4, attitude=5, quality=5, Actor(unlisted)]','2026-12-15 02:34:44.975'),(129,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',63,'5c6530c6-f1a9-4043-a9b9-2a8b5989dd39',NULL,NULL,'2026-12-15 02:34:45.548'),(130,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',78,'af50b33d-8882-4af9-b6c0-f01d0f5befd8',NULL,NULL,'2026-12-15 02:39:01.211'),(131,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',82,'20544439-4408-4b08-ab46-9e9a64b843bc',NULL,NULL,'2026-12-15 02:39:02.006'),(132,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',69,'244a005e-95c5-4f92-8902-fc8362750c3d',NULL,NULL,'2026-12-15 02:39:04.812'),(133,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',69,'128227ec-e62d-4ad7-a000-4a1315817e88',NULL,NULL,'2026-12-15 02:40:03.641'),(134,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',82,'904651af-0338-4b33-a3d7-ff55ba2eb8fc',NULL,NULL,'2026-12-15 02:40:04.089'),(135,7,'AUTH_LOGIN','SYS_USER','7','SUCCESS',93,'bfb82e24-49c6-44a6-a330-34e7d56cd7f1',NULL,NULL,'2026-12-15 02:40:04.686'),(136,1,'MATERIAL_CREATE','MATERIAL',NULL,'SUCCESS',18,'46d7aaabbec544b1ab412a88936f97b5',NULL,'[MaterialCreateDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.083'),(137,1,'STOCK_INBOUND','MATERIAL','9','SUCCESS',12,'6cc81a7b6dcc402f80c6dbfc5736a228',NULL,'[InboundDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.114'),(138,2,'ORDER_CREATE','REPAIR_ORDER',NULL,'SUCCESS',6,'bb556983e4c64d5383a26124c247d4fc',NULL,'[CreateOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.134'),(139,1,'ORDER_TRANSITION','REPAIR_ORDER','40','SUCCESS',12,'4c28751b256b4d9f94b22b7ac2a7035e',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.166'),(140,1,'ORDER_MANUAL_DISPATCH','REPAIR_ORDER','40','SUCCESS',105,'587456da1b6d4971bde60d99fd1ba2ff',NULL,'[40, 1, 4, Actor(unlisted)]','2026-12-15 02:40:05.295'),(141,4,'ORDER_TRANSITION','REPAIR_ORDER','40','SUCCESS',7,'dd3bdc7e63ab41bfb33c35a05760e379',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.356'),(142,4,'REPAIR_ACCEPT','REPAIR_ORDER','40','SUCCESS',126,'6d7208b2137b4b6a85f7a9be037436d3',NULL,'[40, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.474'),(143,4,'REPAIR_PROGRESS','REPAIR_ORDER','40','SUCCESS',5,'3c91d5a84d7a4ae784738aef345a7753',NULL,'[40, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.492'),(144,4,'MATERIAL_REQUEST_CREATE','MATERIAL_REQUEST',NULL,'SUCCESS',16,'640268e346a64815aa995f84daf3f1e7',NULL,'[MaterialRequestCreateDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.599'),(145,1,'ORDER_TRANSFER','REPAIR_ORDER','40','FAILED',3,'e92ed165bb6e4d06abdce4da568bbc9b','BusinessException','[40, 3, 5, Actor(unlisted)]','2026-12-15 02:40:05.624'),(146,4,'REPAIR_COMPLETE','REPAIR_ORDER','40','ROLLED_BACK',3,'beea18a3fdf84940b62b54d041ed55a5','BusinessException','[40, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.642'),(147,1,'MATERIAL_REQUEST_REVIEW','MATERIAL_REQUEST','3','SUCCESS',8,'58d408e2c3ce40349ea86b222a5207d5',NULL,'[3, MaterialRequestReviewDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.681'),(148,1,'MATERIAL_REQUEST_OUTBOUND','MATERIAL_REQUEST','3','SUCCESS',13,'b349c83c18874231a9bccac0dcf42abc',NULL,'[3, Actor(unlisted)]','2026-12-15 02:40:05.703'),(149,4,'MATERIAL_REQUEST_RETURN','MATERIAL_REQUEST','3','SUCCESS',8,'f668045556c844e38002ca191bbf5047',NULL,'[3, MaterialReturnDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.727'),(150,1,'ORDER_TRANSFER','REPAIR_ORDER','40','SUCCESS',22,'d9f329a92552406d8645af9c6abdc52c',NULL,'[40, 3, 5, Actor(unlisted)]','2026-12-15 02:40:05.759'),(151,5,'ORDER_TRANSITION','REPAIR_ORDER','40','SUCCESS',6,'3756e06a58ef4ccf9527a9831609351e',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.786'),(152,5,'REPAIR_ACCEPT','REPAIR_ORDER','40','SUCCESS',16,'c9b9dcc2d013433398c48157d4f1bbbc',NULL,'[40, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.792'),(153,5,'REPAIR_PROGRESS','REPAIR_ORDER','40','SUCCESS',4,'0df355216b834db48c3da23648af6a0d',NULL,'[40, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.811'),(154,5,'ORDER_TRANSITION','REPAIR_ORDER','40','SUCCESS',6,'f7a4b37b054a4f7c8650b60d39473327',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.834'),(155,5,'REPAIR_COMPLETE','REPAIR_ORDER','40','SUCCESS',15,'69c941fd3a804496a0c32cb5f6798496',NULL,'[40, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.839'),(156,2,'ORDER_TRANSITION','REPAIR_ORDER','40','SUCCESS',5,'23518785506949a9a6f8a894cb0a9473',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 02:40:05.862'),(157,2,'ORDER_INSPECTION','REPAIR_ORDER','40','SUCCESS',18,'2386779312a54f0d96ff3dcaea6d54ef',NULL,'[40, expectedVersion=7, passed=true, hasReason=false, Actor(unlisted)]','2026-12-15 02:40:05.873'),(158,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',63,'ea5af09c-7d3f-4af9-ad8b-6c899b8f778b',NULL,NULL,'2026-12-15 02:40:06.198'),(159,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',89,'4910493a-a89f-420b-9e16-b4d508521a57',NULL,NULL,'2026-12-15 02:49:35.517'),(160,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',73,'a77f7d7f-3af4-4e94-9b19-2923f9401add',NULL,NULL,'2026-12-15 02:49:37.134'),(161,7,'AUTH_LOGIN','SYS_USER','7','SUCCESS',72,'a90b9c96-b1a9-4fd9-b788-8e6f0f699539',NULL,NULL,'2026-12-15 02:49:38.133'),(162,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',823,'a2dcfaae-2bd1-46a4-aba5-d71868966483',NULL,NULL,'2026-12-15 04:00:28.500'),(163,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',597,'d766da83-2930-4f73-92f8-5e14cad53d4f',NULL,NULL,'2026-12-15 04:00:32.366'),(164,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',544,'4b339731-4bf7-413e-b279-2917b7f7539b',NULL,NULL,'2026-12-15 04:00:35.539'),(165,3,'AUTH_LOGIN','SYS_USER','3','SUCCESS',769,'05a8b6a2-5f03-4ef9-b4ba-64fdd1af7ad1',NULL,NULL,'2026-12-15 04:00:37.490'),(166,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',158,'bb4de507-69f2-4eb6-9973-52368f88c4cb',NULL,NULL,'2026-12-15 04:01:29.246'),(167,6,'SLA_RULE_PUBLISH','SLA_RULE','NORMAL','ROLLED_BACK',81,'127f04ed522648efadf3080d975011c7','BusinessException','[priority=NORMAL, acceptMinutes=240, repairMinutes=2880, Actor(unlisted)]','2026-12-15 04:01:29.789'),(168,7,'AUTH_LOGIN','SYS_USER','7','SUCCESS',491,'5015c009-aa58-401b-9370-6c5a9cb44bf1',NULL,NULL,'2026-12-15 04:01:30.904'),(169,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',356,'e772db54-61eb-497d-918a-f6caef87a36c',NULL,NULL,'2026-12-15 04:01:32.241'),(170,2,'ORDER_URGE','REPAIR_ORDER','33','SUCCESS',16,'e41ff4059bf14df3aa9e4722762d4a1b',NULL,'[33, Actor(unlisted)]','2026-12-15 04:01:32.678'),(171,2,'ORDER_URGE','REPAIR_ORDER','33','FAILED',5,'828305289db2470a873244fe51776759','BusinessException','[33, Actor(unlisted)]','2026-12-15 04:01:32.697'),(172,2,'FILE_UPLOAD','FILE_METADATA','4','SUCCESS',194,'1c9c275f-802a-4e48-976a-f6d33aebf2bd',NULL,NULL,'2026-12-15 04:01:36.367'),(173,2,'ORDER_CREATE','REPAIR_ORDER',NULL,'SUCCESS',28,'48a700a8dfdd4561a9687e203e204ba6',NULL,'[CreateOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 04:01:36.456'),(174,1,'ORDER_TRANSITION','REPAIR_ORDER','41','SUCCESS',13,'6c511cb925914639943aeab4da637ee1',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 04:01:36.501'),(175,1,'ORDER_MANUAL_DISPATCH','REPAIR_ORDER','41','SUCCESS',29,'d5cce284c59d4a39a9b7cf539f35e3af',NULL,'[41, 1, 4, Actor(unlisted)]','2026-12-15 04:01:36.558'),(176,4,'ORDER_TRANSITION','REPAIR_ORDER','41','SUCCESS',8,'ab408dab6a9c4558a58c4d37760c7d7f',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 04:01:36.605'),(177,4,'REPAIR_ACCEPT','REPAIR_ORDER','41','SUCCESS',25,'06709c032c8f4621afd30c09a120c691',NULL,'[41, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 04:01:36.617'),(178,4,'FILE_UPLOAD','FILE_METADATA','5','SUCCESS',24,'2f6855fe-4b3a-4226-bd69-531a93d084c7',NULL,NULL,'2026-12-15 04:01:36.670'),(179,4,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','41','SUCCESS',12,'a9b8c97345724aa6aa39ae90060cf481',NULL,'[41, 5, 1, REPAIR_BEFORE, Actor(unlisted)]','2026-12-15 04:01:36.712'),(180,4,'REPAIR_PROGRESS','REPAIR_ORDER','41','SUCCESS',24,'bafc88a06fde4968b4adb4fb03c75b90',NULL,'[41, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 04:01:36.717'),(181,4,'FILE_UPLOAD','FILE_METADATA','6','SUCCESS',98,'283f0ed1-8156-434c-878f-a7e5e6131323',NULL,NULL,'2026-12-15 04:01:36.831'),(182,4,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','41','SUCCESS',13,'d273775adfb943aa86e415de629eb8ca',NULL,'[41, 6, 1, REPAIR_AFTER, Actor(unlisted)]','2026-12-15 04:01:36.918'),(183,4,'ORDER_TRANSITION','REPAIR_ORDER','41','SUCCESS',8,'e64c6d7fb001428c9a1aa8e8d532e3c0',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 04:01:36.928'),(184,4,'REPAIR_COMPLETE','REPAIR_ORDER','41','SUCCESS',35,'58dd079898b540c98e4f69d67135a164',NULL,'[41, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 04:01:36.936'),(185,2,'ORDER_INSPECTION','REPAIR_ORDER','41','ROLLED_BACK',4,'e7e506d3e5d8455097e0910d6482fa4c','BusinessException','[41, expectedVersion=4, passed=false, hasReason=false, Actor(unlisted)]','2026-12-15 04:01:36.985'),(186,2,'ORDER_TRANSITION','REPAIR_ORDER','41','SUCCESS',5,'573b44136d534ffd837c60e67d81a7db',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 04:01:37.016'),(187,2,'ORDER_INSPECTION','REPAIR_ORDER','41','SUCCESS',55,'ec3b6c1073844259819889836fb19553',NULL,'[41, expectedVersion=4, passed=false, hasReason=true, Actor(unlisted)]','2026-12-15 04:01:37.060'),(188,1,'ORDER_REDISPATCH_REWORK','REPAIR_ORDER','41','SUCCESS',55,'dcbd8ad2bbc4475c8faa2e4f05b1f3e3',NULL,'[41, 5, M4-TEST-R7-20261215040136-REWORK, Actor(unlisted)]','2026-12-15 04:01:37.143'),(189,5,'ORDER_TRANSITION','REPAIR_ORDER','41','SUCCESS',7,'6586077595304118a17c2c293be382c3',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 04:01:37.206'),(190,5,'REPAIR_ACCEPT','REPAIR_ORDER','41','SUCCESS',20,'36426619a224499bb4ea81e25a0d9545',NULL,'[41, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 04:01:37.216'),(191,5,'REPAIR_PROGRESS','REPAIR_ORDER','41','SUCCESS',6,'d7be1f590e6643059aac6aca6ae8ccb1',NULL,'[41, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 04:01:37.263'),(192,5,'ORDER_TRANSITION','REPAIR_ORDER','41','SUCCESS',5,'c196b672dc7e4adfba3d955abba5e171',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 04:01:37.293'),(193,5,'REPAIR_COMPLETE','REPAIR_ORDER','41','SUCCESS',14,'9415c90211344d00bad71374c413835f',NULL,'[41, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 04:01:37.300'),(194,2,'ORDER_TRANSITION','REPAIR_ORDER','41','SUCCESS',5,'f8529bef21b7488ea10a2d120182267a',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 04:01:37.334'),(195,2,'ORDER_INSPECTION','REPAIR_ORDER','41','ROLLED_BACK',16,'899669e300f24693ba5055ca52943856','BusinessException','[41, expectedVersion=9, passed=true, hasReason=false, Actor(unlisted)]','2026-12-15 04:01:37.342'),(196,2,'ORDER_INSPECTION','REPAIR_ORDER','41','SUCCESS',23,'41e92f1ff1204f9596ffc82cbb63969b',NULL,'[41, expectedVersion=9, passed=true, hasReason=false, Actor(unlisted)]','2026-12-15 04:01:37.349'),(197,2,'ORDER_EVALUATE','REPAIR_ORDER','41','SUCCESS',8,'0170272ebc0946b89baca3a28fa75b1e',NULL,'[41, speed=4, attitude=5, quality=5, Actor(unlisted)]','2026-12-15 04:01:37.401'),(198,2,'ORDER_EVALUATE','REPAIR_ORDER','41','ROLLED_BACK',178,'6142ccc5aa5d4cbbb58aabbb90a7d99a','BusinessException','[41, speed=4, attitude=5, quality=5, Actor(unlisted)]','2026-12-15 04:01:37.591'),(199,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',285,'430d676e-a5a3-4962-9a8c-1f2ce66ed6ab',NULL,NULL,'2026-12-15 04:01:38.257'),(200,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',269,'d231095b-5760-4064-a373-d528e906ec58',NULL,NULL,'2026-12-15 04:02:00.509'),(201,NULL,'AUTH_LOGIN','SYS_USER',NULL,'FAILED',0,'66b39124-0557-42b7-b547-f8e28c8b9fe9','BusinessException',NULL,'2026-12-15 04:02:03.573'),(202,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',153,'522061cb-5520-49ae-80b8-500b5c8fc05c',NULL,NULL,'2026-12-15 04:05:46.818'),(203,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',205,'68ffd521-3035-4665-a01a-4fa95a8f557d',NULL,NULL,'2026-12-15 04:05:49.929'),(204,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',397,'22d15ca0-f1b9-450d-bcc4-093f7015ae7a',NULL,NULL,'2026-12-15 04:05:51.568'),(205,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',211,'b3bdc7be-9ee4-4ad1-a9a3-cca17b1f6b2c',NULL,NULL,'2026-12-15 04:05:55.515'),(206,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',529,'0fbd63f1-efba-4d84-a8f3-32d5b60a2b44',NULL,NULL,'2026-12-15 04:05:57.986'),(207,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',456,'5dc4cc19-955c-4ea6-a398-2dc488f56a42',NULL,NULL,'2026-12-15 05:03:11.846'),(208,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'82fe7b51a03c4b6b97fa216787df6494',NULL,'[]','2026-12-15 05:10:38.221'),(209,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',90,'2f4406cf-f6c8-4fba-b05b-8995190e9b9c',NULL,NULL,'2026-12-15 05:10:43.631'),(210,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',151,'7055f2fd-ecdc-45ed-a4c8-2c097b07a6b9',NULL,NULL,'2026-12-15 05:15:18.104'),(211,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',141,'5b4b7b32-2e95-47b5-8b83-b96b33384bb5',NULL,NULL,'2026-12-15 05:15:23.823'),(212,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',331,'88b1d74f-d9f5-4828-ab04-b48a78ec648d',NULL,NULL,'2026-12-15 05:22:24.849'),(213,2,'FILE_UPLOAD','FILE_METADATA','7','SUCCESS',110,'5eac69a5-ba9e-4810-ac48-999d9153b488',NULL,NULL,'2026-12-15 05:22:55.592'),(214,2,'ORDER_CREATE','REPAIR_ORDER',NULL,'SUCCESS',44,'fe53537dbae84905af5668f6c9b6934b',NULL,'[CreateOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 05:23:00.594'),(215,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',11,'4cea9dc855d1440986ec778808618439',NULL,'[]','2026-12-15 05:23:04.320'),(216,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',83,'7f9c866e-ff3a-4d18-a025-396606e26a7e',NULL,NULL,'2026-12-15 05:23:08.404'),(217,6,'ORDER_TRANSITION','REPAIR_ORDER','42','SUCCESS',34,'e8117d693ceb480d8e762e7807b3eb63',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 05:23:26.856'),(218,6,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','42','SUCCESS',29,'6e35ea27feaf464991476de35bf2239a',NULL,'[42, 1, Actor(unlisted)]','2026-12-15 05:23:46.385'),(219,6,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',35,'6328d68c25f543a4ba2dd8d52607dee1',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-15 05:23:46.389'),(220,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',7,'a231e49e308c42bda9cb1a685ea16119',NULL,'[]','2026-12-15 05:25:04.934'),(221,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',107,'c86cbfd6-e16c-4885-931d-0ed95c2da779',NULL,NULL,'2026-12-15 05:25:08.539'),(222,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',7,'008ccb3f0a304df48563853cee8f6efc',NULL,'[]','2026-12-15 05:29:46.364'),(223,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',101,'dee95858-9e0f-4997-99fe-9d7485485e4d',NULL,NULL,'2026-12-15 05:30:00.713'),(224,5,'ORDER_TRANSITION','REPAIR_ORDER','42','SUCCESS',12,'7032ea9e33874568828e6db2e992e119',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 05:30:09.439'),(225,5,'REPAIR_ACCEPT','REPAIR_ORDER','42','SUCCESS',108,'463a383580c94d2b956678918ac5a407',NULL,'[42, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 05:30:09.487'),(226,5,'FILE_UPLOAD','FILE_METADATA','8','SUCCESS',18,'570c505a-7633-4139-a6d0-24207ffa4bb6',NULL,NULL,'2026-12-15 05:30:56.366'),(227,5,'REPAIR_COMPLETE','REPAIR_ORDER','42','ROLLED_BACK',5,'9e87875530b34b5e81bab2b1462a161a','BusinessException','[42, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 05:31:03.633'),(228,5,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','42','SUCCESS',16,'0997359bf5394e41a0d38584e88c7259',NULL,'[42, 8, 1, REPAIR_BEFORE, Actor(unlisted)]','2026-12-15 05:31:23.693'),(229,5,'REPAIR_PROGRESS','REPAIR_ORDER','42','SUCCESS',29,'5f31d7db89924e23a7b43d6d548261b1',NULL,'[42, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 05:31:23.708'),(230,5,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','42','SUCCESS',10,'dee8908625f042f197b6b4064e75e557',NULL,'[42, 8, 1, REPAIR_AFTER, Actor(unlisted)]','2026-12-15 05:31:25.973'),(231,5,'ORDER_TRANSITION','REPAIR_ORDER','42','SUCCESS',8,'e5d729471714478ba5576f2f4031ac21',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 05:31:25.988'),(232,5,'REPAIR_COMPLETE','REPAIR_ORDER','42','SUCCESS',39,'d2dd5726e3b04ca4a345ca4935d055d3',NULL,'[42, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 05:31:25.991'),(233,5,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',7,'063afd06d0e4483ba77a76e8c40b4623',NULL,'[]','2026-12-15 05:31:37.930'),(234,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',109,'30e840ed-e451-4a59-a5a5-5e74bc5b157e',NULL,NULL,'2026-12-15 05:31:40.398'),(235,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'38d54f43bccf4d9c9e1043923380f790',NULL,'[]','2026-12-15 05:32:18.273'),(236,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',94,'bab9f2c4-7276-485e-8ac7-aa8a6615dd0e',NULL,NULL,'2026-12-15 05:32:21.046'),(237,2,'ORDER_TRANSITION','REPAIR_ORDER','42','SUCCESS',8,'64e6e2b692e44fa99a7b0155dc947c9b',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 05:32:54.025'),(238,2,'ORDER_INSPECTION','REPAIR_ORDER','42','SUCCESS',39,'a28e40af174b4c72b4a4060b482c2699',NULL,'[42, expectedVersion=4, passed=false, hasReason=true, Actor(unlisted)]','2026-12-15 05:32:54.056'),(239,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'3d12540b9bc54251b5b662de35daa8c1',NULL,'[]','2026-12-15 05:33:00.489'),(240,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',141,'2e031f3d-f521-4165-93d3-eb3f4d97da7e',NULL,NULL,'2026-12-15 05:33:04.664'),(241,6,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',12,'c67042bd19b046b5aaea9ae10ecdc2ef',NULL,'[38, 1, Actor(unlisted)]','2026-12-15 05:33:35.065'),(242,6,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',18,'e85b98b845ae489087e8801822503d66',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-15 05:33:35.074'),(243,6,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',13,'7a73c14db4364d87a938e23411ff1bf9',NULL,'[38, 1, Actor(unlisted)]','2026-12-15 05:33:41.738'),(244,6,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',19,'1f92a8a004414d4387cca078cae7728f',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-15 05:33:41.755'),(245,6,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',13,'799d2d87d2984e88b388f3f13f0579c7',NULL,'[38, 1, Actor(unlisted)]','2026-12-15 05:33:50.209'),(246,6,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',19,'f03b36b5e10b4764b80041cdce79020e',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-15 05:33:50.211'),(247,6,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','38','SUCCESS',16,'62bc58a4547f44009090cc58da7f9926',NULL,'[38, 1, Actor(unlisted)]','2026-12-15 05:34:03.074'),(248,6,'ORDER_REDISPATCH_REWORK','REPAIR_ORDER','42','SUCCESS',34,'4918970211814ec483132a6087be86db',NULL,'[42, 5, null, Actor(unlisted)]','2026-12-15 05:39:57.830'),(249,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'9b7234d1591d45f5b88e84dbbc30bafc',NULL,'[]','2026-12-15 05:41:35.596'),(250,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',139,'df1397db-dad2-462e-a83d-d37dd2508773',NULL,NULL,'2026-12-15 05:41:39.199'),(251,5,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'f67733bedb6c4fcabff72d7a40a21ede',NULL,'[]','2026-12-15 05:42:01.099'),(252,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',101,'f5f112fe-212c-4b3c-890b-69902d5d8460',NULL,NULL,'2026-12-15 05:42:04.008'),(253,4,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'391cd6cd4daf470ab9a911386e9fa8a6',NULL,'[]','2026-12-15 05:44:03.058'),(254,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',136,'13d2ac33-ef09-42af-b85a-30a863c1ec04',NULL,NULL,'2026-12-15 05:44:05.974'),(255,5,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',10,'572c64c6efb64cb7a5349f68bd3dc2e5',NULL,'[]','2026-12-15 05:46:35.442'),(256,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',104,'b86fe7cd-ff04-4953-9004-1bda8b9bc303',NULL,NULL,'2026-12-15 05:46:39.040'),(257,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',92,'9c68d7ba-12aa-4be6-902e-c6e62ec7f18a',NULL,NULL,'2026-12-15 05:46:50.658'),(258,4,'ORDER_TRANSITION','REPAIR_ORDER','42','SUCCESS',10,'b30b95370226478ca3538bc62151e948',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 05:49:34.123'),(259,4,'REPAIR_ACCEPT','REPAIR_ORDER','42','SUCCESS',23,'29c0966e7bf84c75b8f5626c85e69444',NULL,'[42, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 05:49:34.138'),(260,4,'FILE_UPLOAD','FILE_METADATA','9','SUCCESS',17,'5bc4f21b-4ebd-4384-9635-65c6f0623e7e',NULL,NULL,'2026-12-15 05:51:04.026'),(261,4,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','42','SUCCESS',11,'11f8a3bf5731424cbaab8a731971156c',NULL,'[42, 9, 2, REPAIR_BEFORE, Actor(unlisted)]','2026-12-15 05:51:05.626'),(262,4,'REPAIR_PROGRESS','REPAIR_ORDER','42','SUCCESS',22,'595970557118420498bc96883dff3f88',NULL,'[42, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 05:51:05.632'),(263,4,'ORDER_ATTACHMENT_BIND','REPAIR_ORDER','42','SUCCESS',9,'95380e1c273a48249e115b29c03e9655',NULL,'[42, 9, 2, REPAIR_AFTER, Actor(unlisted)]','2026-12-15 05:51:07.473'),(264,4,'ORDER_TRANSITION','REPAIR_ORDER','42','SUCCESS',8,'d51f4805648a47c68b88252d086a721e',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 05:51:07.483'),(265,4,'REPAIR_COMPLETE','REPAIR_ORDER','42','SUCCESS',33,'9841b54801284298be809498c1152d0c',NULL,'[42, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 05:51:07.493'),(266,4,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'959f30654422497a9aa1f801a6f8ff1d',NULL,'[]','2026-12-15 05:51:14.664'),(267,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',73,'49e93bf0-a670-44d5-8472-468de9496237',NULL,NULL,'2026-12-15 05:51:17.672'),(268,2,'ORDER_TRANSITION','REPAIR_ORDER','42','SUCCESS',7,'7c6a4ef2404d4bdfa277623b5cc708e7',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 05:51:55.530'),(269,2,'ORDER_INSPECTION','REPAIR_ORDER','42','SUCCESS',23,'542e9e56f4d44f27918395464f8f7678',NULL,'[42, expectedVersion=9, passed=true, hasReason=false, Actor(unlisted)]','2026-12-15 05:51:55.543'),(270,2,'ORDER_EVALUATE','REPAIR_ORDER','42','SUCCESS',9,'59800bdabf094425bd9fd2684360f304',NULL,'[42, speed=5, attitude=5, quality=5, Actor(unlisted)]','2026-12-15 05:52:13.989'),(271,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',10,'08c8494199fc46c5a7244a6dd38ce754',NULL,'[]','2026-12-15 05:52:21.108'),(272,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',136,'fcf3b57b-ac76-43c2-866d-5eadf1e50552',NULL,NULL,'2026-12-15 05:52:24.540'),(273,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',127,'a30a553d-d5ab-468f-b9c9-b4e4c607739e',NULL,NULL,'2026-12-15 06:07:45.792'),(274,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'ab85d5fed77c4881838961e94082c991',NULL,'[]','2026-12-15 06:08:43.453'),(275,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',122,'84eacd3f-3450-4847-b981-b059cc848fa8',NULL,NULL,'2026-12-15 06:08:57.779'),(276,2,'ORDER_CREATE','REPAIR_ORDER',NULL,'SUCCESS',12,'3434f156093d4bb4b4df4ab6361d3ec9',NULL,'[CreateOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 06:09:50.306'),(277,2,'ORDER_URGE','REPAIR_ORDER','43','SUCCESS',19,'13b4f9fb45604a8093cd15f3206cbecd',NULL,'[43, Actor(unlisted)]','2026-12-15 06:09:58.296'),(278,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'9aa00cacbedd485399060a5129fb9a97',NULL,'[]','2026-12-15 06:10:00.536'),(279,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',139,'ecbc9a69-b606-4856-895b-bcf6910ef3fd',NULL,NULL,'2026-12-15 06:10:05.975'),(280,6,'ORDER_TRANSITION','REPAIR_ORDER','43','SUCCESS',15,'a2b8880337d943ec812435318781d0fb',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 06:10:49.244'),(281,6,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','43','SUCCESS',20,'81efeb95bf98483ba4ebdf0286ddc3f3',NULL,'[43, 1, Actor(unlisted)]','2026-12-15 06:11:37.479'),(282,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'fc594047df844d4cbd50d93b85bb6029',NULL,'[]','2026-12-15 06:12:21.259'),(283,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',136,'e7dcb0b3-699a-452b-91c9-ef2c25830630',NULL,NULL,'2026-12-15 06:12:33.875'),(284,5,'ORDER_TRANSITION','REPAIR_ORDER','43','SUCCESS',9,'31fd14aea4b14fc7885ea65047703dc9',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 06:13:03.460'),(285,5,'REPAIR_ACCEPT','REPAIR_ORDER','43','SUCCESS',23,'276ae6ceea5f44eb8742bd7c12a599de',NULL,'[43, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 06:13:03.460'),(286,5,'MATERIAL_REQUEST_CREATE','MATERIAL_REQUEST',NULL,'SUCCESS',21,'3856edac464a4b52af6bb303b9047bd1',NULL,'[MaterialRequestCreateDTO(unlisted), Actor(unlisted)]','2026-12-15 06:13:16.108'),(287,5,'REPAIR_PROGRESS','REPAIR_ORDER','43','SUCCESS',9,'175b378c5c3747ebba74a8d8686f1d59',NULL,'[43, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 06:13:34.160'),(288,5,'REPAIR_COMPLETE','REPAIR_ORDER','43','ROLLED_BACK',5,'4e1fbee65bf047d78d427fff963cfdda','BusinessException','[43, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 06:13:36.443'),(289,5,'MATERIAL_REQUEST_REVIEW','MATERIAL_REQUEST','4','ROLLED_BACK',3,'e9e996cdd4f3487eac40721b9b4c3182','BusinessException','[4, MaterialRequestReviewDTO(unlisted), Actor(unlisted)]','2026-12-15 06:13:52.573'),(290,5,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'4a36999456d24328b5733fa439978670',NULL,'[]','2026-12-15 06:14:01.258'),(291,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',137,'871ffe0c-db6d-45f1-9b52-7c71b4f0ca66',NULL,NULL,'2026-12-15 06:14:04.592'),(292,6,'MATERIAL_REQUEST_REVIEW','MATERIAL_REQUEST','4','SUCCESS',10,'822d18de5c2441839bb5c20c74ee14a8',NULL,'[4, MaterialRequestReviewDTO(unlisted), Actor(unlisted)]','2026-12-15 06:14:10.976'),(293,6,'MATERIAL_REQUEST_OUTBOUND','MATERIAL_REQUEST','4','SUCCESS',27,'2381da1209924b3d9746288e14b73c89',NULL,'[4, Actor(unlisted)]','2026-12-15 06:14:14.824'),(294,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',6,'9ddfa8521e9c43288e2529faf3e0f89b',NULL,'[]','2026-12-15 06:14:16.093'),(295,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',146,'d861e800-098c-4378-8b87-3907227784fa',NULL,NULL,'2026-12-15 06:14:21.369'),(296,5,'REPAIR_PROGRESS','REPAIR_ORDER','43','SUCCESS',9,'acd3b96692e34a028a8b5239d39cd14d',NULL,'[43, RepairProgressDTO(unlisted), Actor(unlisted)]','2026-12-15 06:15:12.776'),(297,5,'ORDER_TRANSITION','REPAIR_ORDER','43','SUCCESS',8,'42e9dbfab6b748f8b6163822c17e3faf',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 06:15:22.466'),(298,5,'REPAIR_COMPLETE','REPAIR_ORDER','43','SUCCESS',22,'456fa7c09fa747dfb2c23ee2354742e6',NULL,'[43, CompleteRepairDTO(unlisted), Actor(unlisted)]','2026-12-15 06:15:22.476'),(299,5,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'c2fc629e7f7140828c17f5fc07702983',NULL,'[]','2026-12-15 06:16:00.608'),(300,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',134,'cc78fa7a-f028-437a-80f4-b39d29122605',NULL,NULL,'2026-12-15 06:16:08.176'),(301,2,'ORDER_TRANSITION','REPAIR_ORDER','43','SUCCESS',7,'d264d323091643f1ab31d7673b4b3336',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 06:16:39.958'),(302,2,'ORDER_INSPECTION','REPAIR_ORDER','43','SUCCESS',41,'3499e92c7f1f44f78dde15c7518c7a9e',NULL,'[43, expectedVersion=4, passed=true, hasReason=false, Actor(unlisted)]','2026-12-15 06:16:39.976'),(303,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'49dad9b6da5c4bf3bb4725202b6fe6de',NULL,'[]','2026-12-15 06:20:10.290'),(304,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',141,'e33ad28b-bc99-4883-b5a9-7c07e6d43a60',NULL,NULL,'2026-12-15 06:20:11.978'),(305,2,'ORDER_CREATE','REPAIR_ORDER',NULL,'SUCCESS',10,'2bb75952b48e475dad53972f01fa0223',NULL,'[CreateOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 06:20:53.061'),(306,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'60a324415fe4421a8f030c249d580af9',NULL,'[]','2026-12-15 06:21:05.987'),(307,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',138,'fab9dd15-df5a-4af1-aee1-0c0cd0c5fd0c',NULL,NULL,'2026-12-15 06:21:39.594'),(308,6,'ORDER_TRANSITION','REPAIR_ORDER','44','SUCCESS',15,'b467cb65187946b6b8065ebfba0ead67',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 06:21:45.611'),(309,6,'ORDER_TRANSITION','REPAIR_ORDER','10','SUCCESS',14,'c30a794632b545188c693cd22941a51c',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 06:21:56.827'),(310,6,'ORDER_AUTO_DISPATCH','REPAIR_ORDER','44','SUCCESS',22,'a29f0acfb88a46ae90ae2fbdb426128b',NULL,'[44, 1, Actor(unlisted)]','2026-12-15 06:22:20.517'),(311,6,'ORDER_BATCH_DISPATCH','REPAIR_ORDER',NULL,'SUCCESS',27,'50b29191c65944a19a7ef89c921e7bed',NULL,'[BatchDispatchRequestDTO(unlisted), Actor(unlisted)]','2026-12-15 06:22:20.517'),(312,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'89c494cc114943e0ab5186dc4aefc5c3',NULL,'[]','2026-12-15 06:22:30.010'),(313,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',137,'4e306b85-a040-4f0b-a9eb-e0f87e56988c',NULL,NULL,'2026-12-15 06:22:33.305'),(314,4,'ORDER_TRANSITION','REPAIR_ORDER','44','SUCCESS',9,'92217a0fcf8f420985f8979112747c4f',NULL,'[TransitionCommand(unlisted), Actor(unlisted)]','2026-12-15 06:22:56.879'),(315,4,'REPAIR_ACCEPT','REPAIR_ORDER','44','SUCCESS',24,'9bf5f69b91d147878c984a6ee8c089db',NULL,'[44, AcceptOrderDTO(unlisted), Actor(unlisted)]','2026-12-15 06:22:56.892'),(316,6,'AUTH_LOGIN','SYS_USER','6','SUCCESS',417,'d04f1063-4a6b-4416-9551-280334817a39',NULL,NULL,'2026-12-15 06:26:26.759'),(317,6,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',11,'f4ce49b077e345a285f2dd08c41618a8',NULL,'[]','2026-12-15 06:27:50.685'),(318,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',302,'b00278fa-fbe5-4d77-af8e-75f8b9da2906',NULL,NULL,'2026-12-15 06:27:57.747'),(319,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',309,'eb3a52d4-997f-4076-950a-3c7475d2a999',NULL,NULL,'2026-12-15 06:45:26.558'),(320,1,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'ecab7901bd494f379e7f3013fb765ed6',NULL,'[]','2026-12-15 06:49:49.048'),(321,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',71,'8a87ba4a-d069-478a-9bde-52c0b5137699',NULL,NULL,'2026-12-15 06:49:52.646'),(322,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',75,'b7e968d1-4042-4b48-954b-a4a23f16dfad',NULL,NULL,'2026-12-15 06:50:17.097'),(323,4,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'0c50be79028546dea486cfc8c9459f60',NULL,'[]','2026-12-15 06:50:24.357'),(324,5,'AUTH_LOGIN','SYS_USER','5','SUCCESS',100,'149b74f3-da20-41da-8a3e-36559a2d8020',NULL,NULL,'2026-12-15 06:50:27.729'),(325,5,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',8,'f80b2be693574b4782202456e8c43f59',NULL,'[]','2026-12-15 06:50:37.999'),(326,2,'AUTH_LOGIN','SYS_USER','2','SUCCESS',75,'767ae7a6-8ccc-464a-97b2-b92bd9552b81',NULL,NULL,'2026-12-15 06:50:40.791'),(327,2,'ORDER_URGE','REPAIR_ORDER','36','SUCCESS',20,'1e283013ef294d579e1eb08b1d8f4279',NULL,'[36, Actor(unlisted)]','2026-12-15 06:51:20.129'),(328,2,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',9,'ebf9fddd9b954a33ab87b974fb739d64',NULL,'[]','2026-12-15 06:51:30.405'),(329,4,'AUTH_LOGIN','SYS_USER','4','SUCCESS',137,'859934eb-b38c-45c9-9781-279ca71613ed',NULL,NULL,'2026-12-15 06:51:32.878'),(330,4,'AUTH_LOGOUT','SYS_USER',NULL,'SUCCESS',15,'da9a96f600604b0cbbfeb8bda0f3c4ba',NULL,'[]','2026-12-15 06:53:16.859'),(331,1,'AUTH_LOGIN','SYS_USER','1','SUCCESS',77,'b12859f8-cf9e-4d80-86a5-b4b6c2545622',NULL,NULL,'2026-12-15 06:53:21.198');
/*!40000 ALTER TABLE `operation_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `order_attachment`
--

DROP TABLE IF EXISTS `order_attachment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `order_attachment` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `order_id` bigint NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
  `file_id` bigint NOT NULL COMMENT '文件ID（逻辑关联 M1 文件元数据表）',
  `repair_round` int NOT NULL DEFAULT '1' COMMENT '所属维修轮次',
  `type` varchar(32) NOT NULL DEFAULT 'REPORT' COMMENT '附件类型：REPORT-报修照片 / REPAIR_BEFORE-维修前 / REPAIR_AFTER-维修后 / RESULT-处理结果',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_attachment_order_file_type` (`order_id`,`file_id`,`type`),
  KEY `idx_attachment_order_round` (`order_id`,`repair_round`)
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单附件关联表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `order_attachment`
--

LOCK TABLES `order_attachment` WRITE;
/*!40000 ALTER TABLE `order_attachment` DISABLE KEYS */;
INSERT INTO `order_attachment` VALUES (1,39,1,1,'REPORT','2026-12-15 02:34:44.280'),(2,39,2,1,'REPAIR_BEFORE','2026-12-15 02:34:44.488'),(3,39,3,1,'REPAIR_AFTER','2026-12-15 02:34:44.554'),(4,41,4,1,'REPORT','2026-12-15 04:01:36.430'),(5,41,5,1,'REPAIR_BEFORE','2026-12-15 04:01:36.710'),(6,41,6,1,'REPAIR_AFTER','2026-12-15 04:01:36.918'),(7,42,7,1,'REPORT','2026-12-15 05:23:00.557'),(8,42,8,1,'REPAIR_BEFORE','2026-12-15 05:31:23.693'),(9,42,8,1,'REPAIR_AFTER','2026-12-15 05:31:25.973'),(10,42,9,2,'REPAIR_BEFORE','2026-12-15 05:51:05.624'),(11,42,9,2,'REPAIR_AFTER','2026-12-15 05:51:07.471');
/*!40000 ALTER TABLE `order_attachment` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `order_flow`
--

DROP TABLE IF EXISTS `order_flow`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `order_flow` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID，同时作为补扫游标',
  `order_id` bigint NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
  `version` bigint NOT NULL COMMENT '流转后工单版本号',
  `repair_round` int NOT NULL COMMENT '流转时所在维修轮次',
  `action` varchar(32) NOT NULL COMMENT '状态机动作：REVIEW_APPROVE/ASSIGN/ACCEPT/COMPLETE_REPAIR/ACCEPT_RESULT/...',
  `from_status` varchar(32) DEFAULT NULL COMMENT '变更前状态（历史外部导入可空）',
  `to_status` varchar(32) DEFAULT NULL COMMENT '变更后状态（历史外部导入可空）',
  `campus_id` bigint DEFAULT NULL COMMENT '冗余根校区ID，供 M4 按校区隔离补扫通知',
  `actor_user_id` bigint DEFAULT NULL COMMENT '操作人用户ID（系统任务可为空）',
  `old_worker_id` bigint DEFAULT NULL COMMENT '变更前维修人员档案ID',
  `new_worker_id` bigint DEFAULT NULL COMMENT '变更后维修人员档案ID',
  `reason` varchar(500) DEFAULT NULL COMMENT '附带说明/原因',
  `occurred_at` datetime(3) NOT NULL COMMENT '发生时间（UTC）',
  PRIMARY KEY (`id`),
  KEY `idx_flow_order_id` (`order_id`,`id`),
  KEY `idx_flow_occurred` (`occurred_at`)
) ENGINE=InnoDB AUTO_INCREMENT=106 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单状态流转记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `order_flow`
--

LOCK TABLES `order_flow` WRITE;
/*!40000 ALTER TABLE `order_flow` DISABLE KEYS */;
INSERT INTO `order_flow` VALUES (1,1,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4历史样本','2026-12-01 01:56:00.000'),(2,1,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'M4历史样本','2026-12-01 02:00:00.000'),(3,1,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,'M4历史样本','2026-12-01 02:10:00.000'),(4,1,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,'M4历史样本','2026-12-01 04:10:00.000'),(5,1,5,1,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,4,4,'M4历史样本','2026-12-01 04:20:00.000'),(6,2,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4历史样本','2026-12-02 01:56:00.000'),(7,2,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'M4历史样本','2026-12-02 02:00:00.000'),(8,2,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,'M4历史样本','2026-12-02 02:20:00.000'),(9,2,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,'M4历史样本','2026-12-02 03:20:00.000'),(10,2,5,1,'ACCEPT_RESULT','TO_ACCEPT','REWORK',1,2,4,4,'M4历史样本','2026-12-02 03:40:00.000'),(11,2,6,2,'ASSIGN','REWORK','ASSIGNED',1,1,NULL,4,'M4历史样本','2026-12-02 05:00:00.000'),(12,2,7,2,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,'M4历史样本','2026-12-02 05:40:00.000'),(13,2,8,2,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,'M4历史样本','2026-12-02 08:40:00.000'),(14,2,9,2,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,4,4,'M4历史样本','2026-12-02 09:00:00.000'),(15,3,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4历史样本','2026-12-03 01:56:00.000'),(16,3,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,'M4历史样本','2026-12-03 02:00:00.000'),(17,3,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,'M4历史样本','2026-12-03 02:30:00.000'),(18,3,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,5,5,5,'M4历史样本','2026-12-03 04:10:00.000'),(19,3,5,1,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,5,5,'M4历史样本','2026-12-03 04:20:00.000'),(20,4,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4历史样本','2026-12-04 01:56:00.000'),(21,4,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,'M4历史样本','2026-12-04 02:00:00.000'),(22,4,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,'M4历史样本','2026-12-04 03:30:00.000'),(23,7,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',2,1,NULL,NULL,'M4历史样本','2026-12-06 02:01:00.000'),(24,8,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',2,1,NULL,NULL,'M4历史样本','2026-12-07 01:56:00.000'),(25,8,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',2,1,NULL,4,'M4历史样本','2026-12-07 02:00:00.000'),(26,8,3,1,'ACCEPT','ASSIGNED','PROCESSING',2,4,4,4,'M4历史样本','2026-12-07 02:15:00.000'),(27,8,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',2,4,4,4,'M4历史样本','2026-12-07 07:15:00.000'),(28,8,5,1,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',2,2,4,4,'M4历史样本','2026-12-07 07:30:00.000'),(29,30,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4人工测试样本','2026-12-14 00:55:04.943'),(30,30,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'M4人工测试样本','2026-12-14 00:59:04.943'),(31,30,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,'M4人工测试样本','2026-12-14 01:04:04.943'),(32,30,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,'M4人工测试样本','2026-12-14 01:54:04.943'),(33,31,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4人工测试样本','2026-12-14 00:55:04.943'),(34,31,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,'M4人工测试样本','2026-12-14 00:59:04.943'),(35,31,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,'M4人工测试样本','2026-12-14 01:04:04.943'),(36,31,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,5,5,5,'M4人工测试样本','2026-12-14 01:54:04.943'),(37,32,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4人工测试样本','2026-12-14 00:35:04.943'),(38,32,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'M4人工测试样本','2026-12-14 00:39:04.943'),(39,32,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,'M4人工测试样本','2026-12-14 00:44:04.943'),(40,32,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,'M4人工测试样本','2026-12-14 01:34:04.943'),(41,32,5,1,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,4,4,'M4人工测试样本','2026-12-14 01:44:04.943'),(42,33,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4人工测试样本','2026-12-14 02:20:04.943'),(43,33,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'M4人工测试样本','2026-12-14 02:24:04.943'),(44,33,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,'M4人工测试样本','2026-12-14 02:29:04.943'),(45,34,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4人工测试样本','2026-12-14 01:15:04.943'),(46,34,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'M4人工测试样本','2026-12-14 01:19:04.943'),(47,35,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4人工测试样本','2026-12-13 17:25:04.943'),(48,35,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,'M4人工测试样本','2026-12-13 17:29:04.943'),(49,35,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,'M4人工测试样本','2026-12-13 17:34:04.943'),(50,36,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,'M4人工测试样本','2026-12-14 02:25:04.943'),(51,9,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,NULL,'2026-12-14 02:57:34.672'),(52,31,5,2,'REQUEST_REWORK','TO_ACCEPT','REWORK',1,2,5,5,'R5 人工验收：问题仍可复现，请复查并返修。','2026-12-14 04:13:10.572'),(53,30,5,1,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,4,4,'R5 test: 确认恢复使用','2026-12-14 04:14:19.991'),(54,31,6,2,'REQUEUE_REWORK','REWORK','TO_ASSIGN',1,6,5,NULL,'返修重新派单','2026-12-14 04:23:26.927'),(55,31,7,2,'ASSIGN','TO_ASSIGN','ASSIGNED',1,6,NULL,4,'返修重新派单','2026-12-14 04:23:26.944'),(56,38,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,NULL,'2026-12-14 13:13:11.639'),(57,9,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,NULL,'2026-12-14 13:19:48.709'),(58,36,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,NULL,'2026-12-14 13:19:48.723'),(59,39,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,NULL,'2026-12-15 02:34:44.324'),(60,39,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'人工派单','2026-12-15 02:34:44.373'),(61,39,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,NULL,'2026-12-15 02:34:44.412'),(62,39,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,NULL,'2026-12-15 02:34:44.554'),(63,39,5,2,'REQUEST_REWORK','TO_ACCEPT','REWORK',1,2,4,4,'M4-TEST-FINAL-20261215023442','2026-12-15 02:34:44.603'),(64,39,6,2,'REQUEUE_REWORK','REWORK','TO_ASSIGN',1,1,4,NULL,'返修重新派单','2026-12-15 02:34:44.651'),(65,39,7,2,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,'返修重新派单','2026-12-15 02:34:44.664'),(66,39,8,2,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,NULL,'2026-12-15 02:34:44.704'),(67,39,9,2,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,5,5,5,NULL,'2026-12-15 02:34:44.749'),(68,39,10,2,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,5,5,NULL,'2026-12-15 02:34:44.768'),(69,40,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,NULL,'2026-12-15 02:40:05.157'),(70,40,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'人工派单','2026-12-15 02:40:05.195'),(71,40,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,NULL,'2026-12-15 02:40:05.353'),(72,40,4,1,'TRANSFER','PROCESSING','TO_ASSIGN',1,1,4,NULL,'管理员转派','2026-12-15 02:40:05.740'),(73,40,5,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,'转派至新维修人员','2026-12-15 02:40:05.753'),(74,40,6,1,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,NULL,'2026-12-15 02:40:05.783'),(75,40,7,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,5,5,5,NULL,'2026-12-15 02:40:05.831'),(76,40,8,1,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,5,5,NULL,'2026-12-15 02:40:05.860'),(77,41,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,1,NULL,NULL,NULL,'2026-12-15 04:01:36.494'),(78,41,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,4,'人工派单','2026-12-15 04:01:36.545'),(79,41,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,NULL,'2026-12-15 04:01:36.601'),(80,41,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,NULL,'2026-12-15 04:01:36.925'),(81,41,5,2,'REQUEST_REWORK','TO_ACCEPT','REWORK',1,2,4,4,'M4-TEST-R7-20261215040136','2026-12-15 04:01:37.012'),(82,41,6,2,'REQUEUE_REWORK','REWORK','TO_ASSIGN',1,1,4,NULL,'返修重新派单','2026-12-15 04:01:37.098'),(83,41,7,2,'ASSIGN','TO_ASSIGN','ASSIGNED',1,1,NULL,5,'返修重新派单','2026-12-15 04:01:37.124'),(84,41,8,2,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,NULL,'2026-12-15 04:01:37.201'),(85,41,9,2,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,5,5,5,NULL,'2026-12-15 04:01:37.291'),(86,41,10,2,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,5,5,NULL,'2026-12-15 04:01:37.331'),(87,42,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,6,NULL,NULL,NULL,'2026-12-15 05:23:26.856'),(88,42,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,6,NULL,5,NULL,'2026-12-15 05:23:46.375'),(89,42,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,NULL,'2026-12-15 05:30:09.422'),(90,42,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,5,5,5,NULL,'2026-12-15 05:31:25.973'),(91,42,5,2,'REQUEST_REWORK','TO_ACCEPT','REWORK',1,2,5,5,'还是存在问题','2026-12-15 05:32:54.025'),(92,42,6,2,'REQUEUE_REWORK','REWORK','TO_ASSIGN',1,6,5,NULL,'返修重新派单','2026-12-15 05:39:57.806'),(93,42,7,2,'ASSIGN','TO_ASSIGN','ASSIGNED',1,6,NULL,4,'返修重新派单','2026-12-15 05:39:57.808'),(94,42,8,2,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,NULL,'2026-12-15 05:49:34.123'),(95,42,9,2,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,4,4,4,NULL,'2026-12-15 05:51:07.478'),(96,42,10,2,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,4,4,NULL,'2026-12-15 05:51:55.527'),(97,43,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,6,NULL,NULL,NULL,'2026-12-15 06:10:49.226'),(98,43,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,6,NULL,5,NULL,'2026-12-15 06:11:37.460'),(99,43,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,5,5,5,NULL,'2026-12-15 06:13:03.442'),(100,43,4,1,'COMPLETE_REPAIR','PROCESSING','TO_ACCEPT',1,5,5,5,NULL,'2026-12-15 06:15:22.465'),(101,43,5,1,'ACCEPT_RESULT','TO_ACCEPT','COMPLETED',1,2,5,5,NULL,'2026-12-15 06:16:39.943'),(102,44,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,6,NULL,NULL,NULL,'2026-12-15 06:21:45.608'),(103,10,1,1,'REVIEW_APPROVE','PENDING_REVIEW','TO_ASSIGN',1,6,NULL,NULL,NULL,'2026-12-15 06:21:56.810'),(104,44,2,1,'ASSIGN','TO_ASSIGN','ASSIGNED',1,6,NULL,4,NULL,'2026-12-15 06:22:20.493'),(105,44,3,1,'ACCEPT','ASSIGNED','PROCESSING',1,4,4,4,NULL,'2026-12-15 06:22:56.879');
/*!40000 ALTER TABLE `order_flow` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `order_phase_sla`
--

DROP TABLE IF EXISTS `order_phase_sla`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `order_phase_sla` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `order_id` bigint NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
  `repair_round` int NOT NULL COMMENT '维修轮次，与 repair_order.repair_round 对应',
  `phase` varchar(32) NOT NULL COMMENT '阶段：REVIEW/DISPATCH/ACCEPT/REPAIR/ACCEPTANCE/REWORK',
  `phase_started_at` datetime(3) NOT NULL COMMENT '阶段开始时间（UTC）',
  `phase_ended_at` datetime(3) DEFAULT NULL COMMENT '阶段结束时间（UTC）；NULL 表示仍在进行',
  `deadline` datetime(3) DEFAULT NULL COMMENT '进入阶段时按当时 SLA 规则计算的截止时间（UTC）',
  `rule_version` bigint DEFAULT NULL COMMENT '计算 deadline 时使用的 SLA 规则版本号',
  `created_at` datetime(3) NOT NULL COMMENT '写入时间（UTC）',
  PRIMARY KEY (`id`),
  KEY `idx_phase_sla_order` (`order_id`,`id`),
  KEY `idx_phase_sla_order_round` (`order_id`,`repair_round`,`phase`),
  KEY `idx_phase_sla_open` (`order_id`,`phase_ended_at`)
) ENGINE=InnoDB AUTO_INCREMENT=132 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-工单阶段 SLA 快照表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `order_phase_sla`
--

LOCK TABLES `order_phase_sla` WRITE;
/*!40000 ALTER TABLE `order_phase_sla` DISABLE KEYS */;
INSERT INTO `order_phase_sla` VALUES (1,1,1,'REVIEW','2026-12-01 01:55:00.000','2026-12-01 01:56:00.000',NULL,NULL,'2026-12-01 01:55:00.000'),(2,1,1,'DISPATCH','2026-12-01 01:56:00.000','2026-12-01 02:00:00.000',NULL,NULL,'2026-12-01 01:56:00.000'),(3,1,1,'ACCEPT','2026-12-01 02:00:00.000','2026-12-01 02:10:00.000','2026-12-01 03:00:00.000',1,'2026-12-01 02:00:00.000'),(4,1,1,'REPAIR','2026-12-01 02:10:00.000','2026-12-01 04:10:00.000','2026-12-01 10:10:00.000',1,'2026-12-01 02:10:00.000'),(5,1,1,'ACCEPTANCE','2026-12-01 04:10:00.000','2026-12-01 04:20:00.000',NULL,NULL,'2026-12-01 04:10:00.000'),(6,2,1,'REVIEW','2026-12-02 01:55:00.000','2026-12-02 01:56:00.000',NULL,NULL,'2026-12-02 01:55:00.000'),(7,2,1,'DISPATCH','2026-12-02 01:56:00.000','2026-12-02 02:00:00.000',NULL,NULL,'2026-12-02 01:56:00.000'),(8,2,1,'ACCEPT','2026-12-02 02:00:00.000','2026-12-02 02:20:00.000','2026-12-02 03:00:00.000',1,'2026-12-02 02:00:00.000'),(9,2,1,'REPAIR','2026-12-02 02:20:00.000','2026-12-02 03:20:00.000','2026-12-02 10:20:00.000',1,'2026-12-02 02:20:00.000'),(10,2,1,'ACCEPTANCE','2026-12-02 03:20:00.000','2026-12-02 03:40:00.000',NULL,NULL,'2026-12-02 03:20:00.000'),(11,2,2,'REWORK','2026-12-02 03:40:00.000','2026-12-02 05:00:00.000',NULL,NULL,'2026-12-02 03:40:00.000'),(12,2,2,'ACCEPT','2026-12-02 05:00:00.000','2026-12-02 05:40:00.000','2026-12-02 06:00:00.000',1,'2026-12-02 05:00:00.000'),(13,2,2,'REPAIR','2026-12-02 05:40:00.000','2026-12-02 08:40:00.000','2026-12-02 13:40:00.000',1,'2026-12-02 05:40:00.000'),(14,2,2,'ACCEPTANCE','2026-12-02 08:40:00.000','2026-12-02 09:00:00.000',NULL,NULL,'2026-12-02 08:40:00.000'),(15,3,1,'REVIEW','2026-12-03 01:55:00.000','2026-12-03 01:56:00.000',NULL,NULL,'2026-12-03 01:55:00.000'),(16,3,1,'DISPATCH','2026-12-03 01:56:00.000','2026-12-03 02:00:00.000',NULL,NULL,'2026-12-03 01:56:00.000'),(17,3,1,'ACCEPT','2026-12-03 02:00:00.000','2026-12-03 02:30:00.000','2026-12-03 06:00:00.000',1,'2026-12-03 02:00:00.000'),(18,3,1,'REPAIR','2026-12-03 02:30:00.000','2026-12-03 04:10:00.000','2026-12-05 02:30:00.000',1,'2026-12-03 02:30:00.000'),(19,3,1,'ACCEPTANCE','2026-12-03 04:10:00.000','2026-12-03 04:20:00.000',NULL,NULL,'2026-12-03 04:10:00.000'),(20,4,1,'REVIEW','2026-12-04 01:55:00.000','2026-12-04 01:56:00.000',NULL,NULL,'2026-12-04 01:55:00.000'),(21,4,1,'DISPATCH','2026-12-04 01:56:00.000','2026-12-04 02:00:00.000',NULL,NULL,'2026-12-04 01:56:00.000'),(22,4,1,'ACCEPT','2026-12-04 02:00:00.000','2026-12-04 03:30:00.000','2026-12-04 03:00:00.000',1,'2026-12-04 02:00:00.000'),(23,4,1,'REPAIR','2026-12-04 03:30:00.000',NULL,'2026-12-04 11:30:00.000',1,'2026-12-04 03:30:00.000'),(24,5,1,'REVIEW','2026-12-04 03:00:00.000','2026-12-04 03:01:00.000',NULL,NULL,'2026-12-04 03:00:00.000'),(25,6,1,'REVIEW','2026-12-05 02:00:00.000','2026-12-05 02:01:00.000',NULL,NULL,'2026-12-05 02:00:00.000'),(26,7,1,'REVIEW','2026-12-06 02:00:00.000','2026-12-06 02:01:00.000',NULL,NULL,'2026-12-06 02:00:00.000'),(27,7,1,'DISPATCH','2026-12-06 02:01:00.000',NULL,NULL,NULL,'2026-12-06 02:01:00.000'),(28,8,1,'REVIEW','2026-12-07 01:55:00.000','2026-12-07 01:56:00.000',NULL,NULL,'2026-12-07 01:55:00.000'),(29,8,1,'DISPATCH','2026-12-07 01:56:00.000','2026-12-07 02:00:00.000',NULL,NULL,'2026-12-07 01:56:00.000'),(30,8,1,'ACCEPT','2026-12-07 02:00:00.000','2026-12-07 02:15:00.000','2026-12-07 02:15:00.000',1,'2026-12-07 02:00:00.000'),(31,8,1,'REPAIR','2026-12-07 02:15:00.000','2026-12-07 07:15:00.000','2026-12-07 04:15:00.000',1,'2026-12-07 02:15:00.000'),(32,8,1,'ACCEPTANCE','2026-12-07 07:15:00.000','2026-12-07 07:30:00.000',NULL,NULL,'2026-12-07 07:15:00.000'),(33,9,1,'REVIEW','2026-12-14 02:32:04.943','2026-12-14 02:57:34.672',NULL,NULL,'2026-12-14 02:32:04.943'),(34,10,1,'REVIEW','2026-12-14 02:31:04.943','2026-12-15 06:21:56.810',NULL,NULL,'2026-12-14 02:31:04.943'),(35,11,1,'REVIEW','2026-12-14 02:30:04.943',NULL,NULL,NULL,'2026-12-14 02:30:04.943'),(36,12,1,'REVIEW','2026-12-14 02:29:04.943',NULL,NULL,NULL,'2026-12-14 02:29:04.943'),(37,13,1,'REVIEW','2026-12-14 02:28:04.943',NULL,NULL,NULL,'2026-12-14 02:28:04.943'),(38,14,1,'REVIEW','2026-12-14 02:27:04.943',NULL,NULL,NULL,'2026-12-14 02:27:04.943'),(39,15,1,'REVIEW','2026-12-14 02:26:04.943',NULL,NULL,NULL,'2026-12-14 02:26:04.943'),(40,16,1,'REVIEW','2026-12-14 02:25:04.943',NULL,NULL,NULL,'2026-12-14 02:25:04.943'),(41,17,1,'REVIEW','2026-12-14 02:24:04.943',NULL,NULL,NULL,'2026-12-14 02:24:04.943'),(42,18,1,'REVIEW','2026-12-14 02:23:04.943',NULL,NULL,NULL,'2026-12-14 02:23:04.943'),(43,19,1,'REVIEW','2026-12-14 02:22:04.943',NULL,NULL,NULL,'2026-12-14 02:22:04.943'),(44,20,1,'REVIEW','2026-12-14 02:21:04.943',NULL,NULL,NULL,'2026-12-14 02:21:04.943'),(45,21,1,'REVIEW','2026-12-14 02:20:04.943',NULL,NULL,NULL,'2026-12-14 02:20:04.943'),(46,22,1,'REVIEW','2026-12-14 02:19:04.943',NULL,NULL,NULL,'2026-12-14 02:19:04.943'),(47,23,1,'REVIEW','2026-12-14 02:18:04.943',NULL,NULL,NULL,'2026-12-14 02:18:04.943'),(48,24,1,'REVIEW','2026-12-14 02:17:04.943',NULL,NULL,NULL,'2026-12-14 02:17:04.943'),(49,25,1,'REVIEW','2026-12-14 02:16:04.943',NULL,NULL,NULL,'2026-12-14 02:16:04.943'),(50,26,1,'REVIEW','2026-12-14 02:15:04.943',NULL,NULL,NULL,'2026-12-14 02:15:04.943'),(51,27,1,'REVIEW','2026-12-14 02:14:04.943',NULL,NULL,NULL,'2026-12-14 02:14:04.943'),(52,28,1,'REVIEW','2026-12-14 02:13:04.943',NULL,NULL,NULL,'2026-12-14 02:13:04.943'),(53,29,1,'REVIEW','2026-12-14 02:12:04.943',NULL,NULL,NULL,'2026-12-14 02:12:04.943'),(54,30,1,'REVIEW','2026-12-14 00:54:04.943','2026-12-14 00:55:04.943',NULL,NULL,'2026-12-14 00:54:04.943'),(55,30,1,'DISPATCH','2026-12-14 00:55:04.943','2026-12-14 00:59:04.943',NULL,NULL,'2026-12-14 00:55:04.943'),(56,30,1,'ACCEPT','2026-12-14 00:59:04.943','2026-12-14 01:04:04.943','2026-12-14 04:59:04.943',1,'2026-12-14 00:59:04.943'),(57,30,1,'REPAIR','2026-12-14 01:04:04.943','2026-12-14 01:54:04.943','2026-12-16 01:04:04.943',1,'2026-12-14 01:04:04.943'),(58,30,1,'ACCEPTANCE','2026-12-14 01:54:04.943','2026-12-14 04:14:19.991',NULL,NULL,'2026-12-14 01:54:04.943'),(59,31,1,'REVIEW','2026-12-14 00:54:04.943','2026-12-14 00:55:04.943',NULL,NULL,'2026-12-14 00:54:04.943'),(60,31,1,'DISPATCH','2026-12-14 00:55:04.943','2026-12-14 00:59:04.943',NULL,NULL,'2026-12-14 00:55:04.943'),(61,31,1,'ACCEPT','2026-12-14 00:59:04.943','2026-12-14 01:04:04.943','2026-12-14 04:59:04.943',1,'2026-12-14 00:59:04.943'),(62,31,1,'REPAIR','2026-12-14 01:04:04.943','2026-12-14 01:54:04.943','2026-12-16 01:04:04.943',1,'2026-12-14 01:04:04.943'),(63,31,1,'ACCEPTANCE','2026-12-14 01:54:04.943','2026-12-14 04:13:10.572',NULL,NULL,'2026-12-14 01:54:04.943'),(64,32,1,'REVIEW','2026-12-14 00:34:04.943','2026-12-14 00:35:04.943',NULL,NULL,'2026-12-14 00:34:04.943'),(65,32,1,'DISPATCH','2026-12-14 00:35:04.943','2026-12-14 00:39:04.943',NULL,NULL,'2026-12-14 00:35:04.943'),(66,32,1,'ACCEPT','2026-12-14 00:39:04.943','2026-12-14 00:44:04.943','2026-12-14 04:39:04.943',1,'2026-12-14 00:39:04.943'),(67,32,1,'REPAIR','2026-12-14 00:44:04.943','2026-12-14 01:34:04.943','2026-12-16 00:44:04.943',1,'2026-12-14 00:44:04.943'),(68,32,1,'ACCEPTANCE','2026-12-14 01:34:04.943','2026-12-14 01:44:04.943',NULL,NULL,'2026-12-14 01:34:04.943'),(69,33,1,'REVIEW','2026-12-14 02:19:04.943','2026-12-14 02:20:04.943',NULL,NULL,'2026-12-14 02:19:04.943'),(70,33,1,'DISPATCH','2026-12-14 02:20:04.943','2026-12-14 02:24:04.943',NULL,NULL,'2026-12-14 02:20:04.943'),(71,33,1,'ACCEPT','2026-12-14 02:24:04.943','2026-12-14 02:29:04.943','2026-12-14 06:24:04.943',1,'2026-12-14 02:24:04.943'),(72,33,1,'REPAIR','2026-12-14 02:29:04.943',NULL,'2026-12-16 02:29:04.943',1,'2026-12-14 02:29:04.943'),(73,34,1,'REVIEW','2026-12-14 01:14:04.943','2026-12-14 01:15:04.943',NULL,NULL,'2026-12-14 01:14:04.943'),(74,34,1,'DISPATCH','2026-12-14 01:15:04.943','2026-12-14 01:19:04.943',NULL,NULL,'2026-12-14 01:15:04.943'),(75,34,1,'ACCEPT','2026-12-14 01:19:04.943',NULL,'2026-12-14 01:34:04.943',1,'2026-12-14 01:19:04.943'),(76,35,1,'REVIEW','2026-12-13 17:24:04.943','2026-12-13 17:25:04.943',NULL,NULL,'2026-12-13 17:24:04.943'),(77,35,1,'DISPATCH','2026-12-13 17:25:04.943','2026-12-13 17:29:04.943',NULL,NULL,'2026-12-13 17:25:04.943'),(78,35,1,'ACCEPT','2026-12-13 17:29:04.943','2026-12-13 17:34:04.943','2026-12-13 18:29:04.943',1,'2026-12-13 17:29:04.943'),(79,35,1,'REPAIR','2026-12-13 17:34:04.943',NULL,'2026-12-14 01:34:04.943',1,'2026-12-13 17:34:04.943'),(80,36,1,'REVIEW','2026-12-14 02:24:04.943','2026-12-14 02:25:04.943',NULL,NULL,'2026-12-14 02:24:04.943'),(81,36,1,'DISPATCH','2026-12-14 02:25:04.943','2026-12-14 13:19:48.723',NULL,NULL,'2026-12-14 02:25:04.943'),(82,37,1,'REVIEW','2026-12-14 02:24:04.943',NULL,NULL,NULL,'2026-12-14 02:24:04.943'),(83,9,1,'DISPATCH','2026-12-14 02:57:34.672','2026-12-14 13:19:48.709','2026-12-14 06:57:34.672',1,'2026-12-14 02:57:34.672'),(84,31,2,'REWORK','2026-12-14 04:13:10.572','2026-12-14 04:23:26.927',NULL,NULL,'2026-12-14 04:13:10.572'),(85,31,2,'DISPATCH','2026-12-14 04:23:26.927','2026-12-14 04:23:26.944',NULL,NULL,'2026-12-14 04:23:26.927'),(86,31,2,'ACCEPT','2026-12-14 04:23:26.944',NULL,'2026-12-14 08:23:26.944',1,'2026-12-14 04:23:26.944'),(87,38,1,'DISPATCH','2026-12-14 13:13:11.624',NULL,'2026-12-14 17:13:11.624',1,'2026-12-14 13:13:11.639'),(88,9,1,'ACCEPT','2026-12-14 13:19:48.709',NULL,'2026-12-14 17:19:48.709',1,'2026-12-14 13:19:48.709'),(89,36,1,'ACCEPT','2026-12-14 13:19:48.723',NULL,'2026-12-14 17:19:48.723',1,'2026-12-14 13:19:48.723'),(90,39,1,'DISPATCH','2026-12-15 02:34:44.322','2026-12-15 02:34:44.373','2026-12-15 06:34:44.322',1,'2026-12-15 02:34:44.324'),(91,39,1,'ACCEPT','2026-12-15 02:34:44.373','2026-12-15 02:34:44.412','2026-12-15 06:34:44.373',1,'2026-12-15 02:34:44.373'),(92,39,1,'REPAIR','2026-12-15 02:34:44.412','2026-12-15 02:34:44.554','2026-12-17 02:34:44.412',1,'2026-12-15 02:34:44.412'),(93,39,1,'ACCEPTANCE','2026-12-15 02:34:44.554','2026-12-15 02:34:44.603',NULL,NULL,'2026-12-15 02:34:44.554'),(94,39,2,'REWORK','2026-12-15 02:34:44.603','2026-12-15 02:34:44.651',NULL,NULL,'2026-12-15 02:34:44.603'),(95,39,2,'DISPATCH','2026-12-15 02:34:44.651','2026-12-15 02:34:44.664',NULL,NULL,'2026-12-15 02:34:44.651'),(96,39,2,'ACCEPT','2026-12-15 02:34:44.664','2026-12-15 02:34:44.704','2026-12-15 06:34:44.664',1,'2026-12-15 02:34:44.664'),(97,39,2,'REPAIR','2026-12-15 02:34:44.703','2026-12-15 02:34:44.749','2026-12-17 02:34:44.703',1,'2026-12-15 02:34:44.704'),(98,39,2,'ACCEPTANCE','2026-12-15 02:34:44.749','2026-12-15 02:34:44.768',NULL,NULL,'2026-12-15 02:34:44.749'),(99,40,1,'DISPATCH','2026-12-15 02:40:05.156','2026-12-15 02:40:05.195','2026-12-15 06:40:05.156',1,'2026-12-15 02:40:05.157'),(100,40,1,'ACCEPT','2026-12-15 02:40:05.195','2026-12-15 02:40:05.353','2026-12-15 06:40:05.195',1,'2026-12-15 02:40:05.195'),(101,40,1,'REPAIR','2026-12-15 02:40:05.353','2026-12-15 02:40:05.740','2026-12-17 02:40:05.353',1,'2026-12-15 02:40:05.353'),(102,40,1,'DISPATCH','2026-12-15 02:40:05.740','2026-12-15 02:40:05.753',NULL,NULL,'2026-12-15 02:40:05.740'),(103,40,1,'ACCEPT','2026-12-15 02:40:05.752','2026-12-15 02:40:05.783','2026-12-15 06:40:05.752',1,'2026-12-15 02:40:05.753'),(104,40,1,'REPAIR','2026-12-15 02:40:05.782','2026-12-15 02:40:05.831','2026-12-17 02:40:05.782',1,'2026-12-15 02:40:05.783'),(105,40,1,'ACCEPTANCE','2026-12-15 02:40:05.831','2026-12-15 02:40:05.860',NULL,NULL,'2026-12-15 02:40:05.831'),(106,41,1,'DISPATCH','2026-12-15 04:01:36.492','2026-12-15 04:01:36.545','2026-12-15 08:01:36.492',1,'2026-12-15 04:01:36.494'),(107,41,1,'ACCEPT','2026-12-15 04:01:36.545','2026-12-15 04:01:36.601','2026-12-15 08:01:36.545',1,'2026-12-15 04:01:36.545'),(108,41,1,'REPAIR','2026-12-15 04:01:36.600','2026-12-15 04:01:36.925','2026-12-17 04:01:36.600',1,'2026-12-15 04:01:36.601'),(109,41,1,'ACCEPTANCE','2026-12-15 04:01:36.925','2026-12-15 04:01:37.012',NULL,NULL,'2026-12-15 04:01:36.925'),(110,41,2,'REWORK','2026-12-15 04:01:37.012','2026-12-15 04:01:37.098',NULL,NULL,'2026-12-15 04:01:37.012'),(111,41,2,'DISPATCH','2026-12-15 04:01:37.098','2026-12-15 04:01:37.124',NULL,NULL,'2026-12-15 04:01:37.098'),(112,41,2,'ACCEPT','2026-12-15 04:01:37.123','2026-12-15 04:01:37.201','2026-12-15 08:01:37.123',1,'2026-12-15 04:01:37.124'),(113,41,2,'REPAIR','2026-12-15 04:01:37.201','2026-12-15 04:01:37.291','2026-12-17 04:01:37.201',1,'2026-12-15 04:01:37.201'),(114,41,2,'ACCEPTANCE','2026-12-15 04:01:37.291','2026-12-15 04:01:37.331',NULL,NULL,'2026-12-15 04:01:37.291'),(115,42,1,'DISPATCH','2026-12-15 05:23:26.844','2026-12-15 05:23:46.375','2026-12-15 09:23:26.844',1,'2026-12-15 05:23:26.856'),(116,42,1,'ACCEPT','2026-12-15 05:23:46.374','2026-12-15 05:30:09.422','2026-12-15 09:23:46.374',1,'2026-12-15 05:23:46.375'),(117,42,1,'REPAIR','2026-12-15 05:30:09.422','2026-12-15 05:31:25.973','2026-12-17 05:30:09.422',1,'2026-12-15 05:30:09.422'),(118,42,1,'ACCEPTANCE','2026-12-15 05:31:25.973','2026-12-15 05:32:54.025',NULL,NULL,'2026-12-15 05:31:25.973'),(119,42,2,'REWORK','2026-12-15 05:32:54.025','2026-12-15 05:39:57.806',NULL,NULL,'2026-12-15 05:32:54.025'),(120,42,2,'DISPATCH','2026-12-15 05:39:57.806','2026-12-15 05:39:57.808',NULL,NULL,'2026-12-15 05:39:57.806'),(121,42,2,'ACCEPT','2026-12-15 05:39:57.808','2026-12-15 05:49:34.123','2026-12-15 09:39:57.808',1,'2026-12-15 05:39:57.808'),(122,42,2,'REPAIR','2026-12-15 05:49:34.123','2026-12-15 05:51:07.478','2026-12-17 05:49:34.123',1,'2026-12-15 05:49:34.123'),(123,42,2,'ACCEPTANCE','2026-12-15 05:51:07.478','2026-12-15 05:51:55.527',NULL,NULL,'2026-12-15 05:51:07.478'),(124,43,1,'DISPATCH','2026-12-15 06:10:49.226','2026-12-15 06:11:37.460','2026-12-15 10:10:49.226',1,'2026-12-15 06:10:49.226'),(125,43,1,'ACCEPT','2026-12-15 06:11:37.460','2026-12-15 06:13:03.442','2026-12-15 10:11:37.460',1,'2026-12-15 06:11:37.460'),(126,43,1,'REPAIR','2026-12-15 06:13:03.442','2026-12-15 06:15:22.465','2026-12-17 06:13:03.442',1,'2026-12-15 06:13:03.442'),(127,43,1,'ACCEPTANCE','2026-12-15 06:15:22.465','2026-12-15 06:16:39.943',NULL,NULL,'2026-12-15 06:15:22.465'),(128,44,1,'DISPATCH','2026-12-15 06:21:45.596','2026-12-15 06:22:20.493','2026-12-15 10:21:45.596',1,'2026-12-15 06:21:45.608'),(129,10,1,'DISPATCH','2026-12-15 06:21:56.810',NULL,'2026-12-15 10:21:56.810',1,'2026-12-15 06:21:56.810'),(130,44,1,'ACCEPT','2026-12-15 06:22:20.493','2026-12-15 06:22:56.879','2026-12-15 10:22:20.493',1,'2026-12-15 06:22:20.493'),(131,44,1,'REPAIR','2026-12-15 06:22:56.879',NULL,'2026-12-17 06:22:56.879',1,'2026-12-15 06:22:56.879');
/*!40000 ALTER TABLE `order_phase_sla` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `repair_acceptance`
--

DROP TABLE IF EXISTS `repair_acceptance`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `repair_acceptance` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `order_id` bigint NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
  `repair_round` int NOT NULL COMMENT '维修轮次（与 repair_order.repair_round 对应，初次为1）',
  `reporter_id` bigint NOT NULL COMMENT '验收人用户ID（逻辑关联 sys_user.id，仅限原报修人）',
  `passed` tinyint(1) NOT NULL COMMENT '验收是否通过：1-通过，0-不通过（触发返修）',
  `reason` varchar(500) DEFAULT NULL COMMENT '验收说明或失败原因（passed=0 时必填）',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  `updated_at` datetime(3) NOT NULL COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_acceptance_order_round` (`order_id`,`repair_round`),
  KEY `idx_acceptance_reporter_time` (`reporter_id`,`created_at`),
  CONSTRAINT `chk_acceptance_passed` CHECK ((`passed` in (0,1))),
  CONSTRAINT `chk_acceptance_reason_required` CHECK (((`passed` = 1) or ((`reason` is not null) and (char_length(trim(`reason`)) > 0)))),
  CONSTRAINT `chk_acceptance_round` CHECK ((`repair_round` >= 1))
) ENGINE=InnoDB AUTO_INCREMENT=17 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-工单维修验收记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `repair_acceptance`
--

LOCK TABLES `repair_acceptance` WRITE;
/*!40000 ALTER TABLE `repair_acceptance` DISABLE KEYS */;
INSERT INTO `repair_acceptance` VALUES (1,1,1,2,1,'复测通过','2026-12-01 04:20:00.000','2026-12-01 04:20:00.000'),(2,2,1,2,0,'接口仍渗水，需返修','2026-12-02 03:40:00.000','2026-12-02 03:40:00.000'),(3,2,2,2,1,'复测通过','2026-12-02 09:00:00.000','2026-12-02 09:00:00.000'),(4,3,1,2,1,'复测通过','2026-12-03 04:20:00.000','2026-12-03 04:20:00.000'),(5,8,1,2,1,'复测通过','2026-12-07 07:30:00.000','2026-12-07 07:30:00.000'),(6,32,1,2,1,'复测通过','2026-12-14 01:44:04.943','2026-12-14 01:44:04.943'),(7,31,1,2,0,'R5 人工验收：问题仍可复现，请复查并返修。','2026-12-14 04:13:10.561','2026-12-14 04:13:10.561'),(8,30,1,2,1,'R5 test: 确认恢复使用','2026-12-14 04:14:19.982','2026-12-14 04:14:19.982'),(9,39,1,2,0,'M4-TEST-FINAL-20261215023442','2026-12-15 02:34:44.603','2026-12-15 02:34:44.603'),(10,39,2,2,1,'','2026-12-15 02:34:44.768','2026-12-15 02:34:44.768'),(11,40,1,2,1,'','2026-12-15 02:40:05.857','2026-12-15 02:40:05.857'),(12,41,1,2,0,'M4-TEST-R7-20261215040136','2026-12-15 04:01:37.006','2026-12-15 04:01:37.006'),(13,41,2,2,1,'','2026-12-15 04:01:37.327','2026-12-15 04:01:37.327'),(14,42,1,2,0,'还是存在问题','2026-12-15 05:32:54.023','2026-12-15 05:32:54.023'),(15,42,2,2,1,NULL,'2026-12-15 05:51:55.522','2026-12-15 05:51:55.522'),(16,43,1,2,1,NULL,'2026-12-15 06:16:39.943','2026-12-15 06:16:39.943');
/*!40000 ALTER TABLE `repair_acceptance` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `repair_evaluation`
--

DROP TABLE IF EXISTS `repair_evaluation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `repair_evaluation` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `order_id` bigint NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id，每单仅评价一次）',
  `reporter_id` bigint NOT NULL COMMENT '评价人用户ID（逻辑关联 sys_user.id，仅限原报修人）',
  `worker_id` bigint NOT NULL COMMENT '维修人员档案ID（必须引用 worker_profile.id，严禁填 user_id）',
  `speed_score` tinyint NOT NULL COMMENT '响应与维修速度评分（1-5星）',
  `attitude_score` tinyint NOT NULL COMMENT '服务态度评分（1-5星）',
  `quality_score` tinyint NOT NULL COMMENT '维修质量评分（1-5星）',
  `content` varchar(1000) DEFAULT NULL COMMENT '文字评价内容（可选）',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  `updated_at` datetime(3) NOT NULL COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_evaluation_order` (`order_id`),
  KEY `idx_evaluation_worker_time` (`worker_id`,`created_at`),
  KEY `idx_evaluation_reporter_time` (`reporter_id`,`created_at`),
  CONSTRAINT `chk_eval_attitude` CHECK ((`attitude_score` between 1 and 5)),
  CONSTRAINT `chk_eval_quality` CHECK ((`quality_score` between 1 and 5)),
  CONSTRAINT `chk_eval_speed` CHECK ((`speed_score` between 1 and 5))
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-工单服务质量评价表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `repair_evaluation`
--

LOCK TABLES `repair_evaluation` WRITE;
/*!40000 ALTER TABLE `repair_evaluation` DISABLE KEYS */;
INSERT INTO `repair_evaluation` VALUES (1,1,2,4,5,5,5,'历史测试评价','2026-12-01 04:30:00.000','2026-12-01 04:30:00.000'),(2,2,2,4,4,4,4,'历史测试评价','2026-12-02 09:10:00.000','2026-12-02 09:10:00.000'),(3,8,2,4,3,3,3,'历史测试评价','2026-12-07 07:40:00.000','2026-12-07 07:40:00.000'),(4,32,2,4,4,4,4,'R5 人工验收：服务评价保存核验。','2026-12-14 04:13:12.532','2026-12-14 04:13:12.532'),(6,39,2,5,4,5,5,'M4-TEST-FINAL-20261215023442','2026-12-15 02:34:44.826','2026-12-15 02:34:44.826'),(8,41,2,5,4,5,5,'M4-TEST-R7-20261215040136','2026-12-15 04:01:37.396','2026-12-15 04:01:37.396'),(10,42,2,4,5,5,5,NULL,'2026-12-15 05:52:13.974','2026-12-15 05:52:13.974');
/*!40000 ALTER TABLE `repair_evaluation` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `repair_order`
--

DROP TABLE IF EXISTS `repair_order`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `repair_order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `order_no` varchar(64) NOT NULL COMMENT '工单号 WX + yyyyMMdd + 全局唯一ID',
  `reporter_id` bigint NOT NULL COMMENT '报修人用户ID（逻辑关联 sys_user.id）',
  `worker_id` bigint DEFAULT NULL COMMENT '受理维修人员档案ID（逻辑关联 worker_profile.id）',
  `category_id` bigint NOT NULL COMMENT '故障类别ID（逻辑关联 M1 字典）',
  `location_id` bigint NOT NULL COMMENT '报修位置ID（逻辑关联 M1 字典）',
  `campus_id` bigint DEFAULT NULL COMMENT '冗余根校区ID（创建时由 M1 校区树解析快照，供统计与通知隔离）',
  `title` varchar(255) NOT NULL COMMENT '工单标题',
  `description` text COMMENT '故障详细描述',
  `priority` varchar(20) NOT NULL DEFAULT 'NORMAL' COMMENT '优先级：LOW/NORMAL/HIGH/URGENT',
  `status` varchar(32) NOT NULL COMMENT '主状态：PENDING_REVIEW/NEED_INFO/REJECTED/TO_ASSIGN/ASSIGNED/PROCESSING/TO_ACCEPT/REWORK/COMPLETED/CANCELLED',
  `version` bigint NOT NULL DEFAULT '0' COMMENT '乐观锁版本号，每次主状态变更 +1',
  `repair_round` int NOT NULL DEFAULT '1' COMMENT '维修轮次，首次为1，返修递增',
  `sla_rule_version` bigint DEFAULT NULL COMMENT '派单时所依据的 SLA 规则版本快照（G1 方案B预留，供统计口径关联）',
  `phase_started_at` datetime(3) DEFAULT NULL COMMENT '当前阶段开始时间（UTC），用于 SLA 计算',
  `deadline` datetime(3) DEFAULT NULL COMMENT '当前阶段截止时间（UTC），派单/接单时按 SLA 规则快照',
  `consecutive_timeout_reassigns` int NOT NULL DEFAULT '0' COMMENT '跨轮连续超时重派次数，返修后清零',
  `request_key` varchar(64) DEFAULT NULL COMMENT '客户端幂等键（Idempotency-Key）',
  `review_reason` varchar(500) DEFAULT NULL COMMENT '审核驳回/补充资料原因',
  `cancel_reason` varchar(500) DEFAULT NULL COMMENT '撤销原因',
  `completed_at` datetime(3) DEFAULT NULL COMMENT '完成时间（UTC）',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  `updated_at` datetime(3) NOT NULL COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  UNIQUE KEY `uk_order_reporter_request` (`reporter_id`,`request_key`),
  KEY `idx_order_status_deadline` (`status`,`deadline`),
  KEY `idx_order_reporter_time` (`reporter_id`,`created_at`),
  KEY `idx_order_worker_status` (`worker_id`,`status`),
  KEY `idx_order_status_phase` (`status`,`phase_started_at`),
  CONSTRAINT `chk_order_reassign` CHECK ((`consecutive_timeout_reassigns` >= 0)),
  CONSTRAINT `chk_order_round` CHECK ((`repair_round` >= 1)),
  CONSTRAINT `chk_order_version` CHECK ((`version` >= 0))
) ENGINE=InnoDB AUTO_INCREMENT=45 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M2-报修工单主表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `repair_order`
--

LOCK TABLES `repair_order` WRITE;
/*!40000 ALTER TABLE `repair_order` DISABLE KEYS */;
INSERT INTO `repair_order` VALUES (1,'M4-GOLD-O1',2,4,1,6,1,'历史-教学楼漏水','M4本地人工验收种子数据','HIGH','COMPLETED',5,1,1,NULL,NULL,0,NULL,NULL,NULL,'2026-12-01 04:20:00.000','2026-12-01 01:55:00.000','2026-12-01 04:20:00.000'),(2,'M4-GOLD-O2',2,4,1,6,1,'历史-管网渗漏返修','M4本地人工验收种子数据','HIGH','COMPLETED',9,2,1,NULL,NULL,0,NULL,NULL,NULL,'2026-12-02 09:00:00.000','2026-12-02 01:55:00.000','2026-12-02 09:00:00.000'),(3,'M4-GOLD-O3',2,5,2,6,1,'历史-空调不制冷','M4本地人工验收种子数据','NORMAL','COMPLETED',5,1,1,NULL,NULL,0,NULL,NULL,NULL,'2026-12-03 04:20:00.000','2026-12-03 01:55:00.000','2026-12-03 04:20:00.000'),(4,'M4-GOLD-O4',2,5,2,6,1,'历史-空调异响','M4本地人工验收种子数据','HIGH','PROCESSING',3,1,1,'2026-12-04 03:30:00.000','2026-12-04 11:30:00.000',0,NULL,NULL,NULL,NULL,'2026-12-04 01:55:00.000','2026-12-04 03:30:00.000'),(5,'M4-GOLD-O5',2,NULL,1,6,1,'历史-报修撤回','M4本地人工验收种子数据','NORMAL','CANCELLED',0,1,NULL,NULL,NULL,0,NULL,NULL,NULL,NULL,'2026-12-04 03:00:00.000','2026-12-04 03:01:00.000'),(6,'M4-GOLD-O6',2,NULL,4,6,1,'历史-无效报修驳回','M4本地人工验收种子数据','NORMAL','REJECTED',0,1,NULL,NULL,NULL,0,NULL,NULL,NULL,NULL,'2026-12-05 02:00:00.000','2026-12-05 02:01:00.000'),(7,'M4-GOLD-O7',2,NULL,2,11,2,'历史-延安路待派单','M4本地人工验收种子数据','NORMAL','TO_ASSIGN',1,1,NULL,'2026-12-06 02:01:00.000',NULL,0,NULL,NULL,NULL,NULL,'2026-12-06 02:00:00.000','2026-12-06 02:01:00.000'),(8,'M4-GOLD-O8',2,4,1,11,2,'历史-延安路紧急抢修','M4本地人工验收种子数据','URGENT','COMPLETED',5,1,1,NULL,NULL,0,NULL,NULL,NULL,'2026-12-07 07:30:00.000','2026-12-07 01:55:00.000','2026-12-07 07:30:00.000'),(9,'M4-TEST-PAGE-01',2,5,1,6,1,'分页测试-01','M4本地人工验收种子数据','NORMAL','ASSIGNED',2,1,1,'2026-12-14 13:19:48.709','2026-12-14 17:19:48.709',0,NULL,NULL,NULL,NULL,'2026-12-14 02:32:04.943','2026-12-14 13:19:48.709'),(10,'M4-TEST-PAGE-02',2,NULL,1,7,1,'分页测试-02','M4本地人工验收种子数据','NORMAL','TO_ASSIGN',1,1,1,'2026-12-15 06:21:56.810','2026-12-15 10:21:56.810',0,NULL,NULL,NULL,NULL,'2026-12-14 02:31:04.943','2026-12-15 06:21:56.810'),(11,'M4-TEST-PAGE-03',2,NULL,1,6,1,'分页测试-03','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:30:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:30:04.943','2026-12-14 02:30:04.943'),(12,'M4-TEST-PAGE-04',2,NULL,1,7,1,'分页测试-04','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:29:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:29:04.943','2026-12-14 02:29:04.943'),(13,'M4-TEST-PAGE-05',2,NULL,1,6,1,'分页测试-05','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:28:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:28:04.943','2026-12-14 02:28:04.943'),(14,'M4-TEST-PAGE-06',2,NULL,1,7,1,'分页测试-06','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:27:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:27:04.943','2026-12-14 02:27:04.943'),(15,'M4-TEST-PAGE-07',2,NULL,1,6,1,'分页测试-07','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:26:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:26:04.943','2026-12-14 02:26:04.943'),(16,'M4-TEST-PAGE-08',2,NULL,1,7,1,'分页测试-08','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:25:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:25:04.943','2026-12-14 02:25:04.943'),(17,'M4-TEST-PAGE-09',2,NULL,1,6,1,'分页测试-09','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:24:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:24:04.943','2026-12-14 02:24:04.943'),(18,'M4-TEST-PAGE-10',2,NULL,1,7,1,'分页测试-10','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:23:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:23:04.943','2026-12-14 02:23:04.943'),(19,'M4-TEST-PAGE-11',2,NULL,1,6,1,'分页测试-11','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:22:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:22:04.943','2026-12-14 02:22:04.943'),(20,'M4-TEST-PAGE-12',2,NULL,1,7,1,'分页测试-12','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:21:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:21:04.943','2026-12-14 02:21:04.943'),(21,'M4-TEST-PAGE-13',2,NULL,1,6,1,'分页测试-13','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:20:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:20:04.943','2026-12-14 02:20:04.943'),(22,'M4-TEST-PAGE-14',2,NULL,1,7,1,'分页测试-14','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:19:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:19:04.943','2026-12-14 02:19:04.943'),(23,'M4-TEST-PAGE-15',2,NULL,1,6,1,'分页测试-15','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:18:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:18:04.943','2026-12-14 02:18:04.943'),(24,'M4-TEST-PAGE-16',2,NULL,1,7,1,'分页测试-16','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:17:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:17:04.943','2026-12-14 02:17:04.943'),(25,'M4-TEST-PAGE-17',2,NULL,1,6,1,'分页测试-17','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:16:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:16:04.943','2026-12-14 02:16:04.943'),(26,'M4-TEST-PAGE-18',2,NULL,1,7,1,'分页测试-18','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:15:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:15:04.943','2026-12-14 02:15:04.943'),(27,'M4-TEST-PAGE-19',2,NULL,1,6,1,'分页测试-19','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:14:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:14:04.943','2026-12-14 02:14:04.943'),(28,'M4-TEST-PAGE-20',2,NULL,1,7,1,'分页测试-20','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:13:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:13:04.943','2026-12-14 02:13:04.943'),(29,'M4-TEST-PAGE-21',2,NULL,1,6,1,'分页测试-21','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:12:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:12:04.943','2026-12-14 02:12:04.943'),(30,'M4-TEST-PASS',2,4,1,6,1,'人工-验收通过','M4本地人工验收种子数据','NORMAL','COMPLETED',5,1,1,'2026-12-14 04:14:19.986',NULL,0,NULL,NULL,NULL,'2026-12-14 04:14:19.991','2026-12-14 00:54:04.943','2026-12-14 04:14:19.991'),(31,'M4-TEST-FAIL',2,4,1,6,1,'人工-验收失败返修','M4本地人工验收种子数据','NORMAL','ASSIGNED',7,2,1,'2026-12-14 04:23:26.944','2026-12-14 08:23:26.944',0,NULL,NULL,NULL,NULL,'2026-12-14 00:54:04.943','2026-12-14 04:23:26.944'),(32,'M4-TEST-EVAL',2,4,1,6,1,'人工-已完成待评价','M4本地人工验收种子数据','NORMAL','COMPLETED',5,1,1,NULL,NULL,0,NULL,NULL,NULL,'2026-12-14 01:44:04.943','2026-12-14 00:34:04.943','2026-12-14 01:44:04.943'),(33,'M4-TEST-URGE',2,4,1,6,1,'人工-催办及维修中','M4本地人工验收种子数据','NORMAL','PROCESSING',3,1,1,'2026-12-14 02:29:04.943','2026-12-16 02:29:04.943',0,NULL,NULL,NULL,NULL,'2026-12-14 02:19:04.943','2026-12-14 02:29:04.943'),(34,'M4-TEST-TIMEOUT',2,4,1,6,1,'人工-接单超时扫描','M4本地人工验收种子数据','URGENT','ASSIGNED',2,1,1,'2026-12-14 01:19:04.943','2026-12-14 01:34:04.943',0,NULL,NULL,NULL,NULL,'2026-12-14 01:14:04.943','2026-12-14 01:19:04.943'),(35,'M4-TEST-REPAIR-TIMEOUT',2,5,1,6,1,'人工-维修超时扫描','M4本地人工验收种子数据','HIGH','PROCESSING',3,1,1,'2026-12-13 17:34:04.943','2026-12-14 01:34:04.943',0,NULL,NULL,NULL,NULL,'2026-12-13 17:24:04.943','2026-12-13 17:34:04.943'),(36,'M4-TEST-DISPATCH',2,4,1,6,1,'人工-待派单','M4本地人工验收种子数据','NORMAL','ASSIGNED',2,1,1,'2026-12-14 13:19:48.723','2026-12-14 17:19:48.723',0,NULL,NULL,NULL,NULL,'2026-12-14 02:24:04.943','2026-12-14 13:19:48.723'),(37,'M4-TEST-CAMPUS-B',3,NULL,1,11,2,'人工-跨校区权限','M4本地人工验收种子数据','NORMAL','PENDING_REVIEW',0,1,NULL,'2026-12-14 02:24:04.943',NULL,0,NULL,NULL,NULL,NULL,'2026-12-14 02:24:04.943','2026-12-14 02:24:04.943'),(38,'WX20261214BA5D35DBD35B',3,NULL,1,1,1,'M4-R7-ATT-20261214','教学楼教室照明设备故障，部分灯具无法正常点亮，\n用于第七轮跨模块真实业务及附件验收。','NORMAL','TO_ASSIGN',1,1,1,'2026-12-14 13:13:11.624','2026-12-14 17:13:11.624',0,'e1d91e59-0f99-4bd7-b274-c26058d8c7ac',NULL,NULL,NULL,'2026-12-14 13:12:34.769','2026-12-14 13:13:11.639'),(39,'WX202612156231F2E2245E',2,5,1,6,1,'M4-TEST-FINAL-20261215023442','M4-TEST-FINAL-20261215023442','NORMAL','COMPLETED',10,2,1,'2026-12-15 02:34:44.768',NULL,0,'M4-TEST-FINAL-20261215023442',NULL,NULL,'2026-12-15 02:34:44.768','2026-12-15 02:34:44.280','2026-12-15 02:34:44.768'),(40,'WX2026121586C1B401430F',2,5,1,6,1,'M4-TEST-INVENTORY-20261215024005','M4-TEST-INVENTORY-20261215024005','NORMAL','COMPLETED',8,1,1,'2026-12-15 02:40:05.858',NULL,0,'M4-TEST-INVENTORY-20261215024005',NULL,NULL,'2026-12-15 02:40:05.860','2026-12-15 02:40:05.129','2026-12-15 02:40:05.860'),(41,'WX2026121557F2BB352253',2,5,1,6,1,'M4-TEST-R7-20261215040136','M4-TEST-R7-20261215040136','NORMAL','COMPLETED',10,2,1,'2026-12-15 04:01:37.330',NULL,0,'M4-TEST-R7-20261215040136',NULL,NULL,'2026-12-15 04:01:37.331','2026-12-15 04:01:36.430','2026-12-15 04:01:37.331'),(42,'WX20261215F880189E6457',2,4,5,6,1,'M4-TEST-R8-01 第一教学楼教室照明故障','灯无法正常照明','NORMAL','COMPLETED',10,2,1,'2026-12-15 05:51:55.525',NULL,0,'e187e510-5ed1-499d-8d1c-cb1c98e3450c',NULL,NULL,'2026-12-15 05:51:55.527','2026-12-15 05:23:00.557','2026-12-15 05:51:55.527'),(43,'WX20261215C78645AEC111',2,5,2,7,1,'空调不制冷',NULL,'NORMAL','COMPLETED',5,1,1,'2026-12-15 06:16:39.943',NULL,0,'44ed858d-df09-4e9e-a0b3-dce14909c893',NULL,NULL,'2026-12-15 06:16:39.943','2026-12-15 06:09:50.296','2026-12-15 06:16:39.943'),(44,'WX20261215C1EB5D8E35D8',2,4,2,8,1,'空调不制冷',NULL,'NORMAL','PROCESSING',3,1,1,'2026-12-15 06:22:56.879','2026-12-17 06:22:56.879',0,'4158ae9c-0761-4859-8240-868189bcba77',NULL,NULL,NULL,'2026-12-15 06:20:53.060','2026-12-15 06:22:56.879');
/*!40000 ALTER TABLE `repair_order` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `repair_record`
--

DROP TABLE IF EXISTS `repair_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `repair_record` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `order_id` bigint NOT NULL COMMENT '工单 repair_order.id，跨模块逻辑外键',
  `repair_round` int NOT NULL COMMENT '维修轮次，首次分配为1，重派/返修递增',
  `worker_id` bigint NOT NULL COMMENT '维修人员 worker_profile.id，不是用户ID',
  `progress` varchar(20) NOT NULL DEFAULT 'INSPECTING' COMMENT '维修子状态：INSPECTING/WAITING_MATERIAL/PROCESSING',
  `diagnosis` varchar(500) DEFAULT NULL COMMENT '故障原因/诊断',
  `measures` text COMMENT '维修措施',
  `started_at` datetime(3) NOT NULL COMMENT '本轮接单时间',
  `finished_at` datetime(3) DEFAULT NULL COMMENT '提交维修结果时间；未提交为空',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，统一 UTC',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，统一 UTC',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_repair_record_order_round` (`order_id`,`repair_round`),
  KEY `idx_repair_record_worker_started` (`worker_id`,`started_at`),
  KEY `idx_repair_record_order` (`order_id`),
  CONSTRAINT `chk_repair_record_progress` CHECK ((`progress` in (_utf8mb4'INSPECTING',_utf8mb4'WAITING_MATERIAL',_utf8mb4'PROCESSING'))),
  CONSTRAINT `chk_repair_record_round` CHECK ((`repair_round` >= 1))
) ENGINE=InnoDB AUTO_INCREMENT=21 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='维修记录（按工单轮次唯一）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `repair_record`
--

LOCK TABLES `repair_record` WRITE;
/*!40000 ALTER TABLE `repair_record` DISABLE KEYS */;
INSERT INTO `repair_record` VALUES (1,1,1,4,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-01 02:10:00.000','2026-12-01 04:10:00.000','2026-12-01 02:10:00.000','2026-12-01 04:10:00.000'),(2,2,1,4,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-02 02:20:00.000','2026-12-02 03:20:00.000','2026-12-02 02:20:00.000','2026-12-02 03:20:00.000'),(3,2,2,4,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-02 05:40:00.000','2026-12-02 08:40:00.000','2026-12-02 05:40:00.000','2026-12-02 08:40:00.000'),(4,3,1,5,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-03 02:30:00.000','2026-12-03 04:10:00.000','2026-12-03 02:30:00.000','2026-12-03 04:10:00.000'),(5,4,1,5,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-04 03:30:00.000',NULL,'2026-12-04 03:30:00.000','2026-12-04 03:30:00.000'),(6,8,1,4,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-07 02:15:00.000','2026-12-07 07:15:00.000','2026-12-07 02:15:00.000','2026-12-07 07:15:00.000'),(7,30,1,4,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-14 01:04:04.943','2026-12-14 01:54:04.943','2026-12-14 01:04:04.943','2026-12-14 01:54:04.943'),(8,31,1,5,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-14 01:04:04.943','2026-12-14 01:54:04.943','2026-12-14 01:04:04.943','2026-12-14 01:54:04.943'),(9,32,1,4,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-14 00:44:04.943','2026-12-14 01:34:04.943','2026-12-14 00:44:04.943','2026-12-14 01:34:04.943'),(10,33,1,4,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-14 02:29:04.943',NULL,'2026-12-14 02:29:04.943','2026-12-14 02:29:04.943'),(11,35,1,5,'PROCESSING','人工测试故障诊断','人工测试维修措施','2026-12-13 17:34:04.943',NULL,'2026-12-13 17:34:04.943','2026-12-13 17:34:04.943'),(12,39,1,4,'PROCESSING','M4-TEST-FINAL-20261215023442','M4-TEST-FINAL-20261215023442','2026-12-15 02:34:44.417','2026-12-15 02:34:44.554','2026-12-14 18:34:44.429','2026-12-14 18:34:44.555'),(13,39,2,5,'PROCESSING','M4-TEST-FINAL-20261215023442','M4-TEST-FINAL-20261215023442','2026-12-15 02:34:44.707','2026-12-15 02:34:44.747','2026-12-14 18:34:44.708','2026-12-14 18:34:44.747'),(14,40,1,4,'PROCESSING','M4-TEST-INVENTORY-20261215024005','M4-TEST-INVENTORY-20261215024005','2026-12-15 02:40:05.357','2026-12-15 02:40:05.827','2026-12-14 18:40:05.357','2026-12-14 18:40:05.827'),(15,41,1,4,'PROCESSING','M4-TEST-R7-20261215040136','M4-TEST-R7-20261215040136','2026-12-15 04:01:36.606','2026-12-15 04:01:36.918','2026-12-14 20:01:36.610','2026-12-14 20:01:36.920'),(16,41,2,5,'PROCESSING','M4-TEST-R7-20261215040136','M4-TEST-R7-20261215040136','2026-12-15 04:01:37.207','2026-12-15 04:01:37.288','2026-12-14 20:01:37.207','2026-12-14 20:01:37.288'),(17,42,1,5,'PROCESSING','灯带需要更换','更换灯带','2026-12-15 05:30:09.439','2026-12-15 05:31:25.973','2026-12-14 21:30:09.460','2026-12-14 21:31:25.978'),(18,42,2,4,'PROCESSING','需要重新更换灯带','已更换灯带','2026-12-15 05:49:34.123','2026-12-15 05:51:07.473','2026-12-14 21:49:34.132','2026-12-14 21:51:07.474'),(19,43,1,5,'WAITING_MATERIAL','需更换滤网','更换滤网','2026-12-15 06:13:03.460','2026-12-15 06:15:22.459','2026-12-14 22:13:03.461','2026-12-14 22:15:22.461'),(20,44,1,4,'INSPECTING',NULL,NULL,'2026-12-15 06:22:56.879',NULL,'2026-12-14 22:22:56.889','2026-12-14 22:22:56.889');
/*!40000 ALTER TABLE `repair_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sla_event`
--

DROP TABLE IF EXISTS `sla_event`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sla_event` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `order_id` bigint NOT NULL COMMENT '工单ID（逻辑关联 repair_order.id）',
  `repair_round` int NOT NULL COMMENT '触发事件时的维修轮次（与 repair_order.repair_round 对应）',
  `event_key` varchar(128) NOT NULL COMMENT '幂等事件键：orderId:repairRound:phaseVersion:eventType',
  `phase_version` bigint NOT NULL COMMENT '触发事件时的工单阶段版本（或提醒窗口序号）',
  `event_type` varchar(32) NOT NULL COMMENT '事件类型：ACCEPT_TIMEOUT / REPAIR_TIMEOUT / TO_ASSIGN_REMIND / TO_ACCEPT_REMIND',
  `status` varchar(32) NOT NULL COMMENT '事件状态机：PENDING / PROCESSING / RETRY_WAIT / NOTIFIED / REASSIGNED / SKIPPED_CONFLICT / ESCALATED / FAILED',
  `retry_count` int NOT NULL DEFAULT '0' COMMENT '事件执行重试次数（仅统计瞬时故障重试，上限3次；与业务接单超时自动重派上限2次解耦）',
  `next_retry_at` datetime(3) DEFAULT NULL COMMENT '下一次可重试执行时间（UTC，仅 PENDING/RETRY_WAIT 有效）',
  `last_error` varchar(255) DEFAULT NULL COMMENT '最近一次执行失败异常摘要（便于排查）',
  `deadline` datetime(3) NOT NULL COMMENT '触发该事件时的阶段截止时间快照（UTC；周期提醒类存计算出的触发阈值 phase_started_at + 4h*n / 24h*n）',
  `detected_at` datetime(3) NOT NULL COMMENT '定时任务首次扫描发现时间（UTC）',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  `updated_at` datetime(3) NOT NULL COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sla_event_key` (`event_key`),
  KEY `idx_sla_event_order_round_type` (`order_id`,`event_type`,`status`,`repair_round`),
  KEY `idx_sla_event_status_detected` (`status`,`detected_at`),
  KEY `idx_sla_event_retry_scan` (`status`,`next_retry_at`),
  CONSTRAINT `chk_sla_event_round` CHECK ((`repair_round` >= 1)),
  CONSTRAINT `chk_sla_retry_count` CHECK ((`retry_count` >= 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-SLA超时监控与幂等事件表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sla_event`
--

LOCK TABLES `sla_event` WRITE;
/*!40000 ALTER TABLE `sla_event` DISABLE KEYS */;
/*!40000 ALTER TABLE `sla_event` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sla_rule`
--

DROP TABLE IF EXISTS `sla_rule`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sla_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `priority` varchar(16) NOT NULL COMMENT '工单优先级：URGENT / HIGH / NORMAL',
  `version` int NOT NULL COMMENT '规则版本号（同优先级递增，从1开始）',
  `accept_minutes` int NOT NULL COMMENT '接单时限（分钟，自本轮派单起算）',
  `repair_minutes` int NOT NULL COMMENT '维修时限（分钟，自本轮接单起算）',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用：1-启用，0-停用',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间（UTC）',
  `updated_at` datetime(3) NOT NULL COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sla_rule_priority_version` (`priority`,`version`),
  KEY `idx_sla_rule_priority_enabled` (`priority`,`enabled`),
  CONSTRAINT `chk_sla_accept_minutes` CHECK ((`accept_minutes` > 0)),
  CONSTRAINT `chk_sla_enabled` CHECK ((`enabled` in (0,1))),
  CONSTRAINT `chk_sla_repair_minutes` CHECK ((`repair_minutes` > 0)),
  CONSTRAINT `chk_sla_version` CHECK ((`version` >= 1))
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='M4-SLA时限规则版本表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sla_rule`
--

LOCK TABLES `sla_rule` WRITE;
/*!40000 ALTER TABLE `sla_rule` DISABLE KEYS */;
INSERT INTO `sla_rule` VALUES (1,'URGENT',1,15,120,1,'2026-12-10 16:07:01.653','2026-12-10 16:07:01.653'),(2,'HIGH',1,60,480,1,'2026-12-10 16:07:01.653','2026-12-10 16:07:01.653'),(3,'NORMAL',1,240,2880,1,'2026-12-10 16:07:01.653','2026-12-10 16:07:01.653');
/*!40000 ALTER TABLE `sla_rule` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `stock_record`
--

DROP TABLE IF EXISTS `stock_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `stock_record` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `material_id` bigint NOT NULL COMMENT '物料，外键 material.id',
  `request_detail_id` bigint DEFAULT NULL COMMENT '领用明细逻辑外键；普通入库为空，待后续迁移补 FK',
  `request_detail_key` bigint GENERATED ALWAYS AS (coalesce(`request_detail_id`,0)) STORED COMMENT '领用明细归一化键：NULL 记为 0，仅供唯一约束使用',
  `movement_type` varchar(20) NOT NULL COMMENT '变动类型草案：INBOUND/OUTBOUND/RETURN，待 G1 确认',
  `quantity_delta` decimal(12,2) NOT NULL COMMENT '变动数量：入库正、出库负、退库正，不得为 0',
  `unit_price` decimal(12,2) NOT NULL COMMENT '本次变动历史单价快照（元）',
  `operation_key` varchar(128) NOT NULL COMMENT '幂等键；按明细/命令生成，语义待评审',
  `operator_id` bigint NOT NULL COMMENT '操作者 sys_user.id，跨模块逻辑外键，不建物理 FK',
  `balance_after` decimal(12,2) NOT NULL COMMENT '本次变动后的库存余额，不得为负',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '记账时间，统一 UTC',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '仅保持表结构统一；流水写入后业务上禁止更新',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_stock_record_detail_movement_key` (`request_detail_key`,`movement_type`,`operation_key`),
  KEY `idx_stock_record_operation_key` (`operation_key`),
  KEY `idx_stock_record_material_created` (`material_id`,`created_at`),
  KEY `idx_stock_record_request_detail` (`request_detail_id`),
  KEY `idx_stock_record_operator_created` (`operator_id`,`created_at`),
  CONSTRAINT `fk_stock_record_material` FOREIGN KEY (`material_id`) REFERENCES `material` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_stock_record_balance` CHECK ((`balance_after` >= 0)),
  CONSTRAINT `chk_stock_record_delta_nonzero` CHECK ((`quantity_delta` <> 0)),
  CONSTRAINT `chk_stock_record_movement_type` CHECK ((`movement_type` in (_utf8mb4'INBOUND',_utf8mb4'OUTBOUND',_utf8mb4'RETURN'))),
  CONSTRAINT `chk_stock_record_sign` CHECK ((((`movement_type` = _utf8mb4'INBOUND') and (`quantity_delta` > 0)) or ((`movement_type` = _utf8mb4'OUTBOUND') and (`quantity_delta` < 0)) or ((`movement_type` = _utf8mb4'RETURN') and (`quantity_delta` > 0)))),
  CONSTRAINT `chk_stock_record_unit_price` CHECK ((`unit_price` >= 0))
) ENGINE=InnoDB AUTO_INCREMENT=17 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='库存变动流水（追加式账本）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `stock_record`
--

LOCK TABLES `stock_record` WRITE;
/*!40000 ALTER TABLE `stock_record` DISABLE KEYS */;
INSERT INTO `stock_record` (`id`, `material_id`, `request_detail_id`, `movement_type`, `quantity_delta`, `unit_price`, `operation_key`, `operator_id`, `balance_after`, `created_at`, `updated_at`) VALUES (1,1,NULL,'INBOUND',100.00,35.00,'m4-init-inbound-MAT-001',1,100.00,'2026-12-14 02:25:37.723','2026-12-14 02:25:37.723'),(2,2,NULL,'INBOUND',200.00,5.00,'m4-init-inbound-MAT-002',1,200.00,'2026-12-14 02:25:37.723','2026-12-14 02:25:37.723'),(3,3,NULL,'INBOUND',50.00,45.00,'m4-init-inbound-MAT-003',1,50.00,'2026-12-14 02:25:37.723','2026-12-14 02:25:37.723'),(4,4,NULL,'INBOUND',50.00,80.00,'m4-init-inbound-MAT-004',1,50.00,'2026-12-14 02:25:37.723','2026-12-14 02:25:37.723'),(5,5,NULL,'INBOUND',500.00,3.00,'m4-init-inbound-MAT-005',1,500.00,'2026-12-14 02:25:37.723','2026-12-14 02:25:37.723'),(6,6,NULL,'INBOUND',100.00,25.00,'m4-init-inbound-MAT-006',1,100.00,'2026-12-14 02:25:37.723','2026-12-14 02:25:37.723'),(8,7,NULL,'INBOUND',100.00,50.00,'m4-gold-in-M4-GOLD-VALVE',1,100.00,'2026-12-01 01:00:00.000','2026-12-01 01:00:00.000'),(9,7,1,'OUTBOUND',-2.00,50.00,'m4-gold-out-M4-GOLD-VALVE',1,98.00,'2026-12-01 02:30:00.000','2026-12-01 02:30:00.000'),(10,8,NULL,'INBOUND',100.00,25.00,'m4-gold-in-M4-GOLD-FORMULA',1,100.00,'2026-12-01 01:00:00.000','2026-12-01 01:00:00.000'),(11,8,2,'OUTBOUND',-4.00,25.00,'m4-gold-out-M4-GOLD-FORMULA',1,96.00,'2026-12-02 02:40:00.000','2026-12-02 02:40:00.000'),(12,8,2,'RETURN',1.00,25.00,'m4-gold-return-M4-GOLD-FORMULA',1,97.00,'2026-12-02 03:10:00.000','2026-12-02 03:10:00.000'),(13,9,NULL,'INBOUND',2.00,12.00,'M4-TEST-INVENTORY-20261215024005-IN',1,2.00,'2026-12-14 18:40:05.108','2026-12-14 18:40:05.108'),(14,9,3,'OUTBOUND',-1.00,12.00,'REQ-3-OUT',1,1.00,'2026-12-14 18:40:05.697','2026-12-14 18:40:05.697'),(15,9,3,'RETURN',1.00,12.00,'M4-TEST-INVENTORY-20261215024005-RETURN',4,2.00,'2026-12-14 18:40:05.724','2026-12-14 18:40:05.724'),(16,3,4,'OUTBOUND',-1.00,45.00,'REQ-4-OUT',6,49.00,'2026-12-14 22:14:14.808','2026-12-14 22:14:14.808');
/*!40000 ALTER TABLE `stock_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sys_role`
--

DROP TABLE IF EXISTS `sys_role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_role` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `role_code` varchar(32) NOT NULL,
  `role_name` varchar(64) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `role_code` (`role_code`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_role`
--

LOCK TABLES `sys_role` WRITE;
/*!40000 ALTER TABLE `sys_role` DISABLE KEYS */;
INSERT INTO `sys_role` VALUES (1,'REPORTER','报修用户'),(2,'WORKER','维修人员'),(3,'LOGISTICS_ADMIN','后勤管理员'),(4,'SYS_ADMIN','系统管理员');
/*!40000 ALTER TABLE `sys_role` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sys_user`
--

DROP TABLE IF EXISTS `sys_user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_user` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(64) NOT NULL,
  `password_hash` varchar(100) NOT NULL,
  `display_name` varchar(100) NOT NULL,
  `status` varchar(16) NOT NULL,
  `auth_version` bigint NOT NULL DEFAULT '0',
  `created_at` datetime(3) NOT NULL,
  `updated_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `username` (`username`)
) ENGINE=InnoDB AUTO_INCREMENT=15 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_user`
--

LOCK TABLES `sys_user` WRITE;
/*!40000 ALTER TABLE `sys_user` DISABLE KEYS */;
INSERT INTO `sys_user` VALUES (1,'dhu_admin','$2a$10$qhr01zqJ9d6Yt36CMuvjEum3tR.IUk63z.xgOSNFoLizIu0CGxhhK','dhu_admin','ENABLED',11,'2026-12-10 16:56:47.342','2026-12-15 06:49:49.043'),(2,'reporter01','$2y$10$C.lIxwCKmtImv6joX1Wuv.OFIsr81cNzu0Zhg71Kl.PbS4aJOg8hG','测试报修人一','ENABLED',9,'2026-12-14 02:13:45.092','2026-12-15 06:51:30.400'),(3,'reporter02','$2y$10$K8kIxnJddN36AlUVNT.MueDQ9/vqo8AEhnm3TrVY3m21nXKYh1ttq','测试报修人二','ENABLED',2,'2026-12-14 02:13:45.092','2026-12-14 13:12:44.160'),(4,'worker01','$2y$10$fTuQS4SL/jfHtfYLx62eqOIQV01Lg75qR.t9H/Aov8qWxsLHWC.BG','测试维修员一','ENABLED',4,'2026-12-14 02:13:45.092','2026-12-15 06:53:16.851'),(5,'worker02','$2y$10$jS7H2Y1Dq6JhtQcxhFJI.e5oiq8QQmASQzm2wV.pFiqjddHmaZTHW','测试维修员二','ENABLED',6,'2026-12-14 02:13:45.092','2026-12-15 06:50:37.994'),(6,'admin_c1','$2y$10$DnG9zKaBEFsBfXhUK01hdesXRRmJ5jiq2ebi4cHJlz8ad6HR7hpmW','松江校区管理员','ENABLED',8,'2026-12-14 02:13:45.092','2026-12-15 06:27:50.679'),(7,'admin_none','$2y$10$ZRHmdvn05eZL83IM/2S1MOAu9zJ9ILcgM4ciXNsx8ONfDurvW3BBO','无校区授权管理员','ENABLED',0,'2026-12-14 02:13:45.092','2026-12-14 02:13:45.092'),(14,'rachel','$2a$10$BPEAh75aZRFHYRFPF7bJreD3lcXtKjZY3JoC9QcLi9Gp4v7UIM2p6','rachel','ENABLED',1,'2026-12-14 03:13:52.603','2026-12-14 03:14:27.792');
/*!40000 ALTER TABLE `sys_user` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sys_user_campus`
--

DROP TABLE IF EXISTS `sys_user_campus`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_user_campus` (
  `user_id` bigint NOT NULL,
  `campus_id` bigint NOT NULL,
  `created_by` bigint NOT NULL,
  `created_at` datetime(3) NOT NULL,
  PRIMARY KEY (`user_id`,`campus_id`),
  KEY `idx_user_campus_reverse` (`campus_id`,`user_id`),
  KEY `idx_user_campus_creator` (`created_by`),
  CONSTRAINT `fk_scope_campus` FOREIGN KEY (`campus_id`) REFERENCES `campus_location` (`id`),
  CONSTRAINT `fk_scope_creator` FOREIGN KEY (`created_by`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_scope_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_user_campus`
--

LOCK TABLES `sys_user_campus` WRITE;
/*!40000 ALTER TABLE `sys_user_campus` DISABLE KEYS */;
INSERT INTO `sys_user_campus` VALUES (6,1,1,'2026-12-14 02:17:15.685');
/*!40000 ALTER TABLE `sys_user_campus` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sys_user_role`
--

DROP TABLE IF EXISTS `sys_user_role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_user_role` (
  `user_id` bigint NOT NULL,
  `role_id` bigint NOT NULL,
  UNIQUE KEY `uk_user_role` (`user_id`,`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_user_role`
--

LOCK TABLES `sys_user_role` WRITE;
/*!40000 ALTER TABLE `sys_user_role` DISABLE KEYS */;
INSERT INTO `sys_user_role` VALUES (1,4),(2,1),(3,1),(4,2),(5,2),(6,3),(7,3),(14,1);
/*!40000 ALTER TABLE `sys_user_role` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `worker_area`
--

DROP TABLE IF EXISTS `worker_area`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `worker_area` (
  `worker_id` bigint NOT NULL,
  `location_id` bigint NOT NULL,
  UNIQUE KEY `uk_worker_area` (`worker_id`,`location_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `worker_area`
--

LOCK TABLES `worker_area` WRITE;
/*!40000 ALTER TABLE `worker_area` DISABLE KEYS */;
INSERT INTO `worker_area` VALUES (4,3),(4,4),(5,3),(5,4);
/*!40000 ALTER TABLE `worker_area` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `worker_profile`
--

DROP TABLE IF EXISTS `worker_profile`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `worker_profile` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `base_location_id` bigint DEFAULT NULL COMMENT '可空；非空时应为启用校区下的启用楼栋',
  `on_duty` tinyint(1) NOT NULL DEFAULT '0',
  `capacity` int NOT NULL COMMENT '必须显式配置，不提供隐含接单容量',
  `active_count` int NOT NULL DEFAULT '0',
  `last_assigned_at` datetime(3) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  `category_id` bigint DEFAULT NULL COMMENT 'M2 主修故障类别ID',
  `location_id` bigint DEFAULT NULL COMMENT 'M2 服务区域位置ID',
  `proficiency` int NOT NULL DEFAULT '80' COMMENT 'M2 技能等级 0-100',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_worker_user` (`user_id`),
  KEY `idx_worker_eligible` (`on_duty`,`category_id`,`location_id`,`active_count`),
  CONSTRAINT `chk_worker_capacity` CHECK (((`capacity` >= 0) and (`active_count` >= 0) and (`active_count` <= `capacity`)))
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `worker_profile`
--

LOCK TABLES `worker_profile` WRITE;
/*!40000 ALTER TABLE `worker_profile` DISABLE KEYS */;
INSERT INTO `worker_profile` VALUES (4,4,3,1,5,4,'2026-12-15 06:22:20.493','2026-12-13 18:16:41.345','2026-12-15 06:22:20.493',1,3,90),(5,5,3,1,5,2,'2026-12-15 06:11:37.460','2026-12-13 18:16:41.345','2026-12-15 06:16:39.943',1,3,85);
/*!40000 ALTER TABLE `worker_profile` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `worker_skill`
--

DROP TABLE IF EXISTS `worker_skill`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `worker_skill` (
  `worker_id` bigint NOT NULL,
  `category_id` bigint NOT NULL,
  `proficiency` int NOT NULL,
  UNIQUE KEY `uk_worker_skill` (`worker_id`,`category_id`),
  CONSTRAINT `chk_worker_proficiency` CHECK ((`proficiency` between 0 and 100))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `worker_skill`
--

LOCK TABLES `worker_skill` WRITE;
/*!40000 ALTER TABLE `worker_skill` DISABLE KEYS */;
INSERT INTO `worker_skill` VALUES (4,1,90),(4,2,90),(4,5,90),(5,1,85),(5,2,85),(5,5,85);
/*!40000 ALTER TABLE `worker_skill` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-14 23:06:06
