package com.mangi.taotaosign.util.maps

import com.fasterxml.jackson.core.type.TypeReference
import com.mangi.taotaosign.entity.UserEntity
import com.mangi.taotaosign.util.DataStore
import com.mangi.taotaosign.util.Files
import com.mangi.taotaosign.util.JsonUtil
import com.mangi.taotaosign.util.Log
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * 用于管理和操作用户数据的映射关系。
 * 转换为 Kotlin object 单例模式。
 */
object UserMap {
    private val TAG = UserMap::class.java.simpleName

    // 存储用户信息的线程安全映射
    // ConcurrentHashMap 不允许 key 或 value 为 null
    private val userMap = ConcurrentHashMap<String, UserEntity>()

    /**
     * 当前用户ID
     * 使用 @JvmStatic 和 @JvmField 保持 Java 互操作性
     */
    @Volatile var currentUid: String? = null
        private set // 外部只能通过 setCurrentUserId 修改
    @Volatile var accountGeneration: Long = 0
        private set

    /**
     * 获取只读的用户信息映射
     */
    @JvmStatic
    fun getUserMap(): Map<String, UserEntity> {
        return Collections.unmodifiableMap(userMap)
    }

    /**
     * 获取所有用户ID的集合
     */
    @JvmStatic
    fun getUserIdSet(): Set<String> {
        return userMap.keys
    }

    /**
     * 设置当前用户ID
     */
    @JvmStatic
    fun setCurrentUserId(userId: String?) {
        synchronized(this) {
            val next = if (userId.isNullOrEmpty()) null else userId
            if (currentUid != next) accountGeneration++
            currentUid = next
        }
    }

    @JvmStatic
    fun getCurrentUserId(): String {
        return currentUid ?: ""
    }

    /**
     * 获取当前用户的掩码名称
     * 修复：如果 currentUid 为 null，直接返回 null，避免 ConcurrentHashMap 崩溃
     */
    @JvmStatic
    fun getCurrentMaskName(): String? {
        return getMaskName(currentUid)
    }

    /**
     * 获取指定用户的掩码名称
     * 修复：增加了 userId 判空检查
     */
    @JvmStatic
    fun getMaskName(userId: String?): String? {
        if (userId == null) {
            Log.record(TAG, "getMaskName: userId is null")
            return null
        } // 关键修复：防止 userMap.get(null) 崩溃
        return userMap[userId]?.maskName
    }

    /**
     * 获取指定用户实体
     */
    @JvmStatic
    fun get(userId: String?): UserEntity? {
        if (userId == null) return null // 关键修复
        return userMap[userId]
    }

    /**
     * 添加用户到映射
     */
    @JvmStatic
    @Synchronized
    fun add(userEntity: UserEntity?) {
        if (userEntity == null) return
        val uid = userEntity.userId
        if (!uid.isNullOrEmpty()) {
            userMap[uid] = userEntity
        }
    }

    /**
     * 从映射中移除指定用户
     */
    @JvmStatic
    @Synchronized
    fun remove(userId: String?) {
        if (userId != null) {
            userMap.remove(userId)
        }
    }

    /**
     * 卸载用户数据
     */
    @JvmStatic
    @Synchronized
    fun unload() {
        userMap.clear()
    }

    /**
     * 加载当前用户的数据
     */
    @JvmStatic
    @Synchronized
    fun loadSelf(userId: String?) {
        userMap.clear()
        if (userId.isNullOrEmpty()) return

        try {
            val body = Files.readFromFile(Files.getSelfIdFile(userId)!!)
            if (body.isNotEmpty()) {
                val dto: UserEntity.UserDto? = JsonUtil.parseObject(
                    body,
                    object : TypeReference<UserEntity.UserDto>() {}
                )

                if (dto != null) {
                    val uid = dto.userId
                    val entity = dto.toEntity()
                    if (!uid.isNullOrEmpty()) {
                        userMap[uid] = entity
                    }
                }
            }
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    /**
     * 保存当前用户数据到文件
     */
    @JvmStatic
    @Synchronized
    fun saveSelf(userEntity: UserEntity?) {
        if (userEntity != null) {
            // 2. 直接存入对象！DataStore 会自动转 JSON 并写入文件
            DataStore.put("activedUser", userEntity)
            Log.record(TAG, "update now active user: $userEntity")
        }
        val body = JsonUtil.formatJson(userEntity)
        Files.write2File(body, Files.getSelfIdFile(userEntity?.userId)!!)
    }
}
