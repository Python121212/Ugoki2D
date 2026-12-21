package com.ugoki2d.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Project save/load system for Ugoki2D.
 * Saves mesh, parameters, keyframes, and texture to JSON + image files.
 */
class ProjectSystem {

    companion object {
        private const val PROJECT_VERSION = 1
        private const val PROJECT_FILE = "project.ugoki"
        private const val MODEL_FILE = "model.ugoki"
        private const val TEXTURE_FILE = "texture.png"
    }

    /**
     * Save the current project state.
     */
    fun save(context: Context, renderer: UgokiGLRenderer): Boolean {
        return try {
            val dir = File(context.filesDir, "project")
            dir.mkdirs()

            // Save texture
            renderer.getTextureBitmap()?.let { bitmap ->
                try {
                    val texFile = File(dir, TEXTURE_FILE)
                    FileOutputStream(texFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                } finally {
                    bitmap.recycle()
                }
            }

            // Build project JSON
            val json = JSONObject().apply {
                put("version", PROJECT_VERSION)
                put("gridCols", renderer.getGridCols())
                put("gridRows", renderer.getGridRows())

                // Mesh vertices
                val verts = JSONArray()
                val vertices = renderer.getVertices()
                for (v in vertices) {
                    verts.put(v.toDouble())
                }
                put("vertices", verts)

                // Original vertices
                val origVerts = JSONArray()
                val origVertices = renderer.getOriginalVertices()
                for (v in origVertices) {
                    origVerts.put(v.toDouble())
                }
                put("originalVertices", origVerts)

                // Parameters
                val params = JSONArray()
                for (param in renderer.parameterSystem.parameters) {
                    params.put(JSONObject().apply {
                        put("id", param.id)
                        put("value", param.currentValue.toDouble())
                    })
                }
                put("parameters", params)

                // Keyframes
                val keyframes = JSONArray()
                for (param in renderer.parameterSystem.parameters) {
                    for (kf in renderer.keyframeSystem.getKeyframes(param.id)) {
                        keyframes.put(JSONObject().apply {
                            put("paramId", param.id)
                            put("time", kf.time.toDouble())
                            put("value", kf.value.toDouble())
                        })
                    }
                }
                put("keyframes", keyframes)
                put("duration", renderer.keyframeSystem.totalDuration.toDouble())
            }

            // Write JSON
            val projFile = File(dir, PROJECT_FILE)
            projFile.writeText(json.toString(2))

            // Keep a versioned native model document alongside the legacy project snapshot.
            // This is the new foundation for parts, multiple drawables, masks and deformers.
            val model = createNativeDocument(renderer)
            File(dir, MODEL_FILE).writeText(ModelDocumentCodec.encode(model))

            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Load a saved project.
     */
    fun load(context: Context, renderer: UgokiGLRenderer): Boolean {
        return try {
            val dir = File(context.filesDir, "project")
            val projFile = File(dir, PROJECT_FILE)
            if (!projFile.exists()) {
                val model = loadNativeModelDocument(context) ?: return false
                // The current renderer supports a single drawable. Never silently flatten a
                // multi-drawable document; that will become available with the scene renderer.
                if (model.drawables.size != 1) return false
                val textureFile = File(dir, TEXTURE_FILE)
                if (textureFile.exists()) {
                    BitmapFactory.decodeFile(textureFile.absolutePath)?.let { bitmap ->
                        renderer.loadBitmapAsTexture(bitmap)
                        bitmap.recycle()
                    }
                }
                renderer.setVertices(model.drawables.single().vertices)
                renderer.setOriginalVertices(model.drawables.single().vertices)
                model.parameterValues.forEach { (id, value) ->
                    renderer.parameterSystem.parameters.find { it.id == id }?.currentValue = value
                }
                return true
            }

            val json = JSONObject(projFile.readText())

            // Load texture
            val texFile = File(dir, TEXTURE_FILE)
            if (texFile.exists()) {
                val bitmap = BitmapFactory.decodeFile(texFile.absolutePath)
                if (bitmap != null) {
                    renderer.loadBitmapAsTexture(bitmap)
                    bitmap.recycle()
                }
            }

            // Load mesh vertices
            val verts = json.getJSONArray("vertices")
            val vertices = FloatArray(verts.length())
            for (i in 0 until verts.length()) {
                vertices[i] = verts.getDouble(i).toFloat()
            }
            renderer.setVertices(vertices)

            // Load original vertices
            val origVerts = json.getJSONArray("originalVertices")
            val origVertices = FloatArray(origVerts.length())
            for (i in 0 until origVerts.length()) {
                origVertices[i] = origVerts.getDouble(i).toFloat()
            }
            renderer.setOriginalVertices(origVertices)

            // Load parameters
            val params = json.getJSONArray("parameters")
            for (i in 0 until params.length()) {
                val pObj = params.getJSONObject(i)
                val id = pObj.getString("id")
                val value = pObj.getDouble("value").toFloat()
                renderer.parameterSystem.parameters.find { it.id == id }?.currentValue = value
            }

            // Load keyframes
            renderer.keyframeSystem.clearAll()
            val keyframes = json.getJSONArray("keyframes")
            for (i in 0 until keyframes.length()) {
                val kf = keyframes.getJSONObject(i)
                renderer.keyframeSystem.addKeyframe(
                    kf.getString("paramId"),
                    kf.getDouble("time").toFloat(),
                    kf.getDouble("value").toFloat()
                )
            }

            if (json.has("duration")) {
                renderer.keyframeSystem.totalDuration = json.getDouble("duration").toFloat()
            }

            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Export animation as JSON (for external use).
     */
    fun exportAnimation(context: Context, renderer: UgokiGLRenderer): String? {
        return try {
            val json = JSONObject().apply {
                put("format", "ugoki2d-animation")
                put("version", PROJECT_VERSION)
                put("duration", renderer.keyframeSystem.totalDuration.toDouble())

                val tracks = JSONArray()
                for (param in renderer.parameterSystem.parameters) {
                    val kfs = renderer.keyframeSystem.getKeyframes(param.id)
                    if (kfs.isNotEmpty()) {
                        tracks.put(JSONObject().apply {
                            put("name", param.name)
                            put("paramId", param.id)
                            put("min", param.minValue.toDouble())
                            put("max", param.maxValue.toDouble())
                            val frames = JSONArray()
                            for (kf in kfs) {
                                frames.put(JSONObject().apply {
                                    put("t", kf.time.toDouble())
                                    put("v", kf.value.toDouble())
                                })
                            }
                            put("keyframes", frames)
                        })
                    }
                }
                put("tracks", tracks)
            }

            val exportDir = File(context.getExternalFilesDir(null), "export")
            exportDir.mkdirs()
            val file = File(exportDir, "animation.ugoki")
            file.writeText(json.toString(2))
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Read the versioned native model snapshot. The current GL editor still renders a single
     * drawable, but this document can represent a full part/drawable hierarchy.
     */
    fun loadNativeModelDocument(context: Context): ModelDocument? {
        return try {
            val modelFile = File(File(context.filesDir, "project"), MODEL_FILE)
            if (!modelFile.exists()) return null
            ModelDocumentCodec.decode(modelFile.readText())
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /** Save an independently-created model document in the app's project directory. */
    fun saveNativeModelDocument(context: Context, model: ModelDocument): Boolean {
        return try {
            val dir = File(context.filesDir, "project")
            if (!dir.exists() && !dir.mkdirs()) return false
            File(dir, MODEL_FILE).writeText(ModelDocumentCodec.encode(model))
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun createNativeDocument(renderer: UgokiGLRenderer): ModelDocument {
        val parameterDefinitions = renderer.parameterSystem.parameters.map { parameter ->
            ModelParameter(
                id = parameter.id,
                name = parameter.name,
                minimum = parameter.minValue,
                maximum = parameter.maxValue,
                defaultValue = parameter.defaultValue
            )
        }
        val currentValues = renderer.parameterSystem.parameters.associate { parameter ->
            parameter.id to parameter.currentValue
        }
        return ModelDocument(
            id = "ugoki2d_model",
            name = "Ugoki2D Model",
            parts = listOf(ModelPart(id = "root", name = "Root")),
            drawables = listOf(
                ModelDrawable(
                    id = "artmesh_0",
                    name = "ArtMesh 0",
                    partId = "root",
                    texture = TEXTURE_FILE,
                    vertices = renderer.getVertices(),
                    uvs = renderer.getTextureCoordinates(),
                    indices = renderer.getTriangleIndices()
                )
            ),
            parameters = parameterDefinitions,
            parameterValues = currentValues
        )
    }

    /** Check if a saved project exists in either the legacy or native format. */
    fun hasProject(context: Context): Boolean {
        val dir = File(context.filesDir, "project")
        return File(dir, PROJECT_FILE).exists() || File(dir, MODEL_FILE).exists()
    }
}
