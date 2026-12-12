package com.dhu.fix.modules.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageQuery;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.inventory.dto.InboundDTO;
import com.dhu.fix.modules.inventory.dto.MaterialCategoryDTO;
import com.dhu.fix.modules.inventory.dto.MaterialCreateDTO;
import com.dhu.fix.modules.inventory.dto.MaterialUpdateDTO;
import com.dhu.fix.modules.inventory.entity.Material;
import com.dhu.fix.modules.inventory.entity.MaterialCategory;
import com.dhu.fix.modules.inventory.entity.StockRecord;
import com.dhu.fix.modules.inventory.enums.MovementType;
import com.dhu.fix.modules.inventory.mapper.MaterialCategoryMapper;
import com.dhu.fix.modules.inventory.mapper.MaterialMapper;
import com.dhu.fix.modules.inventory.mapper.StockRecordMapper;
import com.dhu.fix.modules.inventory.service.InventoryService;
import com.dhu.fix.modules.inventory.vo.StockRecordView;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
public class InventoryServiceImpl implements InventoryService {

    private final MaterialMapper materialMapper;
    private final MaterialCategoryMapper categoryMapper;
    private final StockRecordMapper stockRecordMapper;

    public InventoryServiceImpl(MaterialMapper materialMapper,
                                MaterialCategoryMapper categoryMapper,
                                StockRecordMapper stockRecordMapper) {
        this.materialMapper = materialMapper;
        this.categoryMapper = categoryMapper;
        this.stockRecordMapper = stockRecordMapper;
    }

    @Override
    public PageResult<Material> listMaterials(Long categoryId, String keyword, Integer status,
                                              boolean lowStockOnly, Integer page, Integer size, Actor actor) {
        RoleGuard.requireInventoryReader(actor);
        PageQuery pq = PageQuery.of(page, size);
        long total = materialMapper.countByCondition(categoryId, keyword, status, lowStockOnly);
        List<Material> records = total == 0
                ? List.of()
                : materialMapper.selectPageByCondition(categoryId, keyword, status, lowStockOnly,
                        pq.offset(), pq.size());
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    @OperationLog(action = "MATERIAL_CREATE", targetType = "MATERIAL")
    @Transactional(rollbackFor = Exception.class)
    public Material createMaterial(MaterialCreateDTO dto, Actor actor) {
        RoleGuard.requireAdmin(actor);
        MaterialCategory category = categoryMapper.selectById(dto.categoryId());
        if (category == null) {
            throw new BusinessException(404, "物料分类不存在");
        }
        if (category.getStatus() == null || category.getStatus() != 1) {
            throw new BusinessException(409, "物料分类已停用");
        }
        Long sameSku = materialMapper.selectCount(new LambdaQueryWrapper<Material>()
                .eq(Material::getSku, dto.sku()));
        if (sameSku != null && sameSku > 0) {
            throw new BusinessException(409, "物料编码已存在");
        }

        Material material = new Material();
        material.setSku(dto.sku());
        material.setCategoryId(dto.categoryId());
        material.setName(dto.name());
        material.setSpecification(dto.specification());
        material.setUnit(dto.unit());
        material.setUnitPrice(dto.unitPrice());
        material.setSafeStock(dto.safeStock());
        // 库存只能通过入库事务增加，创建时固定为 0
        material.setStockQuantity(BigDecimal.ZERO);
        material.setStatus(1);
        materialMapper.insert(material);
        return materialMapper.selectById(material.getId());
    }

    @Override
    @OperationLog(action = "MATERIAL_UPDATE", targetType = "MATERIAL", targetIdSpel = "#id")
    @Transactional(rollbackFor = Exception.class)
    public Material updateMaterial(long id, MaterialUpdateDTO dto, Actor actor) {
        RoleGuard.requireAdmin(actor);
        Material existing = materialMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(404, "物料不存在");
        }
        if (dto.categoryId() != null && !dto.categoryId().equals(existing.getCategoryId())) {
            MaterialCategory category = categoryMapper.selectById(dto.categoryId());
            if (category == null) {
                throw new BusinessException(404, "物料分类不存在");
            }
            if (category.getStatus() == null || category.getStatus() != 1) {
                throw new BusinessException(409, "物料分类已停用");
            }
        }

        Material patch = new Material();
        patch.setId(id);
        patch.setCategoryId(dto.categoryId());
        patch.setName(dto.name());
        patch.setSpecification(dto.specification());
        patch.setUnit(dto.unit());
        patch.setUnitPrice(dto.unitPrice());
        patch.setSafeStock(dto.safeStock());
        patch.setStatus(dto.status());
        materialMapper.updateBasic(patch);
        return materialMapper.selectById(id);
    }

    @Override
    public List<MaterialCategory> listCategories() {
        return categoryMapper.selectList(new LambdaQueryWrapper<MaterialCategory>()
                .orderByAsc(MaterialCategory::getId));
    }

