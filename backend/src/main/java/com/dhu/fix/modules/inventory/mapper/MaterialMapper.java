package com.dhu.fix.modules.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dhu.fix.modules.inventory.entity.Material;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface MaterialMapper extends BaseMapper<Material> {

    List<Material> selectPageByCondition(@Param("categoryId") Long categoryId,
                                         @Param("keyword") String keyword,
                                         @Param("status") Integer status,
                                         @Param("lowStockOnly") boolean lowStockOnly,
                                         @Param("offset") int offset,
                                         @Param("size") int size);

    long countByCondition(@Param("categoryId") Long categoryId,
                          @Param("keyword") String keyword,
                          @Param("status") Integer status,
                          @Param("lowStockOnly") boolean lowStockOnly);

    int updateBasic(@Param("material") Material material);

    int addStock(@Param("id") long id, @Param("delta") BigDecimal delta);

    /**
     * 原子条件扣减；返回 0 表示库存不足或物料不存在。
     */
    int deductStock(@Param("id") long id, @Param("quantity") BigDecimal quantity);

    Material selectByIdForUpdate(long id);

    BigDecimal selectStockQuantity(long id);

    List<Material> selectLowStock();
}
