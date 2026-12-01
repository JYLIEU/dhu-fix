package com.dhu.fix.modules.inventory.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.inventory.dto.InboundDTO;
import com.dhu.fix.modules.inventory.dto.MaterialCategoryDTO;
import com.dhu.fix.modules.inventory.dto.MaterialCreateDTO;
import com.dhu.fix.modules.inventory.dto.MaterialUpdateDTO;
import com.dhu.fix.modules.inventory.entity.Material;
import com.dhu.fix.modules.inventory.entity.MaterialCategory;
import com.dhu.fix.modules.inventory.entity.StockRecord;
import com.dhu.fix.modules.inventory.vo.StockRecordView;

import java.time.Instant;
import java.util.List;

public interface InventoryService {

    PageResult<Material> listMaterials(Long categoryId, String keyword, Integer status,
                                       boolean lowStockOnly, Integer page, Integer size, Actor actor);

    Material createMaterial(MaterialCreateDTO dto, Actor actor);

    Material updateMaterial(long id, MaterialUpdateDTO dto, Actor actor);

    List<MaterialCategory> listCategories();

    MaterialCategory createCategory(MaterialCategoryDTO dto, Actor actor);

    MaterialCategory updateCategory(long id, MaterialCategoryDTO dto, Actor actor);

    StockRecord inbound(InboundDTO dto, Actor actor);

    PageResult<StockRecordView> listStockRecords(Long materialId, String movementType,
                                                 Instant from, Instant to,
                                                 Integer page, Integer size, Actor actor);

    List<Material> lowStock(Actor actor);
}
