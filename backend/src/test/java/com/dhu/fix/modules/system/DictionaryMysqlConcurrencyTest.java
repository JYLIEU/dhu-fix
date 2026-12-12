package com.dhu.fix.modules.system;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

/** 显式启用的真实 MySQL 测试；每个连接在写入前核对库名和实例UUID。 */
@EnabledIfEnvironmentVariable(named="M1_MYSQL_CONCURRENCY_TEST",matches="true")
public class DictionaryMysqlConcurrencyTest {
    private static final String DB="dhu_fix_m1_concurrency_test";
    private static final AtomicInteger deadlocks=new AtomicInteger();
    private static boolean verifiedTables;
    private static org.springframework.context.annotation.AnnotationConfigApplicationContext context;
    private static com.dhu.fix.modules.system.service.DictionaryWriteService writes;
    @org.springframework.boot.test.context.TestConfiguration
    @org.springframework.context.annotation.Import(com.dhu.fix.modules.system.service.DictionaryWriteService.class)
    static class ProductionMapperConfig {
        @org.springframework.context.annotation.Bean javax.sql.DataSource dataSource() {
            return new org.springframework.jdbc.datasource.AbstractDataSource() {
                @Override public Connection getConnection() throws SQLException {return connect();}
                @Override public Connection getConnection(String u,String p) throws SQLException {return connect();}
            };
        }
        @org.springframework.context.annotation.Bean java.time.Clock clock(){return java.time.Clock.systemUTC();}
        @org.springframework.context.annotation.Bean org.springframework.transaction.PlatformTransactionManager transactions(javax.sql.DataSource ds){return new org.springframework.jdbc.support.JdbcTransactionManager(ds);}
        @org.springframework.context.annotation.Bean org.apache.ibatis.session.SqlSessionFactory factory(javax.sql.DataSource ds) throws Exception {
            var f=new org.mybatis.spring.SqlSessionFactoryBean();f.setDataSource(ds);
            f.setMapperLocations(new org.springframework.core.io.ClassPathResource("mapper/system/CatalogMapper.xml"));
            var config=new org.apache.ibatis.session.Configuration();config.setMapUnderscoreToCamelCase(true);f.setConfiguration(config);return f.getObject();
        }
        @org.springframework.context.annotation.Bean org.mybatis.spring.mapper.MapperFactoryBean<com.dhu.fix.modules.system.mapper.CatalogMapper> mapper(org.apache.ibatis.session.SqlSessionFactory f) {
            var m=new org.mybatis.spring.mapper.MapperFactoryBean<>(com.dhu.fix.modules.system.mapper.CatalogMapper.class);m.setSqlSessionFactory(f);return m;
        }
    }
    private static Connection connect() throws SQLException {
        String url=System.getenv("M1_MYSQL_TEST_URL");
        if(url==null || !url.startsWith("jdbc:mysql://127.0.0.1:3306/"+DB+"?")) throw new IllegalStateException("Refusing unapproved test URL");
        Connection c=DriverManager.getConnection(url,System.getenv("M1_MYSQL_TEST_USER"),System.getenv("M1_MYSQL_TEST_PASSWORD"));
        try(var s=c.createStatement();var r=s.executeQuery("SELECT DATABASE(),@@server_uuid")) {
            r.next();
            if(!DB.equals(r.getString(1)) || !Objects.equals(System.getenv("M1_MYSQL_EXPECTED_UUID"),r.getString(2))) {
                c.close();throw new IllegalStateException("Test database or instance mismatch; no write permitted");
            }
        }
        return c;
    }
    @BeforeAll static void schema() throws Exception {
        try(var c=connect();var s=c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS fault_category(id BIGINT PRIMARY KEY AUTO_INCREMENT,name VARCHAR(64) NOT NULL,status VARCHAR(16) NOT NULL,created_at DATETIME(3) NOT NULL,updated_at DATETIME(3) NOT NULL) ENGINE=InnoDB COLLATE=utf8mb4_0900_as_cs COMMENT='M1_DICTIONARY_CONCURRENCY_TEST'");
            s.execute("CREATE TABLE IF NOT EXISTS campus_location(id BIGINT PRIMARY KEY AUTO_INCREMENT,parent_id BIGINT NULL,level INT NOT NULL,name VARCHAR(64) NOT NULL,status VARCHAR(16) NOT NULL,x_meter DECIMAL(12,2),y_meter DECIMAL(12,2),created_at DATETIME(3) NOT NULL,updated_at DATETIME(3) NOT NULL,INDEX idx_parent(parent_id)) ENGINE=InnoDB COLLATE=utf8mb4_0900_as_cs COMMENT='M1_DICTIONARY_CONCURRENCY_TEST'");
            s.execute("CREATE TABLE IF NOT EXISTS m1_transaction_effect(id BIGINT PRIMARY KEY AUTO_INCREMENT,label VARCHAR(64) NOT NULL) ENGINE=InnoDB COLLATE=utf8mb4_0900_as_cs COMMENT='M1_DICTIONARY_CONCURRENCY_TEST'");
            try(var r=s.executeQuery("SELECT @@version,@@transaction_isolation,@@server_uuid")) {
                r.next();System.out.println("M1_MYSQL version="+r.getString(1)+" defaultIsolation="+r.getString(2)+" uuid="+r.getString(3)+" writeIsolation=SERIALIZABLE");
            }
            try(var r=s.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('fault_category','campus_location','m1_transaction_effect') AND engine='InnoDB' AND table_collation='utf8mb4_0900_as_cs' AND table_comment='M1_DICTIONARY_CONCURRENCY_TEST'")) {
                r.next();assertEquals(3,r.getInt(1),"Refusing test tables without expected ownership/engine/collation");verifiedTables=true;
            }
        }
    }
    @BeforeAll static void serviceContext() {
        context=new org.springframework.context.annotation.AnnotationConfigApplicationContext(ProductionMapperConfig.class);
        writes=context.getBean(com.dhu.fix.modules.system.service.DictionaryWriteService.class);
    }
    @BeforeEach void clear() throws Exception {
        try(var c=connect();var s=c.createStatement()) {s.executeUpdate("DELETE FROM campus_location");s.executeUpdate("DELETE FROM fault_category");s.executeUpdate("DELETE FROM m1_transaction_effect");}
    }
    @AfterAll static void summary() throws Exception {
        if(context!=null)context.close();
        if(verifiedTables)try(var c=connect();var s=c.createStatement()){s.executeUpdate("DELETE FROM campus_location");s.executeUpdate("DELETE FROM fault_category");s.executeUpdate("DELETE FROM m1_transaction_effect");}
        System.out.println("M1_MYSQL_REAL_DEADLOCKS_RETRIED="+deadlocks.get());
    }
    @FunctionalInterface interface Work {boolean run(Connection c,int attempt) throws Exception;}
    static boolean transaction(Work work) throws Exception {
        for(int attempt=0;attempt<5;attempt++) {
            try(var c=connect()) {
                c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);c.setAutoCommit(false);
                try {boolean result=work.run(c,attempt);c.commit();return result;}
                catch(Exception e) {
                    c.rollback();
                    if(e instanceof SQLException sql && sql.getErrorCode()==1213 && attempt<4) {deadlocks.incrementAndGet();continue;}
                    throw e;
                }
            }
        }
        throw new IllegalStateException("Retry limit reached");
    }
    static void lock(Connection c,String table) throws SQLException {
        try(var s=c.createStatement();var r=s.executeQuery("SELECT id FROM "+table+" ORDER BY id FOR UPDATE")) {while(r.next()) {r.getLong(1);}}
    }
    static boolean create(String table,String name,Long parent,CountDownLatch locked) throws Exception {
        return transaction((c,attempt)->{
            lock(c,table);
            if(locked!=null && attempt==0) {locked.countDown();assertTrue(locked.await(10,TimeUnit.SECONDS));}
            return insert(c,table,name,parent);
        });
    }
    static boolean insert(Connection c,String table,String name,Long parent) throws SQLException {
        String where=table.equals("campus_location")?" AND parent_id <=> ?":"";
        try(var q=c.prepareStatement("SELECT COUNT(*) FROM "+table+" WHERE name=?"+where)) {
            q.setString(1,name);if(!where.isEmpty()) q.setObject(2,parent);
            try(var r=q.executeQuery()) {r.next();if(r.getInt(1)>0)return false;}
        }
        String sql=table.equals("fault_category")?"INSERT INTO fault_category(name,status,created_at,updated_at) VALUES(?,'ENABLED',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))":"INSERT INTO campus_location(name,status,created_at,updated_at,parent_id,level) VALUES(?,'ENABLED',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3),?,2)";
        try(var p=c.prepareStatement(sql)) {p.setString(1,name);if(table.equals("campus_location"))p.setObject(2,parent);p.executeUpdate();}
        return true;
    }
    static boolean rename(long id,String name) throws Exception {
        return transaction((c,a)->{
            lock(c,"fault_category");
            try(var p=c.prepareStatement("SELECT COUNT(*) FROM fault_category WHERE name=? AND id<>?")) {
                p.setString(1,name);p.setLong(2,id);try(var r=p.executeQuery()){r.next();if(r.getInt(1)>0)return false;}
            }
            try(var p=c.prepareStatement("UPDATE fault_category SET name=? WHERE id=?")){p.setString(1,name);p.setLong(2,id);return p.executeUpdate()==1;}
        });
    }
    static List<Boolean> race(Callable<Boolean> a,Callable<Boolean> b) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var go=new CountDownLatch(1);
        try {var x=pool.submit(()->{go.await();return a.call();});var y=pool.submit(()->{go.await();return b.call();});go.countDown();return List.of(x.get(30,TimeUnit.SECONDS),y.get(30,TimeUnit.SECONDS));}
        finally {pool.shutdownNow();}
    }
    static long count(String name) throws Exception {
        try(var c=connect();var p=c.prepareStatement("SELECT COUNT(*) FROM fault_category WHERE name=?")){p.setString(1,name);try(var r=p.executeQuery()){r.next();return r.getLong(1);}}
    }
    @Test void emptyTableSameNameForcesActualDeadlockAndWholeTransactionRetry() throws Exception {
        int previous=deadlocks.get();
        var barrier=new CountDownLatch(2);
        assertEquals(1,race(()->create("fault_category","same",null,barrier),()->create("fault_category","same",null,barrier)).stream().filter(Boolean::booleanValue).count());
        assertEquals(1,count("same"));assertTrue(deadlocks.get()>previous);
    }
    @Test void existingTableSameNameIsUnique() throws Exception {
        create("fault_category","existing",null,null);
        assertEquals(1,race(()->create("fault_category","same",null,null),()->create("fault_category","same",null,null)).stream().filter(Boolean::booleanValue).count());assertEquals(1,count("same"));
    }
    @Test void differentNamesCanBothCommitEvenOnEmptyTable() throws Exception {
        var barrier=new CountDownLatch(2);
        assertEquals(List.of(true,true),race(()->create("fault_category","first",null,barrier),()->create("fault_category","second",null,barrier)));
    }
    @Test void concurrentRenameToSameTargetKeepsOneName() throws Exception {
        create("fault_category","old-a",null,null);create("fault_category","old-b",null,null);
        long a,b;try(var c=connect();var s=c.createStatement();var r=s.executeQuery("SELECT id FROM fault_category ORDER BY id")){r.next();a=r.getLong(1);r.next();b=r.getLong(1);}
        assertEquals(1,race(()->rename(a,"target"),()->rename(b,"target")).stream().filter(Boolean::booleanValue).count());assertEquals(1,count("target"));
    }
    @Test void differentParentsAllowSameNameAndRootNullDoesNot() throws Exception {
        assertEquals(List.of(true,true),race(()->create("campus_location","same",11L,null),()->create("campus_location","same",22L,null)));
        assertTrue(create("campus_location","root",null,null));assertFalse(create("campus_location","root",null,null));
    }
    @Test void disabledNamesStillCollideAndCollationRemainsCaseSensitive() throws Exception {
        create("fault_category","Name",null,null);
        try(var c=connect();var s=c.createStatement()){s.executeUpdate("UPDATE fault_category SET status='DISABLED'");}
        assertFalse(create("fault_category","Name",null,null));assertTrue(create("fault_category","name",null,null));
    }
    @Test void failedTransactionRollsBackAllItsWrites() throws Exception {
        assertThrows(IllegalStateException.class,()->transaction((c,a)->{lock(c,"fault_category");insert(c,"fault_category","rollback",null);throw new IllegalStateException("test-only rollback");}));assertEquals(0,count("rollback"));
    }
    @Test void repeatedEmptyAndNonemptyCompetitionNeverDuplicates() throws Exception {
        for(int i=0;i<20;i++) {
            clear();var barrier=new CountDownLatch(2);
            assertEquals(1,race(()->create("fault_category","stress",null,barrier),()->create("fault_category","stress",null,barrier)).stream().filter(Boolean::booleanValue).count());
            assertEquals(1,count("stress"));
            assertEquals(1,race(()->create("fault_category","more",null,null),()->create("fault_category","more",null,null)).stream().filter(Boolean::booleanValue).count());assertEquals(1,count("more"));
        }
    }
    private static final com.dhu.fix.common.contract.Actor ADMIN=new com.dhu.fix.common.contract.Actor(1L,Set.of("SYS_ADMIN"),false);
    static boolean serviceCreate(String name) {
        try {writes.create("fault-types",new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate(name,null,null),ADMIN);return true;}
        catch(com.dhu.fix.common.exception.BusinessException e){assertEquals(409,e.getCode());return false;}
    }
    @Test void productionServiceAndMybatisFollowTheVerifiedProtocolUnderRepeatedCompetition() throws Exception {
        for(int i=0;i<20;i++) {
            clear();assertEquals(1,race(()->serviceCreate(" service "),()->serviceCreate("service")).stream().filter(Boolean::booleanValue).count());assertEquals(1,count("service"));
            assertEquals(List.of(true,true),race(()->serviceCreate("new-a"),()->serviceCreate("new-b")));
        }
    }
    @Test void productionRenameCompetesWithCreationWithoutDuplicates() throws Exception {
        var item=writes.create("fault-types",new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("old",null,null),ADMIN);
        var result=race(()->{
            try {writes.rename("fault-types",item.id(),new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryRename("target"),ADMIN);return true;}
            catch(com.dhu.fix.common.exception.BusinessException e){assertEquals(409,e.getCode());return false;}
        },()->serviceCreate("target"));
        assertEquals(1,result.stream().filter(Boolean::booleanValue).count());assertEquals(1,count("target"));
    }
    @Test void actualDeadlockRollsBackEarlierWritesBeforeRetryingWholeTransaction() throws Exception {
        var barrier=new CountDownLatch(2);int previous=deadlocks.get();
        Callable<Boolean> work=()->transaction((c,attempt)->{
            try(var s=c.createStatement()){s.executeUpdate("INSERT INTO m1_transaction_effect(label) VALUES('whole-transaction')");}
            lock(c,"fault_category");
            if(attempt==0){barrier.countDown();assertTrue(barrier.await(10,TimeUnit.SECONDS));}
            return insert(c,"fault_category","whole-retry",null);
        });
        assertEquals(1,race(work,work).stream().filter(Boolean::booleanValue).count());
        assertTrue(deadlocks.get()>previous);assertEquals(1,count("whole-retry"));
        try(var c=connect();var s=c.createStatement();var r=s.executeQuery("SELECT COUNT(*) FROM m1_transaction_effect")){r.next();assertEquals(2,r.getInt(1));}
    }
    @Test void productionLocationWritesRespectParentScopedUniquenessAndPreserveDisabledState() throws Exception {
        var a=writes.create("locations",new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("A校区",null,1),ADMIN);
        var b=writes.create("locations",new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("B校区",null,1),ADMIN);
        var building=writes.create("locations",new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("同名楼",a.id(),2),ADMIN);
        writes.create("locations",new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("同名楼",b.id(),2),ADMIN);
        try(var c=connect();var p=c.prepareStatement("UPDATE campus_location SET status='DISABLED' WHERE id=?")){p.setLong(1,building.id());p.executeUpdate();}
        var duplicate=assertThrows(com.dhu.fix.common.exception.BusinessException.class,()->writes.create("locations",new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryCreate("同名楼",a.id(),2),ADMIN));
        assertEquals(409,duplicate.getCode());
        var renamed=writes.rename("locations",building.id(),new com.dhu.fix.modules.system.dto.CatalogModels.DictionaryRename(" 新楼名 "),ADMIN);
        assertEquals(building.id(),renamed.id());assertEquals(a.id(),renamed.parentId());assertEquals(2,renamed.level());assertEquals("DISABLED",renamed.status());
    }
}
