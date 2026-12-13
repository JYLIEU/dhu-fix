package com.dhu.fix.modules.system.service.impl;

import com.dhu.fix.modules.system.contracts.DictionaryService;
import com.dhu.fix.modules.system.mapper.DictionaryMapper;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.OptionalLong;

@Service
public class DictionaryServiceImpl implements DictionaryService {

    private final DictionaryMapper mapper;

    public DictionaryServiceImpl(DictionaryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public OptionalLong resolveCampusId(long locationId) {
        var visited = new HashSet<Long>();
        Long current = locationId;
        int expectedLevel = 0;
        while (current != null && current > 0 && visited.add(current)) {
            var node = mapper.findLocationNode(current);
            if (node == null || (expectedLevel != 0 && node.level() != expectedLevel)) {
                return OptionalLong.empty();
            }
            if (node.level() == 1) {
                return node.parentId() == null ? OptionalLong.of(current) : OptionalLong.empty();
            }
            expectedLevel = node.level() - 1;
            current = node.parentId();
        }
        return OptionalLong.empty();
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
