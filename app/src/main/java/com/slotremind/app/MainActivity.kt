package com.slotremind.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.slotremind.app.ui.theme.SlotRemindTheme

/** The one activity (docs/app-android.md §2): edge to edge, the theme, the tabs. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SlotRemindTheme {
                MainTabView()
            }
        }
    }
}
