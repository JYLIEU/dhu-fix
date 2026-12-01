package com.dhu.fix.modules.maintenance.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.maintenance.contracts.RepairRecordView;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.dto.DeclineOrderDTO;
import com.dhu.fix.modules.maintenance.dto.RepairProgressDTO;
import com.dhu.fix.modules.maintenance.vo.MaintenanceTaskView;

public interface MaintenanceService {

    PageResult<MaintenanceTaskView> listMyTasks(String status, Integer page, Integer size, Actor actor);

    MaintenanceTaskView getMyTask(long orderId, Actor actor);

    OrderSnapshot accept(long orderId, AcceptOrderDTO dto, Actor actor);

    OrderSnapshot decline(long orderId, DeclineOrderDTO dto, Actor actor);

    RepairRecordView saveProgress(long orderId, RepairProgressDTO dto, Actor actor);

    OrderSnapshot complete(long orderId, CompleteRepairDTO dto, Actor actor);
}
