package com.dhu.fix.modules.files.mapper;

import com.dhu.fix.modules.files.entity.FileMetadata;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

@Mapper
public interface FileMetadataMapper {
    FileMetadata findById(@Param("id") long id);
    FileMetadata lockById(@Param("id") long id);
    int bindIfLive(@Param("id") long id, @Param("owner") long owner,
                   @Param("orderId") long orderId, @Param("now") Instant now);
    List<Long> expiredIds(@Param("now") Instant now, @Param("afterId") long afterId);
    int deleteExpired(@Param("id") long id, @Param("now") Instant now);
    int insert(FileMetadata metadata);
}