    @Override
    @OperationLog(action = "MATERIAL_CATEGORY_CREATE", targetType = "MATERIAL_CATEGORY")
    @Transactional(rollbackFor = Exception.class)
    public MaterialCategory createCategory(MaterialCategoryDTO dto, Actor actor) {
        RoleGuard.requireAdmin(actor);
        Long sameName = categoryMapper.selectCount(new LambdaQueryWrapper<MaterialCategory>()
                .eq(MaterialCategory::getName, dto.name()));
        if (sameName != null && sameName > 0) {
            throw new BusinessException(409, "物料分类名称已存在");
        }
        MaterialCategory category = new MaterialCategory();
        category.setName(dto.name());
        category.setStatus(dto.status() == null ? 1 : dto.status());
        categoryMapper.insert(category);
        return categoryMapper.selectById(category.getId());
    }

    @Override
    @OperationLog(action = "MATERIAL_CATEGORY_UPDATE", targetType = "MATERIAL_CATEGORY", targetIdSpel = "#id")
    @Transactional(rollbackFor = Exception.class)
    public MaterialCategory updateCategory(long id, MaterialCategoryDTO dto, Actor actor) {
        RoleGuard.requireAdmin(actor);
        MaterialCategory existing = categoryMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(404, "物料分类不存在");
        }
        if (!existing.getName().equals(dto.name())) {
            Long sameName = categoryMapper.selectCount(new LambdaQueryWrapper<MaterialCategory>()
                    .eq(MaterialCategory::getName, dto.name())
                    .ne(MaterialCategory::getId, id));
            if (sameName != null && sameName > 0) {
                throw new BusinessException(409, "物料分类名称已存在");
            }
        }
        existing.setName(dto.name());
        if (dto.status() != null) {
            existing.setStatus(dto.status());
        }
        categoryMapper.updateById(existing);
        return categoryMapper.selectById(id);
    }

    @Override
    @OperationLog(action = "STOCK_INBOUND", targetType = "MATERIAL", targetIdSpel = "#dto.materialId()")
    @Transactional(rollbackFor = Exception.class)
    public StockRecord inbound(InboundDTO dto, Actor actor) {
        RoleGuard.requireAdmin(actor);
        StockRecord existing = stockRecordMapper.selectByOperationKey(dto.operationKey());
        if (existing != null) {
            boolean sameCommand = existing.getMaterialId().equals(dto.materialId())
                    && MovementType.INBOUND.name().equals(existing.getMovementType())
                    && existing.getQuantityDelta().compareTo(dto.quantity()) == 0;
            if (sameCommand) {
                return existing;
            }
            throw new BusinessException(409, "operationKey 已被其他库存命令使用");
        }

        Material material = materialMapper.selectById(dto.materialId());
        if (material == null) {
            throw new BusinessException(404, "物料不存在");
        }

        BigDecimal unitPrice = dto.unitPrice() != null ? dto.unitPrice() : material.getUnitPrice();
        if (unitPrice == null || unitPrice.signum() < 0) {
            throw new BusinessException(400, "入库单价不能为负");
        }

        int updated = materialMapper.addStock(dto.materialId(), dto.quantity());
        if (updated != 1) {
            throw new BusinessException(404, "物料不存在，入库失败");
        }
        BigDecimal balanceAfter = materialMapper.selectStockQuantity(dto.materialId());

        StockRecord record = new StockRecord();
        record.setMaterialId(dto.materialId());
        record.setRequestDetailId(null);
        record.setMovementType(MovementType.INBOUND.name());
        record.setQuantityDelta(dto.quantity());
        record.setUnitPrice(unitPrice);
        record.setOperationKey(dto.operationKey());
        record.setOperatorId(actor.userId());
        record.setBalanceAfter(balanceAfter);
        record.setCreatedAt(Instant.now());
        try {
            stockRecordMapper.insertRecord(record);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "重复的入库请求，请勿重复提交");
        }
        return record;
    }

    @Override
    public PageResult<StockRecordView> listStockRecords(Long materialId, String movementType,
                                                        Instant from, Instant to,
                                                        Integer page, Integer size, Actor actor) {
        RoleGuard.requireInventoryReader(actor);
        if (movementType != null && !movementType.isBlank()) {
            try {
                MovementType.valueOf(movementType);
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(400, "不支持的库存变动类型");
            }
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException(400, "开始时间不能晚于结束时间");
        }
        PageQuery pq = PageQuery.of(page, size);
        long total = stockRecordMapper.countByCondition(materialId, movementType, from, to);
        List<StockRecordView> records = total == 0
                ? List.of()
                : stockRecordMapper.selectPageByCondition(materialId, movementType, from, to,
                        pq.offset(), pq.size());
        return PageResult.of(records, total, pq.page(), pq.size());
    }

    @Override
    public List<Material> lowStock(Actor actor) {
        RoleGuard.requireInventoryReader(actor);
        return materialMapper.selectLowStock();
    }
}
