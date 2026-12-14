package com.dhu.fix.modules.system.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.*;
import com.dhu.fix.modules.system.dto.CatalogModels.*;
import com.dhu.fix.modules.system.service.DictionaryCatalogService;
import com.dhu.fix.modules.system.service.DictionaryWriteService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class DictionaryController {
    private final DictionaryCatalogService service;
    private final ActorAccessor actors;
    private final DictionaryWriteService writes;
    public DictionaryController(DictionaryCatalogService service,ActorAccessor actors,DictionaryWriteService writes) { this.service=service;this.actors=actors;this.writes=writes; }
    @PostMapping("/admin/dictionaries/{type}")
    public ApiResponse<Item> create(@PathVariable String type,@Valid @RequestBody DictionaryCreate request) {
        return ApiResponse.success(writes.create(type,request,actors.requireActor()));
    }
    @PutMapping("/admin/dictionaries/{type}/{id}/name")
    public ApiResponse<Item> rename(@PathVariable String type,@PathVariable long id,@Valid @RequestBody DictionaryRename request) {
        return ApiResponse.success(writes.rename(type,id,request,actors.requireActor()));
    }
    @GetMapping("/dictionaries/{type}")
    public ApiResponse<PageResult<Item>> list(@PathVariable String type,@RequestParam(required=false) Long parentId,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(service.visible(type,parentId,null,page,size,actors.requireActor()));
    }
    @GetMapping("/dictionaries/{type}/{id}")
    public ApiResponse<Item> item(@PathVariable String type,@PathVariable long id) {
        var records = service.visible(type,null,id,1,1,actors.requireActor()).records();
        if (records.isEmpty()) throw new com.dhu.fix.common.exception.BusinessException(404,"Location unavailable");
        return ApiResponse.success(records.get(0));
    }
    @GetMapping("/dictionaries")
    public ApiResponse<Map<String,PageResult<Item>>> batch(@RequestParam List<String> types,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(service.batch(types,page,size,actors.requireActor()));
    }
    @GetMapping("/admin/dictionaries/{type}")
    public ApiResponse<PageResult<Item>> adminList(@PathVariable String type,@RequestParam(required=false) Long parentId,
            @RequestParam(required=false) String status,@RequestParam(required=false) String keyword,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        DictionaryCatalogService.requireAdmin(actors.requireActor());
        return ApiResponse.success(service.list(type,parentId,status,keyword,page,size));
    }
    @PutMapping("/admin/dictionaries/{type}/{id}/status")
    public ApiResponse<Void> status(@PathVariable String type,@PathVariable long id,@Valid @RequestBody StatusChange change) {
        service.setStatus(type,id,change.status(),actors.requireActor()); return ApiResponse.success();
    }
}
