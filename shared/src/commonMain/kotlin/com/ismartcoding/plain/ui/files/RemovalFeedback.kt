package com.ismartcoding.plain.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.base.PCircularProgressIndicator
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.circle_alert
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RemovalBadge(state: RemovalState, id: String, modifier: Modifier = Modifier) {
    val showing = state.showing(id)
    if (!showing && state.failure?.ids?.contains(id) != true) return
    val badge = modifier.padding(4.dp).background(MaterialTheme.colorScheme.surface, CircleShape).padding(4.dp).size(16.dp)
    if (showing) {
        PCircularProgressIndicator(badge, strokeWidth = 2.dp)
    } else {
        Icon(painterResource(UiRes.drawable.circle_alert), stringResource(Res.string.failed), badge, MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun RemovalFeedback(state: RemovalState) {
    val failure = state.failure
    val slow = state.slow
    val action = failure?.action ?: slow?.action ?: return
    val count = failure?.ids?.size ?: requireNotNull(slow).ids.size
    val files = pluralStringResource(Res.plurals.items, count, count)
    val title = stringResource(action.label)
    val modifier = Modifier.navigationBarsPadding().padding(8.dp)
    if (failure != null) {
        LaunchedEffect(failure) {
            delay(8000)
            state.dismiss(failure)
        }
        Snackbar(
            modifier = modifier,
            action = {
                PTextButton(
                    text = stringResource(Res.string.retry),
                    contentColor = MaterialTheme.colorScheme.inversePrimary,
                    onClick = {
                        state.dismiss(failure)
                        failure.retry(failure.ids)
                    },
                )
            },
        ) {
            Text(listOfNotNull(title, files, failure.message ?: stringResource(Res.string.failed)).joinToString(" · "), maxLines = 3)
        }
    } else {
        Snackbar(modifier = modifier, containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PCircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("$title · $files")
            }
        }
    }
}
