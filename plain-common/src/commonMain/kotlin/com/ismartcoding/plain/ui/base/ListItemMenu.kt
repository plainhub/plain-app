package com.ismartcoding.plain.ui.base

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.ui.resources.Res
import com.ismartcoding.plain.ui.resources.more_horiz
import org.jetbrains.compose.resources.painterResource

class ListItemMenu(val label: String, val items: @Composable (dismiss: () -> Unit) -> Unit)

@Composable
internal fun ListItemMenuButton(menu: ListItemMenu) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.more_horiz), menu.label, Modifier.size(24.dp))
        }
        PDropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            menu.items { expanded = false }
        }
    }
}
