package com.f1tracker.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.f1tracker.ui.redesign.shell.BoxAppShell
import com.f1tracker.ui.screens.SplashScreen

/** Shows the splash screen once, then the app shell. */
@Composable
fun AppNavigation(
    updateStatus: com.f1tracker.util.UpdateStatus? = null,
    showUpdateDialog: Boolean = false,
    onShowUpdateDialogChange: (Boolean) -> Unit = {},
    intentData: Pair<String, String>? = null,
    onIntentHandled: () -> Unit = {}
) {
    var showSplash by rememberSaveable { mutableStateOf(true) }

    if (showSplash) {
        SplashScreen(
            onSplashComplete = {
                showSplash = false
            }
        )
    } else {
        BoxAppShell(
            updateStatus = updateStatus,
            onUpdateClick = { onShowUpdateDialogChange(true) },
            intentData = intentData,
            onIntentHandled = onIntentHandled
        )
    }
}
