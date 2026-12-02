package com.mangi.taotaosign.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangi.taotaosign.ui.screen.ExtendScreen
import com.mangi.taotaosign.ui.theme.AppTheme
import com.mangi.taotaosign.ui.theme.ThemeManager

class ExtendActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val isDynamicColor by ThemeManager.isDynamicColor.collectAsStateWithLifecycle()
            AppTheme(dynamicColor = isDynamicColor) {
                ExtendScreen(onBackClick = { finish() })
            }

        }
    }
}
