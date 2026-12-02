package com.mangi.taotaosign.ui;

import android.app.AlertDialog;
import android.content.ClipData;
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

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.mangi.taotaosign.R;
import com.google.android.material.color.DynamicColors;
import com.mangi.taotaosign.ui.theme.ThemeManager;
import com.mangi.taotaosign.data.Config;
import com.mangi.taotaosign.model.Model;
import com.mangi.taotaosign.model.ModelConfig;
import com.mangi.taotaosign.model.SelectModelFieldFunc;
import com.mangi.taotaosign.task.ModelTask;
import com.mangi.taotaosign.ui.adapter.ContentPagerAdapter;
import com.mangi.taotaosign.ui.widget.ListDialog;
import com.mangi.taotaosign.ui.adapter.TabAdapter;
import com.mangi.taotaosign.util.Files;
import com.mangi.taotaosign.util.LanguageUtil;
import com.mangi.taotaosign.util.Log;
import com.mangi.taotaosign.util.maps.UserMap;
import com.mangi.taotaosign.util.PortUtil;
import com.mangi.taotaosign.util.StringUtil;
import com.mangi.taotaosign.util.ToastUtil;

public class SettingActivity extends BaseActivity {
    private static final String TAG = SettingActivity.class.getSimpleName();
    private ActivityResultLauncher<Intent> exportLauncher;
    private ActivityResultLauncher<Intent> importLauncher;
    private String userId; // 用户 ID
    private String userName; // 用户名

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (SettingsThemePolicy.useDynamic(ThemeManager.INSTANCE.isDynamicColor().getValue(), android.os.Build.VERSION.SDK_INT)) {
            DynamicColors.applyToActivityIfAvailable(this);
        }
        // 初始化用户信息
        this.userId = null;
        this.userName = null;
        Intent intent = getIntent();
        if (intent != null) {
            this.userId = intent.getStringExtra("userId");
            this.userName = intent.getStringExtra("userName");
        }

        // 初始化各种配置数据
        Model.initAllModel();
        UserMap.setCurrentUserId(this.userId);
        UserMap.loadSelf(this.userId);
        Config.load(this.userId);
        // 设置语言和布局
        LanguageUtil.setLocale(this);
        setContentView(R.layout.activity_settings);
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
                        PortUtil.handleExport(this, result.getData().getData(), userId);
                    }
                }
        );
        // 初始化导入逻辑
        importLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        PortUtil.handleImport(this, result.getData().getData(), userId);
                    }
                }
        );
        // 设置副标题
        if (this.userName != null) {
            setBaseSubtitle(getString(R.string.settings) + ": " + this.userName);
        }
        initializeTabs();
    }

    private void initializeTabs() {
        try {
            RecyclerView recyclerTabList = findViewById(R.id.recycler_tab_list);
            recyclerTabList.setLayoutManager(new LinearLayoutManager(this));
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
            viewPager.setUserInputEnabled(false);// 禁止用户手动滑动
            viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override
                public void onPageSelected(int position) {
                    recyclerTabList.smoothScrollToPosition(position);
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
        menu.add(0, 3, 3, "删除配置");
        menu.add(0, 6, 4, "保存");
        menu.add(0, 7, 5, "复制ID");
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
                exportIntent.putExtra(Intent.EXTRA_TITLE, "[" + this.userName + "]-config_v2.json");
                exportLauncher.launch(exportIntent);
                break;
            case 2: // 导入配置
                Intent importIntent = new Intent(Intent.ACTION_GET_CONTENT);
                importIntent.addCategory(Intent.CATEGORY_OPENABLE);
                importIntent.setType("*/*");
                importIntent.putExtra(Intent.EXTRA_TITLE, "config_v2.json");
                importLauncher.launch(importIntent);
                break;
            case 3: // 删除配置
                new AlertDialog.Builder(this)
                        .setTitle("警告")
                        .setMessage("确认删除该配置？")
                        .setPositiveButton(R.string.ok, (dialog, id) -> {
                            File userConfigDirectoryFile;
                            if (StringUtil.isEmpty(this.userId)) {
                                userConfigDirectoryFile = Files.getDefaultConfigV2File();
                            } else {
                                userConfigDirectoryFile = Files.getUserConfigDir(this.userId);
                            }
                            if (Files.delFile(userConfigDirectoryFile)) {
                                ToastUtil.INSTANCE.makeText(this, "配置删除成功", Toast.LENGTH_SHORT).show();
                            } else {
                                ToastUtil.INSTANCE.makeText(this, "配置删除失败", Toast.LENGTH_SHORT).show();
                            }
                            finish();
                        })
                        .setNegativeButton(R.string.cancel, (dialog, id) -> dialog.dismiss())
                        .create()
                        .show();
                break;
            case 6: // 保存
                save();
                break;
            case 7: // 复制userId到剪切板
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                ClipData clipData = ClipData.newPlainText("userId", this.userId);
                cm.setPrimaryClip(clipData);
                ToastUtil.INSTANCE.showToastWithDelay(this, "复制成功！", 100);
                break;
        }
        return super.onOptionsItemSelected(item);
    }

    private void save() {
        try {
            // 保存前先回写当前控件值（Config.save 内部也会 collectFromModels）
            if (Config.save(this.userId, true)) {
                ToastUtil.INSTANCE.showToastWithDelay(this, "保存成功！", 100);
                Intent intent = new Intent("com.taobao.taobao.taotaosign.restart");
                if (!StringUtil.isEmpty(this.userId)) {
                    intent.putExtra("userId", this.userId);
                }
                sendBroadcast(intent);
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
        try {
            // 静默保存：不弹提示、不发重启广播，避免切后台时打扰
            Config.save(this.userId, true);
        } catch (Throwable th) {
            Log.printStackTrace(TAG, "onPause 自动保存失败", th);
        }
    }
}
