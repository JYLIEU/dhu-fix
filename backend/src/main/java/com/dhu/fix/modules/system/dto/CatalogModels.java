package com.dhu.fix.modules.system.dto;

import jakarta.validation.constraints.*;

/** M1 目录 API 数据；不包含认证凭据，不新增数据库字段。 */
public final class CatalogModels {
    private CatalogModels() {}
    public record Item(long id, Long parentId, Integer level, String name, String status) implements java.io.Serializable {}
    public record Worker(long workerId, long userId, String username, String displayName,
                         String status, boolean workerRole, Long baseLocationId, String baseLocationName,
                         Long campusId, boolean onDuty, int capacity, int activeCount) {}
    public record StatusChange(@NotNull @Pattern(regexp = "ENABLED|DISABLED") String status) {}
    public record DictionaryCreate(@NotNull String name, Long parentId, Integer level) {}
    public record DictionaryRename(@NotNull String name) {}
    public record WorkerChange(@Positive long workerId, @NotNull Boolean onDuty, @NotNull @Min(0) Integer capacity) {}
    public record BaseLocation(long id, String name, long campusId, String campusName) {}
    public record Skill(long categoryId, String categoryName, String categoryStatus, int proficiency) {}
    public record Area(long locationId, String name, Integer level, Long parentId, String status, boolean valid) {}
    public record WorkerAccount(long userId, String username, String displayName, String status) {}
}
