package com.dhu.fix.modules.system;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.WorkerProfileCreate;
import com.dhu.fix.modules.system.dto.WorkerBaseLocationChange;
import com.dhu.fix.modules.system.dto.CatalogModels.WorkerChange;
import com.dhu.fix.modules.system.service.*;
import com.dhu.fix.modules.system.mapper.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** 每个连接在任何写入前核对隔离库名与实例，不允许使用正式库。 */
@EnabledIfEnvironmentVariable(named="M1_MYSQL_CONCURRENCY_TEST",matches="true")
class WorkerProfileMysqlTest {
    static Connection connect() throws SQLException {
        String url=System.getenv("M1_MYSQL_TEST_URL");
        if(url==null || !url.startsWith("jdbc:mysql://127.0.0.1:3306/dhu_fix_m1_concurrency_test?")) throw new IllegalStateException("Unapproved test URL");
        var c=DriverManager.getConnection(url,System.getenv("M1_MYSQL_TEST_USER"),System.getenv("M1_MYSQL_TEST_PASSWORD"));
        try(var s=c.createStatement();var r=s.executeQuery("SELECT DATABASE(),@@server_uuid")){
            r.next();if(!"dhu_fix_m1_concurrency_test".equals(r.getString(1)) || !Objects.equals(System.getenv("M1_MYSQL_EXPECTED_UUID"),r.getString(2))){c.close();throw new IllegalStateException("Isolated database identity mismatch");}
        }return c;
    }
    @Configuration @Import({WorkerProfileCreationService.class,WorkerManagementService.class})
    static class Config {
        @Bean javax.sql.DataSource dataSource(){return new org.springframework.jdbc.datasource.AbstractDataSource(){
            public Connection getConnection() throws SQLException{return connect();}public Connection getConnection(String u,String p)throws SQLException{return connect();}};}
        @Bean java.time.Clock clock(){return java.time.Clock.systemUTC();}
        @Bean org.springframework.transaction.PlatformTransactionManager transactions(javax.sql.DataSource ds){return new org.springframework.jdbc.support.JdbcTransactionManager(ds);}
        @Bean org.apache.ibatis.session.SqlSessionFactory factory(javax.sql.DataSource ds)throws Exception{
            var f=new org.mybatis.spring.SqlSessionFactoryBean();f.setDataSource(ds);
            f.setMapperLocations(new org.springframework.core.io.ClassPathResource("mapper/system/CatalogMapper.xml"),new org.springframework.core.io.ClassPathResource("mapper/system/WorkerProfileMapper.xml"));
            var config=new org.apache.ibatis.session.Configuration();config.setMapUnderscoreToCamelCase(true);f.setConfiguration(config);return f.getObject();}
        @Bean CatalogMapper catalog(org.apache.ibatis.session.SqlSessionFactory f){return new org.mybatis.spring.SqlSessionTemplate(f).getMapper(CatalogMapper.class);}
        @Bean WorkerProfileMapper profiles(org.apache.ibatis.session.SqlSessionFactory f){return new org.mybatis.spring.SqlSessionTemplate(f).getMapper(WorkerProfileMapper.class);}
    }
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc;static WorkerProfileCreationService creation;static WorkerManagementService management;
    static org.springframework.transaction.PlatformTransactionManager transactions;
    static final Actor ADMIN=new Actor(1L,Set.of("SYS_ADMIN"),false);
    @BeforeAll static void initialize()throws Exception{
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=new JdbcTemplate(context.getBean(javax.sql.DataSource.class));
        creation=context.getBean(WorkerProfileCreationService.class);management=context.getBean(WorkerManagementService.class);transactions=context.getBean(org.springframework.transaction.PlatformTransactionManager.class);
        // 只建立隔离测试表，不执行迁移文件或改变正式库。
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user(id BIGINT PRIMARY KEY AUTO_INCREMENT,username VARCHAR(64) NOT NULL UNIQUE,password_hash VARCHAR(100) NOT NULL,display_name VARCHAR(100) NOT NULL,status VARCHAR(16) NOT NULL,auth_version BIGINT NOT NULL DEFAULT 0,created_at DATETIME(3) NOT NULL,updated_at DATETIME(3) NOT NULL) ENGINE=InnoDB");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_role(id BIGINT PRIMARY KEY AUTO_INCREMENT,role_code VARCHAR(32) NOT NULL UNIQUE,role_name VARCHAR(64) NOT NULL) ENGINE=InnoDB");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user_role(user_id BIGINT NOT NULL,role_id BIGINT NOT NULL,UNIQUE(user_id,role_id)) ENGINE=InnoDB");
        jdbc.execute("CREATE TABLE IF NOT EXISTS worker_profile(id BIGINT PRIMARY KEY AUTO_INCREMENT,user_id BIGINT NOT NULL UNIQUE,base_location_id BIGINT,on_duty BOOLEAN NOT NULL DEFAULT FALSE,capacity INT NOT NULL,active_count INT NOT NULL DEFAULT 0,last_assigned_at DATETIME(3),created_at DATETIME(3) NOT NULL,updated_at DATETIME(3) NOT NULL,CHECK(capacity>=0 AND active_count>=0 AND active_count<=capacity)) ENGINE=InnoDB");
        jdbc.execute("CREATE TABLE IF NOT EXISTS worker_skill(worker_id BIGINT NOT NULL,category_id BIGINT NOT NULL,proficiency INT NOT NULL,UNIQUE(worker_id,category_id),CHECK(proficiency BETWEEN 0 AND 100)) ENGINE=InnoDB");
        jdbc.execute("CREATE TABLE IF NOT EXISTS worker_area(worker_id BIGINT NOT NULL,location_id BIGINT NOT NULL,UNIQUE(worker_id,location_id)) ENGINE=InnoDB");
        assertEquals(8,jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('sys_user','sys_role','sys_user_role','worker_profile','worker_skill','worker_area','campus_location','fault_category') AND engine='InnoDB'",Integer.class));
        System.out.println("MYSQL_ACCEPTANCE "+jdbc.queryForMap("SELECT VERSION() AS version,@@transaction_isolation AS isolation"));
    }
    static void seed(){
        for(String t:new String[]{"worker_skill","worker_area","worker_profile","sys_user_role","sys_role","sys_user","campus_location","fault_category"})jdbc.update("DELETE FROM "+t);
        // 明确的隔离验收账号；密码仅用于测试环境，不是正式凭据。
        String hash=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("M1-accept-test-only-password-2026");
        for(long id:new long[]{1,20,21,30})jdbc.update("INSERT INTO sys_user VALUES(?,?,?,?,'ENABLED',0,UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))",id,id==1?"m1-accept-admin":id==30?"m1-accept-reporter":"m1-worker-"+id,hash,"隔离验收"+id);
        jdbc.update("INSERT INTO sys_role VALUES(1,'SYS_ADMIN','管理员'),(2,'WORKER','维修'),(3,'REPORTER','报修')");
        jdbc.update("INSERT INTO sys_user_role VALUES(1,1),(20,2),(21,2),(30,3)");
        jdbc.update("INSERT INTO campus_location(id,parent_id,level,name,status,created_at,updated_at) VALUES(1,NULL,1,'验收校区','ENABLED',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3)),(2,1,2,'验收楼栋','ENABLED',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3)),(3,2,3,'验收走廊','ENABLED',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))");
        jdbc.update("INSERT INTO fault_category(id,name,status,created_at,updated_at) VALUES(7,'验收电气','ENABLED',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3)),(8,'验收水暖','ENABLED',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))");
    }
    @BeforeEach void reset(){seed();}
    @AfterAll static void browserFixture(){if(context!=null){seed();creation.create(new WorkerProfileCreate(21L,3,null),ADMIN);context.close();}}
    @ParameterizedTest @ValueSource(booleans={true,false})
    void repeatedConcurrentCreation(boolean same)throws Exception{
        var pool=Executors.newFixedThreadPool(2);
        try{for(int round=0;round<20;round++){
            jdbc.update("DELETE FROM worker_profile");var start=new CountDownLatch(1);
            java.util.function.LongFunction<Callable<Integer>> task=id->()->{start.await();try{creation.create(new WorkerProfileCreate(id,3,null),ADMIN);return 200;}catch(BusinessException e){return e.getCode();}};
            var a=pool.submit(task.apply(20));var b=pool.submit(task.apply(same?20:21));start.countDown();
            var results=List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));assertEquals(same?1:2,results.stream().filter(v->v==200).count());if(same)assertTrue(results.contains(409));
            assertEquals(same?1:2,jdbc.queryForObject("SELECT COUNT(*) FROM worker_profile",Integer.class));
        }}finally{pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Test void duplicateConstraintAndBusiness409(){
        long id=creation.create(new WorkerProfileCreate(20L,3,null),ADMIN);
        assertEquals(409,assertThrows(BusinessException.class,()->creation.create(new WorkerProfileCreate(20L,3,null),ADMIN)).getCode());
        assertThrows(org.springframework.dao.DuplicateKeyException.class,()->jdbc.update("INSERT INTO worker_profile(user_id,on_duty,capacity,active_count,created_at,updated_at) VALUES(20,FALSE,0,0,UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))"));
        assertEquals(20L,jdbc.queryForObject("SELECT user_id FROM worker_profile WHERE id=?",Long.class,id));
    }
    @ParameterizedTest @ValueSource(strings={"base","skill","area"})
    void maintenanceWaitsForProfileAndPreservesLatestLoad(String operation)throws Exception{
        long id=creation.create(new WorkerProfileCreate(20L,3,null),ADMIN);jdbc.update("UPDATE worker_profile SET active_count=2 WHERE id=?",id);
        var pool=Executors.newFixedThreadPool(2);var locked=new CountDownLatch(1);var release=new CountDownLatch(1);
        try{var first=pool.submit(()->new TransactionTemplate(transactions).execute(s->{management.update(new WorkerChange(id,false,2),ADMIN);locked.countDown();try{assertTrue(release.await(5,TimeUnit.SECONDS));}catch(InterruptedException e){throw new IllegalStateException(e);}return true;}));
            assertTrue(locked.await(5,TimeUnit.SECONDS));var started=new CountDownLatch(1);
            var second=pool.submit(()->{started.countDown();switch(operation){case "base"->management.changeBaseLocation(id,new WorkerBaseLocationChange(2L),ADMIN);case "skill"->management.addSkill(id,7,50,ADMIN);case "area"->management.addArea(id,1,ADMIN);default->throw new IllegalArgumentException();}return true;});
            assertTrue(started.await(5,TimeUnit.SECONDS));assertThrows(TimeoutException.class,()->second.get(200,TimeUnit.MILLISECONDS));release.countDown();assertTrue(first.get(10,TimeUnit.SECONDS));assertTrue(second.get(10,TimeUnit.SECONDS));
            assertEquals(2,jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id=?",Integer.class,id));
            assertEquals(2,jdbc.queryForObject("SELECT capacity FROM worker_profile WHERE id=?",Integer.class,id));assertFalse(jdbc.queryForObject("SELECT on_duty FROM worker_profile WHERE id=?",Boolean.class,id));
            assertEquals(409,assertThrows(BusinessException.class,()->management.update(new WorkerChange(id,true,1),ADMIN)).getCode());
        }finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Test void rollbackRestoresAllMaintenance(){
        long id=creation.create(new WorkerProfileCreate(20L,3,null),ADMIN);var before=jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=?",id);
        assertThrows(IllegalStateException.class,()->new TransactionTemplate(transactions).execute(s->{management.changeBaseLocation(id,new WorkerBaseLocationChange(2L),ADMIN);management.addSkill(id,7,100,ADMIN);management.addArea(id,1,ADMIN);throw new IllegalStateException("rollback test");}));
        assertEquals(before,jdbc.queryForMap("SELECT * FROM worker_profile WHERE id=?",id));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM worker_skill",Integer.class));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM worker_area",Integer.class));
    }
}
