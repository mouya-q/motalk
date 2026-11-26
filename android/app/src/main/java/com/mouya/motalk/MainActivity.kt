package com.mouya.motalk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.mouya.motalk.theme.MoTalkTheme
import com.mouya.motalk.ui.MoTalkApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MoTalkTheme { MoTalkApp() } }
    }
}
