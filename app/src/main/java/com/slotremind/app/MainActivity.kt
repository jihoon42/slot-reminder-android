package com.slotremind.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.slotremind.app.model.LoginLink
import com.slotremind.app.ui.theme.SlotRemindTheme

/**
 * The one activity (docs/app-android.md §2, §5.1): edge to edge, the theme, the login gate over the tabs. It is
 * `singleTask`, so the `slotreminder://auth` redirect of the Custom Tab lands here as a new intent — or as the
 * launch intent, when the process died while the tab was up. A return to the front without one is the user
 * closing the tab (`SessionStore.browserReturned`).
 */
class MainActivity : ComponentActivity() {
    private lateinit var dependencies: AppDependencies

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dependencies = (application as SlotRemindApplication).dependencies(intent)
        enableEdgeToEdge()
        takeLoginCallback(intent)
        setContent {
            SlotRemindTheme {
                RootView(dependencies)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeLoginCallback(intent)
    }

    override fun onResume() {
        super.onResume()
        // After `onNewIntent`: a callback that came with this return has already ended the round trip.
        dependencies.session.browserReturned()
    }

    /** `slotreminder://auth?code=…` or `?error=…` (docs/app-android.md §5.1); anything else is not ours. */
    private fun takeLoginCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (!LoginLink.SCHEME.equals(data.scheme, ignoreCase = true)) return
        dependencies.session.handleCallback(data.toString())
    }
}
