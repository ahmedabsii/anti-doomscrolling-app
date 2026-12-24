package app.sip.sessions

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.sip.sessions.ui.SipRoot
import app.sip.sessions.ui.SipTheme

class MainActivity : ComponentActivity() {

    private var opens by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // Screens make their own room for the keyboard. Left to itself, Android may also slide the window up.
        @Suppress("DEPRECATION") // Android 10 has nothing newer.
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContent {
            SipTheme {
                key(opens) {
                    SipRoot(celebrate = intent.getBooleanExtra(EXTRA_CELEBRATE, false))
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Tapping Sip's icon carries on where it was, such as partway through turning a permission on, and so does
        // anything during the first run. Only a tapped notification asks for another screen.
        if (sip.settings.onboarded && intent.action != Intent.ACTION_MAIN) opens += 1
    }

    companion object {
        const val EXTRA_CELEBRATE = "celebrate"
    }
}
