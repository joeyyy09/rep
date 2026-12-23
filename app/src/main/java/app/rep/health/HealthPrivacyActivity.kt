package app.rep.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.rep.ui.health.HealthPrivacyScreen
import app.rep.ui.theme.RepTheme

/** Opened by Health Connect's "privacy policy" link (all Android versions) and from Settings → Health. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { RepTheme { HealthPrivacyScreen { finish() } } }
    }
}
