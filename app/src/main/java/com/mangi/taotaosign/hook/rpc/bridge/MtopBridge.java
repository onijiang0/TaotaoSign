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

        Context ctx = ApplicationHook.appContext;
        if (ctx == null) {
            Log.error(TAG, "Context 为空，无法调用 Mtop: " + api);
            rpcEntity.setError();
            return rpcEntity;
        }

        int maxTries = MtopAttemptPolicy.maxAttempts(tryCount);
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
                if (ret == null || raw == null) {
                    Log.record(TAG, "[Mtop状态] " + api + " " + MtopStatusDiagnostics.describe(resp, ret, raw));
                }
                String body = raw instanceof byte[] ? new String((byte[]) raw) : String.valueOf(raw);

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
}
