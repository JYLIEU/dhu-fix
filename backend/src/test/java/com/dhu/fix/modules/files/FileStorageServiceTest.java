package com.dhu.fix.modules.files;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.service.*;
import com.dhu.fix.modules.files.storage.ObjectStorageClient;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.mock.web.MockMultipartFile;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class FileStorageServiceTest {
    static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    static final Actor OWNER = new Actor(2001L, Set.of("REPORTER"), false);
    private static AnnotationConfigApplicationContext context;
    private static FileUploadService uploads;
    private static TestStorage storage;
    private static JdbcTemplate jdbc;
    private static CommitFailureTransactionManager transactions;
    @Test void metadataQueryLoadsActualStoredFieldsWithoutChangingThem() throws Exception {
        var info=uploads.upload(ImageValidationServiceTest.png(),OWNER);
        var metadata=context.getBean(FileMetadataMapper.class).findById(info.fileId());
        assertEquals(OWNER.userId().longValue(),metadata.getOwnerId());
        assertEquals(info.mediaType(),metadata.getMediaType());
        assertEquals(info.size(),metadata.getSize());
        assertEquals("UNBOUND",metadata.getBindingState());
        assertEquals(NOW.plus(Duration.ofHours(2)),metadata.getExpiresAt());
        assertTrue(storage.objects.containsKey(metadata.getObjectKey()));
    }
    @Test void metadataQueryDoesNotInventMissingRecords() {
        assertNull(context.getBean(FileMetadataMapper.class).findById(Long.MAX_VALUE));
        assertTrue(storage.deleted.isEmpty());
    }

    // 替身仅存在于 src/test，模拟存储超时后的已写入对象和删除失败。
    static class TestStorage implements ObjectStorageClient {
        final Map<String, byte[]> objects = new ConcurrentHashMap<>();
        final List<String> deleted = new ArrayList<>();
        boolean failPut;
        boolean failDelete;

        @Override public void put(String key, byte[] content, String mediaType) {
            objects.put(key, content.clone());
            if (failPut) throw new IllegalStateException("simulated put timeout");
        }

        @Override public void delete(String key) {
            deleted.add(key);
            if (failDelete) throw new IllegalStateException("simulated delete failure");
            objects.remove(key);
        }
    }

    static class CommitFailureTransactionManager extends DataSourceTransactionManager {
        final AtomicBoolean failCommit = new AtomicBoolean();

        CommitFailureTransactionManager(DataSource source) {
            super(source);
            setRollbackOnCommitFailure(true);
        }

        @Override protected void doCommit(DefaultTransactionStatus status) {
            if (failCommit.compareAndSet(true, false)) {
                throw new TransactionSystemException("simulated commit failure");
            }
            super.doCommit(status);
        }
    }

    @Configuration
    @EnableTransactionManagement
    static class TestConfig {
        @Bean DataSource dataSource() {
            var source = new DriverManagerDataSource("jdbc:h2:mem:files_" + UUID.randomUUID()
                    + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
            new ResourceDatabasePopulator(new ClassPathResource("schema-files-h2.sql")).execute(source);
            return source;
        }
        @Bean SqlSessionFactory sqlSessionFactory(DataSource source) throws Exception {
            var factory = new SqlSessionFactoryBean();
            factory.setDataSource(source);
            factory.setMapperLocations(new ClassPathResource("mapper/files/FileMetadataMapper.xml"));
            return factory.getObject();
        }
        @Bean MapperFactoryBean<FileMetadataMapper> fileMetadataMapper(SqlSessionFactory factory) {
            var mapper = new MapperFactoryBean<>(FileMetadataMapper.class);
            mapper.setSqlSessionFactory(factory);
            return mapper;
        }
        @Bean CommitFailureTransactionManager transactionManager(DataSource source) {
            return new CommitFailureTransactionManager(source);
        }
        @Bean TestStorage testStorage() { return new TestStorage(); }
        @Bean FileMetadataWriter writer(FileMetadataMapper mapper) { return new FileMetadataWriter(mapper); }
        @Bean FileUploadService uploads(TestStorage storage, FileMetadataWriter writer) {
            return new FileUploadService(storage, new ImageValidationService(4_000_000), writer,
                    Duration.ofHours(2), Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    @BeforeAll static void open() {
        context = new AnnotationConfigApplicationContext(TestConfig.class);
        uploads = context.getBean(FileUploadService.class);
        storage = context.getBean(TestStorage.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        transactions = context.getBean(CommitFailureTransactionManager.class);
    }

    @AfterAll static void close() {
        if (context != null) {
            new JdbcTemplate(context.getBean(DataSource.class)).execute("SHUTDOWN");
            context.close();
        }
    }

    @BeforeEach void reset() {
        jdbc.update("DELETE FROM file_metadata");
        storage.objects.clear(); storage.deleted.clear();
        storage.failPut = false; storage.failDelete = false;
        transactions.failCommit.set(false);
    }

    @Test void persistsTrustedOwnerActualSizeAndUtcExpiry() throws Exception {
        FileInfo info = uploads.upload(ImageValidationServiceTest.png(), OWNER);
        var row = jdbc.queryForMap("SELECT * FROM file_metadata WHERE id=?", info.fileId());
        assertEquals(2001L, ((Number) row.get("owner_id")).longValue());
        assertEquals("UNBOUND", row.get("binding_state"));
        assertEquals("image/png", info.mediaType());
        assertEquals(NOW.plus(Duration.ofHours(2)), ((Timestamp) row.get("expires_at")).toInstant());
        assertEquals(NOW, ((Timestamp) row.get("created_at")).toInstant());
        String key = (String) row.get("object_key");
        assertTrue(key.matches("uploads/[0-9a-f]{64}\\.png"));
        assertEquals(storage.objects.get(key).length, info.size());
        assertEquals(info.size(), ((Number) row.get("size")).longValue());
        assertTrue(storage.deleted.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"jpeg", "png"})
    void uploadsBothSupportedFormatsToStorage(String format) throws Exception {
        var file = new MockMultipartFile("file", "forged.exe", "text/html",
                ImageValidationServiceTest.image(format, 30, 15));
        FileInfo info = uploads.upload(file, OWNER);
        assertEquals("image/" + format, info.mediaType());
        assertEquals(1, storage.objects.size());
        assertNotNull(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(storage.objects.values().iterator().next())));
        assertEquals(info.size(), storage.objects.values().iterator().next().length);
    }

    @Test void metadataInsertFailureAlsoTriggersCompensation() throws Exception {
        jdbc.execute("ALTER TABLE file_metadata ADD CONSTRAINT reject_test_owner CHECK (owner_id <> 2001)");
        try {
            assertEquals(503, assertThrows(BusinessException.class,
                    () -> uploads.upload(ImageValidationServiceTest.png(), OWNER)).getCode());
            assertTrue(storage.objects.isEmpty());
            assertEquals(1, storage.deleted.size());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM file_metadata", Integer.class));
        } finally {
            jdbc.execute("ALTER TABLE file_metadata DROP CONSTRAINT reject_test_owner");
        }
    }

    @Test void randomKeysAreUniqueForRepeatedIdenticalUploads() throws Exception {
        for (int i = 0; i < 25; i++) uploads.upload(ImageValidationServiceTest.png(), OWNER);
        assertEquals(25, storage.objects.size());
        assertEquals(25, jdbc.queryForObject("SELECT COUNT(DISTINCT object_key) FROM file_metadata", Integer.class));
    }

    @Test void uploadTimeoutCompensatesPotentiallyWrittenObject() throws Exception {
        storage.failPut = true;
        assertEquals(503, assertThrows(BusinessException.class,
                () -> uploads.upload(ImageValidationServiceTest.png(), OWNER)).getCode());
        assertTrue(storage.objects.isEmpty());
        assertEquals(1, storage.deleted.size());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM file_metadata", Integer.class));
    }

    @Test void realTransactionCommitFailureTriggersObjectDeletion() throws Exception {
        transactions.failCommit.set(true);
        assertEquals(503, assertThrows(BusinessException.class,
                () -> uploads.upload(ImageValidationServiceTest.png(), OWNER)).getCode());
        assertTrue(storage.objects.isEmpty());
        assertEquals(1, storage.deleted.size());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM file_metadata", Integer.class));
    }

    @Test void compensationFailureIsTraceableWithoutStorageKey() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(FileUploadService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start(); logger.addAppender(appender);
        try {
            transactions.failCommit.set(true);
            storage.failDelete = true;
            assertThrows(BusinessException.class, () -> uploads.upload(ImageValidationServiceTest.png(), OWNER));
            String key = storage.objects.keySet().iterator().next();
            var messages = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
            assertTrue(messages.stream().noneMatch(m -> m.contains(key) || m.contains("uploads/") || m.contains("objectKey")));
            assertTrue(messages.stream().anyMatch(m -> m.matches(
                    "FILE_UPLOAD_COMPENSATION_FAILED traceId=[a-f0-9-]+ ownerId=2001 uploadFailureType=\\w+ deleteFailureType=\\w+")));
            assertTrue(messages.stream().anyMatch(m -> m.matches(
                    "FILE_UPLOAD_FAILED traceId=[a-f0-9-]+ ownerId=2001 failureType=\\w+")));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM file_metadata", Integer.class));
        } finally {
            logger.detachAppender(appender); appender.stop();
        }
    }

    @Test void rejectsUntrustedOrSystemActorAndDoesNotWriteObjects() {
        for (Actor actor : Arrays.asList(null, new Actor(null, Set.of(), false),
                new Actor(0L, Set.of(), false), new Actor(1L, Set.of(), true))) {
            assertEquals(401, assertThrows(BusinessException.class,
                    () -> uploads.upload(ImageValidationServiceTest.png(), actor)).getCode());
        }
        assertTrue(storage.objects.isEmpty());
    }

    @Test void rejectsAmbientBusinessTransactionBeforeUploading() throws Exception {
        var file = ImageValidationServiceTest.png();
        assertThrows(IllegalTransactionStateException.class, () -> new TransactionTemplate(transactions)
                .execute(status -> uploads.upload(file, OWNER)));
        assertTrue(storage.objects.isEmpty());
    }

    @Test void uploadContractExposesNoStorageKeysOrUrls() {
        assertArrayEquals(new String[]{"fileId", "mediaType", "size"},
                Arrays.stream(FileInfo.class.getRecordComponents()).map(component -> component.getName()).toArray(String[]::new));
        assertTrue(Arrays.stream(ObjectStorageClient.class.getMethods())
                .noneMatch(method -> method.getName().toLowerCase().contains("url")));
    }
}
