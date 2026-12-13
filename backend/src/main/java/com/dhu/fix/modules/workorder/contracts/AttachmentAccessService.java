package com.dhu.fix.modules.workorder.contracts;

import com.dhu.fix.common.contract.Actor;

/**
 * M2 对外提供的工单附件访问授权契约（供 M1 私有文件访问接入）。
 *
 * <p>授权规则：</p>
 * <ol>
 *   <li>fileId 必须存在 order_attachment 关联，仅有文件绑定记录不授权；</li>
 *   <li>逐条核对关联工单，报修人可访问本人工单附件；</li>
 *   <li>维修人员必须是该工单当前实际派工人员，仅持有 WORKER 角色不授权；</li>
 *   <li>后勤管理员与系统管理员可访问；</li>
 *   <li>无关用户拒绝；</li>
 *   <li>无关联记录、关联工单缺失或校验异常一律拒绝。</li>
 * </ol>
 *
 * <p>同一文件存在多条附件关联时，只要其中任意一条关联允许该用户访问即授权
 * （文件内容相同，用户已通过该关联获得可见性）。</p>
 */
public interface AttachmentAccessService {

    /**
     * 判断用户是否可访问指定文件对应的工单附件。
     *
     * <p>实现不得抛出异常表达拒绝：不存在关联或校验异常都返回 {@code false}。</p>
     */
    boolean canAccess(long fileId, Actor actor);
}
