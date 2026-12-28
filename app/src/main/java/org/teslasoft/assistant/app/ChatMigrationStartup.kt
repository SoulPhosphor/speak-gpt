package org.teslasoft.assistant.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.backup.ChatMigration
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.theme.ThemeManager

internal object ChatMigrationStartup {
    private const val ENABLED = false
    data class Progress(val done: Int, val total: Int)
    val progress = MutableStateFlow<Progress?>(null)
    val running get() = progress.value != null

    fun begin(context: Context) {
        if (ENABLED && ChatStorageAuthority.legacy(context)) progress.value = Progress(0, 0)
    }

    fun afterFolders(context: Context, settled: Boolean): Boolean {
        if (!running) return true
        try {
            if (ENABLED && settled) ChatMigration(context).run { done, total ->
                progress.value = Progress(done, total)
            }
        } catch (_: Exception) {
            // Original files and per-chat checkpoints survive a refused attempt.
        } finally { finish() }
        return !DirectDatabaseRestoreCoordinator.hasPending(context)
    }

    fun finish() { progress.value = null }
}

// Intercept before any Activity constructor, including task restoration and
// notification intents. Recreation asks Android for the original component
// with its own intent. No intent extras are copied or forwarded by the app.
@Suppress("RestrictedApi")
class ChatStartupFactory : androidx.core.app.CoreComponentFactory() {
    override fun instantiateActivity(cl: ClassLoader, className: String, intent: Intent?): Activity =
        if (ChatMigrationStartup.running && className.startsWith("org.teslasoft.assistant."))
            MigrationProgressActivity()
        else super.instantiateActivity(cl, className, intent)
}

class MigrationProgressActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.chat_migration)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        val count = findViewById<TextView>(R.id.migration_count)
        val bar = findViewById<LinearProgressIndicator>(R.id.migration_bar)
        lifecycleScope.launch {
            ChatMigrationStartup.progress.collect { state ->
                if (state == null) {
                    if (!isFinishing && !isDestroyed) recreate()
                } else {
                    bar.max = state.total.coerceAtLeast(1)
                    bar.progress = state.done
                    count.text = getString(R.string.chat_migration_count, state.done, state.total)
                }
            }
        }
    }
}
