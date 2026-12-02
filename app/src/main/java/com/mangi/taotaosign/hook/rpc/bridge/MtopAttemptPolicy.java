package com.mangi.taotaosign.hook.rpc.bridge;

/** A lost response does not establish that the server did not process the request. */
final class MtopAttemptPolicy {
    /**
     * 写操作（会改服务端状态）永远只发一次：丢失响应不等于没提交，重发可能重复结算/重复领奖。
     * 只读查询（scene.query / task2 / refresh 之类）拿到的是 ANDROID_SYS_NETWORK_ERROR 这类
     * 明确"请求没出去"的结果时可以安全重试，否则一次网络抖动就会让整轮盘点失败。
     */
    static int maxAttempts(int requested) {
        return 1;
    }

    /** 只读接口的尝试次数：最多 3 次。 */
    static int maxQueryAttempts(int requested) {
        return Math.max(1, Math.min(requested, 3));
    }

    /**
     * 是否允许重试：只有请求明确未离开客户端时才允许。
     * ANDROID_SYS_NETWORK_ERROR / NO_NETWORK / TIMEOUT 都由 SDK 在拿到响应前产生，
     * body 为 null、ret 为 null，服务端必然没有处理过这次请求。
     */
    static boolean retryable(boolean mutating, String retCode, Object body) {
        if (mutating) return false;
        if (body != null) return false;
        if (retCode == null) return false;
        return "ANDROID_SYS_NETWORK_ERROR".equals(retCode)
                || "ANDROID_SYS_NO_NETWORK".equals(retCode)
                || "ANDROID_SYS_NETWORK_TIMEOUT".equals(retCode)
                || "FAIL_SYS_NO_NETWORK".equals(retCode);
    }
}
