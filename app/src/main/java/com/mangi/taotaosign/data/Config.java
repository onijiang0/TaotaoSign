package com.mangi.taotaosign.data;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.mangi.taotaosign.entity.UserEntity;
import com.mangi.taotaosign.model.Model;
import com.mangi.taotaosign.model.ModelConfig;
import com.mangi.taotaosign.model.ModelField;
import com.mangi.taotaosign.model.ModelFields;
import com.mangi.taotaosign.task.ModelTask;
import com.mangi.taotaosign.task.TaskCommon;
import com.mangi.taotaosign.util.Files;
import com.mangi.taotaosign.util.JsonUtil;
import com.mangi.taotaosign.util.Log;
import com.mangi.taotaosign.util.maps.UserMap;
import com.mangi.taotaosign.util.StringUtil;
import lombok.Data;

/**
 * 配置类，负责加载、保存、管理应用的配置数据。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class Config {
    private static final String TAG = Config.class.getSimpleName();
    // 单例实例
    public static final Config INSTANCE = new Config();
    // 是否初始化标志
    @JsonIgnore
    private volatile boolean init = false;
    /**
     * 当前已加载配置所属的 userId。
     * 宿主侧启动时先按 default_tb_user 加载（此时还没拿到登录态），
     * 拿到真实 userId 后必须重新加载，否则会一直用默认配置跑任务。
     */
    @JsonIgnore
    private volatile String loadedUserId = null;
    // 存储模型字段的映射
    private final Map<String, ModelFields> modelFieldsMap = new ConcurrentHashMap<>();

    /**
     * 设置新的模型字段配置
     *
     * @param newModels 新的模型字段映射
     */
    public void setModelFieldsMap(Map<String, ModelFields> newModels) {
        modelFieldsMap.clear();
        Map<String, ModelConfig> modelConfigMap = ModelTask.getModelConfigMap();
        // 如果传入的 newModels 为 null，初始化为空
        if (newModels == null) {
            newModels = new HashMap<>();
        }
        // 遍历所有模型配置，合并字段配置
        for (ModelConfig modelConfig : modelConfigMap.values()) {
            String modelCode = modelConfig.getCode();
            ModelFields newModelFields = new ModelFields();
            ModelFields configModelFields = modelConfig.getFields();
            ModelFields modelFields = newModels.get(modelCode);
            if (modelFields != null) {
                // 如果已有模型字段，则按值覆盖配置
                for (ModelField<?> configModelField : configModelFields.values()) {
                    ModelField<?> modelField = modelFields.get(configModelField.getCode());
                    try {
                        if (modelField != null) {
                            Object value = modelField.getValue();
                            if (value != null) {
                                configModelField.setObjectValue(value);
                            }
                        }
                    } catch (Exception e) {
                        Log.printStackTrace(e);
                    }
                    newModelFields.addField(configModelField);
                }
            } else {
                // 如果没有找到对应的模型字段，则直接添加配置字段
                for (ModelField<?> configModelField : configModelFields.values()) {
                    newModelFields.addField(configModelField);
                }
            }
            modelFieldsMap.put(modelCode, newModelFields);
        }
    }

    /**
     * 检查是否存在指定的模型字段
     *
     * @param modelCode 模型代码
     * @return 是否存在该模型字段
     */
    public Boolean hasModelFields(String modelCode) {
        return modelFieldsMap.containsKey(modelCode);
    }

    /**
     * 检查指定模型字段是否存在
     *
     * @param modelCode 模型代码
     * @param fieldCode 字段代码
     * @return 是否存在该字段
     */
    public Boolean hasModelField(String modelCode, String fieldCode) {
        ModelFields modelFields = modelFieldsMap.get(modelCode);
        if (modelFields == null) {
            return false;
        }
        return modelFields.containsKey(fieldCode);
    }

    /**
     * 把 UI / ModelConfig 侧当前生效的字段值回写到 INSTANCE.modelFieldsMap。
     *
     * 【根本原因】
     *   ModelConfig.fields 与 Config.INSTANCE.modelFieldsMap 是两套独立的 ModelField 对象：
     *     - load() 时 JSON 反序列化进 INSTANCE.modelFieldsMap，再由 syncToModels() 把值
     *       setObjectValue() 给 ModelConfig.fields（值拷贝，不是引用）。
     *     - UI 上的开关改的是 ModelConfig.fields 里的那个对象。
     *   而 save() 序列化的是 INSTANCE.modelFieldsMap（仍旧是旧值）。
     *   结果：用户在设置里改了开关 → 保存 → 磁盘文件内容不变 → 目标进程读到的仍是旧值，
     *   表现为「总开关无效，关闭还是会运行」。
     *
     * 修复：保存前做一次 fields → modelFieldsMap 的反向同步，保证序列化的是用户刚改的值。
     */
    public void collectFromModels() {
        Map<String, ModelConfig> modelConfigMap = Model.getModelConfigMap();
        if (modelConfigMap == null || modelConfigMap.isEmpty()) return;
        for (Map.Entry<String, ModelConfig> entry : modelConfigMap.entrySet()) {
            String modelCode = entry.getKey();
            ModelConfig modelConfig = entry.getValue();
            if (modelConfig == null) continue;
            ModelFields liveFields = modelConfig.getFields();
            if (liveFields == null) continue;
            ModelFields target = modelFieldsMap.get(modelCode);
            if (target == null) {
                target = new ModelFields();
                modelFieldsMap.put(modelCode, target);
            }
            for (Map.Entry<String, ModelField<?>> fieldEntry : liveFields.entrySet()) {
                ModelField<?> live = fieldEntry.getValue();
                if (live == null) continue;
                ModelField<?> saved = target.get(fieldEntry.getKey());
                if (saved == null) {
                    // 新字段（如版本升级新增的开关）直接收进来，避免永远存不下去
                    target.put(fieldEntry.getKey(), live);
                } else {
                    Object v = live.getValue();
                    if (v != null) saved.setObjectValue(v);
                }
            }
        }
    }

    /**
     * 判断配置文件是否已修改
     *
     * @param userId 用户 ID
     * @return 是否已修改
     */
    public static Boolean isModify(String userId) {
        // 先回写当前 UI/ModelConfig 上的真实值，否则比较的永远是旧快照
        INSTANCE.collectFromModels();
        String json = null;
        File configV2File = Files.getDefaultConfigV2File();
        if (configV2File.exists()) {
            json = Files.readFromFile(configV2File);
        }
        if (json != null) {
            String formatted = JsonUtil.formatJson(INSTANCE);
            return formatted == null || !formatted.equals(json);
        }
        return true;
    }

    /**
     * 保存配置文件
     *
     * @param userId 用户 ID
     * @param force  是否强制保存
     * @return 保存是否成功
     */
    public static synchronized Boolean save(String userId, Boolean force) {
        // 关键：序列化前必须把 UI/ModelConfig 上的当前值收回来
        INSTANCE.collectFromModels();
        if (!force && !isModify(userId)) {
            return true;
        }
        String json;
        try {
            json = JsonUtil.formatJson(INSTANCE);
            if (json == null) {
                throw new IllegalStateException("配置格式化失败，返回的 JSON 为空");
            }
        } catch (Exception e) {
            Log.printStackTrace(TAG, e);
            Log.record(TAG, "保存用户配置失败，格式化 JSON 时出错");
            return false;
        }
        boolean success;
        try {
            success = Files.setDefaultConfigV2File(json);
            String mirrorUid = userId;
            if (!StringUtil.isEmpty(mirrorUid) && !"default_tb_user".equals(mirrorUid)) {
                Files.setConfigV2File(mirrorUid, json);
            }
            INSTANCE.syncToModels();
            if (!success) {
                throw new IOException("配置文件保存失败");
            }
            String userName;
            if (StringUtil.isEmpty(userId)) {
                userName = "默认用户";
            } else {
                UserEntity userEntity = UserMap.get(userId);
                userName = userEntity != null ? userEntity.getShowName() : "默认";
            }
            Log.record(TAG, "保存 [" + userName + "] 配置");
        } catch (Exception e) {
            Log.printStackTrace(TAG, e);
            Log.record(TAG, "保存用户配置失败");
            return false;
        }
        return true;
    }

    public static synchronized boolean resetGlobalSettings() {
        try {
            Map<String, ModelConfig> models = Model.getModelConfigMap();
            if (models.isEmpty()) return false;
            ObjectMapper mapper = JsonUtil.copyMapper();
            ObjectNode root = mapper.createObjectNode();
            ObjectNode groups = root.putObject("modelFieldsMap");
            for (ModelConfig model : models.values()) {
                ObjectNode fields = groups.putObject(model.getCode());
                for (ModelField<?> field : model.getFields().values()) {
                    fields.putObject(field.getCode()).set("value", mapper.valueToTree(field.defaultValue));
                }
            }
            GlobalSettingsFile.replace(Files.CONFIG_DIR.toPath(), mapper.writeValueAsBytes(root));
            for (ModelConfig model : models.values()) {
                for (ModelField<?> field : model.getFields().values()) field.reset();
            }
            INSTANCE.setModelFieldsMap(null);
            return true;
        } catch (Exception e) {
            Log.printStackTrace(TAG, "重置全局设置失败", e);
            return false;
        }
    }

    public static boolean isLoaded() {
        return INSTANCE.init;
    }

    /** 当前已加载配置所属的 userId（未加载过则为 null）。 */
    public static String getLoadedUserId() {
        return INSTANCE.loadedUserId;
    }

    /**
     * 判断当前加载的配置是否已经属于目标用户。
     * 用于「配置已加载但加载的是默认用户」这种真实缺陷的检测。
     */
    public static boolean isLoadedFor(String userId) {
        if (!INSTANCE.init) return false;
        String target = StringUtil.isEmpty(userId) ? "default_tb_user" : userId;
        String loaded = INSTANCE.loadedUserId;
        if (loaded == null) return false;
        return loaded.equals(target);
    }

    /**
     * 加载配置文件
     *
     * @param userId 用户 ID
     * @return 配置是否成功加载
     */
    public static synchronized Config load(String userId) {
        Log.record(TAG, "开始加载配置");
        String userName = "";
        File configV2File = null;
        try {
            configV2File = Files.getDefaultConfigV2File();
            userName = "全局配置";
            if (!configV2File.exists() && !StringUtil.isEmpty(userId)) {
                File legacyUserFile = Files.getConfigV2File(userId);
                if (legacyUserFile.exists()) {
                    String legacyJson = Files.readFromFile(legacyUserFile);
                    if (!StringUtil.isEmpty(legacyJson)) {
                        Files.write2File(legacyJson, configV2File);
                        Log.record(TAG, "已迁移账号旧配置至全局配置");
                    }
                }
            }
            if (!configV2File.exists()) {
                Log.record(TAG, "全局配置文件不存在，初始化新配置");
                unload();
                Files.write2File(toSaveStr(), configV2File);
            }

            Log.record(TAG, "加载配置: " + userName);
            boolean configV2FileExists = configV2File.exists();
            boolean defaultConfigV2FileExists = Files.getDefaultConfigV2File().exists();

            if (configV2FileExists) {
                String json = Files.readFromFile(configV2File);
//                Log.record(TAG, "读取配置文件成功: " + configV2File.getPath());
                try {
                    JsonUtil.copyMapper().readerForUpdating(INSTANCE).readValue(json);
                } catch (UnrecognizedPropertyException e) {
                    Log.error(TAG, "配置文件中存在无法识别的字段: '" + e.getPropertyName() + "'，将尝试移除并重新加载。");
                    try {
                        // 移除无法识别的字段并重新解析
                        ObjectMapper mapper = JsonUtil.copyMapper();
                        JsonNode rootNode = mapper.readTree(json);
                        ((ObjectNode) rootNode).remove(e.getPropertyName());
                        String cleanedJson = mapper.writeValueAsString(rootNode);
                        mapper.readerForUpdating(INSTANCE).readValue(cleanedJson);
                        Log.error(TAG, "成功移除问题字段并加载配置。");
                        // 保存修复后的配置
                        Files.write2File(toSaveStr(), configV2File);
                        Log.error(TAG, "已保存修复后的配置文件。");
                    } catch (Exception innerEx) {
                        Log.printStackTrace(TAG, "移除问题字段后，加载配置仍然失败。", innerEx);
                        throw innerEx; // 抛出内部异常，触发重置逻辑
                    }
                }
//                Log.record(TAG, "格式化配置成功:"+configV2File);
                String formatted = toSaveStr();
                if (formatted != null && !formatted.equals(json)) {
                    Files.write2File(formatted, configV2File);
                }
            } else if (defaultConfigV2FileExists) {
                String json = Files.readFromFile(Files.getDefaultConfigV2File());
                JsonUtil.copyMapper().readerForUpdating(INSTANCE).readValue(json);
                Log.record(TAG, "复制新配置: " + userName);
                Files.write2File(json, configV2File);
            } else {
                unload();
                Files.write2File(toSaveStr(), configV2File);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, "重置配置失败", t);
            try {
                unload();
                if (configV2File != null) {
                    Files.write2File(toSaveStr(), configV2File);
                }
            } catch (Exception e) {
                Log.printStackTrace(TAG, "重置配置失败", e);
            }
        }
        INSTANCE.syncToModels();
        FakeJumpConfigMigration.applyOnceIfNeeded(
                Files.CONFIG_DIR,
                () -> {
                    com.mangi.taotaosign.model.BaseModel.Companion.getJumpExecutionMode().setObjectValue(0);
                    com.mangi.taotaosign.model.BaseModel.Companion.getFakeExternalJump().setObjectValue(Boolean.TRUE);
                    com.mangi.taotaosign.task.CoinTask.Companion.getBrowseTaskExternal().setObjectValue(Boolean.TRUE);
                    com.mangi.taotaosign.task.FarmTask.Companion.getFarmTaskExternal().setObjectValue(Boolean.TRUE);
                    com.mangi.taotaosign.task.D11Task.Companion.getD11TaskExternal().setObjectValue(Boolean.TRUE);
                    return kotlin.Unit.INSTANCE;
                },
                () -> Boolean.TRUE.equals(save(userId, true))
        );
        FakeJumpConfigMigration.applySmartFakeDefaultIfNeeded(
                Files.CONFIG_DIR,
                com.mangi.taotaosign.model.BaseModel.Companion.getJumpExecutionMode().getValue(),
                () -> {
                    com.mangi.taotaosign.model.BaseModel.Companion.getJumpExecutionMode().setObjectValue(0);
                    com.mangi.taotaosign.model.BaseModel.Companion.getFakeExternalJump().setObjectValue(Boolean.TRUE);
                    com.mangi.taotaosign.task.CoinTask.Companion.getBrowseTaskExternal().setObjectValue(Boolean.TRUE);
                    com.mangi.taotaosign.task.FarmTask.Companion.getFarmTaskExternal().setObjectValue(Boolean.TRUE);
                    com.mangi.taotaosign.task.D11Task.Companion.getD11TaskExternal().setObjectValue(Boolean.TRUE);
                    return kotlin.Unit.INSTANCE;
                },
                () -> Boolean.TRUE.equals(save(userId, true))
        );
        INSTANCE.setInit(true);
        INSTANCE.loadedUserId = StringUtil.isEmpty(userId) ? "default_tb_user" : userId;
        TaskCommon.update();
        return INSTANCE;
    }

    /**
     * 卸载当前配置
     */
    public static synchronized void unload() {
        for (ModelFields modelFields : INSTANCE.modelFieldsMap.values()) {
            for (ModelField<?> modelField : modelFields.values()) {
                if (modelField != null) {
                    modelField.reset();
                }
            }
        }
    }

    /**
     * 将当前配置中的字段值同步给所有的 Model 实例和静态字段
     */
    public void syncToModels() {
        Map<String, ModelConfig> modelConfigMap = Model.getModelConfigMap();
        if (modelConfigMap == null || modelConfigMap.isEmpty()) {
            return;
        }
        for (Map.Entry<String, ModelFields> entry : modelFieldsMap.entrySet()) {
            String modelCode = entry.getKey();
            ModelConfig modelConfig = modelConfigMap.get(modelCode);
            if (modelConfig == null) {
                continue;
            }
            ModelFields savedFields = entry.getValue();
            if (savedFields == null) {
                continue;
            }
            for (ModelField<?> configField : modelConfig.getFields().values()) {
                ModelField<?> savedField = savedFields.get(configField.getCode());
                if (savedField != null) {
                    Object val = savedField.getValue();
                    if (val != null) {
                        configField.setObjectValue(val);
                    }
                }
            }
        }
    }

    public static String toSaveStr() {
        return JsonUtil.formatJson(INSTANCE);
    }

}