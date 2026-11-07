package com.blink.launcher.feature.launcher.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.blink.launcher.feature.launcher.R

/** A non-interactive destination outline shared by drawer and home. */
@Composable
internal fun DropTarget(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.drag_drop_here)
    val color = MaterialTheme.colorScheme.primary
    val shape = MaterialTheme.shapes.large
    Box(
        modifier
            .semantics { contentDescription = label }
            .padding(6.dp)
            .background(color.copy(alpha = 0.12f), shape)
            .border(2.dp, color.copy(alpha = 0.75f), shape),
    )
}
