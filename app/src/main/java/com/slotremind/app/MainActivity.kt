package com.slotremind.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.slotremind.app.model.AppLink
import com.slotremind.app.model.LoginLink
import com.slotremind.app.ui.theme.SlotRemindTheme

/**
 * The one activity (docs/app-android.md §2, §5.1): edge to edge, the theme, the login gate over the tabs. It is
 * `singleTask`, so the `slotreminder://auth` redirect of the Custom Tab lands here as a new intent — or as the
 * launch intent, when the process died while the tab was up. A return to the front without one is the user
 * closing the tab (`SessionStore.browserReturned`). The widget's `slotreminder://week` link comes the same way
 * (app-android.md §4 "위젯") and goes to the Week tab through `PushCoordinator`.
 */
class MainActivity : ComponentActivity() {
    private lateinit var dependencies: AppDependencies

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dependencies = (application as SlotRemindApplication).dependencies(intent)
        enableEdgeToEdge()
        // The launch intent is taken once: not again when the activity is recreated for a configuration change
        // or restored after a process death (`SessionStore` guards the login callback with its own marker).
        takeLink(intent, isNew = savedInstanceState == null)
        setContent {
            SlotRemindTheme {
                RootView(dependencies)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeLink(intent, isNew = true)
    }

    override fun onResume() {
        super.onResume()
        // After `onNewIntent`: a callback that came with this return has already ended the round trip.
        dependencies.session.browserReturned()
    }

    /**
     * The link an intent carries, if it is ours: the widget's `slotreminder://week` (`AppLink`), opened on the Week
     * tab when the intent is new; else `slotreminder://auth?code=…` or `?error=…` (docs/app-android.md §5.1), which
     * the session takes while its round trip is open. Anything else is not ours.
     */
    private fun takeLink(intent: Intent?, isNew: Boolean) {
        val data = intent?.data ?: return
        val route = AppLink.route(data.toString())
        if (route != null) {
            if (isNew) dependencies.push.open(route)
            return
        }
        if (!LoginLink.SCHEME.equals(data.scheme, ignoreCase = true)) return
        dependencies.session.handleCallback(data.toString())
    }
}
