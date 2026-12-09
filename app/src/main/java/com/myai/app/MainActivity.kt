package com.myai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myai.app.navigation.AppNavGraph
import com.myai.core.domain.SettingsRepository
import com.myai.core.model.AppSettings
import com.myai.core.ui.MyAiTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            MyAiTheme(themeMode = s.themeMode) {
                Surface(Modifier.fillMaxSize()) {
                    AppNavGraph()
                    CrashReportPrompt()
                }
            }
        }
    }

    /** Offers the report of the previous crash (if any). The report stays on the device unless the user copies it. */
    @androidx.compose.runtime.Composable
    private fun CrashReportPrompt() {
        var report by remember { mutableStateOf(CrashLog.read(applicationContext)) }
        val clipboard = LocalClipboardManager.current
        val text = report ?: return
        AlertDialog(
            onDismissRequest = {
                CrashLog.clear(applicationContext)
                report = null
            },
            title = { Text("MY AI closed unexpectedly") },
            text = {
                Text(
                    "A short report was saved on this device. It has no chat text. Copy it if you want to " +
                        "share it with the developer.\n\n$text",
                    Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Copy report") }
            },
            dismissButton = {
                TextButton(onClick = {
                    CrashLog.clear(applicationContext)
                    report = null
                }) { Text("Dismiss") }
            },
        )
    }
}
