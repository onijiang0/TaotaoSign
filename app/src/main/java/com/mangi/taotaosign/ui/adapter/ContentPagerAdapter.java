package com.mangi.taotaosign.ui.adapter;
import android.annotation.SuppressLint;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import android.os.SystemClock;
import java.io.File;
import com.mangi.taotaosign.data.Config;
import com.mangi.taotaosign.hook.RawLogLease;
import android.view.Gravity;
import androidx.core.content.ContextCompat;
import android.text.InputType;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.mangi.taotaosign.model.modelFieldExt.StringModelField;
import com.mangi.taotaosign.model.modelFieldExt.ChoiceModelField;
import com.mangi.taotaosign.ui.ParallelLaneSelection;
import com.mangi.taotaosign.task.AnswerAI.AiProviderPreset;
import com.mangi.taotaosign.task.AnswerAI.AiProviderPresets;
import com.mangi.taotaosign.task.AnswerAI.AiSettingsGuard;
import androidx.recyclerview.widget.DiffUtil;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.mangi.taotaosign.R;
import com.mangi.taotaosign.model.ModelConfig;
import com.mangi.taotaosign.model.ModelField;
import com.mangi.taotaosign.model.ModelFields;

public class ContentPagerAdapter extends FragmentStateAdapter {
    private final List<ModelConfig> configs = new ArrayList<>();
    private static final String TAG = "ContentPagerAdapter";

