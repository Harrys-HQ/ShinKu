package com.shinku.reader.presentation.browse.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.shinku.reader.extension.model.Extension
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.util.system.LocaleHelper
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun AvailableExtensionInfoDialog(
    extension: Extension.Available,
    canInstall: Boolean,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
    onOpenWebView: () -> Unit,
) {
    val context = LocalContext.current
    val repository = extension.repoUrl.toHttpUrlOrNull()
    val website = extension.sources.firstOrNull()?.baseUrl?.toHttpUrlOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(extension.name) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExtensionDetail(stringResource(MR.strings.ext_info_version), extension.versionName)
                ExtensionDetail(
                    stringResource(MR.strings.ext_info_language),
                    LocaleHelper.getSourceDisplayName(extension.lang, context),
                )
                ExtensionDetail(stringResource(MR.strings.ext_info_package), extension.installPackageName)
                if (repository != null) {
                    val displayUrl = repository.newBuilder()
                        .username("")
                        .password("")
                        .query(null)
                        .fragment(null)
                        .build()
                    ExtensionDetail(stringResource(MR.strings.ext_info_repository), displayUrl.toString())
                }
                if (extension.isNsfw) {
                    Text(stringResource(MR.strings.ext_nsfw_warning), color = MaterialTheme.colorScheme.error)
                }
                if (website != null) {
                    TextButton(onClick = onOpenWebView) {
                        Text(stringResource(MR.strings.action_open_in_web_view))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onInstall, enabled = canInstall) {
                Text(stringResource(MR.strings.ext_install))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(MR.strings.action_close))
            }
        },
    )
}

@Composable
private fun ExtensionDetail(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
