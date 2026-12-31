package com.shinku.reader.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shinku.reader.data.community.CommunityComment
import kotlinx.collections.immutable.ImmutableList
import java.text.DateFormat
import java.util.Date

private const val COLLAPSED_COMMENT_LIMIT = 5

@Composable
fun MangaCommentsSection(
    comments: ImmutableList<CommunityComment>,
    modifier: Modifier = Modifier,
) {
    if (comments.isEmpty()) return

    var expanded by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val visibleComments = remember(comments, expanded) {
        if (expanded) comments else comments.take(COLLAPSED_COMMENT_LIMIT)
    }
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Community Reviews & Comments (${comments.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (comments.size > COLLAPSED_COMMENT_LIMIT) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(if (expanded) "Show less" else "Show all (${comments.size})")
                }
            }
        }

        visibleComments.forEach { comment ->
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!comment.url.isNullOrBlank()) {
                            Modifier.clickable { uriHandler.openUri(comment.url) }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${comment.author} · ${comment.connectorId.replaceFirstChar { it.uppercase() }}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (comment.createdAt > 0L) {
                            Text(
                                text = dateFormat.format(Date(comment.createdAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = comment.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (expanded) 12 else 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
