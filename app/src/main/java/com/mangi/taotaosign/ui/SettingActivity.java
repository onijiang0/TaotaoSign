package com.mangi.taotaosign.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.android.material.color.DynamicColors;
import com.mangi.taotaosign.ui.screen.GlobalSettingsHost;
import com.mangi.taotaosign.ui.screen.SettingsCategoryData;
import com.mangi.taotaosign.ui.theme.ThemeManager;
import com.mangi.taotaosign.data.Config;
import com.mangi.taotaosign.model.Model;
import com.mangi.taotaosign.model.ModelConfig;
import com.mangi.taotaosign.task.ModelTask;
import com.mangi.taotaosign.util.LanguageUtil;
import com.mangi.taotaosign.util.Log;
import com.mangi.taotaosign.util.ToastUtil;

public class SettingActivity extends BaseActivity {
    private static final String TAG = SettingActivity.class.getSimpleName();
    private boolean resetCompleted;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (SettingsThemePolicy.useDynamic(ThemeManager.INSTANCE.isDynamicColor().getValue(), android.os.Build.VERSION.SDK_INT)) {
            DynamicColors.applyToActivityIfAvailable(this);
        }
        Model.initAllModel();
        Config.load(null);
        // 设置语言并加载 Material 3 Compose 设置页
        LanguageUtil.setLocale(this);
        // 处理返回键
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                save();
                finish();
            }
        });
        Map<String, ModelConfig> modelConfigMap = ModelTask.getModelConfigMap();
        List<SettingsCategoryData> pages = new ArrayList<>();
        for (ModelConfig config : modelConfigMap.values()) {
            String title = config.getName() == null ? "" : config.getName();
            List<com.mangi.taotaosign.model.ModelField<?>> fields = config.getFields() == null
                    ? new ArrayList<>()
                    : new ArrayList<>(config.getFields().values());
            pages.add(new SettingsCategoryData(title, fields));
        }
        GlobalSettingsHost.attach(
                this,
                pages,
                () -> {
                    save();
                    finish();
                },
                this::save,
                () -> {
                    if (Config.resetGlobalSettings()) {
                        resetCompleted = true;
                        notifyHost();
                        ToastUtil.INSTANCE.makeText(this, "全局设置已重置", Toast.LENGTH_SHORT).show();
                        finish();
                    } else {
                        ToastUtil.INSTANCE.makeText(this, "全局设置重置失败", Toast.LENGTH_SHORT).show();
                    }
                }
        );
    }

    private void notifyHost() {
        sendBroadcast(new Intent("com.taobao.taobao.taotaosign.restart").setPackage("com.taobao.taobao"));
    }

    private void save() {
        try {
            // 保存前先回写当前控件值（Config.save 内部也会 collectFromModels）
            if (Config.save(null, true)) {
                ToastUtil.INSTANCE.showToastWithDelay(this, "保存成功！", 100);
                notifyHost();
            } else {
                ToastUtil.INSTANCE.showToastWithDelay(this, "保存失败！", 100);
            }
        } catch (Throwable th) {
            Log.printStackTrace(th);
        }
    }

    /**
     * 离开页面时自动落盘。
     *
     * 【原缺陷】之前只在「返回键」和菜单「保存」时落盘。用户改完开关直接按 Home / 切后台 /
     * 被系统回收，改动全部丢失，表现为「设置无效」。
     */
    @Override
    protected void onPause() {
        super.onPause();
        if (resetCompleted) return;
        try {
            // 静默保存：不弹提示、不发重启广播，避免切后台时打扰
            Config.save(null, true);
        } catch (Throwable th) {
            Log.printStackTrace(TAG, "onPause 自动保存失败", th);
        }
    }
}
