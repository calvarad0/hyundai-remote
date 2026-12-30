package dev.calvarado.tvremote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun AppsPage(apps: List<TvApp>, enabled: Boolean, onOpen: (TvApp) -> Unit, onEdit: () -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(88.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            TextButton(onClick = onEdit, Modifier.wrapContentWidth(Alignment.End)) {
                Text(stringResource(R.string.edit))
            }
        }
        items(apps) { app ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = enabled, role = Role.Button) { onOpen(app) }
                    .alpha(if (enabled) 1f else 0.38f)
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppIcon(app, 64.dp)
                Text(
                    app.name,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Looked up by link, so that saved lists need to keep nothing about it. */
@Composable
fun AppIcon(app: TvApp, size: Dp) {
    val brand = catalogue.find { it.app.link == app.link }
    val color = brand?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val content = when {
        brand == null -> MaterialTheme.colorScheme.onSurface
        brand.darkIcon -> MaterialTheme.colorScheme.background
        else -> Color.White
    }
    val shape = RoundedCornerShape(size / 4)
    // The name beside it says which app this is.
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val icon = brand?.icon
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(size * 0.6f), tint = content)
        } else {
            Text(
                app.name.substring(0, app.name.offsetByCodePoints(0, 1)).uppercase(),
                color = content,
                fontSize = with(LocalDensity.current) { (size / 2).toSp() },
            )
        }
    }
}
