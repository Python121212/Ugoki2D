package com.ugoki2d.app

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.floor

/**
 * Native, editable model format used by Ugoki2D.
 *
 * This is an original format (not a reader or writer for proprietary Cubism files). A model is
 * made from ordered parts and textured drawable meshes. Parameter keyforms store vertex offsets,
 * while warp deformers store a grid of editable offsets which can be evaluated at runtime.
 */
data class ModelDocument(
    val id: String,
    val name: String,
    val parts: List<ModelPart>,
    val drawables: List<ModelDrawable>,
    val parameters: List<ModelParameter>,
    val parameterValues: Map<String, Float> = emptyMap(),
    val keyforms: List<ModelKeyform> = emptyList(),
    val warpDeformers: List<WarpDeformer> = emptyList(),
    val version: Int = CURRENT_VERSION
) {
    companion object {
        const val CURRENT_VERSION = 1
    }

    /** Returns every structural problem rather than stopping at the first one. */
    fun validate(): List<String> {
        val errors = mutableListOf<String>()
        if (version != CURRENT_VERSION) errors += "Unsupported model version: $version"
        if (id.isBlank()) errors += "Model id must not be blank"

        fun checkUnique(label: String, ids: List<String>) {
            if (ids.any(String::isBlank)) errors += "$label ids must not be blank"
            if (ids.size != ids.toSet().size) errors += "$label ids must be unique"
        }

        checkUnique("Part", parts.map { it.id })
        checkUnique("Drawable", drawables.map { it.id })
        checkUnique("Parameter", parameters.map { it.id })
        checkUnique("Deformer", warpDeformers.map { it.id })

        val partIds = parts.mapTo(mutableSetOf()) { it.id }
        val drawableIds = drawables.mapTo(mutableSetOf()) { it.id }
        val parameterIds = parameters.mapTo(mutableSetOf()) { it.id }
        val deformerIds = warpDeformers.mapTo(mutableSetOf()) { it.id }

        parts.forEach { part ->
            if (part.parentId != null && part.parentId !in partIds) {
                errors += "Part '${part.id}' references missing parent '${part.parentId}'"
            }
        }
        if (hasParentCycle(parts.map { it.id to it.parentId }.toMap())) {
            errors += "Part hierarchy contains a cycle"
        }

        drawables.forEach { drawable ->
            if (drawable.partId != null && drawable.partId !in partIds) {
                errors += "Drawable '${drawable.id}' references missing part '${drawable.partId}'"
            }
            if (drawable.vertices.size % 3 != 0 || drawable.vertices.isEmpty()) {
                errors += "Drawable '${drawable.id}' vertices must contain non-empty XYZ triples"
            }
            val vertexCount = drawable.vertices.size / 3
            if (drawable.uvs.size != vertexCount * 2) {
                errors += "Drawable '${drawable.id}' must have one UV pair per vertex"
            }
            if (drawable.indices.isEmpty() || drawable.indices.size % 3 != 0) {
                errors += "Drawable '${drawable.id}' indices must contain triangles"
            }
            if (drawable.indices.any { it < 0 || it >= vertexCount }) {
                errors += "Drawable '${drawable.id}' has an out-of-range triangle index"
            }
            if (!drawable.opacity.isFinite() || drawable.opacity !in 0f..1f) {
                errors += "Drawable '${drawable.id}' opacity must be between 0 and 1"
            }
            if (drawable.maskDrawableIds.any { it !in drawableIds }) {
                errors += "Drawable '${drawable.id}' references a missing mask drawable"
            }
            if (!drawable.vertices.all(Float::isFinite) || !drawable.uvs.all(Float::isFinite)) {
                errors += "Drawable '${drawable.id}' contains non-finite geometry"
            }
        }

        parameters.forEach { parameter ->
            if (!parameter.minimum.isFinite() || !parameter.maximum.isFinite() ||
                !parameter.defaultValue.isFinite() || parameter.minimum >= parameter.maximum ||
                parameter.defaultValue !in parameter.minimum..parameter.maximum
            ) errors += "Parameter '${parameter.id}' has an invalid range or default"
            val current = parameterValues[parameter.id]
            if (current != null && (!current.isFinite() || current !in parameter.minimum..parameter.maximum)) {
                errors += "Parameter '${parameter.id}' has an invalid current value"
            }
        }
        if (parameterValues.keys.any { it !in parameterIds }) {
            errors += "Current value references a missing parameter"
        }

        keyforms.forEach { keyform ->
            if (keyform.parameterId !in parameterIds) {
                errors += "Keyform references missing parameter '${keyform.parameterId}'"
            }
            if (!keyform.value.isFinite()) errors += "Keyform value must be finite"
            keyform.vertexDeltas.forEach { (drawableId, deltas) ->
                val drawable = drawables.find { it.id == drawableId }
                if (drawable == null) {
                    errors += "Keyform references missing drawable '$drawableId'"
                } else if (deltas.size != drawable.vertices.size) {
                    errors += "Keyform delta for '$drawableId' must match its vertex array"
                }
                if (!deltas.all(Float::isFinite)) errors += "Keyform contains non-finite vertex deltas"
            }
        }

        warpDeformers.forEach { deformer ->
            if (deformer.parentId != null && deformer.parentId !in deformerIds) {
                errors += "Warp deformer '${deformer.id}' references missing parent '${deformer.parentId}'"
            }
            if (deformer.targetDrawableIds.isEmpty() ||
                deformer.targetDrawableIds.any { it !in drawableIds }
            ) errors += "Warp deformer '${deformer.id}' must target existing drawables"
            if (deformer.columns < 1 || deformer.rows < 1 ||
                deformer.offsets.size != (deformer.columns + 1) * (deformer.rows + 1) * 2
            ) errors += "Warp deformer '${deformer.id}' has an invalid control grid"
            if (!deformer.offsets.all(Float::isFinite)) {
                errors += "Warp deformer '${deformer.id}' contains non-finite offsets"
            }
        }
        if (hasParentCycle(warpDeformers.map { it.id to it.parentId }.toMap())) {
            errors += "Warp deformer hierarchy contains a cycle"
        }
        return errors
    }

    private fun hasParentCycle(parents: Map<String, String?>): Boolean {
        for (start in parents.keys) {
            val seen = mutableSetOf<String>()
            var current: String? = start
            while (current != null) {
                if (!seen.add(current)) return true
                current = parents[current]
            }
        }
        return false
    }
}

