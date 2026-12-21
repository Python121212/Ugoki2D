package com.ugoki2d.app

/**
 * Keyframe animation system for Ugoki2D.
 * Stores parameter values at specific timestamps and interpolates between them.
 */
data class Keyframe(
    val time: Float,    // seconds
    val value: Float
) : Comparable<Keyframe> {
    override fun compareTo(other: Keyframe): Int = time.compareTo(other.time)
}

/**
 * Manages keyframes for all parameters and handles playback.
 */
class KeyframeSystem(private val parameterSystem: ParameterSystem) {

    // Keyframes per parameter ID, sorted by time
    private val keyframes = mutableMapOf<String, MutableList<Keyframe>>()

    // Playback state
    var isPlaying = false
        private set
    var currentTime = 0f
        private set
    var totalDuration = 5f  // seconds
    var isLooping = true

    private var lastUpdateTime = 0L

    /**
     * Add a keyframe for a parameter at the current time.
     */
    fun addKeyframe(paramId: String, time: Float, value: Float) {
        val list = keyframes.getOrPut(paramId) { mutableListOf() }
        // Remove existing keyframe at the same time (within epsilon)
        list.removeAll { Math.abs(it.time - time) < 0.01f }
        list.add(Keyframe(time, value))
        list.sort()
        // Extend duration if needed
        if (time > totalDuration) {
            totalDuration = time + 1f
        }
    }

    /**
     * Add keyframes for ALL parameters at the current time.
     */
    fun addKeyframeAll(time: Float) {
        for (param in parameterSystem.parameters) {
            addKeyframe(param.id, time, param.currentValue)
        }
    }

    /**
     * Remove a keyframe at the specified time for a parameter.
     */
    fun removeKeyframe(paramId: String, time: Float) {
        keyframes[paramId]?.removeAll { Math.abs(it.time - time) < 0.05f }
    }

    /**
     * Get all keyframes for a parameter.
     */
    fun getKeyframes(paramId: String): List<Keyframe> {
        return keyframes[paramId]?.toList() ?: emptyList()
    }

    /**
     * Check if a keyframe exists near the given time for any parameter.
     */
    fun hasKeyframeAt(time: Float): Boolean {
        return keyframes.values.any { list ->
            list.any { Math.abs(it.time - time) < 0.05f }
        }
    }

    /**
     * Get total number of keyframes across all parameters.
     */
    fun totalKeyframeCount(): Int {
        return keyframes.values.sumOf { it.size }
    }

    /**
     * Start playback.
     */
    fun play() {
        if (!isPlaying) {
            isPlaying = true
            lastUpdateTime = System.currentTimeMillis()
        }
    }

    /**
     * Pause playback.
     */
    fun pause() {
        isPlaying = false
    }

    /**
     * Stop and reset to beginning.
     */
    fun stop() {
        isPlaying = false
        currentTime = 0f
    }

    /**
     * Seek to a specific time.
     */
    fun seekTo(time: Float) {
        currentTime = time.coerceIn(0f, totalDuration)
        applyKeyframeValues(currentTime)
    }

    /**
     * Update playback. Call this every frame.
     */
    fun update() {
        if (!isPlaying) return

        val now = System.currentTimeMillis()
        val delta = (now - lastUpdateTime) / 1000f
        lastUpdateTime = now

        currentTime += delta

        if (currentTime >= totalDuration) {
            if (isLooping) {
                currentTime = currentTime % totalDuration
            } else {
                currentTime = totalDuration
                isPlaying = false
            }
        }

        applyKeyframeValues(currentTime)
    }

    /**
     * Interpolate parameter values at the given time.
     */
    private fun applyKeyframeValues(time: Float) {
        for (param in parameterSystem.parameters) {
            val list = keyframes[param.id] ?: continue
            if (list.isEmpty()) continue

            // Find surrounding keyframes
            val value = interpolate(list, time)
            param.currentValue = value
        }
    }

    /**
     * Linear interpolation between keyframes.
     */
    private fun interpolate(keyframes: List<Keyframe>, time: Float): Float {
        if (keyframes.isEmpty()) return 0f
        if (keyframes.size == 1) return keyframes[0].value

        // Before first keyframe
        if (time <= keyframes.first().time) return keyframes.first().value

        // After last keyframe
        if (time >= keyframes.last().time) return keyframes.last().value

        // Find the two surrounding keyframes
        for (i in 0 until keyframes.size - 1) {
            val k0 = keyframes[i]
            val k1 = keyframes[i + 1]

            if (time in k0.time..k1.time) {
                val t = (time - k0.time) / (k1.time - k0.time)
                // Smooth interpolation (ease in-out)
                val smoothT = t * t * (3f - 2f * t)
                return k0.value + (k1.value - k0.value) * smoothT
            }
        }

        return keyframes.last().value
    }

    /**
     * Clear all keyframes.
     */
    fun clearAll() {
        keyframes.clear()
        stop()
    }
}
