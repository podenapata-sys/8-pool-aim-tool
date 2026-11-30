package com.poolaim.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.poolaim.assistant.ui.PoolAimRoot
import com.poolaim.assistant.ui.theme.PoolAimTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PoolAimTheme { PoolAimRoot() } }
    }
}
