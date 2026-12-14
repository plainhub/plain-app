package com.ismartcoding.plain.ui.media.viewer.video

/**
 * Events emitted by [VideoPlayerController], abstracting platform player callbacks.
 */
sealed interface VideoPlayerEvent {
    data class StateChanged(val isPlaying: Boolean, val durationMs: Long) : VideoPlayerEvent
    data class Failed(val message: String) : VideoPlayerEvent
    data object FirstFrameRendered : VideoPlayerEvent
    data object PositionDiscontinuity : VideoPlayerEvent
}
