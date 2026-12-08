package com.dhu.fix.modules.files.service;

import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.files.entity.FileMetadata;
import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class FileMetadataWriter {
    private final FileMetadataMapper mapper;

    public FileMetadataWriter(FileMetadataMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public FileInfo save(FileMetadata metadata) {
        if (mapper.insert(metadata) != 1 || metadata.getId() == null) {
            throw new IllegalStateException("文件元数据未成功持久化");
        }
        return new FileInfo(metadata.getId(), metadata.getMediaType(), metadata.getSize());
    }
}
