package com.dhu.fix.modules.system.contracts;

import java.util.OptionalLong;

public interface DictionaryService {

    /** 历史结构归属，不能用于判断新工单地点是否启用。 */
    OptionalLong resolveCampusId(long locationId);

    boolean isValidLocation(long id);

    boolean isActiveCategory(long id);
}
