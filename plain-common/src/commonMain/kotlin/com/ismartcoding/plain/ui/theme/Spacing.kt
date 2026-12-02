package com.ismartcoding.plain.ui.theme

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

fun Modifier.listItemPadding(start: Dp, vertical: Dp): Modifier =
    padding(start = start, top = vertical, end = Spacing.sm, bottom = vertical)
