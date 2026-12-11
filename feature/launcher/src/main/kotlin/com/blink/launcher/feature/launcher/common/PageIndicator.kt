package com.blink.launcher.feature.launcher.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.ui.BlinkTheme

/** Home and drawer share dot layout; callers choose colors for wallpaper or a sheet surface. */
@Composable
internal fun PageIndicator(
    pages: Int,
    current: Int,
    activeColor: Color,
    inactiveColor: Color,
) {
    if (pages <= 1) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = BlinkTheme.tokens.spaceS),
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(pages) { i ->
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(if (i == current) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (i == current) activeColor else inactiveColor),
            )
        }
    }
}
