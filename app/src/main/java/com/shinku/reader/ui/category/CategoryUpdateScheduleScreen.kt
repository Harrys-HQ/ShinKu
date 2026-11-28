package com.shinku.reader.ui.category

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.domain.category.interactor.GetCategories
import com.shinku.reader.domain.category.interactor.UpdateCategory
import com.shinku.reader.domain.category.model.CategoryUpdate
import com.shinku.reader.domain.category.model.CategoryUpdateCadence
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.category.visualName
import com.shinku.reader.presentation.components.AppBar
import com.shinku.reader.presentation.core.components.material.Scaffold
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.screens.EmptyScreen
import com.shinku.reader.presentation.more.settings.widget.ListPreferenceWidget
import com.shinku.reader.presentation.util.Screen
import com.shinku.reader.util.system.toast
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal class CategoryUpdateScheduleScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val update = remember { Injekt.get<UpdateCategory>() }
        val categories by remember { Injekt.get<GetCategories>().subscribe() }.collectAsStateWithLifecycle(emptyList())
        val editable = categories.filterNot { it.isSystemCategory || it.isSmartCategory }
        val labels = mapOf(
            CategoryUpdateCadence.GLOBAL to stringResource(MR.strings.library_category_cadence_global),
            CategoryUpdateCadence.DAILY to stringResource(MR.strings.update_24hour),
            CategoryUpdateCadence.WEEKLY to stringResource(MR.strings.update_weekly),
            CategoryUpdateCadence.PAUSED to stringResource(MR.strings.library_category_cadence_paused),
        )
        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(MR.strings.library_category_cadence_title),
                    navigateUp = navigator::pop,
                )
            },
        ) { insets ->
            if (editable.isEmpty()) {
                EmptyScreen(MR.strings.information_empty_category, modifier = Modifier.padding(insets))
                return@Scaffold
            }
            LazyColumn(Modifier.padding(insets)) {
                items(editable, key = { it.id }) { category ->
                    ListPreferenceWidget(
                        value = category.updateCadence,
                        title = category.visualName,
                        subtitle = labels.getValue(category.updateCadence),
                        icon = null,
                        entries = labels,
                        onValueChange = { cadence ->
                            scope.launch {
                                val result = update.await(CategoryUpdate(category.id, updateCadence = cadence))
                                if (result is UpdateCategory.Result.Error) context.toast(MR.strings.library_category_cadence_error)
                            }
                        },
                    )
                }
            }
        }
    }
}
