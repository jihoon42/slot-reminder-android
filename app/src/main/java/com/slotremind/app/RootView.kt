package com.slotremind.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.features.auth.LoginScreen
import com.slotremind.app.model.SessionState
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.ProvideText

/**
 * Login in front of the app (docs/app-ios.md §5.1): the tabs show only for a signed-in session, and another
 * account starts them over — the week on screen, the scroll position and every tab's state begin again
 * (`key(user.id)`, iOS `.id(user.id)`). Everything else iOS's `RootView` does is `SyncCoordinator`'s.
 */
@Composable
fun RootView(dependencies: AppDependencies) {
    CompositionLocalProvider(LocalDependencies provides dependencies) {
        ProvideText {
            val state by dependencies.session.state.collectAsStateWithLifecycle()
            when (val session = state) {
                is SessionState.SignedIn -> key(session.user.id) { MainTabView() }
                SessionState.Authenticating, is SessionState.SignedOut -> LoginScreen()
            }
        }
    }
}
