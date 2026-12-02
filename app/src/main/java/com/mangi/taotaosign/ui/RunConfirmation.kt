package com.mangi.taotaosign.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class RunConfirmation {
    var isVisible by mutableStateOf(false)
        private set

    fun request() { isVisible = true }
    fun cancel() { isVisible = false }
    fun confirm(): Boolean {
        if (!isVisible) return false
        isVisible = false
        return true
    }
}
