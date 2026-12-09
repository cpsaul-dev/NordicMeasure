package com.nordic.measure.domain

/**
 * Decides whether the camera is too close to the surface to measure.
 *
 * ARCore rarely reports a hit closer than ~20 cm: depth gives up and the hit just disappears,
 * so a plain `distance < min` check almost never fires. Besides the hit itself, this also
 * counts as "too close":
 * - any other hit along the centre ray (e.g. a loose feature point) or a confident raw depth
 *   reading under the limit;
 * - losing the hit shortly after it was nearer than [nearLostM] (we moved in until depth failed).
 * Once too close, it stays so until a hit is seen at [exitM] or more (hysteresis), or no
 * evidence of a near surface has been seen for [stickyMs].
 */
class ProximityGuard(
    val minM: Float = MIN_DISTANCE_M,
    val exitM: Float = EXIT_DISTANCE_M,
    val nearLostM: Float = NEAR_LOST_M,
    val lostWindowMs: Long = LOST_WINDOW_MS,
    val stickyMs: Long = STICKY_MS
) {
    var isTooClose = false
        private set

    private var lastHitDistance: Float? = null
    private var lastHitMs = Long.MIN_VALUE / 2
    private var lastNearEvidenceMs = Long.MIN_VALUE / 2

    /**
     * @param hitDistance distance of the hit used for measuring, null if there is none.
     * @param otherNearestM nearest distance of any other hit along the centre ray, if any.
     * @param rawDepthM confident raw depth at the screen centre, if any.
     * @return whether the surface is too close.
     */
    fun update(nowMs: Long, hitDistance: Float?, otherNearestM: Float? = null, rawDepthM: Float? = null): Boolean {
        val limit = if (isTooClose) exitM else minM
        val nearest = listOfNotNull(hitDistance, otherNearestM, rawDepthM).minOrNull()
        val lostWhileNear = hitDistance == null &&
            (lastHitDistance ?: Float.MAX_VALUE) < nearLostM &&
            nowMs - lastHitMs <= lostWindowMs

        if (hitDistance != null) {
            lastHitDistance = hitDistance
            lastHitMs = nowMs
        }

        isTooClose = when {
            nearest != null && nearest < limit -> { lastNearEvidenceMs = nowMs; true }
            lostWhileNear -> { lastNearEvidenceMs = nowMs; true }
            // A hit at or beyond the exit distance clears it right away.
            hitDistance != null -> false
            // No hit at all: keep the warning for a while (depth stays blind while we are close).
            isTooClose -> nowMs - lastNearEvidenceMs <= stickyMs
            else -> false
        }
        return isTooClose
    }

    fun reset() {
        isTooClose = false
        lastHitDistance = null
        lastHitMs = Long.MIN_VALUE / 2
        lastNearEvidenceMs = Long.MIN_VALUE / 2
    }

    companion object {
        /** ARCore depth is only reliable from about 0.5 m; plane hits hold up to ~30 cm. */
        const val MIN_DISTANCE_M = 0.30f
        const val EXIT_DISTANCE_M = 0.35f
        const val NEAR_LOST_M = 0.45f
        const val LOST_WINDOW_MS = 1500L
        const val STICKY_MS = 3000L
    }
}
