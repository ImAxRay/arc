package io.github.imaxray.arc.widget

/**
 * Tracks the vinyl label's rotation angle across spins, coasts, and interrupted pause/play taps.
 * Pure time-based state machine so `ArcWidgetManager` stays deterministic and unit-testable.
 */
internal class SpinTracker {
    data class Step(
        val spinning: Boolean,
        val coasting: Boolean,
        val keepCoastVisible: Boolean,
        val discAngle: Float,
        val spinSession: Int,
    )

    var discAngle: Float = 0f
        private set

    @Volatile
    var spinStartedAt: Long = NO_TIME
        private set

    var spinSession: Int = 0
        private set

    private var coastStartAngle: Float = 0f
    private var coastStartedAt: Long = NO_TIME
    private var coastUntil: Long = NO_TIME
    private var wasSpinning: Boolean = false

    fun reset() {
        discAngle = 0f
        spinStartedAt = NO_TIME
        coastStartAngle = 0f
        coastStartedAt = NO_TIME
        coastUntil = NO_TIME
        wasSpinning = false
    }

    fun step(nowMs: Long, spinning: Boolean, canCoast: Boolean): Step {
        val elapsedSpin = if (wasSpinning && spinStartedAt != NO_TIME) (nowMs - spinStartedAt).coerceAtLeast(0L) else 0L
        val coasting = wasSpinning && !spinning && canCoast
        if (coasting) {
            val liveAngle = normalizeAngle(discAngle + (elapsedSpin % TURN_MS) / TURN_MS.toFloat() * 360f)
            coastStartAngle = liveAngle
            coastStartedAt = nowMs
            discAngle = normalizeAngle(liveAngle + COAST_DEGREES)
            spinStartedAt = NO_TIME
            coastUntil = nowMs + COAST_MS
        } else if (spinning) {
            if (wasSpinning && spinStartedAt != NO_TIME) {
                discAngle = normalizeAngle(discAngle + (elapsedSpin % TURN_MS) / TURN_MS.toFloat() * 360f)
            } else if (coastStartedAt != NO_TIME) {
                // Match @android:anim/decelerate_interpolator (factor 1.0: 1 - (1 - t)^2) so resuming
                // mid-coast picks up from the live decelerating angle instead of jumping to the end.
                val t = (nowMs - coastStartedAt).coerceIn(0L, COAST_ANIM_MS) / COAST_ANIM_MS.toFloat()
                val eased = 1f - (1f - t) * (1f - t)
                discAngle = normalizeAngle(coastStartAngle + COAST_DEGREES * eased)
            }
            spinStartedAt = nowMs
            spinSession++
            coastStartedAt = NO_TIME
            coastUntil = NO_TIME
        } else {
            spinStartedAt = NO_TIME
            if (!canCoast || (coastStartedAt != NO_TIME && nowMs >= coastUntil)) {
                coastStartedAt = NO_TIME
                coastUntil = NO_TIME
            }
        }
        wasSpinning = spinning
        val keepCoastVisible = !spinning && !coasting && coastUntil != NO_TIME && nowMs < coastUntil
        return Step(
            spinning = spinning,
            coasting = coasting,
            keepCoastVisible = keepCoastVisible,
            discAngle = discAngle,
            spinSession = spinSession,
        )
    }

    /** Time until the next full 360-degree turn (back at child 0); null while not spinning. */
    fun msToNextTurn(nowMs: Long): Long? {
        val started = spinStartedAt.takeIf { it != NO_TIME } ?: return null
        val elapsed = (nowMs - started).coerceAtLeast(0L)
        return TURN_MS - elapsed % TURN_MS
    }

    companion object {
        private const val NO_TIME = -1L
        const val TURN_MS = 1800L
        const val COAST_DEGREES = 45f
        const val COAST_ANIM_MS = 450L
        const val COAST_MS = 480L

        fun normalizeAngle(angle: Float): Float {
            val mod = angle % 360f
            return when {
                mod < 0f -> mod + 360f
                mod == 0f -> 0f
                else -> mod
            }
        }
    }
}
