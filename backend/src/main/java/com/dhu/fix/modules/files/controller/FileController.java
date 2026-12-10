package com.dhu.fix.modules.files.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.files.service.FileUploadService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/files")
@ConditionalOnProperty(prefix = "dhu-fix.files", name = "enabled", havingValue = "true")
public class FileController {
    private final FileUploadService uploads;
    private final ActorAccessor actors;

    public FileController(FileUploadService uploads, ActorAccessor actors) {
        this.uploads = uploads;
        this.actors = actors;
    }

    @PostMapping(value = "/upload", consumes = "multipart/form-data")
    public ApiResponse<FileInfo> upload(@RequestPart("file") MultipartFile file) {
        return ApiResponse.success(uploads.upload(file, actors.requireActor()));
    }
}
