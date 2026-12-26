package pl.kx.browser.tv

import kotlin.math.hypot
import kotlin.math.min

/**
 * Ruch kursora sterowanego strzałkami pilota. Bez zależności od Androida, żeby dało się go testować.
 *
 * Krótkie naciśnięcie przesuwa kursor o mały, przewidywalny krok. Przytrzymanie rozpędza go,
 * więc przejście przez cały ekran nie trwa wieczność. Pchanie kursora na krawędź przewija stronę.
 *
 * Położenie jest w pikselach, a prędkości w dp na sekundę.
 */
class CursorModel(private val density: Float) {
    var x = 0f
        private set
    var y = 0f
        private set
    var speedFactor = 1f

    private var width = 0f
    private var height = 0f
    private var heldFor = 0f

    /** Przewinięcie w pikselach; dodatnie = w dół i w prawo. */
    data class Scroll(val dx: Float, val dy: Float) {
        val isZero get() = dx == 0f && dy == 0f

        companion object {
            val None = Scroll(0f, 0f)
        }
    }

    fun resize(newWidth: Int, newHeight: Int) {
        if (newWidth <= 0 || newHeight <= 0) return
        if (width == 0f) {
            x = newWidth / 2f
            y = newHeight / 2f
        } else {
            x *= newWidth / width
            y *= newHeight / height
        }
        width = newWidth.toFloat()
        height = newHeight.toFloat()
    }

    /** Pierwszy krok zaraz po naciśnięciu strzałki. */
    fun nudge(dirX: Int, dirY: Int): Scroll = moveBy(dirX * STEP_DP * density, dirY * STEP_DP * density)

    /** Jedna klatka ruchu przy przytrzymanej strzałce. */
    fun advance(seconds: Float, dirX: Int, dirY: Int): Scroll {
        if (dirX == 0 && dirY == 0) {
            heldFor = 0f
            return Scroll.None
        }
        val dt = min(seconds, MAX_FRAME_S)
        heldFor += dt
        if (heldFor < HOLD_DELAY_S) return Scroll.None

        // Prędkość ze środka klatki, żeby droga nie zależała od liczby klatek na sekundę.
        val ramp = ((heldFor - dt / 2 - HOLD_DELAY_S) / RAMP_S).coerceIn(0f, 1f)
        val speed = (MIN_SPEED_DP + (MAX_SPEED_DP - MIN_SPEED_DP) * ramp * ramp) * density * speedFactor
        val norm = hypot(dirX.toFloat(), dirY.toFloat())
        return moveBy(dirX / norm * speed * dt, dirY / norm * speed * dt)
    }

    fun release() {
        heldFor = 0f
    }

    private fun moveBy(dx: Float, dy: Float): Scroll {
        val targetX = x + dx
        val targetY = y + dy
        x = targetX.coerceIn(0f, (width - 1).coerceAtLeast(0f))
        y = targetY.coerceIn(0f, (height - 1).coerceAtLeast(0f))
        val scroll = Scroll(targetX - x, targetY - y)
        // Krótkie dotknięcie krawędzi ma przewinąć zauważalny kawałek, a nie kilka pikseli.
        return if (scroll.isZero) Scroll.None else Scroll(scroll.dx * EDGE_BOOST, scroll.dy * EDGE_BOOST)
    }

    private companion object {
        const val STEP_DP = 14f
        const val MIN_SPEED_DP = 220f
        const val MAX_SPEED_DP = 900f
        const val RAMP_S = 0.9f
        const val HOLD_DELAY_S = 0.12f
        // Na wolnym telewizorze klatki trwają długo, a kursor ma mimo to jechać tak samo szybko.
        const val MAX_FRAME_S = 0.15f
        const val EDGE_BOOST = 1.4f
    }
}
