package com.orbit.app

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.zIndex

/** Hold a key and drag it onto another, as on a phone's home screen. */
class Reorder {
    val places = mutableMapOf<String, Rect>()
    var dragging by mutableStateOf("")
    var moved by mutableStateOf(Offset.Zero)

    /** The key now under the middle of the dragged one, if any. */
    fun over(ids: Collection<String>): String? {
        val middle = (places[dragging] ?: return null).center + moved
        return ids.firstOrNull { it != dragging && places[it]?.contains(middle) == true }
    }

    fun drop() {
        dragging = ""
        moved = Offset.Zero
    }
}

/** Goes on the key's outside: remembers where it is and lifts it while it is being dragged. */
fun Modifier.lifted(state: Reorder, id: String): Modifier = zIndex(if (state.dragging == id) 1f else 0f)
    .onGloballyPositioned { if (state.dragging != id) state.places[id] = it.boundsInRoot() }
    .graphicsLayer {
        if (state.dragging == id) {
            translationX = state.moved.x
            translationY = state.moved.y
            scaleX = 1.08f
            scaleY = 1.08f
            alpha = 0.92f
        }
    }

/**
 * Goes after [pressable], so it sees the finger first. Holding without moving calls [onStill];
 * dropping on another key calls [onDrop] with that key's ID.
 */
@Composable
fun Modifier.draggedToMove(state: Reorder, id: String, ids: List<String>, onStill: () -> Unit, onDrop: (String) -> Unit): Modifier {
    val others by rememberUpdatedState(ids)
    val still by rememberUpdatedState(onStill)
    val drop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    val slop = LocalViewConfiguration.current.touchSlop
    return pointerInput(state, id) {
        var far = false
        detectDragGesturesAfterLongPress(
            onDragStart = {
                far = false
                state.moved = Offset.Zero
                state.dragging = id
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onDrag = { change, amount ->
                change.consume()
                state.moved += amount
                if (state.moved.getDistance() > slop * 2) far = true
            },
            onDragEnd = {
                val target = state.over(others)
                state.drop()
                if (!far) still() else if (target != null) drop(target)
            },
            onDragCancel = { state.drop() },
        )
    }
}