    public ContentPagerAdapter(@NonNull FragmentManager fragmentManager, @NonNull Lifecycle lifecycle, Map<String, ModelConfig> configMap) {
        super(fragmentManager, lifecycle);
        if (configMap == null) {
            throw new IllegalArgumentException("ConfigMap cannot be null");
        }
        this.configs.addAll(configMap.values());
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateData(Map<String, ModelConfig> configMap) {
        if (configMap == null) {
            throw new IllegalArgumentException("ConfigMap cannot be null");
        }

        List<ModelConfig> newConfigs = new ArrayList<>(configMap.values());
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return configs.size();
            }

            @Override
            public int getNewListSize() {
                return newConfigs.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return configs.get(oldItemPosition).equals(newConfigs.get(newItemPosition));
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                return configs.get(oldItemPosition).equals(newConfigs.get(newItemPosition));
            }
        });

        configs.clear();
        configs.addAll(newConfigs);
        diffResult.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        try {
            if (position < 0 || position >= configs.size()) {
                throw new IndexOutOfBoundsException("Invalid position: " + position);
            }
            ModelConfig config = configs.get(position);
            ModelFields fields = config.getFields();
            if (fields == null) {
                throw new IllegalStateException("Fields cannot be null for config at position: " + position);
            }
            return new ContentFragment(new ArrayList<>(fields.values()));
        } catch (Exception e) {
            Log.e(TAG, "Error creating fragment at position: " + position, e);
            throw e;
        }
    }

    @Override
    public int getItemCount() {
        return configs.size();
    }

    public static class ContentFragment extends Fragment {
        private final ArrayList<ModelField<?>> modelFields;
        private RecyclerView recyclerView;

        public ContentFragment(ArrayList<ModelField<?>> modelFields) {
            this.modelFields = modelFields;
        }

        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            return inflater.inflate(R.layout.fragment_settings_list, container, false);
        }

        @Override
        public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            recyclerView = view.findViewById(R.id.rv_items);
            recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
            recyclerView.setAdapter(new ContentAdapter(modelFields));
        }

        @Override
        public void onDestroyView() {
            super.onDestroyView();
            recyclerView = null;
        }

        public void scrollToTop() {
            if (recyclerView != null) {
                recyclerView.smoothScrollToPosition(0);
            }
        }
    }

    private static class ContentAdapter extends RecyclerView.Adapter<ContentAdapter.ViewHolder> {
        private static final java.util.Set<String> VISIBILITY_PARENT_CODES = new java.util.HashSet<>(
                java.util.Arrays.asList(
                        "autoTasksEnabled",
                        "randomTaskDelay",
                        "enableParallelScheduling",
                        "enableNotify",
                        "showToast",
                        "debugMode",
                        "sendHookData"
                )
        );
        private final ArrayList<ModelField<?>> modelFields;
        private final ArrayList<ModelField<?>> visibleFields = new ArrayList<>();

        public ContentAdapter(ArrayList<ModelField<?>> modelFields) {
            this.modelFields = modelFields;
            rebuildVisibleFields();
        }

        private void rebuildVisibleFields() {
            visibleFields.clear();
            for (ModelField<?> field : modelFields) {
                if (isFieldVisible(field)) {
                    visibleFields.add(field);
                }
            }
        }

        @SuppressLint("NotifyDataSetChanged")
        private void refreshVisibleFields() {
            rebuildVisibleFields();
            notifyDataSetChanged();
        }

        private boolean isBoolEnabled(String code) {
            ModelField<?> parent = findField(code);
            return parent == null || Boolean.TRUE.equals(parent.getValue());
        }

        private boolean isDelayCustomPreset() {
            ModelField<?> preset = findField("randomTaskDelayPreset");
            return preset != null && Integer.valueOf(3).equals(preset.getValue());
        }

        private boolean isFieldVisible(ModelField<?> field) {
            String code = field.getCode();
            if ("autoRunOnHostStart".equals(code)) return isBoolEnabled("autoTasksEnabled");
            if ("randomTaskDelayPreset".equals(code)) return isBoolEnabled("randomTaskDelay");
            if ("randomTaskDelayMin".equals(code) || "randomTaskDelayMax".equals(code)) {
                return isBoolEnabled("randomTaskDelay") && isDelayCustomPreset();
            }
            if ("parallelLanes".equals(code)) return isBoolEnabled("enableParallelScheduling");
            if ("enableOnGoing".equals(code)) return isBoolEnabled("enableNotify");
            if ("toastOffsetY".equals(code) || "toastPerfix".equals(code)) return isBoolEnabled("showToast");
            if ("newRpc".equals(code) || "balanceSample".equals(code) || "sendHookData".equals(code)) {
                return isBoolEnabled("debugMode");
            }
            if ("sendHookDataUrl".equals(code)) {
                return isBoolEnabled("debugMode") && isBoolEnabled("sendHookData");
            }
            return true;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.layout_settings_item, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ViewGroup container = holder.itemView.findViewById(R.id.item_container);
            container.removeAllViews();
            ModelField<?> field = visibleFields.get(position);
            if ("rawLogNoMask".equals(field.getCode()) && !rawLogLeaseActive()) {
                field.setObjectValue(false);
            }
            View fieldView;
            if ("parallelLanes".equals(field.getCode()) && field instanceof StringModelField) {
                fieldView = parallelLaneView(container, (StringModelField) field);
            } else if ("randomTaskDelayPreset".equals(field.getCode()) && field instanceof ChoiceModelField) {
                fieldView = delayPresetView(container, (ChoiceModelField) field);
            } else if ("aiProviderPreset".equals(field.getCode()) && field instanceof ChoiceModelField) {
                fieldView = providerView(container, (ChoiceModelField) field);
            } else if ("aiProtocol".equals(field.getCode()) && field instanceof ChoiceModelField) {
                fieldView = protocolView(container, (ChoiceModelField) field);
            } else if (("aiBaseUrl".equals(field.getCode()) || "aiApiKey".equals(field.getCode())) && field instanceof StringModelField) {
                fieldView = aiStringView(container, (StringModelField) field);
            } else {
                fieldView = field.getView(container.getContext());
            }
            if (fieldView != null) {
                decorateGroup(container, position);
                if (fieldView instanceof Button && ("taskExecutionRounds".equals(field.getCode())
                        || "randomTaskDelayMin".equals(field.getCode()) || "randomTaskDelayMax".equals(field.getCode()))) {
                    Button valueButton = (Button) fieldView;
                    Runnable showValue = () -> valueButton.setText(field.getName() + " · " + field.getConfigValue());
                    showValue.run();
                    valueButton.setOnClickListener(v -> com.mangi.taotaosign.ui.widget.StringDialog.showEditDialog(
                            v.getContext(), field.getName(), field, showValue));
                }
                applyControlSizing(fieldView);
                container.addView(fieldView);
                if ("rawLogNoMask".equals(field.getCode())) {
                    Switch toggle = findSwitch(fieldView);
                    if (toggle != null) configureRawLogToggle(toggle, field);
                } else if (VISIBILITY_PARENT_CODES.contains(field.getCode())) {
                    Switch toggle = findSwitch(fieldView);
                    if (toggle != null) {
                        toggle.setOnClickListener(v -> {
                            field.setObjectValue(toggle.isChecked());
                            refreshVisibleFields();
                        });
                    }
                }
            }
        }

        private static File rawLogLeaseFile() {
            try { return RawLogLease.fileForUser(Config.getLoadedUserId()); }
            catch (Exception ignored) { return null; }
        }

        private static boolean rawLogLeaseActive() {
            return RawLogLease.isActive(rawLogLeaseFile(), System.currentTimeMillis(), SystemClock.elapsedRealtime(), RawLogLease.bootId());
        }

        private static void configureRawLogToggle(Switch toggle, ModelField<?> field) {
            toggle.setOnClickListener(v -> {
                if (!toggle.isChecked()) {
                    File file = rawLogLeaseFile();
                    if (file == null || !RawLogLease.revoke(file)) {
                        toggle.setChecked(true);
                        Toast.makeText(toggle.getContext(), "关闭失败：无法保存状态，请检查存储权限", Toast.LENGTH_LONG).show();
                        return;
                    }
                    field.setObjectValue(false);
                    return;
                }
                toggle.setChecked(false);
                new MaterialAlertDialogBuilder(toggle.getContext())
                    .setTitle("开启明文日志？")
                    .setMessage("日志将包含账号凭证及个人信息，可能被其他应用读取。确认后可能立即生效，最多开启15分钟；到期恢复脱敏，已有明文日志不会自动删除。如未生效请保存后重启淘宝。")
                    .setNegativeButton("取消", (dialog, which) -> {})
                    .setPositiveButton("确认开启", (dialog, which) -> {
                        File file = rawLogLeaseFile();
                        if (file == null || !RawLogLease.enable(file, System.currentTimeMillis(), SystemClock.elapsedRealtime(), RawLogLease.bootId())) {
                            Toast.makeText(toggle.getContext(), "开启失败：无法保存有效期，请检查存储权限", Toast.LENGTH_LONG).show();
                            return;
                        }
                        field.setObjectValue(true);
                        toggle.setChecked(true);
                    }).show();
            });
            Runnable check = new Runnable() {
                @Override public void run() {
                    if (!toggle.isAttachedToWindow()) return;
                    if (toggle.isChecked() && !rawLogLeaseActive()) {
                        toggle.setChecked(false);
                        field.setObjectValue(false);
                    }
                    toggle.postDelayed(this, 1000);
                }
            };
            toggle.postDelayed(check, 1000);
        }

        private static Switch findSwitch(View view) {
            if (view instanceof Switch) return (Switch) view;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    Switch result = findSwitch(group.getChildAt(i));
                    if (result != null) return result;
                }
            }
            return null;
        }

        private static void setEnabledRecursively(View view, boolean enabled) {
            view.setEnabled(enabled);
            view.setAlpha(enabled ? 1f : 0.5f);
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) setEnabledRecursively(group.getChildAt(i), enabled);
            }
        }

        /** 每个字段独立成组：组间留白 + 组内细分割线，避免卡片堆叠。 */
        private void decorateGroup(ViewGroup container, int position) {
            float density = container.getResources().getDisplayMetrics().density;
            ModelField<?> current = visibleFields.get(position);
            ModelField<?> previous = position > 0 ? visibleFields.get(position - 1) : null;
            if (previous != null && !majorGroup(previous.getCode()).equals(majorGroup(current.getCode()))) {
                container.setPadding(0, (int) (14 * density), 0, 0);
            } else {
                container.setPadding(0, 0, 0, 0);
            }
        }

        private String majorGroup(String code) {
            if (code == null) return "other";
            if (code.startsWith("ai")) return "ai";
            switch (code) {
                case "autoTasksEnabled": case "autoRunOnHostStart": case "stayAwake":
                case "taskExecutionRounds": case "randomTaskDelay": case "randomTaskDelayPreset":
                case "randomTaskDelayMin": case "randomTaskDelayMax": case "enableParallelScheduling":
                case "parallelLanes": case "modelSleepTime": case "waitWhenException": case "errNotify":
                case "setMaxErrorCount": return "scheduling";
                case "enableNotify": case "enableOnGoing": case "showToast": case "toastOffsetY":
                case "toastPerfix": case "recordLog": case "languageSimplifiedChinese": return "feedback";
                case "debugMode": case "newRpc": case "balanceSample": case "sendHookData":
                case "sendHookDataUrl": case "rawLogNoMask": return "diagnostics";
                default: return "other";
            }
        }

        private void applyControlSizing(View view) {
            if (view instanceof Switch || view instanceof Button) {
                TextView control = (TextView) view;
                float density = view.getResources().getDisplayMetrics().density;
                control.setMinHeight((int) (52 * density));
                control.setMaxHeight(Integer.MAX_VALUE);
                control.setPaddingRelative((int) (18 * density), 0, (int) (8 * density), 0);
            } else if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) applyControlSizing(group.getChildAt(i));
            }
        }

        private ModelField<?> findField(String code) {
            for (ModelField<?> field : modelFields) if (code.equals(field.getCode())) return field;
            return null;
        }

        private Button settingsButton(ViewGroup parent) {
            Button button = new Button(parent.getContext());
            float density = parent.getResources().getDisplayMetrics().density;
            button.setAllCaps(false);
            button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            button.setMinHeight((int) (48 * density));
            button.setPaddingRelative((int) (14 * density), 0, (int) (14 * density), 0);
            button.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            button.setTextColor(ContextCompat.getColor(parent.getContext(), R.color.selection_color));
            button.setBackground(ContextCompat.getDrawable(parent.getContext(), R.drawable.dialog_list_button));
            return button;
        }

        private View aiStringView(ViewGroup parent, StringModelField field) {
            Button button = settingsButton(parent);
            button.setText(field.getName());
            button.setOnClickListener(v -> {
                boolean isKey = "aiApiKey".equals(field.getCode());
                EditText input = new EditText(v.getContext());
                input.setSingleLine(true);
                if (isKey) input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                input.setText(field.getValue() == null ? "" : field.getValue());
                new MaterialAlertDialogBuilder(v.getContext()).setTitle(field.getName()).setView(input)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认", (dialog, which) -> {
                        String newValue = input.getText().toString().trim();
                        if (!isKey && AiSettingsGuard.INSTANCE.endpointChanged(field.getValue(), newValue)) {
                            new MaterialAlertDialogBuilder(v.getContext()).setTitle("更换服务地址？")
                                .setMessage("更换地址会清空当前 API Key，请重新输入新服务商的密钥。" +
                                    (newValue.toLowerCase(java.util.Locale.ROOT).startsWith("http://")
                                        ? "\n\n注意：HTTP 未加密，密钥和题目可能被网络中的其他人读取。" : ""))
                                .setNegativeButton("取消", null)
                                .setPositiveButton("确认更换", (confirm, ignored) -> {
                                    ModelField<?> key = findField("aiApiKey");
                                    if (key != null) key.setObjectValue("");
                                    field.setConfigValue(newValue);
                                    ModelField<?> preset = findField("aiProviderPreset");
                                    if (preset != null) preset.setObjectValue(0);
                                }).show();
                        } else field.setConfigValue(newValue);
                    }).show();
            });
            return button;
        }

        private View protocolView(ViewGroup parent, ChoiceModelField field) {
            Button button = settingsButton(parent);
            int value = field.getValue() == null ? 0 : field.getValue();
            String[] choices = field.getExpandKey();
            button.setText("接口格式：" + choices[Math.max(0, Math.min(value, choices.length - 1))]);
            button.setOnClickListener(v -> {
                int[] selected = { field.getValue() == null ? 0 : field.getValue() };
                new MaterialAlertDialogBuilder(v.getContext()).setTitle("接口格式")
                        .setSingleChoiceItems(choices, selected[0], (dialog, index) -> selected[0] = index)
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认", (dialog, which) -> {
                            field.setObjectValue(selected[0]);
                            notifyDataSetChanged();
                        }).show();
            });
            return button;
        }

        private View providerView(ViewGroup parent, ChoiceModelField field) {
            Button button = settingsButton(parent);
            String[] providerChoices = field.getExpandKey();
            int providerIndex = field.getValue() == null ? 0 : field.getValue();
            button.setText(providerIndex >= 0 && providerIndex < providerChoices.length
                    ? "服务商：" + providerChoices[providerIndex] : "选择服务商预设");
            button.setOnClickListener(v -> {
                String[] choices = field.getExpandKey();
                new MaterialAlertDialogBuilder(v.getContext()).setTitle("选择服务商")
                        .setItems(choices, (dialog, index) -> {
                            AiProviderPreset preset = AiProviderPresets.INSTANCE.lookup(index);
                            if (preset == null) {
                                field.setObjectValue(0);
                                notifyDataSetChanged();
                                return;
                            }
                            new MaterialAlertDialogBuilder(v.getContext()).setTitle("应用服务商预设？")
                                    .setMessage("将替换接口地址、模型和格式，并清空当前 API Key，请重新输入该服务商的密钥。")
                                    .setNegativeButton("取消", null)
                                    .setPositiveButton("应用", (confirm, which) -> {
                                        ModelField<?> url = findField("aiBaseUrl");
                                        ModelField<?> model = findField("aiModelName");
                                        ModelField<?> protocol = findField("aiProtocol");
                                        ModelField<?> key = findField("aiApiKey");
                                        if (url == null || model == null || protocol == null || key == null) return;
                                        url.setObjectValue(preset.getBaseUrl());
                                        model.setObjectValue(preset.getModel());
                                        protocol.setObjectValue(preset.getProtocol());
                                        key.setObjectValue("");
                                        field.setObjectValue(index);
                                        notifyDataSetChanged();
                                    }).show();
                        }).setNegativeButton("取消", null).show();
            });
            return button;
        }

        private View parallelLaneView(ViewGroup parent, StringModelField field) {
            Button button = settingsButton(parent);
            button.setText("选择独立并行的任务");
            button.setOnClickListener(v -> {
                boolean[] existing = ParallelLaneSelection.INSTANCE.decode(field.getValue() == null ? "" : field.getValue());
                boolean[] selected = existing != null ? existing : new boolean[3];
                boolean[] original = selected.clone();
                LinearLayout layout = new LinearLayout(v.getContext());
                layout.setOrientation(LinearLayout.VERTICAL);
                int padding = (int) (24 * v.getResources().getDisplayMetrics().density);
                layout.setPadding(padding, 0, padding, 0);
                TextView hint = new TextView(v.getContext());
                hint.setText(existing == null
                        ? "当前是自定义分组；修改开关并确认后将替换原分组。未选任务串行运行。"
                        : "当前分组：" + field.getValue() + "。原配置未列出的任务会并入最后一组。更改后，开启的任务各自并行；未选任务在另一组串行。仅在并发总开关开启时生效。" );
                layout.addView(hint);
                String[] names = {"芭芭农场", "双11", "淘金币"};
                for (int i = 0; i < names.length; i++) {
                    final int index = i;
                    Switch toggle = new Switch(v.getContext());
                    toggle.setText(names[i]);
                    toggle.setChecked(selected[i]);
                    toggle.setMinHeight((int) (48 * v.getResources().getDisplayMetrics().density));
                    toggle.setOnCheckedChangeListener((buttonView, checked) -> selected[index] = checked);
                    layout.addView(toggle);
                }
                new MaterialAlertDialogBuilder(v.getContext())
                        .setTitle("并行任务选择")
                        .setView(layout)
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认", (dialog, which) -> {
                            if (!java.util.Arrays.equals(original, selected)) {
                                field.setObjectValue(ParallelLaneSelection.INSTANCE.encode(selected));
                            }
                        })
                        .show();
            });
            return button;
        }

        private View delayPresetView(ViewGroup parent, ChoiceModelField field) {
            Button button = settingsButton(parent);
            String[] choices = field.getExpandKey();
            int current = field.getValue() == null ? 1 : field.getValue();
            button.setText(current >= 0 && current < choices.length
                    ? field.getName() + "：" + choices[current]
                    : field.getName());
            button.setOnClickListener(v -> {
                int[] selected = { field.getValue() == null ? 1 : field.getValue() };
                new MaterialAlertDialogBuilder(v.getContext())
                        .setTitle(field.getName())
                        .setSingleChoiceItems(choices, selected[0], (dialog, index) -> selected[0] = index)
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认", (dialog, which) -> {
                            field.setObjectValue(selected[0]);
                            refreshVisibleFields();
                        })
                        .show();
            });
            return button;
        }

        @Override
        public int getItemCount() {
            return visibleFields.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            public ViewHolder(@NonNull View itemView) {
                super(itemView);
            }
        }
    }
}
