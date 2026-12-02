package com.mangi.taotaosign.data

/**
 * 类实用工具类。
 * 提供了一些常量，这些常量代表了项目中使用的一些关键类的完整名称。
 */
object General {
    /**
     * 目标应用客户端的包名。
     */
    const val PACKAGE_NAME: String = "com.taobao.taobao"

    /**
     * 当前使用的服务类名。
     */
    const val CURRENT_USING_SERVICE: String = "com.taobao.core.runtime.runtime.RuntimeService"

    /**
     * 当前使用的活动（Activity）类名。
     */
    const val CURRENT_USING_ACTIVITY: String = "com.taobao.tao.welcome.Welcome"

    const val CURRENT_USING_SCHEME_ACTIVITY = "com.taobao.tao.welcome.WebWelcome"

    /**
     * JSON对象的类名。
     */
    const val JSON_OBJECT_NAME: String = "com.alibaba.fastjson.JSONObject"
    const val JSON_OBJECT_NAME_ORG: String = "org.json.JSONObject"

    /**
     * H5页面的类名。
     */
    const val H5PAGE_NAME: String = "com.alibaba.ariver.app.api.Page"
    const val MODULE_PACKAGE_NAME: String = "com.mangi.taotaosign"
    const val MODULE_PACKAGE_UI_ICON : String = "$MODULE_PACKAGE_NAME.ui.MainActivityAlias"
}