package com.mangi.taotaosign.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mangi.taotaosign.task.customTasks.CustomTask

class RunConfirmation {
    var isVisible by mutableStateOf(false)
        private set

    var selectedTask by mutableStateOf(CustomTask.ALL_TASKS)
        private set

    fun request() {
        selectedTask = CustomTask.ALL_TASKS
        isVisible = true
    }

    fun select(task: CustomTask) {
        selectedTask = task
    }

    fun cancel() { isVisible = false }

    fun confirm(): Boolean {
        if (!isVisible) return false
        isVisible = false
        return true
    }
}
