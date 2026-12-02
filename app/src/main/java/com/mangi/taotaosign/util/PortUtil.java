package com.mangi.taotaosign.util;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Objects;
import com.mangi.taotaosign.data.Config;
import com.mangi.taotaosign.util.maps.UserMap;
/**
 * Utility class for handling import and export operations.
 */
public class PortUtil {
    public static void handleExport(Context context, Uri uri, String userId) {
        if (uri == null) {
            ToastUtil.INSTANCE.makeText("未选择目标位置", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File configV2File = StringUtil.isEmpty(userId) ?
                    Files.getDefaultConfigV2File() :
                    Files.getConfigV2File(userId);
            FileInputStream inputStream = new FileInputStream(configV2File);
            if (Files.streamTo(inputStream, context.getContentResolver().openOutputStream(uri))) {
                ToastUtil.INSTANCE.makeText("导出成功！", Toast.LENGTH_SHORT).show();
            } else {
                ToastUtil.INSTANCE.makeText("导出失败！", Toast.LENGTH_SHORT).show();
            }
        } catch (IOException e) {
            Log.printStackTrace(e);
            ToastUtil.INSTANCE.makeText("导出失败：发生异常", Toast.LENGTH_SHORT).show();
        }
    }
    public static void handleImport(Context context, Uri uri, String userId) {
        if (uri == null) {
            ToastUtil.INSTANCE.makeText("导入失败：未选择文件", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File configV2File = StringUtil.isEmpty(userId) ?
                    Files.getDefaultConfigV2File() :
                    Files.getConfigV2File(userId);
            FileOutputStream outputStream = new FileOutputStream(configV2File);
            if (Files.streamTo(Objects.requireNonNull(context.getContentResolver().openInputStream(uri)), outputStream)) {
                ToastUtil.INSTANCE.makeText("导入成功！", Toast.LENGTH_SHORT).show();
                if (!StringUtil.isEmpty(userId)) {
                    try {
                        Intent intent = new Intent("com.taobao.taobao.taotaosign.restart");
                        intent.putExtra("userId", userId);
                        context.sendBroadcast(intent);
                    } catch (Throwable th) {
                        Log.printStackTrace(th);
                    }
                }
                Intent intent = ((android.app.Activity) context).getIntent();
                ((android.app.Activity) context).finish();
                context.startActivity(intent);
            } else {
                ToastUtil.INSTANCE.makeText("导入失败！", Toast.LENGTH_SHORT).show();
            }
        } catch (IOException e) {
            Log.printStackTrace(e);
            ToastUtil.INSTANCE.makeText("导入失败：发生异常", Toast.LENGTH_SHORT).show();
        }
    }
    public static void save(Context context, String userId) {
        try {
            if (Config.isModify(userId) && Config.save(userId, false)) {
                ToastUtil.INSTANCE.showToastWithDelay("保存成功！", 100);
                if (!StringUtil.isEmpty(userId)) {
                    Intent intent = new Intent("com.taobao.taobao.taotaosign.restart");
                    intent.putExtra("userId", userId);
                    context.sendBroadcast(intent);
                }
            }
        } catch (Throwable th) {
            Log.printStackTrace(th);
        }
    }
}
