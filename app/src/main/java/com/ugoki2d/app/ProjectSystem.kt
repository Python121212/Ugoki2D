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
                val texFile = File(dir, TEXTURE_FILE)
                FileOutputStream(texFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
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
            if (!projFile.exists()) return false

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
     * Check if a saved project exists.
     */
    fun hasProject(context: Context): Boolean {
        val dir = File(context.filesDir, "project")
        return File(dir, PROJECT_FILE).exists()
    }
}
