package com.example.ui.components

import androidx.compose.runtime.Immutable
import java.nio.charset.StandardCharsets
import kotlin.random.Random

@Immutable
data class TentacleSpec(
    val anchorXFraction: Float, // -1f..1f across bell base
    val lengthFraction: Float,  // 0.35f..0.72f of canvas height
    val thicknessDp: Float,     // 1.3f..3.0f
    val waveFreq: Float,        // 1.2f..2.6f
    val waveAmp: Float,         // 0.04f..0.11f of width
    val phaseOffset: Float,     // 0..2*PI
    val isRibbon: Boolean       // thicker oral arm vs fine marginal tentacle
)

@Immutable
data class ParticleSpec(
    val baseX: Float,           // 0.08f..0.92f
    val baseY: Float,           // 0.08f..0.92f
    val radiusFraction: Float,  // 0.004f..0.014f
    val driftSpeed: Float,      // 0.15f..0.55f
    val phase: Float            // 0..2*PI
)

/**
 * Deterministic visual DNA for a song's Living Cover jellyfish, generated strictly from
 * [trackId] so the same song always looks identical across app restarts while different
 * songs look clearly distinct.
 */
@Immutable
data class LivingCoverDna(
    val trackId: String,
    val bellWidthRatio: Float,   // 0.38f..0.54f of canvas width
    val bellHeightRatio: Float,  // 0.22f..0.34f of canvas height
    val domePointiness: Float,   // 0.15f..0.55f (rounded umbrella vs sleek cone)
    val scallopLobes: Int,       // 4..7 gentle rim scallops
    val rimWaveDepth: Float,     // 0.03f..0.08f
    val driftSpeed: Float,       // 0.35f..0.75f rad/sec
    val driftRadiusX: Float,     // 0.03f..0.07f
    val driftRadiusY: Float,     // 0.03f..0.06f
    val baseTiltDeg: Float,      // -14f..14f
    val innerGlowShift: Float,   // 0.18f..0.38f
    val tentacles: List<TentacleSpec>, // always 5..9
    val particles: List<ParticleSpec>
) {
    companion object {
        const val MIN_TENTACLES = 5
        const val MAX_TENTACLES = 9
        private const val PARTICLE_COUNT = 24

        fun fromTrackId(trackId: String): LivingCoverDna {
            val seed = hashTrackId(trackId.ifBlank { "jellybeat_default" })
            val rng = Random(seed)

            fun nextFloat(min: Float, max: Float): Float = min + rng.nextFloat() * (max - min)

            val tentacleCount = MIN_TENTACLES + rng.nextInt(MAX_TENTACLES - MIN_TENTACLES + 1)
            val tentacles = List(tentacleCount) { idx ->
                val normPos = if (tentacleCount == 1) 0f else (idx.toFloat() / (tentacleCount - 1)) * 2f - 1f
                val jitter = nextFloat(-0.08f, 0.08f)
                val anchor = (normPos * 0.78f + jitter).coerceIn(-0.88f, 0.88f)
                val centerBias = 1f - kotlin.math.abs(anchor) * 0.35f
                val isRibbon = kotlin.math.abs(anchor) < 0.35f && (idx % 2 == 0)
                TentacleSpec(
                    anchorXFraction = anchor,
                    lengthFraction = nextFloat(0.34f, 0.56f) * centerBias,
                    thicknessDp = if (isRibbon) nextFloat(2.4f, 3.6f) else nextFloat(1.2f, 2.2f),
                    waveFreq = nextFloat(1.2f, 2.5f),
                    waveAmp = nextFloat(0.035f, 0.095f),
                    phaseOffset = nextFloat(0f, (Math.PI * 2.0).toFloat()),
                    isRibbon = isRibbon
                )
            }

            val particles = List(PARTICLE_COUNT) {
                ParticleSpec(
                    baseX = nextFloat(0.06f, 0.94f),
                    baseY = nextFloat(0.06f, 0.94f),
                    radiusFraction = nextFloat(0.004f, 0.013f),
                    driftSpeed = nextFloat(0.18f, 0.58f),
                    phase = nextFloat(0f, (Math.PI * 2.0).toFloat())
                )
            }

            return LivingCoverDna(
                trackId = trackId,
                bellWidthRatio = nextFloat(0.38f, 0.54f),
                bellHeightRatio = nextFloat(0.22f, 0.34f),
                domePointiness = nextFloat(0.15f, 0.55f),
                scallopLobes = 4 + rng.nextInt(4), // 4..7
                rimWaveDepth = nextFloat(0.03f, 0.075f),
                driftSpeed = nextFloat(0.38f, 0.72f),
                driftRadiusX = nextFloat(0.03f, 0.065f),
                driftRadiusY = nextFloat(0.025f, 0.055f),
                baseTiltDeg = nextFloat(-13f, 13f),
                innerGlowShift = nextFloat(0.18f, 0.36f),
                tentacles = tentacles,
                particles = particles
            )
        }

        private fun hashTrackId(id: String): Long {
            var hash = -3750763034362895579L // FNV-1a 64-bit
            val bytes = id.toByteArray(StandardCharsets.UTF_8)
            for (b in bytes) {
                hash = hash xor (b.toLong() and 0xffL)
                hash *= 1099511628211L
            }
            return hash
        }
    }
}
