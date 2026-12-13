package com.dhu.fix.modules.files.storage;

import com.dhu.fix.common.exception.BusinessException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 单实例本地私有文件存储。只接受 FileUploadService 生成的随机 objectKey，
 * 不提供静态 URL，也不承担 fileId 对应的业务授权判断。
 */
public final class LocalDiskObjectStorageClient implements ReadableObjectStorageClient {
    private static final Pattern OBJECT_KEY = Pattern.compile("uploads/[0-9a-f]{64}\\.(jpg|png)");
    private static final Set<PosixFilePermission> PRIVATE_DIRECTORY = EnumSet.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE);
    private static final Set<PosixFilePermission> PRIVATE_FILE = EnumSet.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

    private final Path uploadsDirectory;

    public LocalDiskObjectStorageClient(Path configuredRoot) {
        if (configuredRoot == null) {
            throw new IllegalStateException("文件存储目录未配置");
        }
        try {
            Path configured = configuredRoot.toAbsolutePath().normalize();
            if (configured.getParent() == null) {
                throw new IllegalStateException("文件存储目录不能是文件系统根目录");
            }
            if (Files.exists(configured, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(configured)) {
                throw new IllegalStateException("文件存储根目录不能是符号链接");
            }
            Files.createDirectories(configured);
            if (Files.isSymbolicLink(configured) || !Files.isDirectory(configured, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("文件存储根目录必须是普通目录");
            }
            Path realRoot = configured.toRealPath();
            restrictPermissions(realRoot, PRIVATE_DIRECTORY);

            Path uploads = realRoot.resolve("uploads");
            if (Files.exists(uploads, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(uploads)) {
                throw new IllegalStateException("文件上传目录不能是符号链接");
            }
            Files.createDirectories(uploads);
            if (Files.isSymbolicLink(uploads) || !Files.isDirectory(uploads, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("文件上传目录必须是普通目录");
            }
            Path realUploads = uploads.toRealPath();
            if (!realUploads.startsWith(realRoot) || realUploads.equals(realRoot)) {
                throw new IllegalStateException("文件上传目录超出私有存储根目录");
            }
            restrictPermissions(realUploads, PRIVATE_DIRECTORY);
            this.uploadsDirectory = realUploads;
        } catch (IOException failure) {
            throw new IllegalStateException("无法初始化本地私有文件存储目录", failure);
        }
    }

    @Override
    public void put(String objectKey, byte[] content, String mediaType) {
        Path target = resolve(objectKey);
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("文件内容不能为空");
        }
        String expectedType = objectKey.endsWith(".jpg") ? "image/jpeg" : "image/png";
        if (!expectedType.equals(mediaType)) {
            throw new IllegalArgumentException("文件类型与对象标识不一致");
        }

        Path temporary = null;
        try {
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new FileAlreadyExistsException(target.getFileName().toString());
            }
            temporary = Files.createTempFile(uploadsDirectory, ".upload-", ".tmp");
            restrictPermissions(temporary, PRIVATE_FILE);
            Files.write(temporary, content, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new FileAlreadyExistsException(target.getFileName().toString());
            }
            // 临时文件与目标文件位于同一目录；不支持原子移动的文件系统直接失败，不降级为非原子写入。
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            temporary = null;
            restrictPermissions(target, PRIVATE_FILE);
        } catch (FileAlreadyExistsException collision) {
            throw new BusinessException(503, "文件存储暂不可用");
        } catch (AtomicMoveNotSupportedException unsupported) {
            throw new BusinessException(503, "当前文件系统不支持安全的原子文件写入");
        } catch (IOException failure) {
            throw new BusinessException(503, "文件存储暂不可用");
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // 上传服务会记录主失败；临时文件清理失败不覆盖原始异常。
                }
            }
        }
    }

    @Override
    public InputStream open(String objectKey) {
        Path target = resolve(objectKey);
        try {
            if (Files.isSymbolicLink(target) || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new BusinessException(404, "文件不存在");
            }
            SeekableByteChannel channel = Files.newByteChannel(target,
                    Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
            return Channels.newInputStream(channel);
        } catch (BusinessException expected) {
            throw expected;
        } catch (IOException failure) {
            throw new BusinessException(503, "文件存储暂不可用");
        }
    }

    @Override
    public void delete(String objectKey) {
        Path target = resolve(objectKey);
        try {
            if (Files.isSymbolicLink(target) || (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))) {
                throw new BusinessException(503, "文件存储对象状态异常");
            }
            Files.deleteIfExists(target);
        } catch (BusinessException expected) {
            throw expected;
        } catch (IOException failure) {
            throw new BusinessException(503, "文件存储暂不可用");
        }
    }

    private Path resolve(String objectKey) {
        // A directory replaced after startup must not redirect a cleanup into another tree.
        try {
            if (!Files.isDirectory(uploadsDirectory, LinkOption.NOFOLLOW_LINKS)
                    || !uploadsDirectory.toRealPath().equals(uploadsDirectory)) {
                throw new BusinessException(503, "文件上传目录状态异常");
            }
        } catch (IOException ex) {
            throw new BusinessException(503, "文件上传目录不可用");
        }
        if (objectKey == null || !OBJECT_KEY.matcher(objectKey).matches()) {
            throw new BusinessException(400, "文件对象标识无效");
        }
        String filename = objectKey.substring("uploads/".length());
        Path target = uploadsDirectory.resolve(filename).normalize();
        if (!target.startsWith(uploadsDirectory) || !uploadsDirectory.equals(target.getParent())) {
            throw new BusinessException(400, "文件对象标识无效");
        }
        return target;
    }

    private static void restrictPermissions(Path path, Set<PosixFilePermission> permissions) throws IOException {
        try {
            Files.setPosixFilePermissions(path, permissions);
        } catch (UnsupportedOperationException ignored) {
            // Windows等不支持POSIX权限的文件系统须由部署账号配置目录ACL；目录仍位于Web静态资源之外。
        }
    }
}