data class ModelPart(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val drawOrder: Int = 0,
    val visible: Boolean = true
)

data class ModelDrawable(
    val id: String,
    val name: String,
    val partId: String?,
    val texture: String,
    val vertices: FloatArray,
    val uvs: FloatArray,
    val indices: IntArray,
    val drawOrder: Int = 0,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val maskDrawableIds: List<String> = emptyList()
)

data class ModelParameter(
    val id: String,
    val name: String,
    val minimum: Float,
    val maximum: Float,
    val defaultValue: Float
)

/** Absolute value of a model parameter and corresponding per-drawable vertex offsets. */
data class ModelKeyform(
    val parameterId: String,
    val value: Float,
    val vertexDeltas: Map<String, FloatArray>
)

/** Grid offsets are stored as XY pairs in row-major order; parentId allows nested organization. */
data class WarpDeformer(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val targetDrawableIds: List<String>,
    val columns: Int,
    val rows: Int,
    val offsets: FloatArray
)

data class EvaluatedDrawable(val source: ModelDrawable, val vertices: FloatArray)

/** Evaluates parameter keyforms and warp grids without modifying the editable source model. */
object ModelEvaluator {
    fun evaluate(model: ModelDocument, parameterValues: Map<String, Float>): List<EvaluatedDrawable> {
        val errors = model.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }

        val vertices = model.drawables.associate { it.id to it.vertices.copyOf() }.toMutableMap()
        val keyformsByParameter = model.keyforms.groupBy { it.parameterId }
        for (parameter in model.parameters) {
            val value = (parameterValues[parameter.id] ?: model.parameterValues[parameter.id]
                ?: parameter.defaultValue).coerceIn(parameter.minimum, parameter.maximum)
            val keyforms = keyformsByParameter[parameter.id].orEmpty().sortedBy { it.value }
            if (keyforms.isEmpty()) continue
            val (left, right, t) = interpolationSegment(keyforms, value)
            for (drawable in model.drawables) {
                val output = vertices.getValue(drawable.id)
                val a = left.vertexDeltas[drawable.id]
                val b = right.vertexDeltas[drawable.id]
                for (i in output.indices) {
                    val da = a?.get(i) ?: 0f
                    val db = b?.get(i) ?: 0f
                    output[i] += da + (db - da) * t
                }
            }
        }

        // Apply parent deformer grids before their children; children therefore operate on the
        // already-deformed geometry. The parent relationship is explicit and deterministic.
        for (deformer in orderedDeformers(model.warpDeformers)) {
            for (drawableId in deformer.targetDrawableIds) {
                val drawable = model.drawables.first { it.id == drawableId }
                applyWarp(vertices.getValue(drawableId), drawable.vertices, deformer)
            }
        }

