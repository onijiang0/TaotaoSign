package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskAdmissionPolicyTest {

    private val defaultSwitches = TaskAdmissionPolicy.Switches(
        allowBrowseSystem = true,
        allowBrowseItem = true,
        allowJump = true,
        allowShare = false,
        allowExternalApp = true,
        allowGame = false,
        allowSign = false
    )

    @Test
    fun alipayFarmTaskWithShareQueryParamIsAdmittedAsExternalApp() {
        val decision = TaskAdmissionPolicy.evaluate(
            TaskAdmissionPolicy.Descriptor(
                id = "56217",
                title = "逛逛支付宝芭芭农场",
                desc = "跳转支付宝芭芭农场",
                taskType = "task_browse",
                actionType = "ALIPAY_SWITCH",
                action = "alipays://platformapi/startapp?appId=68687599&shareFrom=tb_farm",
                assetsMode = "REMOTE"
            ),
            defaultSwitches
        )
        assertEquals(TaskAdmissionPolicy.Verdict.ALLOW, decision.verdict)
        assertEquals("外部App跳转类", decision.reason)
    }

    @Test
    fun miniGameTasksAreBlockedWhenGameSwitchIsOff() {
        val gameTitles = listOf(
            Triple("44733", "斗地主赢淘金币", "task_browse"),
            Triple("68042", "养小羊免费赚话费", "task_browse"),
            Triple("99001", "玩消消乐领金币", "task_browse"),
            Triple("96681", "去三国冰河时代玩一玩", "system_task_browse"),
            Triple("96681", "玩一玩疯狂水世界", "system_task_browse")
        )
        for ((id, title, taskType) in gameTitles) {
            val decision = TaskAdmissionPolicy.evaluate(
                TaskAdmissionPolicy.Descriptor(
                    id = id,
                    title = title,
                    desc = "",
                    taskType = taskType,
                    actionType = "VISIT",
                    action = "https://pages.tmall.com/wow/z/tmt/coin/entry",
                    assetsMode = "REMOTE"
                ),
                defaultSwitches
            )
            assertEquals("Expected $title to be SKIP_FILTERED", TaskAdmissionPolicy.Verdict.SKIP_FILTERED, decision.verdict)
            assertTrue("Unexpected reason for $title: ${decision.reason}", decision.reason.contains("游戏互动类"))
        }
    }

    @Test
    fun legitimateBrowseAndWangzhuanVideoTasksAreAllowed() {
        val beautyDecision = TaskAdmissionPolicy.evaluate(
            TaskAdmissionPolicy.Descriptor(
                id = "106632",
                title = "美妆护肤限时超抵",
                desc = "浏览15秒得淘金币",
                taskType = "system_task_browse",
                actionType = "VISIT",
                action = "https://pages.tmall.com/wow/a/act/tmall/dailygroup/123?prismChannel=poplayer",
                assetsMode = "REMOTE"
            ),
            defaultSwitches
        )
        assertEquals(TaskAdmissionPolicy.Verdict.ALLOW, beautyDecision.verdict)

        val classroomDecision = TaskAdmissionPolicy.evaluate(
            TaskAdmissionPolicy.Descriptor(
                id = "94442",
                title = "淘金币趣味课堂",
                desc = "",
                taskType = "system_task_browse",
                actionType = "VISIT",
                action = "https://pages.tmall.com/wow/z/tmt/coin",
                assetsMode = "REMOTE"
            ),
            defaultSwitches
        )
        assertEquals(TaskAdmissionPolicy.Verdict.ALLOW, classroomDecision.verdict)

        val tmallDecision = TaskAdmissionPolicy.evaluate(
            TaskAdmissionPolicy.Descriptor(
                id = "59800",
                title = "去天猫领现金",
                desc = "",
                taskType = "task_browse",
                actionType = "VISIT",
                action = "https://pages.tmall.com/wow/z/tmt/cash",
                assetsMode = "REMOTE"
            ),
            defaultSwitches
        )
        assertEquals(TaskAdmissionPolicy.Verdict.ALLOW, tmallDecision.verdict)

        val wangzhuanDecision = TaskAdmissionPolicy.evaluate(
            TaskAdmissionPolicy.Descriptor(
                id = "108673",
                title = "逛逛短视频得金币",
                desc = "",
                taskType = "task_jump",
                actionType = "VISIT",
                action = "https://h5.m.taobao.com/guangguang?bizCode=wangzhuan&gameId=590&sceneSource=taojinbi2026",
                assetsMode = "REMOTE"
            ),
            defaultSwitches
        )
        assertEquals(TaskAdmissionPolicy.Verdict.ALLOW, wangzhuanDecision.verdict)
    }
}
