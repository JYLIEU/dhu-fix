package com.dhu.fix.modules.workorder.spi;

import com.dhu.fix.modules.system.contracts.DictionaryService;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.OptionalLong;

/**
 * 对接 M1 地点目录的校区解析适配器（对应 M4-06-D1）。
 *
 * <p>任意层级地点 ID 逐级向上解析到根校区；层级异常或地点缺失时返回 empty，
 * 工单 campusId 保持 null，不推断、不默认全局校区。</p>
 */
@Component
public class DictionaryCampusResolverAdapter implements CampusResolverPort {

    private final DictionaryService dictionaryService;

    public DictionaryCampusResolverAdapter(DictionaryService dictionaryService) {
        this.dictionaryService = dictionaryService;
    }

    @Override
    public Optional<Long> resolveCampusId(long locationId) {
        OptionalLong campusId = dictionaryService.resolveCampusId(locationId);
        return campusId.isPresent() ? Optional.of(campusId.getAsLong()) : Optional.empty();
    }
}
