package com.shinku.reader.presentation.widget

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.shinku.reader.core.security.SecurityPreferences
import com.shinku.reader.domain.history.interactor.GetHistory
import com.shinku.reader.presentation.widget.components.LockedWidget
import com.shinku.reader.presentation.widget.util.appWidgetBackgroundRadius
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class ContinueReadingGlanceWidget(
    private val context: Context = Injekt.get<Application>(),
    private val getHistory: GetHistory = Injekt.get(),
    private val preferences: SecurityPreferences = Injekt.get(),
) : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val locked = preferences.useAuthenticator().get()
        val foreground = ColorProvider(R.color.appwidget_on_secondary_container)
        val containerModifier = GlanceModifier
            .fillMaxSize()
            .background(androidx.glance.ImageProvider(R.drawable.appwidget_background))
            .appWidgetBackground()
            .padding(12.dp)
            .appWidgetBackgroundRadius()

        provideContent {
            if (locked) {
                LockedWidget(
                    foreground = foreground,
                    modifier = containerModifier,
                )
                return@provideContent
            }

            val recentHistory by remember {
                getHistory.subscribeRecent(4L)
            }.collectAsState(initial = emptyList())

            Column(modifier = containerModifier) {
                Text(
                    text = "Continue Reading",
                    style = TextStyle(
                        color = foreground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                if (recentHistory.isEmpty()) {
                    Text(
                        text = "No recent reading history",
                        style = TextStyle(color = foreground, fontSize = 12.sp),
                    )
                } else {
                    recentHistory.take(4).forEach { entry ->
                        val intent = runCatching {
                            Intent(context, Class.forName("com.shinku.reader.ui.main.MainActivity")).apply {
                                action = "eu.kanade.tachiyomi.SHOW_MANGA"
                                putExtra("manga", entry.mangaId)
                                putExtra("chapter", entry.chapterId)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                        }.getOrNull()

                        val rowModifier = if (intent != null) {
                            GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable(actionStartActivity(intent))
                        } else {
                            GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        }

                        Row(
                            modifier = rowModifier,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = GlanceModifier.defaultWeight()) {
                                Text(
                                    text = entry.title,
                                    style = TextStyle(
                                        color = foreground,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                )
                                val chText = if (entry.chapterNumber >= 0) {
                                    "Ch. ${if (entry.chapterNumber % 1.0 == 0.0) entry.chapterNumber.toInt() else entry.chapterNumber}"
                                } else {
                                    "Latest chapter"
                                }
                                Text(
                                    text = chText,
                                    style = TextStyle(color = foreground, fontSize = 11.sp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
