package com.tk.quicksearch.search.searchScreen

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.tk.quicksearch.shared.ui.theme.AppMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/**
 * The keyboard insets, for content that slides with the keyboard.
 *
 * Some phones animate the keyboard without telling the app its height along the way: the insets
 * stay at the starting height and jump to the final one once the keyboard has settled, which leaves
 * the content behind it. While that happens this reports a slide of its own instead
 * ([SlidingImeEffect]). Everywhere else it is exactly [WindowInsets.Companion.ime].
 */
internal class SlidingIme(private val live: WindowInsets, val slide: ImeFallbackSlide) : WindowInsets {
    override fun getLeft(density: Density, layoutDirection: LayoutDirection) = live.getLeft(density, layoutDirection)

    override fun getTop(density: Density) = live.getTop(density)

    override fun getRight(density: Density, layoutDirection: LayoutDirection) = live.getRight(density, layoutDirection)

    override fun getBottom(density: Density) = slide.bottom ?: live.getBottom(density)
}

@Composable
internal fun rememberSlidingIme(): SlidingIme {
    val live = WindowInsets.ime
    return remember(live) { SlidingIme(live, ImeFallbackSlide(ImeFrameReports.process)) }
}

/** Runs the fallback slide of [ime] while [enabled]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SlidingImeEffect(ime: SlidingIme, enabled: Boolean) {
    val density = LocalDensity.current
    val live = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    LaunchedEffect(ime, enabled, density, live, target) {
        if (!enabled) {
            ime.slide.clear()
            return@LaunchedEffect
        }
        snapshotFlow { target.getBottom(density) }
            .collectLatest { ime.slide.follow(it) { live.getBottom(density) } }
    }
}

/** Whether this phone reports the keyboard's height while it animates; null until seen either way. */
internal class ImeFrameReports(var works: Boolean? = null) {
    companion object {
        /** Shared by every search surface: it depends on the phone, not on the window. */
        val process = ImeFrameReports()
    }
}

internal class ImeFallbackSlide(private val reports: ImeFrameReports) {
    /** The keyboard height to use in place of the reported one, or null when that one is right. */
    var bottom by mutableStateOf<Int?>(null)
        private set

    fun clear() {
        bottom = null
    }

    /**
     * Follows a keyboard heading for [target], where [live] is its reported height. Does nothing on
     * a phone that reports the height as it goes; a report seen at any point ends the fallback for good.
     */
    suspend fun follow(target: Int, live: () -> Int) {
        val liveStart = live()
        // A slide cut short by a new target carries on from where it was.
        if (reports.works == true || (bottom == null && liveStart == target)) {
            clear()
            return
        }

        fun sawReport(): Boolean {
            val now = live()
            if (now != liveStart && now != target) reports.works = true
            return reports.works == true
        }

        if (reports.works == null && bottom == null) {
            val start = withFrameNanos { it }
            var frames = 0
            var waited = 0L
            while (frames < STALL_FRAMES || waited < STALL_NANOS) {
                if (sawReport() || live() == target) return
                waited = withFrameNanos { it } - start
                frames++
            }
            if (sawReport() || live() == target) return
            reports.works = false
        }

        animate(
            initialValue = (bottom ?: liveStart).toFloat(),
            targetValue = target.toFloat(),
            animationSpec = tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing),
        ) { value, _ ->
            bottom = if (sawReport()) null else value.roundToInt()
        }

        // The reported height catches up when the keyboard settles; stay put until then.
        val settled = withFrameNanos { it }
        while (live() != target && !sawReport()) {
            if (withFrameNanos { it } - settled > SETTLE_TIMEOUT_NANOS) break
        }
        clear()
    }

    private companion object {
        /** No report for both this many frames and this long means none are coming, not a slow frame. */
        const val STALL_FRAMES = 4
        const val STALL_NANOS = 80_000_000L
        const val SETTLE_TIMEOUT_NANOS = 1_000_000_000L
    }
}
