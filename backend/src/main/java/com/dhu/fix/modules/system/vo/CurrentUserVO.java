package com.dhu.fix.modules.system.vo;
import java.util.Set;
public record CurrentUserVO(long userId, String username, String displayName, Set<String> roles) {}