        return model.drawables
            .sortedBy { it.drawOrder }
            .map { EvaluatedDrawable(it, vertices.getValue(it.id)) }
    }

    private fun interpolationSegment(
        keyforms: List<ModelKeyform>, value: Float
    ): Triple<ModelKeyform, ModelKeyform, Float> {
        if (keyforms.size == 1 || value <= keyforms.first().value) {
            return Triple(keyforms.first(), keyforms.first(), 0f)
        }
        if (value >= keyforms.last().value) {
            return Triple(keyforms.last(), keyforms.last(), 0f)
        }
        val index = keyforms.indexOfFirst { it.value >= value }
        val left = keyforms[index - 1]
        val right = keyforms[index]
        val linear = (value - left.value) / (right.value - left.value)
        val eased = linear * linear * (3f - 2f * linear)
        return Triple(left, right, eased)
    }

    private fun orderedDeformers(deformers: List<WarpDeformer>): List<WarpDeformer> {
        val byId = deformers.associateBy { it.id }
        val result = mutableListOf<WarpDeformer>()
        val visited = mutableSetOf<String>()
        fun visit(deformer: WarpDeformer) {
            if (!visited.add(deformer.id)) return
            deformer.parentId?.let(byId::get)?.let(::visit)
            if (result.none { it.id == deformer.id }) result += deformer
        }
        deformers.forEach(::visit)
        return result
    }

    private fun applyWarp(vertices: FloatArray, baseVertices: FloatArray, deformer: WarpDeformer) {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (i in baseVertices.indices step 3) {
            minX = minOf(minX, baseVertices[i])
            maxX = maxOf(maxX, baseVertices[i])
            minY = minOf(minY, baseVertices[i + 1])
            maxY = maxOf(maxY, baseVertices[i + 1])
        }
        val width = (maxX - minX).takeIf { it > 0f } ?: return
        val height = (maxY - minY).takeIf { it > 0f } ?: return

        for (i in vertices.indices step 3) {
            val gx = (((baseVertices[i] - minX) / width) * deformer.columns)
                .coerceIn(0f, deformer.columns.toFloat())
            val gy = (((baseVertices[i + 1] - minY) / height) * deformer.rows)
                .coerceIn(0f, deformer.rows.toFloat())
            val cellX = minOf(floor(gx).toInt(), deformer.columns - 1)
            val cellY = minOf(floor(gy).toInt(), deformer.rows - 1)
            val tx = gx - cellX
            val ty = gy - cellY
            val p00 = controlOffset(deformer, cellX, cellY)
            val p10 = controlOffset(deformer, cellX + 1, cellY)
            val p01 = controlOffset(deformer, cellX, cellY + 1)
            val p11 = controlOffset(deformer, cellX + 1, cellY + 1)
            val dx = bilerp(p00.first, p10.first, p01.first, p11.first, tx, ty)
            val dy = bilerp(p00.second, p10.second, p01.second, p11.second, tx, ty)
            vertices[i] += dx
            vertices[i + 1] += dy
        }
    }

    private fun controlOffset(deformer: WarpDeformer, x: Int, y: Int): Pair<Float, Float> {
        val index = (y * (deformer.columns + 1) + x) * 2
        return deformer.offsets[index] to deformer.offsets[index + 1]
    }

    private fun bilerp(a: Float, b: Float, c: Float, d: Float, x: Float, y: Float): Float {
        val top = a + (b - a) * x
        val bottom = c + (d - c) * x
        return top + (bottom - top) * y
    }
}

