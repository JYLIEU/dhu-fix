package com.dhu.fix.modules.workorder.vo;

import java.time.Instant;

/** 工单附件展示项。文件内容地址由 M1 文件服务按授权实时签发。 */
public record OrderAttachmentView(long id,
                                  long orderId,
                                  long fileId,
                                  int repairRound,
                                  String type,
                                  Instant createdAt) {
}
