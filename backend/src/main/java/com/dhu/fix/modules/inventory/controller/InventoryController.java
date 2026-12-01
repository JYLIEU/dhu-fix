package com.dhu.fix.modules.inventory.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.inventory.dto.InboundDTO;
import com.dhu.fix.modules.inventory.dto.MaterialCategoryDTO;
import com.dhu.fix.modules.inventory.dto.MaterialCreateDTO;
import com.dhu.fix.modules.inventory.dto.MaterialUpdateDTO;
import com.dhu.fix.modules.inventory.entity.Material;
import com.dhu.fix.modules.inventory.entity.MaterialCategory;
import com.dhu.fix.modules.inventory.entity.StockRecord;
import com.dhu.fix.modules.inventory.service.InventoryService;
import com.dhu.fix.modules.inventory.vo.StockRecordView;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api")
public class InventoryController {

    private final InventoryService inventoryService;
    private final ActorAccessor actorAccessor;

    public InventoryController(InventoryService inventoryService, ActorAccessor actorAccessor) {
        this.inventoryService = inventoryService;
        this.actorAccessor = actorAccessor;
    }

    @GetMapping("/material-categories")
    public ApiResponse<List<MaterialCategory>> listCategories() {
        return ApiResponse.success(inventoryService.listCategories());
    }

    @PostMapping("/material-categories")
    public ApiResponse<MaterialCategory> createCategory(@Valid @RequestBody MaterialCategoryDTO dto) {
        return ApiResponse.success(inventoryService.createCategory(dto, actorAccessor.requireActor()));
    }

    @PutMapping("/material-categories/{id}")
    public ApiResponse<MaterialCategory> updateCategory(@PathVariable long id,
                                                        @Valid @RequestBody MaterialCategoryDTO dto) {
        return ApiResponse.success(inventoryService.updateCategory(id, dto, actorAccessor.requireActor()));
    }

    @GetMapping("/materials")
    public ApiResponse<PageResult<Material>> listMaterials(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "false") boolean lowStockOnly,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return ApiResponse.success(inventoryService.listMaterials(categoryId, keyword, status,
                lowStockOnly, page, size, actorAccessor.requireActor()));
    }

    @PostMapping("/materials")
    public ApiResponse<Material> createMaterial(@Valid @RequestBody MaterialCreateDTO dto) {
        return ApiResponse.success(inventoryService.createMaterial(dto, actorAccessor.requireActor()));
    }

    @PutMapping("/materials/{id}")
    public ApiResponse<Material> updateMaterial(@PathVariable long id,
                                                @Valid @RequestBody MaterialUpdateDTO dto) {
        return ApiResponse.success(inventoryService.updateMaterial(id, dto, actorAccessor.requireActor()));
    }

    @PostMapping("/inventory/inbound")
    public ApiResponse<StockRecord> inbound(@Valid @RequestBody InboundDTO dto) {
        return ApiResponse.success(inventoryService.inbound(dto, actorAccessor.requireActor()));
    }

    @GetMapping("/inventory/records")
    public ApiResponse<PageResult<StockRecordView>> listRecords(
            @RequestParam(required = false) Long materialId,
            @RequestParam(required = false) String movementType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return ApiResponse.success(inventoryService.listStockRecords(materialId, movementType, from, to,
                page, size, actorAccessor.requireActor()));
    }

    @GetMapping("/inventory/alerts")
    public ApiResponse<List<Material>> lowStock() {
        return ApiResponse.success(inventoryService.lowStock(actorAccessor.requireActor()));
    }
}
