package com.dhu.fix.modules.files.mapper;

import com.dhu.fix.modules.files.entity.FileMetadata;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FileMetadataMapper {
    FileMetadata findById(@org.apache.ibatis.annotations.Param("id") long id);
    int insert(FileMetadata metadata);
}
