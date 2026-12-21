package app.aurora.drive

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.aurora.drive.service.AppState
import app.aurora.drive.service.AppVisibility
import app.aurora.drive.ui.HomeScreen
import app.aurora.drive.ui.theme.AuroraTheme
import app.aurora.drive.ui.theme.accentColor

class MainActivity : ComponentActivity() {

    private val vm: LauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark by vm.isDark.collectAsState()
            val accent by vm.accentId.collectAsState()
            AuroraTheme(dark = dark, accent = accentColor(accent)) {
                HomeScreen(vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.widgets.startListening()
    }

    override fun onStop() {
        vm.widgets.stopListening()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        AppVisibility.resumed = true
        AppState.setTop(this, true)
        vm.onResume()
    }

    override fun onPause() {
        AppVisibility.resumed = false
        AppState.onPaused(this)
        super.onPause()
    }

    /** Apertar o botão HOME com o launcher já aberto cai aqui (launchMode=singleTask). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.onHomePressed()
    }
}
