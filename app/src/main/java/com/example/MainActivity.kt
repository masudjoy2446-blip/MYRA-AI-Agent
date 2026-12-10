package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.core.configureAppCheck
import com.example.service.MyraFloatingBubbleService
import com.example.ui.MyraAppRoot

class MainActivity : ComponentActivity() {

    private var launchRequestKey by mutableIntStateOf(0)
    private var openVoiceExtra by mutableStateOf(false)
    private var openControlTabExtra by mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        captureLaunchExtras(intent)
        enableEdgeToEdge()
        setContent {
            MyraAppRoot(
                launchRequestKey = launchRequestKey,
                openVoiceRequest = openVoiceExtra,
                openControlTabRequest = openControlTabExtra,
                onConsumeLaunchRequest = {
                    openVoiceExtra = false
                    openControlTabExtra = -1
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        captureLaunchExtras(intent)
    }

    private fun captureLaunchExtras(intent: Intent?) {
        if (intent == null) return
        val wantsVoice = intent.getBooleanExtra(MyraFloatingBubbleService.EXTRA_OPEN_VOICE, false)
        val wantsTab = intent.getIntExtra(MyraFloatingBubbleService.EXTRA_CONTROL_TAB, -1)
        if (wantsVoice || wantsTab >= 0) {
            openVoiceExtra = wantsVoice
            openControlTabExtra = wantsTab
            launchRequestKey++
        }
    }
}
