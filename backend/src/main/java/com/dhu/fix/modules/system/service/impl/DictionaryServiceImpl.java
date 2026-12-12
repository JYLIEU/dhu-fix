package com.dhu.fix.modules.system.service.impl;

import com.dhu.fix.modules.system.contracts.DictionaryService;
import com.dhu.fix.modules.system.mapper.DictionaryMapper;
import org.springframework.stereotype.Service;

@Service
public class DictionaryServiceImpl implements DictionaryService {

    private final DictionaryMapper mapper;

    public DictionaryServiceImpl(DictionaryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public boolean isValidLocation(long id) {
        return mapper.findValidLocation(id) != null;
    }

    @Override
    public boolean isActiveCategory(long id) {
        return mapper.findActiveCategory(id) != null;
    }
}
