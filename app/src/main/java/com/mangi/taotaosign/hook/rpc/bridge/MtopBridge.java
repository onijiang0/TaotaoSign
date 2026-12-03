package com.mangi.taotaosign.hook.rpc.bridge;

import android.content.Context;
import com.mangi.taotaosign.entity.RpcEntity;
import com.mangi.taotaosign.hook.ApplicationHook;
import com.mangi.taotaosign.hook.rpc.intervallimit.RpcIntervalLimit;
import com.mangi.taotaosign.util.Log;
import de.robv.android.xposed.XposedHelpers;
import java.util.Arrays;

/**
 * 桃桃签 Mtop 桥接器 — 原生反射调用 mtopsdk (对齐原版 Main.java mtopCall)
 */
public class MtopBridge implements RpcBridge {
    private static final String TAG = "MtopBridge";

    /** 写接口：会改变服务端状态，丢失响应时绝不重发。 */
    private static final String[] MUTATING_APIS = {
            "mtop.taobao.pentaprism.scene.trigger",
            "mtop.taobao.pentaprism.scene.award",
            "mtop.taobao.pentaprism.scene.reportClick",
            "mtop.taobao.pentaprism.scene.reportclick",
            "mtop.coingame.collect.reward",
            "mtop.tmall.farm.orchard.plant.watering",
            "mtop.tmall.farm.orchard.plant.openbox",
            "mtop.trade.order.create",
            "mtop.trade.order.build",
            "mtop.trade.order.adjust"
    };

    private static boolean isMutating(String api) {
        if (api == null) return true;
        String lower = api.toLowerCase(java.util.Locale.ROOT);
        for (String mutating : MUTATING_APIS) {
            if (lower.equals(mutating.toLowerCase(java.util.Locale.ROOT))) return true;
        }
        return false;
    }

    @Override
    public RpcVersion getVersion() {
        return RpcVersion.NEW;
    }

    @Override
    public void load() throws Exception {
        Log.record(TAG, "MtopBridge 已加载 (淘宝 mtopsdk 签名通道)");
    }

    @Override
    public void unload() {
        Log.record(TAG, "MtopBridge 已卸载");
    }

    @Override
    public String requestString(RpcEntity rpcEntity, int tryCount, int retryInterval) {
        RpcEntity res = requestObject(rpcEntity, tryCount, retryInterval);
        return res != null ? res.getResponseString() : null;
    }

    @Override
    public RpcEntity requestObject(RpcEntity rpcEntity, int tryCount, int retryInterval) {
        if (rpcEntity == null || rpcEntity.getRequestMethod() == null) return null;
        String api = rpcEntity.getRequestMethod();
        String data = rpcEntity.getRequestData() != null ? rpcEntity.getRequestData() : "{}";
        String version = rpcEntity.getVersion() != null ? rpcEntity.getVersion() : "1.0";
        boolean needEcode = rpcEntity.getNeedEcode();
        boolean mutating = isMutating(api);

        Context ctx = ApplicationHook.appContext;
        if (ctx == null) {
            Log.error(TAG, "Context 为空，无法调用 Mtop: " + api);
            rpcEntity.setError();
            return rpcEntity;
        }

        // 只读接口在"请求明确没出去"时允许重试；写接口永远只发一次。
        int maxTries = mutating
                ? MtopAttemptPolicy.maxAttempts(tryCount)
                : MtopAttemptPolicy.maxQueryAttempts(Math.max(2, tryCount));
        for (int i = 0; i < maxTries; i++) {
            try {
                RpcIntervalLimit.INSTANCE.enterIntervalLimit(api);
                ClassLoader cl = ApplicationHook.classLoader;
                if (cl == null) cl = ctx.getClassLoader();

                Class<?> mtopC = cl.loadClass("mtopsdk.mtop.intf.Mtop");
                Object mtop = XposedHelpers.callStaticMethod(mtopC, "instance", ctx);
                Class<?> reqC = cl.loadClass("mtopsdk.mtop.domain.MtopRequest");
                Object req = reqC.getDeclaredConstructor().newInstance();
                XposedHelpers.callMethod(req, "setApiName", api);
                XposedHelpers.callMethod(req, "setVersion", version);
                XposedHelpers.callMethod(req, "setData", data);
                XposedHelpers.callMethod(req, "setNeedEcode", needEcode);
                XposedHelpers.callMethod(req, "setNeedSession", true);

                Object builder = XposedHelpers.callMethod(mtop, "build", req, (String) null);
                if (ApplicationHook.topActivity != null) {
                    android.app.Activity act = ApplicationHook.topActivity.get();
                    if (act != null && !act.isFinishing()) {
                        try {
                            XposedHelpers.callMethod(builder, "setReqContext", act);
                        } catch (Throwable ignored) {}
                    }
                }
                Object resp = XposedHelpers.callMethod(builder, "syncRequest");
                if (resp == null) {
                    throw new RuntimeException("Mtop syncRequest 返回 null");
                }
                Object ret = XposedHelpers.callMethod(resp, "getRet");
                String retS = ret instanceof Object[] ? Arrays.toString((Object[]) ret) : String.valueOf(ret);
                Object raw = XposedHelpers.callMethod(resp, "getBytedata");
                String retCode = readRetCode(resp);
                if (ret == null || raw == null) {
                    Log.record(TAG, "[Mtop状态] " + api + " 第" + (i + 1) + "/" + maxTries + "次 "
                            + MtopStatusDiagnostics.describe(resp, ret, raw));
                }
                String body = raw instanceof byte[] ? new String((byte[]) raw) : raw == null ? "" : raw.toString();

                // 请求明确没离开客户端（ANDROID_SYS_NETWORK_*）：只读接口可以安全重试。
                if (MtopAttemptPolicy.retryable(mutating, retCode, raw) && i < maxTries - 1) {
                    Log.debug(TAG, "[mtop] " + api + " " + retCode + "，只读接口重试 " + (i + 1) + "/" + maxTries);
                    try { Thread.sleep(Math.max(retryInterval, 800)); } catch (Throwable ignored) {}
                    continue;
                }

                rpcEntity.setResponseRetCode(retCode);
                if (retS != null && retS.contains("SUCCESS")) {
                    rpcEntity.setResponseObject(resp, body);
                    return rpcEntity;
                } else {
                    Log.debug(TAG, "[mtop] " + api + " 非成功响应（正文已隐藏）");
                    rpcEntity.setResponseObject(resp, body);
                    return rpcEntity;
                }
            } catch (Throwable t) {
                Log.error(TAG, "[mtop] " + api + " 调用异常: " + t.getMessage());
                if (i < maxTries - 1 && retryInterval > 0) {
                    try { Thread.sleep(retryInterval); } catch (Throwable ignored) {}
                }
            }
        }
        rpcEntity.setError();
        return rpcEntity;
    }

    private static String readRetCode(Object resp) {
        try {
            Object code = XposedHelpers.callMethod(resp, "getRetCode");
            return code instanceof String ? (String) code : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
