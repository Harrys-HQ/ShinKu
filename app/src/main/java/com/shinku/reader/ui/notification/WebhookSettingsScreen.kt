package com.shinku.reader.ui.notification

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.data.notification.WebhookNotifications
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.components.AppBar
import com.shinku.reader.presentation.core.components.material.Scaffold
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.util.Screen
import kotlinx.coroutines.launch

internal class WebhookSettingsScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val service = remember(context) { WebhookNotifications(context.applicationContext) }
        val scope = rememberCoroutineScope()
        var url by remember { mutableStateOf(service.url) }
        var enabled by remember { mutableStateOf(service.enabled) }
        var testing by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<dev.icerock.moko.resources.StringResource?>(null) }

        Scaffold(
            topBar = {
                AppBar(title = stringResource(MR.strings.webhook_settings_title), navigateUp = navigator::pop)
            },
        ) { insets ->
            Column(
                modifier = Modifier.padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(MR.strings.webhook_settings_description))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(MR.strings.webhook_settings_url)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                    Text(stringResource(MR.strings.webhook_settings_enabled))
                }
                Row {
                    Button(onClick = {
                        message = if (service.configure(url, enabled)) {
                            MR.strings.webhook_settings_saved
                        } else {
                            MR.strings.webhook_settings_invalid
                        }
                    }) { Text(stringResource(MR.strings.action_save)) }
                    TextButton(
                        enabled = !testing && WebhookNotifications.validEndpoint(url.trim()),
                        onClick = {
                            val endpoint = url
                            scope.launch {
                                testing = true
                                try {
                                    message = if (service.test(endpoint)) MR.strings.webhook_test_ok else MR.strings.webhook_test_failed
                                } finally {
                                    testing = false
                                }
                            }
                        },
                    ) { Text(stringResource(MR.strings.webhook_test_send)) }
                }
                message?.let { Text(stringResource(it)) }
            }
        }
    }
}
