package com.dhu.fix.modules.dispatch.contracts;

/**
 * 派单执行结果。
 * outcome 取值：ASSIGNED / NO_CANDIDATE / CONFLICT / ALREADY_ACCEPTED / MAX_RETRY_EXCEEDED
 */
public record DispatchResult(
        boolean assigned,
        Long workerId,
        Long orderVersion,
        String outcome
) {

    public static DispatchResult assigned(Long workerId, long orderVersion) {
        return new DispatchResult(true, workerId, orderVersion, "ASSIGNED");
    }

    public static DispatchResult noCandidate(long orderVersion) {
        return new DispatchResult(false, null, orderVersion, "NO_CANDIDATE");
    }

    public static DispatchResult conflict(Long workerId, long orderVersion) {
        return new DispatchResult(false, workerId, orderVersion, "CONFLICT");
    }

    public static DispatchResult alreadyAccepted(Long workerId, long orderVersion) {
        return new DispatchResult(false, workerId, orderVersion, "ALREADY_ACCEPTED");
    }

    public static DispatchResult maxRetryExceeded(Long workerId, long orderVersion) {
        return new DispatchResult(false, workerId, orderVersion, "MAX_RETRY_EXCEEDED");
    }
}
