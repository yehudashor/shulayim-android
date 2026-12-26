package io.github.yehudashor.shulayim

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.yehudashor.shulayim.ui.ShulayimApp
import io.github.yehudashor.shulayim.model.Limits
import java.util.UUID

data class SharedInput(val id: String, val text: String, val subject: String)

class MainActivity : ComponentActivity() {
    private var sharedInput by mutableStateOf<SharedInput?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val restoredText = savedInstanceState?.getString("pending_input_text")
        if (restoredText != null) sharedInput = SharedInput(
            savedInstanceState.getString("pending_input_id") ?: UUID.randomUUID().toString(), restoredText,
            savedInstanceState.getString("pending_input_subject").orEmpty())
        else consumeIntent(intent)
        setContent { ShulayimApp(sharedInput = sharedInput, onShareConsumed = { id ->
            if (sharedInput?.id == id) {
                sharedInput = null
                intent.removeExtra(Intent.EXTRA_TEXT)
                intent.removeExtra(Intent.EXTRA_PROCESS_TEXT)
                intent.removeExtra(Intent.EXTRA_SUBJECT)
                intent.clipData = null
            }
        }) }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        sharedInput?.takeIf { it.text.length <= Limits.MAX_QUOTE }?.let {
            outState.putString("pending_input_id", it.id)
            outState.putString("pending_input_text", it.text)
            outState.putString("pending_input_subject", it.subject.take(Limits.MAX_TITLE))
        }
        super.onSaveInstanceState(outState)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Keep the original launch identity stable. Pending input is separate,
        // bounded state; replacing Activity.intent confuses lifecycle observers.
        consumeIntent(intent)
    }
    private fun consumeIntent(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        } ?: return
        sharedInput = SharedInput(UUID.randomUUID().toString(), text, intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty())
    }
}
