package com.mangi.taotaosign.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.mangi.taotaosign.R;
import com.google.android.material.color.DynamicColors;
import com.mangi.taotaosign.ui.screen.GlobalSettingsHost;
import com.mangi.taotaosign.ui.screen.SettingsCategoryData;
import com.mangi.taotaosign.ui.theme.ThemeManager;
import com.mangi.taotaosign.data.Config;
import com.mangi.taotaosign.model.Model;
import com.mangi.taotaosign.model.ModelConfig;
import com.mangi.taotaosign.model.SelectModelFieldFunc;
import com.mangi.taotaosign.task.ModelTask;
import com.mangi.taotaosign.ui.adapter.ContentPagerAdapter;
import com.mangi.taotaosign.ui.widget.ListDialog;
import com.mangi.taotaosign.ui.adapter.TabAdapter;
import com.mangi.taotaosign.util.LanguageUtil;
import com.mangi.taotaosign.util.Log;
import com.mangi.taotaosign.util.PortUtil;
import com.mangi.taotaosign.util.ToastUtil;

public class SettingActivity extends BaseActivity {
    private static final String TAG = SettingActivity.class.getSimpleName();
    private ActivityResultLauncher<Intent> exportLauncher;
    private ActivityResultLauncher<Intent> importLauncher;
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
        // 初始化导出逻辑
        exportLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        PortUtil.handleExport(this, result.getData().getData(), null);
                    }
                }
        );
        // 初始化导入逻辑
        importLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        PortUtil.handleImport(this, result.getData().getData(), null);
                    }
                }
        );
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
                    Intent exportIntent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    exportIntent.addCategory(Intent.CATEGORY_OPENABLE);
                    exportIntent.setType("*/*");
                    exportIntent.putExtra(Intent.EXTRA_TITLE, "config_v2.json");
                    exportLauncher.launch(exportIntent);
                },
                () -> {
                    Intent importIntent = new Intent(Intent.ACTION_GET_CONTENT);
                    importIntent.addCategory(Intent.CATEGORY_OPENABLE);
                    importIntent.setType("*/*");
                    importIntent.putExtra(Intent.EXTRA_TITLE, "config_v2.json");
                    importLauncher.launch(importIntent);
                },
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

    private void initializeTabs() {
        try {
            RecyclerView recyclerTabList = findViewById(R.id.recycler_tab_list);
            recyclerTabList.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
            Map<String, ModelConfig> modelConfigMap = ModelTask.getModelConfigMap();
            List<String> tabTitles = new ArrayList<>();
            for (ModelConfig config : modelConfigMap.values()) {
                tabTitles.add(config.getName());
            }
            TabAdapter tabAdapter = new TabAdapter(this, tabTitles, position -> {
                ViewPager2 viewPager = findViewById(R.id.view_pager_content);
                viewPager.setCurrentItem(position, true);
            });
            recyclerTabList.setAdapter(tabAdapter);
            ViewPager2 viewPager = findViewById(R.id.view_pager_content);
            ContentPagerAdapter contentAdapter = new ContentPagerAdapter(getSupportFragmentManager(), getLifecycle(), modelConfigMap);
            viewPager.setAdapter(contentAdapter);
            viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override
                public void onPageSelected(int position) {
                    recyclerTabList.scrollToPosition(position);
                    tabAdapter.setSelectedPosition(position);
                }
            });
        } catch (Throwable t) {
            Log.error(TAG, "初始化Tabs失败: " + t.getMessage());
            Log.printStackTrace(TAG, t);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // 创建菜单选项
        menu.add(0, 1, 1, "导出配置");
        menu.add(0, 2, 2, "导入配置");
        menu.add(0, 3, 3, "重置全局设置");
        menu.add(0, 6, 4, "保存");
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        // 处理菜单项点击事件
        switch (item.getItemId()) {
            case 1: // 导出配置
                Intent exportIntent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                exportIntent.addCategory(Intent.CATEGORY_OPENABLE);
                exportIntent.setType("*/*");
                exportIntent.putExtra(Intent.EXTRA_TITLE, "config_v2.json");
                exportLauncher.launch(exportIntent);
                break;
            case 2: // 导入配置
                Intent importIntent = new Intent(Intent.ACTION_GET_CONTENT);
                importIntent.addCategory(Intent.CATEGORY_OPENABLE);
                importIntent.setType("*/*");
                importIntent.putExtra(Intent.EXTRA_TITLE, "config_v2.json");
                importLauncher.launch(importIntent);
                break;
            case 3:
                new AlertDialog.Builder(this)
                        .setTitle("重置全局设置？")
                        .setMessage("所有账号共用的任务和调度设置将恢复默认值。账号运行记录会保留。")
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton("重置", (dialog, id) -> {
                            if (Config.resetGlobalSettings()) {
                                resetCompleted = true;
                                notifyHost();
                                ToastUtil.INSTANCE.makeText(this, "全局设置已重置", Toast.LENGTH_SHORT).show();
                                finish();
                            } else {
                                ToastUtil.INSTANCE.makeText(this, "全局设置重置失败", Toast.LENGTH_SHORT).show();
                            }
                        }).show();
                return true;
            case 6: // 保存
                save();
                break;

        }
        return super.onOptionsItemSelected(item);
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
