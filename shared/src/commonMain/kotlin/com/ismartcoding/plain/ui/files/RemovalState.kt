package com.ismartcoding.plain.ui.files

import androidx.compose.runtime.*
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.components.confirmActionAsync
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import org.jetbrains.compose.resources.StringResource

internal enum class Removal(val label: StringResource) {
    TRASH(Res.string.trash), RESTORE(Res.string.restore), DELETE(Res.string.permanently_delete_file)
}

internal class RemovalState(private val scope: CoroutineScope) {
    class Batch(val action: Removal, val ids: Set<String>) {
        var showBadge by mutableStateOf(false)
        var showBar by mutableStateOf(false)
    }

    class Failure(val action: Removal, val ids: Set<String>, val message: String?, val retry: (Set<String>) -> Unit)

    private val active = mutableStateListOf<Batch>()
    private val failures = mutableStateListOf<Failure>()
    val slow get() = active.firstOrNull { it.showBar }
    val failure get() = failures.firstOrNull()
    fun dismiss(item: Failure) { failures.remove(item) }
    fun busy(id: String) = active.any { id in it.ids }
    fun showing(id: String) = active.any { it.showBadge && id in it.ids }

    // A count is sufficient on full success. Resolve individual IDs only on failure.
    fun submit(
        action: Removal,
        selected: Set<String>,
        execute: suspend (Set<String>) -> Int,
        remaining: suspend (Set<String>) -> Set<String>,
        completed: (Set<String>) -> Unit,
    ) {
        val ids = selected.filterNotTo(linkedSetOf(), ::busy)
        if (!scope.isActive || ids.isEmpty()) return
        for (index in failures.indices.reversed()) {
            val previous = failures[index]
            val left = previous.ids - ids
            if (left.isEmpty()) failures.removeAt(index)
            else if (left.size != previous.ids.size) failures[index] = Failure(previous.action, left, previous.message, previous.retry)
        }
        val batch = Batch(action, ids)
        active.add(batch)
        scope.launchSafe {
            val timer = launch {
                delay(300)
                batch.showBadge = true
                delay(700)
                batch.showBar = true
            }
            try {
                var message: String? = null
                val count = try {
                    execute(ids)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    message = error.message
                    null
                }
                val failed = try {
                    if (count == ids.size) emptySet() else remaining(ids).intersect(ids)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    // A disconnected source cannot confirm which operations succeeded.
                    message = error.message ?: message
                    ids
                }
                if (failed.isNotEmpty()) {
                    failures.add(Failure(action, failed, message) { candidates ->
                        fun retry() {
                            scope.launchSafe {
                                val pending = remaining(candidates).intersect(candidates)
                                val resolved = candidates - pending
                                if (resolved.isNotEmpty()) completed(resolved)
                                submit(action, pending, execute, remaining, completed)
                            }
                        }
                        if (action == Removal.DELETE) {
                            scope.launchSafe {
                                confirmActionAsync(action.label, Res.string.confirm_to_delete, ::retry, danger = true)
                            }
                        } else retry()
                    })
                }
                val removed = ids - failed
                if (removed.isNotEmpty()) completed(removed)
            } finally {
                timer.cancel()
                active.remove(batch)
            }
        }
    }
}
