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
import java.util.UUID

data class SharedInput(val id: String, val text: String, val subject: String)

class MainActivity : ComponentActivity() {
    private var sharedInput by mutableStateOf<SharedInput?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent, savedInstanceState?.getString("pending_input_id"))
        setContent { ShulayimApp(sharedInput = sharedInput, onShareConsumed = { id ->
            if (sharedInput?.id == id) {
                sharedInput = null
                intent.removeExtra(Intent.EXTRA_TEXT)
                intent.removeExtra(Intent.EXTRA_PROCESS_TEXT)
                intent.action = Intent.ACTION_MAIN
            }
        }) }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        sharedInput?.id?.let { outState.putString("pending_input_id", it) }
        super.onSaveInstanceState(outState)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }
    private fun consumeIntent(intent: Intent, restoredId: String? = null) {
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        } ?: return
        sharedInput = SharedInput(restoredId ?: UUID.randomUUID().toString(), text, intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty())
    }
}
