package com.shinku.reader.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.core.common.util.lang.launchIO
import com.shinku.reader.domain.ai.interactor.AiClustering
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.components.AppBar
import com.shinku.reader.presentation.core.components.material.Scaffold
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.screens.LoadingScreen
import com.shinku.reader.presentation.util.Screen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal class AiLibraryGroupsScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val model = rememberScreenModel { AiLibraryGroupsScreenModel() }
        val state by model.state.collectAsState()
        val hasAppliedGroups by model.hasAppliedGroups.collectAsState(initial = false)

        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(MR.strings.library_ai_groups_title),
                    navigateUp = navigator::pop,
                )
            },
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp)) {
                if (state.busy) {
                    LoadingScreen()
                } else {
                    if (state.failed) {
                        Text(stringResource(MR.strings.library_ai_groups_error), color = MaterialTheme.colorScheme.error)
                    }
                    if (state.preview?.isEmpty() == true) {
                        Text(stringResource(MR.strings.library_ai_groups_empty))
                    }
                    Button(onClick = model::preview) {
                        Text(stringResource(MR.strings.library_ai_groups_preview))
                    }
                    if (!state.preview.isNullOrEmpty()) {
                        Button(onClick = model::apply) { Text(stringResource(MR.strings.action_apply)) }
                    }
                    if (hasAppliedGroups) {
                        TextButton(onClick = model::undo) {
                            Text(stringResource(MR.strings.library_ai_groups_undo))
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.preview.orEmpty().forEach { group ->
                            item {
                                Text(group.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                            }
                            items(group.members, key = { it.id }) { member -> Text(member.title) }
                        }
                    }
                }
            }
        }
    }
}

private class AiLibraryGroupsScreenModel(
    private val clustering: AiClustering = Injekt.get(),
) : StateScreenModel<AiLibraryGroupsScreenModel.State>(State()) {
    data class State(val preview: List<AiClustering.Group>? = null, val busy: Boolean = false, val failed: Boolean = false)

    val hasAppliedGroups get() = clustering.hasAppliedGroups

    fun preview() = runAction { clustering.preview() }

    fun apply() = runAction {
        clustering.apply(it.orEmpty())
        null
    }

    fun undo() = runAction {
        clustering.undo()
        null
    }

    private fun runAction(action: suspend (List<AiClustering.Group>?) -> List<AiClustering.Group>?) {
        val current = state.value
        if (current.busy || !mutableState.compareAndSet(current, current.copy(busy = true, failed = false))) return
        screenModelScope.launchIO {
            try {
                mutableState.value = State(preview = action(current.preview))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableState.update { it.copy(busy = false, failed = true) }
            }
        }
    }
}
