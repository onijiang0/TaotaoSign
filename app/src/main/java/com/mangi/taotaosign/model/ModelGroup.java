package com.mangi.taotaosign.model;

import lombok.Getter;
import java.util.HashMap;
import java.util.Map;

@Getter
public enum ModelGroup {
    BASE("BASE", "调度设置", "svg/group/base.svg"),
    COIN("COIN", "淘金币", "svg/group/coin.svg"),
    FARM("FARM", "芭芭农场", "svg/group/farm.svg"),
    D11("D11", "双11活动", "svg/group/orchard.svg"),
    OTHER("OTHER", "其他", "svg/group/other.svg");

    final String code;
    final String name;
    final String icon;

    ModelGroup(String code, String name, String icon) {
        this.code = code;
        this.name = name;
        this.icon = icon;
    }

    private static final Map<String, ModelGroup> MAP;
    static {
        MAP = new HashMap<>();
        ModelGroup[] values = ModelGroup.values();
        for (ModelGroup value : values) {
            MAP.put(value.code, value);
        }
    }

    public static ModelGroup getByCode(String code) {
        return MAP.get(code);
    }

    public static String getName(String code) {
        ModelGroup modelGroup = getByCode(code);
        if (modelGroup == null) {
            return null;
        }
        return modelGroup.name;
    }
}
