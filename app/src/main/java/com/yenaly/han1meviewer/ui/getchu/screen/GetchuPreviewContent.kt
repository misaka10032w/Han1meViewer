package com.yenaly.han1meviewer.ui.getchu.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.yenaly.han1meviewer.logic.getchu.GetchuPreview
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.preview.fakeGetchuPreview

@Composable
internal fun GetchuPreviewContent(
    preview: GetchuPreview,
    onOpenDetail: (String) -> Unit,
    imageLoader: ImageLoader
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        preview.groups.forEachIndexed { groupIndex, group ->
            item(key = "date-$groupIndex-${group.releaseDate}") {
                Text(
                    text = group.releaseDate,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            itemsIndexed(
                group.items,
                key = { itemIndex, item -> "item-$groupIndex-$itemIndex-${item.id}" },
            ) { _, item ->
                GetchuPreviewItemCard(
                    item = item,
                    onClick = { onOpenDetail(item.id) },
                    imageLoader = imageLoader
                )
            }
        }
    }
}

@Preview
@Composable
private fun GetchuPreviewContentPreview() {
    ComponentPreview {
        val context = LocalContext.current
        GetchuPreviewContent(
            preview = fakeGetchuPreview,
            onOpenDetail = {},
            imageLoader = ImageLoader(context).newBuilder().build()
        )
    }
}
