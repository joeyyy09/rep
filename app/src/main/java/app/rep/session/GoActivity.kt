package app.rep.session

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.rep.MainActivity
import app.rep.ui.PrimaryButton
import app.rep.ui.VSpace
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepTheme
import app.rep.ui.theme.RepType

/** Full-screen "Go: set 2" at the end of a rest, over the lock screen. Only used if canUseFullScreenIntent(). */
class GoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val next = intent.getStringExtra(EXTRA_NEXT) ?: "next set"
        val detail = intent.getStringExtra(EXTRA_DETAIL) ?: ""
        setContent {
            RepTheme {
                Column(
                    Modifier.fillMaxSize().background(RepColors.Ground).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Go", style = RepType.BigNumber, color = RepColors.Ember)
                    Text(next.replaceFirstChar { it.uppercase() }, style = RepType.Title, color = RepColors.Ink)
                    VSpace(8.dp)
                    Text(detail, style = RepType.Heading, color = RepColors.Muted)
                    VSpace(48.dp)
                    PrimaryButton("Open Rep", Modifier.fillMaxWidth()) {
                        getSystemService(NotificationManager::class.java).cancel(SessionService.GO_ID)
                        startActivity(Intent(this@GoActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_NEXT = "next"
        const val EXTRA_DETAIL = "detail"
    }
}
