package com.dhu.fix.modules.stub;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 测试专用身份与目录替身：严格限定于 src/test，通过 ThreadLocal 切换当前操作者并映射 workerId -> userId。
 */
public class TestIdentityStub implements CurrentActorProvider, IdentityDirectoryGateway {

    private final ThreadLocal<Actor> currentActor = new ThreadLocal<>();
    private final Map<Long, Long> workerToUser = new ConcurrentHashMap<>();
    private final Map<Long, List<Long>> adminCampuses = new ConcurrentHashMap<>();
    private final Map<Long, List<Long>> campusAdmins = new ConcurrentHashMap<>();
    private final Map<Long, Long> locationToCampus = new ConcurrentHashMap<>();

    public void setActor(Actor actor) {
        if (actor == null) {
            currentActor.remove();
        } else {
            currentActor.set(actor);
        }
    }

    public void setActor(long userId, String... roles) {
        setActor(new Actor(userId, Set.of(roles), false));
    }

    public void clear() {
        currentActor.remove();
        workerToUser.clear();
        adminCampuses.clear();
        campusAdmins.clear();
        locationToCampus.clear();
    }

    public void registerLocationCampus(long locationId, long campusId) {
        locationToCampus.put(locationId, campusId);
    }

    public void registerWorker(long workerProfileId, long userId) {
        workerToUser.put(workerProfileId, userId);
    }

    public void registerAdminCampuses(long userId, List<Long> campusIds) {
        adminCampuses.put(userId, List.copyOf(campusIds));
    }

    public void registerCampusAdmins(long campusId, List<Long> adminUserIds) {
        campusAdmins.put(campusId, List.copyOf(adminUserIds));
    }

    @Override
    public Actor requireActor() {
        Actor actor = currentActor.get();
        if (actor == null) {
            throw new BusinessException(401, "未登录");
        }
        return actor;
    }

    @Override
    public OptionalLong findUserIdByWorkerId(long workerProfileId) {
        Long uid = workerToUser.get(workerProfileId);
        return uid == null ? OptionalLong.empty() : OptionalLong.of(uid);
    }

    @Override
    public List<Long> listCampusIds(long userId) {
        return adminCampuses.getOrDefault(userId, List.of());
    }

    @Override
    public List<Long> listAdminUserIdsByCampus(long campusId) {
        return campusAdmins.getOrDefault(campusId, List.of());
    }

    @Override
    public long resolveCampusIdByLocationId(long locationId) {
        return locationToCampus.getOrDefault(locationId, locationId);
    }
}
