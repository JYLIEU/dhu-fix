package com.dhu.fix.modules.system.dto;

import java.time.Instant;

public record CampusGrant(long userId, long campusId, long createdBy, Instant createdAt) {}
