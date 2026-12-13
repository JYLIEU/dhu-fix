package com.dhu.fix.modules.files.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.modules.files.service.FileContentReader;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(prefix = "dhu-fix.files", name = "enabled", havingValue = "true")
public class FileContentController {
    private final FileContentReader reader;
    private final ActorAccessor actors;

    public FileContentController(FileContentReader reader, ActorAccessor actors) {
        this.reader = reader;
        this.actors = actors;
    }

    @GetMapping("/api/files/{fileId}/content")
    public ResponseEntity<byte[]> content(@PathVariable("fileId") long fileId) {
        var content = reader.read(fileId, actors.requireActor());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(content.mediaType()))
                .body(content.bytes());
    }
}
