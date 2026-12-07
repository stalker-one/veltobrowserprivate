package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.firebase.extractAppCheckDebugToken
import com.example.ui.VeltoBrowserApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appCheckDebugToken = extractAppCheckDebugToken(intent)
        setContent {
            VeltoBrowserApp(appCheckDebugToken = appCheckDebugToken)
        }
    }
}
