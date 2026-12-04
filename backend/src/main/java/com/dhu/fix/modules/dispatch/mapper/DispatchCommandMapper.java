package com.dhu.fix.modules.dispatch.mapper;

import com.dhu.fix.modules.dispatch.entity.DispatchCommand;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 调度命令幂等重放（M2-C 契约）。
 */
@Mapper
public interface DispatchCommandMapper {

    DispatchCommand selectByCommandId(@Param("commandId") String commandId);

    int insert(DispatchCommand command);
}
