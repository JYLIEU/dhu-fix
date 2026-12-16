package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.dto.CatalogModels.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.time.Instant;
import java.util.List;

@Mapper
public interface CatalogMapper {
    List<Item> scopedLocations(@Param("campuses") List<Long> campuses, @Param("id") Long id,
            @Param("parentId") Long parentId, @Param("offset") int offset, @Param("size") int size);
    long countScopedLocations(@Param("campuses") List<Long> campuses, @Param("id") Long id,
            @Param("parentId") Long parentId);
    List<Long> lockDictionary(@Param("type") String type);
    long countName(@Param("type") String type,@Param("name") String name,
                   @Param("parentId") Long parentId,@Param("excludeId") Long excludeId);
    int insertItem(java.util.Map<String,Object> row);
    int renameItem(@Param("type") String type,@Param("id") long id,@Param("name") String name,@Param("now") Instant now);
    List<Item> items(@Param("type") String type, @Param("id") Long id, @Param("parentId") Long parentId,
                     @Param("status") String status, @Param("keyword") String keyword,
                     @Param("offset") int offset, @Param("size") int size);
    long countItems(@Param("type") String type, @Param("id") Long id, @Param("parentId") Long parentId,
                    @Param("status") String status, @Param("keyword") String keyword);
    int setStatus(@Param("type") String type, @Param("id") long id,
                  @Param("status") String status, @Param("now") Instant now);
    List<Worker> workers(@Param("id") Long id, @Param("keyword") String keyword,
                         @Param("status") String status, @Param("onDuty") Boolean onDuty,
                         @Param("baseLocationId") Long baseLocationId,
                         @Param("offset") int offset, @Param("size") int size);
    long countWorkers(@Param("id") Long id, @Param("keyword") String keyword,
                      @Param("status") String status, @Param("onDuty") Boolean onDuty,
                      @Param("baseLocationId") Long baseLocationId);
    int updateWorker(@Param("id") long id, @Param("onDuty") boolean onDuty,
                     @Param("capacity") int capacity, @Param("now") Instant now);
    List<BaseLocation> baseLocations(@Param("keyword") String keyword, @Param("offset") int offset, @Param("size") int size);
    long countBaseLocations(@Param("keyword") String keyword);
    Long lockValidBaseLocation(@Param("id") long id);
    int updateBaseLocation(@Param("id") long id, @Param("baseLocationId") Long baseLocationId, @Param("now") Instant now);
    List<Skill> workerSkills(@Param("workerId") long workerId);
    Long findWorkerId(@Param("workerId") long workerId);
    Long lockActiveSkillCategory(@Param("categoryId") long categoryId);
    Integer lockSkill(@Param("workerId") long workerId,@Param("categoryId") long categoryId);
    int insertSkill(@Param("workerId") long workerId,@Param("categoryId") long categoryId,@Param("proficiency") int proficiency);
    int changeSkill(@Param("workerId") long workerId,@Param("categoryId") long categoryId,@Param("proficiency") int proficiency);
    int deleteSkill(@Param("workerId") long workerId,@Param("categoryId") long categoryId);
    List<Area> workerAreas(@Param("workerId") long workerId);
    Area areaTarget(@Param("locationId") long locationId);
    List<Area> lockRelatedAreas(@Param("workerId") long workerId, @Param("locationId") long locationId);
    Long lockValidAreaLocation(@Param("locationId") long locationId);
    Long lockArea(@Param("workerId") long workerId,@Param("locationId") long locationId);
    int insertArea(@Param("workerId") long workerId,@Param("locationId") long locationId);
    int deleteArea(@Param("workerId") long workerId,@Param("locationId") long locationId);
    List<WorkerAccount> workerAccounts(@Param("keyword") String keyword,@Param("offset") int offset,@Param("size") int size,@Param("role") String role);
    long countWorkerAccounts(@Param("keyword") String keyword,@Param("role") String role);
    WorkerAccount lockWorkerAccount(@Param("userId") long userId);
    Long lockWorkerRole(@Param("userId") long userId,@Param("role") String role);
    Long currentProfileByUser(@Param("userId") long userId);
    int insertProfile(java.util.Map<String,Object> row);
}
