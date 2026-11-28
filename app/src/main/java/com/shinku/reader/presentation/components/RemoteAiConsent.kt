package com.shinku.reader.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.reader.dialog.ReaderRemoteTranslationDialog
import com.shinku.reader.domain.source.interactor.RemoteAiContext
import com.shinku.reader.domain.source.interactor.RemoteAiPrompt
import com.shinku.reader.i18n.MR
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

internal class RemoteAiConsent {
    internal class Request(val destination: String, val prompt: RemoteAiPrompt, val title: StringResource) {
        val decision = CompletableDeferred<Set<RemoteAiContext>?>()
    }

    internal val pending = MutableStateFlow<Request?>(null)

    suspend fun authorize(destination: String, prompt: RemoteAiPrompt, title: StringResource): Set<RemoteAiContext>? {
        val request = Request(destination, prompt, title)
        if (!pending.compareAndSet(null, request)) return null
        return try {
            request.decision.await()
        } finally {
            pending.compareAndSet(request, null)
        }
    }
}

@Composable
internal fun RemoteAiConsentDialog(consent: RemoteAiConsent) {
    val request by consent.pending.collectAsStateWithLifecycle()
    val current = request ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LifecycleResumeEffect(current) {
        onPauseOrDispose { current.decision.complete(null) }
    }
    SelectRemoteAiContextDialog(
        destination = current.destination,
        prompt = current.prompt,
        onDecision = { current.decision.complete(it.takeIf { lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }) },
        title = stringResource(current.title),
    )
}

@Composable
internal fun SelectRemoteAiContextDialog(
    destination: String,
    prompt: RemoteAiPrompt,
    title: String,
    onDecision: (Set<RemoteAiContext>?) -> Unit,
) {
    var selected by remember(prompt) { mutableStateOf(emptySet<RemoteAiContext>()) }
    ReaderRemoteTranslationDialog(
        destination = destination,
        prompt = prompt.render(selected),
        onConfirm = { onDecision(selected) },
        onDismissRequest = { onDecision(null) },
        title = title,
        canConfirm = prompt.canSend(selected),
        contextControls = {
            prompt.categories.forEach { category ->
                val checked = category in selected
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                        selected = if (it) selected + category else selected - category
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked, onCheckedChange = null)
                    Text(
                        stringResource(
                            when (category) {
                                RemoteAiContext.PAGE_TEXT -> MR.strings.remote_ai_context_page
                                RemoteAiContext.TRANSLATION_INPUT -> MR.strings.remote_ai_context_translation
                                RemoteAiContext.SERIES_DETAILS -> MR.strings.remote_ai_context_series
                                RemoteAiContext.READING_HISTORY -> MR.strings.remote_ai_context_history
                                RemoteAiContext.GENRE_PREFERENCES -> MR.strings.remote_ai_context_genres
                            },
                        ),
                    )
                }
            }
        },
    )
}
