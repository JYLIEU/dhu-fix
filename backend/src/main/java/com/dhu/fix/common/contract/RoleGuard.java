package com.dhu.fix.common.contract;

import com.dhu.fix.common.exception.BusinessException;

/**
 * 后端角色校验。数据归属校验仍由各业务服务按 Actor.userId 执行。
 */
public final class RoleGuard {

    private RoleGuard() {
    }

    public static boolean hasAny(Actor actor, String... roles) {
        if (actor == null || actor.roles().isEmpty()) {
            return false;
        }
        for (String role : roles) {
            if (actor.roles().contains(role)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isAdmin(Actor actor) {
        return hasAny(actor, RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN);
    }

    public static void requireWorker(Actor actor) {
        if (!hasAny(actor, RoleCodes.WORKER)) {
            throw new BusinessException(403, "仅维修人员可执行该操作");
        }
    }

    public static void requireAdmin(Actor actor) {
        if (!isAdmin(actor)) {
            throw new BusinessException(403, "仅后勤管理员或系统管理员可执行该操作");
        }
    }

    public static void requireInventoryReader(Actor actor) {
        if (!hasAny(actor, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN)) {
            throw new BusinessException(403, "无库存查询权限");
        }
    }
}
