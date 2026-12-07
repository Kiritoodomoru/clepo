package com.twdict.app.feature.reader

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twdict.app.MainActivity
import com.twdict.app.TwDictApp
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.ui.EntryPhoneticsLine
import com.twdict.app.core.ui.PhoneticDisplayMode
import com.twdict.app.core.ui.theme.TwDictTheme
import kotlinx.coroutines.launch

/**
 * Handles system-wide text selection (`Intent.ACTION_PROCESS_TEXT` -> "Look up in TW Dict"),
 * displaying a fast, 100% offline floating lookup card over any Android app.
 */
class ProcessTextActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val selectedText = intent
            ?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            ?.toString()
            ?.trim()
            .orEmpty()

        val app = application as TwDictApp

        setContent {
            TwDictTheme {
                var isLoading by remember { mutableStateOf(true) }
                var entries by remember { mutableStateOf<List<DictionaryEntry>>(emptyList()) }
                var saved by remember { mutableStateOf(false) }
                val ttsReady by app.ttsEngine.isReady.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()

                LaunchedEffect(selectedText) {
                    if (selectedText.isNotEmpty()) {
                        val exact = app.dictionaryRepository.getEntriesByHeadword(selectedText)
                        entries = if (exact.isNotEmpty()) {
                            exact
                        } else {
                            app.dictionaryRepository.search(selectedText, limit = 5)
                        }
                    }
                    isLoading = false
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { finish() }
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Card(
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = false) {},
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "TW Dict Lookup",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { finish() }) {
                                    Icon(Icons.Default.Close, contentDescription = "Close")
                                }
                            }

                            when {
                                isLoading -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(90.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }

                                entries.isEmpty() -> {
                                    Text(
                                        text = selectedText.ifEmpty { "(Empty selection)" },
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "No matching Taiwan Traditional entry found.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                else -> {
                                    val primary = entries.first()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = primary.headword,
                                                style = MaterialTheme.typography.headlineMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            EntryPhoneticsLine(
                                                zhuyin = primary.zhuyin,
                                                pinyinNumbered = primary.pinyinNumbered,
                                                mode = PhoneticDisplayMode.BOTH,
                                                toneColorsEnabled = true,
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                        }
                                        IconButton(
                                            onClick = { app.ttsEngine.speak(primary.headword) },
                                            enabled = ttsReady,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = "Speak zh-TW",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }

                                    primary.definitions.take(4).forEachIndexed { idx, def ->
                                        Text(
                                            text = "${idx + 1}. $def",
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    app.userDataRepository.saveEntry(primary)
                                                    saved = true
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(Icons.Default.Bookmark, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (saved) "Saved" else "Save")
                                        }

                                        FilledTonalButton(
                                            onClick = {
                                                val openIntent = Intent(this@ProcessTextActivity, MainActivity::class.java).apply {
                                                    putExtra(MainActivity.EXTRA_OPEN_ENTRY_ID, primary.id)
                                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                                }
                                                startActivity(openIntent)
                                                finish()
                                            },
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Open")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
