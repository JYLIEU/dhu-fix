package com.dhu.fix.modules.files.service;

import com.dhu.fix.common.contract.Actor;

/** Internal content boundary. No storage keys or physical paths leave the service. */
public interface FileContentReader {
    record Content(String mediaType, byte[] bytes) {}

    Content read(long fileId, Actor actor);
}
