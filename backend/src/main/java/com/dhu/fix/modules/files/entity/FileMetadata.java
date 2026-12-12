package com.dhu.fix.modules.files.entity;

import java.time.Instant;

public class FileMetadata {
    private Long id;
    private long ownerId;
    private String objectKey;
    private String mediaType;
    private long size;
    private String bindingState;
    private Long boundOrderId;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public long getOwnerId() { return ownerId; }
    public void setOwnerId(long ownerId) { this.ownerId = ownerId; }
    public String getObjectKey() { return objectKey; }
    public void setObjectKey(String objectKey) { this.objectKey = objectKey; }
    public String getMediaType() { return mediaType; }
    public void setMediaType(String mediaType) { this.mediaType = mediaType; }
    public long getSize() { return size; }
    public void setSize(long size) { this.size = size; }
    public String getBindingState() { return bindingState; }
    public Long getBoundOrderId() { return boundOrderId; }
    public void setBoundOrderId(Long boundOrderId) { this.boundOrderId = boundOrderId; }
    public void setBindingState(String bindingState) { this.bindingState = bindingState; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