/** JSON codec for the native .ugoki model document. */
object ModelDocumentCodec {
    fun encode(model: ModelDocument): String {
        val errors = model.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        val json = JSONObject()
            .put("format", "ugoki2d-model")
            .put("version", model.version)
            .put("id", model.id)
            .put("name", model.name)
            .put("parts", JSONArray().apply {
                model.parts.forEach { part ->
                    put(JSONObject().put("id", part.id).put("name", part.name)
                        .putNullable("parentId", part.parentId).put("drawOrder", part.drawOrder)
                        .put("visible", part.visible))
                }
            })
            .put("drawables", JSONArray().apply {
                model.drawables.forEach { drawable ->
                    put(JSONObject().put("id", drawable.id).put("name", drawable.name)
                        .putNullable("partId", drawable.partId).put("texture", drawable.texture)
                        .put("vertices", drawable.vertices.toJsonArray())
                        .put("uvs", drawable.uvs.toJsonArray())
                        .put("indices", drawable.indices.toJsonArray())
                        .put("drawOrder", drawable.drawOrder).put("opacity", drawable.opacity)
                        .put("visible", drawable.visible)
                        .put("masks", JSONArray(drawable.maskDrawableIds)))
                }
            })
            .put("parameters", JSONArray().apply {
                model.parameters.forEach { parameter ->
                    put(JSONObject().put("id", parameter.id).put("name", parameter.name)
                        .put("minimum", parameter.minimum).put("maximum", parameter.maximum)
                        .put("default", parameter.defaultValue))
                }
            })
            .put("parameterValues", JSONObject().apply {
                model.parameterValues.forEach { (id, value) -> put(id, value) }
            })
            .put("keyforms", JSONArray().apply {
                model.keyforms.forEach { keyform ->
                    val deltas = JSONObject()
                    keyform.vertexDeltas.forEach { (drawableId, values) ->
                        deltas.put(drawableId, values.toJsonArray())
                    }
                    put(JSONObject().put("parameterId", keyform.parameterId)
                        .put("value", keyform.value).put("vertexDeltas", deltas))
                }
            })
            .put("warpDeformers", JSONArray().apply {
                model.warpDeformers.forEach { deformer ->
                    put(JSONObject().put("id", deformer.id).put("name", deformer.name)
                        .putNullable("parentId", deformer.parentId)
                        .put("targets", JSONArray(deformer.targetDrawableIds))
                        .put("columns", deformer.columns).put("rows", deformer.rows)
                        .put("offsets", deformer.offsets.toJsonArray()))
                }
            })
        return json.toString(2)
    }

    fun decode(source: String): ModelDocument {
        val root = JSONObject(source)
        require(root.optString("format") == "ugoki2d-model") { "Not a Ugoki2D model document" }
        val model = ModelDocument(
            id = root.getString("id"),
            name = root.getString("name"),
            version = root.getInt("version"),
            parts = root.getJSONArray("parts").objects().map { part ->
                ModelPart(part.getString("id"), part.getString("name"), part.stringOrNull("parentId"),
                    part.getInt("drawOrder"), part.getBoolean("visible"))
            },
            drawables = root.getJSONArray("drawables").objects().map { drawable ->
                ModelDrawable(
                    id = drawable.getString("id"), name = drawable.getString("name"),
                    partId = drawable.stringOrNull("partId"), texture = drawable.getString("texture"),
                    vertices = drawable.getJSONArray("vertices").floatArray(),
                    uvs = drawable.getJSONArray("uvs").floatArray(),
                    indices = drawable.getJSONArray("indices").intArray(),
                    drawOrder = drawable.getInt("drawOrder"), opacity = drawable.getDouble("opacity").toFloat(),
                    visible = drawable.getBoolean("visible"),
                    maskDrawableIds = drawable.getJSONArray("masks").strings()
                )
            },
            parameters = root.getJSONArray("parameters").objects().map { parameter ->
                ModelParameter(parameter.getString("id"), parameter.getString("name"),
                    parameter.getDouble("minimum").toFloat(), parameter.getDouble("maximum").toFloat(),
                    parameter.getDouble("default").toFloat())
            },
            parameterValues = root.optJSONObject("parameterValues")?.let { values ->
                values.keys().asSequence().associateWith { values.getDouble(it).toFloat() }
            }.orEmpty(),
            keyforms = root.getJSONArray("keyforms").objects().map { keyform ->
                val deltas = keyform.getJSONObject("vertexDeltas")
                val map = deltas.keys().asSequence().associateWith { deltas.getJSONArray(it).floatArray() }
                ModelKeyform(keyform.getString("parameterId"), keyform.getDouble("value").toFloat(), map)
            },
            warpDeformers = root.getJSONArray("warpDeformers").objects().map { deformer ->
                WarpDeformer(deformer.getString("id"), deformer.getString("name"),
                    deformer.stringOrNull("parentId"), deformer.getJSONArray("targets").strings(),
                    deformer.getInt("columns"), deformer.getInt("rows"),
                    deformer.getJSONArray("offsets").floatArray())
            }
        )
        val errors = model.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        return model
    }

    private fun JSONObject.putNullable(key: String, value: String?): JSONObject =
        put(key, value?.let { it } ?: JSONObject.NULL)

    private fun JSONObject.stringOrNull(key: String): String? =
        if (isNull(key)) null else getString(key)

    private fun FloatArray.toJsonArray() = JSONArray().also { array -> forEach { array.put(it.toDouble()) } }
    private fun IntArray.toJsonArray() = JSONArray().also { array -> forEach { array.put(it) } }
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.floatArray() = FloatArray(length()) { getDouble(it).toFloat() }
    private fun JSONArray.intArray() = IntArray(length()) { getInt(it) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
}
