package com.dhu.fix.common.contract;

/**
 * 当前操作者解析边界。
 * 生产实现由 M1 的 IdentityService 提供；M3 只依赖该接口，不直接解析凭据。
 */
public interface CurrentActorProvider {

    Actor requireActor();
}
