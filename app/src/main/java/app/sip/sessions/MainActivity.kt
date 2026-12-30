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

    /** Whether the steps for turning one permission back on are open. */
    private var turningOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // Screens make their own room for the keyboard. Left to itself, Android may also slide the window up.
        @Suppress("DEPRECATION") // Android 10 has nothing newer.
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContent {
            SipTheme {
                key(opens) {
                    SipRoot(celebrate = intent.getBooleanExtra(EXTRA_CELEBRATE, false), onTurningOn = { turningOn = it })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // The first run carries on where it was. So do a permission's steps when Sip's icon is tapped, since that's one
        // way back from Android's settings.
        val backToSteps = turningOn && intent.action == Intent.ACTION_MAIN
        if (sip.settings.onboarded && !backToSteps) opens += 1
    }

    companion object {
        const val EXTRA_CELEBRATE = "celebrate"
    }
}
