package com.shinku.reader.ui.translation

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.data.translation.OcrTranslationProfileStore
import com.shinku.reader.domain.translation.OcrTranslationRule
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Screen for managing persistent per-manga and per-language-pair OCR & translation rules (#144).
 */
class OcrTranslationProfilesScreen : Screen {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val store = remember { Injekt.get<OcrTranslationProfileStore>() }
        val profileSet by store.changes().collectAsState(initial = store.get())

        var sourceLang by remember { mutableStateOf("Japanese") }
        var targetLang by remember { mutableStateOf("English") }
        var engine by remember { mutableStateOf("mlkit") }
        var autoTranslate by remember { mutableStateOf(true) }
        var skipConfirmation by remember { mutableStateOf(true) }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("OCR & Translation Profiles") },
                    navigationIcon = {
                        IconButton(onClick = { navigator.pop() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    },
                    actions = {
                        if (profileSet.mangaRules.isNotEmpty() || profileSet.languagePairRules.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    store.clearAll()
                                    Toast.makeText(context, "Cleared all OCR/translation rules", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Clear all rules",
                                )
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Saved preferences resolve in order: per-series rule > language-pair rule > global defaults.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Add Language-Pair Rule", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = sourceLang,
                                onValueChange = { sourceLang = it },
                                label = { Text("Source") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = targetLang,
                                onValueChange = { targetLang = it },
                                label = { Text("Target") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = engine,
                            onValueChange = { engine = it },
                            label = { Text("Engine (mlkit / cloud)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Auto-translate pages", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = autoTranslate, onCheckedChange = { autoTranslate = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Skip repeat confirmation", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = skipConfirmation, onCheckedChange = { skipConfirmation = it })
                        }
                        Button(
                            onClick = {
                                if (sourceLang.isNotBlank() && targetLang.isNotBlank()) {
                                    store.setLanguagePairRule(
                                        sourceLanguage = sourceLang,
                                        targetLanguage = targetLang,
                                        rule = OcrTranslationRule(
                                            engine = engine.trim(),
                                            sourceLanguage = sourceLang.trim(),
                                            targetLanguage = targetLang.trim(),
                                            autoTranslate = autoTranslate,
                                            skipConfirmation = skipConfirmation,
                                        ),
                                    )
                                    Toast.makeText(context, "Saved rule for $sourceLang -> $targetLang", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Save Language-Pair Rule")
                        }
                    }
                }

                if (profileSet.languagePairRules.isNotEmpty()) {
                    Text("Language-Pair Rules", style = MaterialTheme.typography.titleSmall)
                    profileSet.languagePairRules.entries.sortedBy { it.key }.forEach { (key, rule) ->
                        RuleRowCard(
                            title = key,
                            subtitle = "Engine: ${rule.engine.ifBlank { "global" }} · Auto: ${rule.autoTranslate} · Skip prompt: ${rule.skipConfirmation}",
                            onDelete = { store.removeLanguagePairRule(key) },
                        )
                    }
                }

                if (profileSet.mangaRules.isNotEmpty()) {
                    Text("Per-Series Overrides", style = MaterialTheme.typography.titleSmall)
                    profileSet.mangaRules.entries.sortedBy { it.key }.forEach { (mangaId, rule) ->
                        RuleRowCard(
                            title = "Series #$mangaId",
                            subtitle = "${rule.sourceLanguage.ifBlank { "global" }} -> ${rule.targetLanguage.ifBlank { "global" }} (${rule.engine.ifBlank { "global" }})",
                            onDelete = { store.removeMangaRule(mangaId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleRowCard(
    title: String,
    subtitle: String,
    onDelete: () -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete $title",
                )
            }
        }
    }
}
