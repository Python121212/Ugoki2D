package com.ugoki2d.app

/**
 * Parameter system for Ugoki2D.
 * Each parameter controls a specific deformation of the mesh vertices.
 */
data class UgokiParameter(
    val id: String,
    val name: String,
    val minValue: Float,
    val maxValue: Float,
    val defaultValue: Float
) {
    var currentValue: Float = defaultValue
}

/**
 * Manages all parameters and applies deformations to mesh vertices.
 */
class ParameterSystem(
    private val gridCols: Int,
    private val gridRows: Int
) {
    val parameters = mutableListOf<UgokiParameter>()

    // Preset VTuber parameters
    val paramAngleX = addParam("angle_x", "Angle X", -30f, 30f, 0f)
    val paramAngleY = addParam("angle_y", "Angle Y", -30f, 30f, 0f)
    val paramAngleZ = addParam("angle_z", "Angle Z", -30f, 30f, 0f)
    val paramEyeLOpen = addParam("eye_l_open", "Eye L", 0f, 1f, 1f)
    val paramEyeROpen = addParam("eye_r_open", "Eye R", 0f, 1f, 1f)
    val paramEyeBallX = addParam("eye_ball_x", "Eye X", -1f, 1f, 0f)
    val paramEyeBallY = addParam("eye_ball_y", "Eye Y", -1f, 1f, 0f)
    val paramMouthOpen = addParam("mouth_open", "Mouth", 0f, 1f, 0f)
    val paramMouthForm = addParam("mouth_form", "Smile", -1f, 1f, 0f)
    val paramBrowHeight = addParam("brow_height", "Brow", -1f, 1f, 0f)

    private fun addParam(id: String, name: String, min: Float, max: Float, default: Float): UgokiParameter {
        val param = UgokiParameter(id, name, min, max, default)
        parameters.add(param)
        return param
    }

    /**
     * Apply all parameter values to compute deformed vertex positions.
     * @param originalVertices The original (undeformed) vertex array (x,y,z triples)
     * @return New vertex array with deformations applied
     */
    fun applyDeformations(originalVertices: FloatArray): FloatArray {
        val result = originalVertices.copyOf()
        val stride = gridCols + 1
        val vertexCount = stride * (gridRows + 1)

        // Apply head rotation (Angle X, Y, Z) - affects ALL vertices
        applyHeadRotation(result, vertexCount)

        // Apply per-region deformations
        for (vi in 0 until vertexCount) {
            val i3 = vi * 3
            val row = vi / stride
            val col = vi % stride

            // Normalized position (0-1)
            val nx = col.toFloat() / gridCols
            val ny = row.toFloat() / gridRows

            // Eye L open (top-left quadrant, upper half)
            if (nx < 0.45f && ny < 0.45f) {
                val factor = regionFactor(nx, ny, 0.0f, 0.45f, 0.0f, 0.45f)
                val openness = paramEyeLOpen.currentValue
                val scaleY = openness
                val centerY = originalVertices[i3 + 1]
                val dy = (result[i3 + 1] - centerY) * (scaleY - 1f)
                result[i3 + 1] += dy * factor * 0.5f
            }

            // Eye R open (top-right quadrant, upper half)
            if (nx > 0.55f && ny < 0.45f) {
                val factor = regionFactor(nx, ny, 0.55f, 1.0f, 0.0f, 0.45f)
                val openness = paramEyeROpen.currentValue
                val scaleY = openness
                val centerY = originalVertices[i3 + 1]
                val dy = (result[i3 + 1] - centerY) * (scaleY - 1f)
                result[i3 + 1] += dy * factor * 0.5f
            }

            // Eye ball X/Y (pupil movement)
            if ((nx in 0.15f..0.4f && ny in 0.1f..0.35f) ||
                (nx in 0.6f..0.85f && ny in 0.1f..0.35f)) {
                val lFactor = if (nx < 0.5f) regionFactor(nx, ny, 0.15f, 0.4f, 0.1f, 0.35f) else 0f
                val rFactor = if (nx >= 0.5f) regionFactor(nx, ny, 0.6f, 0.85f, 0.1f, 0.35f) else 0f
                val f = maxOf(lFactor, rFactor)
                result[i3] += paramEyeBallX.currentValue * 0.08f * f
                result[i3 + 1] -= paramEyeBallY.currentValue * 0.05f * f
            }

            // Mouth open (center-bottom area)
            if (nx in 0.3f..0.7f && ny in 0.55f..0.8f) {
                val factor = regionFactor(nx, ny, 0.3f, 0.7f, 0.55f, 0.8f)
                val openAmount = paramMouthOpen.currentValue
                val centerY = 0.675f // center of mouth region
                val distFromCenter = originalVertices[i3 + 1] - (-1f + 2f * centerY)
                result[i3 + 1] += distFromCenter * openAmount * 0.3f * factor
            }

            // Mouth form / smile
            if (nx in 0.25f..0.75f && ny in 0.5f..0.85f) {
                val factor = regionFactor(nx, ny, 0.25f, 0.75f, 0.5f, 0.85f)
                val smile = paramMouthForm.currentValue
                val centerXF = originalVertices[i3]
                val distFromCenterX = centerXF
                result[i3 + 1] += Math.abs(distFromCenterX.toDouble()).toFloat() * smile * 0.1f * factor
            }

            // Brow height
            if (ny < 0.2f && nx in 0.1f..0.9f) {
                val factor = regionFactor(nx, ny, 0.1f, 0.9f, 0.0f, 0.2f)
                result[i3 + 1] += paramBrowHeight.currentValue * 0.05f * factor
            }
        }

        return result
    }

    private fun applyHeadRotation(vertices: FloatArray, vertexCount: Int) {
        val radX = Math.toRadians(paramAngleX.currentValue.toDouble()).toFloat()
        val radY = Math.toRadians(paramAngleY.currentValue.toDouble()).toFloat()
        val radZ = Math.toRadians(paramAngleZ.currentValue.toDouble()).toFloat()

        val cosX = Math.cos(radX.toDouble()).toFloat()
        val sinX = Math.sin(radX.toDouble()).toFloat()
        val cosY = Math.cos(radY.toDouble()).toFloat()
        val sinY = Math.sin(radY.toDouble()).toFloat()
        val cosZ = Math.cos(radZ.toDouble()).toFloat()
        val sinZ = Math.sin(radZ.toDouble()).toFloat()

        for (vi in 0 until vertexCount) {
            val i = vi * 3
            val x = vertices[i]
            val y = vertices[i + 1]
            val z = vertices[i + 2]

            // Rotate around Y axis (left-right)
            var nx = x * cosY + z * sinY
            var nz = -x * sinY + z * cosY
            var ny = y

            // Rotate around X axis (up-down)
            val ny2 = ny * cosX - nz * sinX
            val nz2 = ny * sinX + nz * cosX
            ny = ny2

            // Rotate around Z axis (tilt)
            val nx3 = nx * cosZ - ny * sinZ
            val ny3 = nx * sinZ + ny * cosZ
            nx = nx3
            ny = ny3

            vertices[i] = nx
            vertices[i + 1] = ny
            vertices[i + 2] = nz2
        }
    }

    /**
     * Compute a smooth falloff factor for a vertex within a rectangular region.
     */
    private fun regionFactor(nx: Float, ny: Float, xMin: Float, xMax: Float, yMin: Float, yMax: Float): Float {
        val fx = smoothstep(xMin, xMax, nx)
        val fy = smoothstep(yMin, yMax, ny)
        return fx * fy
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun resetAll() {
        parameters.forEach { it.currentValue = it.defaultValue }
    }
}
