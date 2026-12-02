package com.mangi.taotaosign.hook.rpc.bridge;

/** Safe metadata only: no server-provided strings or response bodies. */
public final class MtopStatusDiagnostics {
    private MtopStatusDiagnostics() {}

    private static String safeCode(Object response) {
        try {
            Object code = response.getClass().getMethod("getRetCode").invoke(response);
            if (!(code instanceof String)) return "other";
            switch ((String) code) {
                case "FAIL_SYS_NETWORK_ERROR":
                case "FAIL_SYS_NO_NETWORK":
                case "FAIL_SYS_NETWORK_TIMEOUT":
                case "ANDROID_SYS_NETWORK_ERROR":
                case "ANDROID_SYS_NO_NETWORK":
                case "ANDROID_SYS_NETWORK_TIMEOUT":
                case "FAIL_SYS_SESSION_EXPIRED":
                case "FAIL_SYS_ILLEGAL_ACCESS":
                    return (String) code;
                default: return "other";
            }
        } catch (Throwable ignored) { return "unavailable"; }
    }

    private static String errorClass(Object response, String code) {
        if (code.contains("TIMEOUT")) return "timeout";
        if (code.contains("NO_NETWORK")) return "no_network";
        if (code.contains("NETWORK")) return "network";
        if ("FAIL_SYS_SESSION_EXPIRED".equals(code)) return "session";
        if ("FAIL_SYS_ILLEGAL_ACCESS".equals(code)) return "access_denied";
        return "true".equals(presence(response, "isNetworkError")) ? "network_unspecified" : "other";
    }

    private static String networkDetail(Object response) {
        try {
            Object raw = response.getClass().getMethod("getRetMsg").invoke(response);
            if (!(raw instanceof String)) return "unknown";
            String msg = ((String) raw).toLowerCase(java.util.Locale.ROOT);
            if (msg.contains("unknownhostexception") || msg.contains("unable to resolve host")) return "dns";
            if (msg.contains("sockettimeoutexception") || msg.contains("timed out")) return "timeout";
            if (msg.contains("sslhandshakeexception") || msg.contains("certificateexception")) return "tls";
            if (msg.contains("connectexception") || msg.contains("enetunreach")) return "connect";
        } catch (Throwable ignored) { }
        return "unknown";
    }

    private static String presence(Object response, String getter) {
        try {
            Object value = response.getClass().getMethod(getter).invoke(response);
            if (value == null) return "null";
            if (value instanceof Boolean) return value.toString();
            if ("getResponseCode".equals(getter) && value instanceof Number) {
                int code = ((Number) value).intValue();
                return code >= 100 && code <= 599 ? String.valueOf(code) : "other";
            }
            if (value instanceof CharSequence && ((CharSequence) value).length() == 0) return "empty";
            return "present";
        } catch (Throwable ignored) { return "unavailable"; }
    }

    public static String describe(Object response, Object ret, Object body) {
        if (response == null) return "response=null";
        String code = safeCode(response);
        String bodyState = body == null ? "null" : body instanceof byte[] ? "bytes:" + ((byte[]) body).length : "other";
        return "response=present ret=" + (ret == null ? "null" : "present")
                + " body=" + bodyState + " retCode=" + presence(response, "getRetCode")
                + " retMsg=" + presence(response, "getRetMsg")
                + " responseCode=" + presence(response, "getResponseCode")
                + " networkError=" + presence(response, "isNetworkError")
                + " errorClass=" + errorClass(response, code) + " safeCode=" + code
                + " networkDetail=" + networkDetail(response)
                + " sessionInvalid=" + presence(response, "isSessionInvalid");
    }
}
