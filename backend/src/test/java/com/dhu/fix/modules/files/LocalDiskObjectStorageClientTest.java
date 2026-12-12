package com.dhu.fix.modules.files;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.storage.LocalDiskObjectStorageClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Assumptions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LocalDiskObjectStorageClientTest {
    @TempDir Path tempDirectory;

    private LocalDiskObjectStorageClient storage(Path root) {
        return new LocalDiskObjectStorageClient(root);
    }

    @Test void writesAndReadsOnlyInsidePrivateUploadDirectory() throws Exception {
        var client = storage(tempDirectory.resolve("private-files"));
        String key = "uploads/" + "a".repeat(64) + ".png";
        byte[] content = "private-image-bytes".getBytes(StandardCharsets.UTF_8);

        client.put(key, content, "image/png");

        Path stored = tempDirectory.resolve("private-files/uploads/" + "a".repeat(64) + ".png");
        assertTrue(Files.isRegularFile(stored));
        try (var input = client.open(key)) {
            assertArrayEquals(content, input.readAllBytes());
        }
        try (var files = Files.list(stored.getParent())) {
            assertEquals(1, files.count(), "原子移动后不应残留临时文件");
        }
    }

    @Test void deleteIsIdempotentAndRemovesThePrivateObject() throws Exception {
        var client = storage(tempDirectory.resolve("private-files"));
        String key = "uploads/" + "b".repeat(64) + ".jpg";
        client.put(key, new byte[]{1, 2, 3}, "image/jpeg");

        client.delete(key);
        client.delete(key);

        assertFalse(Files.exists(tempDirectory.resolve("private-files/uploads/" + "b".repeat(64) + ".jpg")));
    }

    @Test void refusesTraversalAndNonGeneratedObjectKeys() {
        var client = storage(tempDirectory.resolve("private-files"));
        for (String key : new String[]{"../secret", "uploads/../../secret", "/etc/passwd", "uploads/not-a-random-key.png"}) {
            assertEquals(400, assertThrows(BusinessException.class,
                    () -> client.open(key)).getCode());
            assertEquals(400, assertThrows(BusinessException.class,
                    () -> client.delete(key)).getCode());
        }
    }

    @Test void refusesTypeAndExtensionMismatch() {
        var client = storage(tempDirectory.resolve("private-files"));
        assertThrows(IllegalArgumentException.class,
                () -> client.put("uploads/" + "c".repeat(64) + ".png", new byte[]{1}, "image/jpeg"));
    }

    @Test void missingObjectIs404() {
        var client = storage(tempDirectory.resolve("private-files"));
        assertEquals(404, assertThrows(BusinessException.class,
                () -> client.open("uploads/" + "d".repeat(64) + ".png")).getCode());
    }

    @Test void refusesSymlinkAsStorageRootOrUploadsDirectory() throws Exception {
        Path outside = tempDirectory.resolve("outside");
        Files.createDirectories(outside);
        Path rootLink = tempDirectory.resolve("root-link");
        try {
            Files.createSymbolicLink(rootLink, outside);
        } catch (UnsupportedOperationException | IOException | SecurityException unavailable) {
            Assumptions.abort("当前系统不允许创建符号链接，跳过符号链接安全用例");
        }
        assertThrows(IllegalStateException.class, () -> storage(rootLink));

        Path root = tempDirectory.resolve("private-files");
        Files.createDirectories(root);
        Files.createSymbolicLink(root.resolve("uploads"), outside);
        assertThrows(IllegalStateException.class, () -> storage(root));
    }

    @Test void refusesSymlinkObjectOnReadAndDelete() throws Exception {
        var client = storage(tempDirectory.resolve("private-files"));
        Path outside = tempDirectory.resolve("outside.png");
        Files.write(outside, new byte[]{7, 8, 9});
        String key = "uploads/" + "e".repeat(64) + ".png";
        Path link = tempDirectory.resolve("private-files/uploads/" + "e".repeat(64) + ".png");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException | SecurityException unavailable) {
            Assumptions.abort("当前系统不允许创建符号链接，跳过符号链接安全用例");
        }
        assertEquals(404, assertThrows(BusinessException.class, () -> client.open(key)).getCode());
        assertEquals(503, assertThrows(BusinessException.class, () -> client.delete(key)).getCode());
        assertArrayEquals(new byte[]{7, 8, 9}, Files.readAllBytes(outside));
    }

    @Test void appliesOwnerOnlyPosixPermissionsWhereSupported() throws Exception {
        var client = storage(tempDirectory.resolve("private-files"));
        String key = "uploads/" + "f".repeat(64) + ".png";
        client.put(key, new byte[]{1, 2}, "image/png");
        Path directory = tempDirectory.resolve("private-files/uploads");
        try {
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                            PosixFilePermission.OWNER_EXECUTE), Files.getPosixFilePermissions(directory));
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    Files.getPosixFilePermissions(directory.resolve("f".repeat(64) + ".png")));
        } catch (UnsupportedOperationException unavailable) {
            Assumptions.abort("当前文件系统不支持POSIX权限检查");
        }
    }
}
