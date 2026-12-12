package com.dhu.fix.modules.files.contracts;

/** size 为重新编码后实际存储的字节数。 */
public record FileInfo(long fileId, String mediaType, long size) {
}
