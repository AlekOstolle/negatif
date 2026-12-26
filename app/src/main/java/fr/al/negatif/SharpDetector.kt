package fr.al.negatif

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Déclenchement "nouvelle image nette" à partir d'une petite image de luminance par trame :
 * après une photo, attend que l'image change (vue suivante), puis qu'elle reste immobile
 * pendant [stableMs] ; la mise au point est ensuite faite juste avant la photo.
 */
class SharpDetector {

    enum class State { IDLE, WAIT_CHANGE, WAIT_STABLE, SHOOTING }

    @Volatile
    var stableMs: Long = 800

    @Volatile
    var state = State.IDLE
        private set

    private var prev: IntArray? = null
    private var ref: IntArray? = null
    private var stableSince = 0L

    @Synchronized
    fun arm() {
        prev = null
        ref = null
        stableSince = 0
        state = State.WAIT_STABLE
    }

    @Synchronized
    fun disarm() {
        state = State.IDLE
    }

    @Synchronized
    fun shotDone() {
        if (state == State.SHOOTING) state = State.WAIT_CHANGE
    }

    @Synchronized
    fun shotCancelled() {
        if (state == State.SHOOTING) {
            state = State.WAIT_STABLE
            stableSince = 0
        }
    }

    /** Une trame de plus ; renvoie true quand il faut prendre la photo maintenant. */
    @Synchronized
    fun process(grid: IntArray, now: Long): Boolean {
        val p = prev
        prev = grid
        if (p == null || p.size != grid.size) return false
        return when (state) {
            State.IDLE, State.SHOOTING -> false
            State.WAIT_CHANGE -> {
                val r = ref
                if (r == null || r.size != grid.size || diff(grid, r) > CHANGE) {
                    state = State.WAIT_STABLE
                    stableSince = 0
                }
                false
            }
            State.WAIT_STABLE -> {
                val r = ref
                when {
                    diff(grid, p) > MOTION -> {
                        stableSince = 0
                        false
                    }
                    stableSince == 0L -> {
                        stableSince = now
                        false
                    }
                    now - stableSince < stableMs -> false
                    stdDev(grid) < MIN_STD -> false // rien à photographier (source lumineuse vide)
                    r != null && r.size == grid.size && diff(grid, r) < CHANGE / 2 -> {
                        // Revenu sur la vue déjà prise : on attend la suivante.
                        state = State.WAIT_CHANGE
                        false
                    }
                    else -> {
                        ref = grid.copyOf()
                        state = State.SHOOTING
                        true
                    }
                }
            }
        }
    }

    companion object {
        /** Écart moyen (0..255) entre deux trames au-delà duquel l'image bouge. */
        const val MOTION = 3.0f

        /** Écart moyen par rapport à la dernière photo au-delà duquel c'est une nouvelle vue. */
        const val CHANGE = 12f

        /** Contraste minimal pour qu'il y ait quelque chose à photographier. */
        const val MIN_STD = 8f

        fun diff(a: IntArray, b: IntArray): Float {
            var s = 0L
            for (i in a.indices) s += abs(a[i] - b[i])
            return s.toFloat() / a.size
        }

        fun stdDev(a: IntArray): Float {
            var s = 0.0
            var s2 = 0.0
            for (v in a) {
                s += v
                s2 += v.toDouble() * v
            }
            val m = s / a.size
            return sqrt(maxOf(0.0, s2 / a.size - m * m)).toFloat()
        }
    }
}
