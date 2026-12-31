package com.shinku.reader.presentation.manga.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.shinku.reader.domain.manga.model.MangaRelation
import com.shinku.reader.presentation.core.components.SanctuaryOverlineBadge
import com.shinku.reader.presentation.core.components.material.padding
import com.shinku.reader.presentation.core.theme.SanctuaryBrushes
import com.shinku.reader.presentation.core.theme.SanctuaryElevation
import com.shinku.reader.presentation.core.theme.SanctuaryShapes
import kotlinx.collections.immutable.ImmutableList

@Composable
fun MangaRelationsSection(
    relations: ImmutableList<MangaRelation>,
    onRelationClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (relations.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.padding.small),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Related series",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = MaterialTheme.padding.medium),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(relations, key = { "${it.relationType.name}:${it.title}" }) { relation ->
                Surface(
                    modifier = Modifier
                        .width(128.dp)
                        .clip(SanctuaryShapes.deckCard)
                        .border(SanctuaryBrushes.subtleBorder(), SanctuaryShapes.deckCard)
                        .clickable { onRelationClick(relation.title) },
                    shape = SanctuaryShapes.deckCard,
                    color = MaterialTheme.colorScheme.surfaceColorAtElevation(SanctuaryElevation.subtle),
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!relation.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = relation.coverUrl,
                                contentDescription = relation.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(144.dp)
                                    .clip(SanctuaryShapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                        }
                        SanctuaryOverlineBadge(
                            text = relation.relationType.label.uppercase(),
                            compact = true,
                        )
                        Text(
                            text = relation.title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = relation.sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
