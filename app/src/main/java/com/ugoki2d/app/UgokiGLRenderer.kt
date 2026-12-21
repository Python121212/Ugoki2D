package com.ugoki2d.app

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class UgokiGLRenderer(private val context: Context) : GLSurfaceView.Renderer {

    // === Matrices ===
    private val mvpMatrix = FloatArray(16)
    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)

    // === Shader programs ===
    private var meshProgram = 0
    private var lineProgram = 0
    private var pointProgram = 0

    // === Texture ===
    private var textureId = -1
    private val textureBitmapLock = Any()
    @Volatile private var pendingBitmap: Bitmap? = null
    private var sourceBitmap: Bitmap? = null

    // === Mesh ===
    private val gridCols = 10
    private val gridRows = 10

    // Vertex positions (x, y, z per vertex) — editable
    private lateinit var vertices: FloatArray
    // Texture coordinates (u, v per vertex) — fixed after creation
    private lateinit var texCoords: FloatArray
    // Triangle indices
    private lateinit var indices: ShortArray

    // Buffers
    private lateinit var vertexBuffer: FloatBuffer
    private lateinit var texCoordBuffer: FloatBuffer
    private lateinit var indexBuffer: ShortBuffer

    // === Vertex editing ===
    private var selectedVertex = -1
    private var editMode = true
    private var gridVisible = true
    private var showMeshBounds = true

    // Vertex displacement clamp
    private val maxDisplacement = 1.5f  // Max distance from original position

    // Previous touch position for drag delta
    private var prevTouchX = 0f
    private var prevTouchY = 0f
    private var isDragging = false

    // Screen dimensions for coordinate conversion
    private var screenWidth = 1
    private var screenHeight = 1

    // === Parameter system ===
    val parameterSystem = ParameterSystem(gridCols, gridRows)
    val keyframeSystem = KeyframeSystem(parameterSystem)
    // Original (undeformed) mesh vertices — base for parameter deformations
    private lateinit var originalVertices: FloatArray
    // Display vertices — computed from originalVertices + parameter deformations
    private lateinit var displayVertices: FloatArray

    // ========================
    // Shader sources
    // ========================

    private val meshVertexShader = """
        uniform mat4 uMVPMatrix;
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = uMVPMatrix * aPosition;
            vTexCoord = aTexCoord;
        }
    """.trimIndent()

    private val meshFragmentShader = """
        precision mediump float;
        uniform sampler2D uTexture;
        varying vec2 vTexCoord;
        void main() {
            gl_FragColor = texture2D(uTexture, vTexCoord);
        }
    """.trimIndent()

    private val lineVertexShader = """
        uniform mat4 uMVPMatrix;
        attribute vec4 aPosition;
        void main() {
            gl_Position = uMVPMatrix * aPosition;
        }
    """.trimIndent()

    private val lineFragmentShader = """
        precision mediump float;
        uniform vec4 uColor;
        void main() {
            gl_FragColor = uColor;
        }
    """.trimIndent()

    private val pointVertexShader = """
        uniform mat4 uMVPMatrix;
        attribute vec4 aPosition;
        attribute vec4 aColor;
        uniform float uPointSize;
        varying vec4 vColor;
        void main() {
            gl_Position = uMVPMatrix * aPosition;
            gl_PointSize = uPointSize;
            vColor = aColor;
        }
    """.trimIndent()

    private val pointFragmentShader = """
        precision mediump float;
        varying vec4 vColor;
        void main() {
            float dist = length(gl_PointCoord - vec2(0.5));
            if (dist > 0.5) discard;
            gl_FragColor = vColor;
        }
    """.trimIndent()

    // ========================
    // Lifecycle
    // ========================

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.12f, 0.12f, 0.18f, 1.0f)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        meshProgram = buildProgram(meshVertexShader, meshFragmentShader)
        lineProgram = buildProgram(lineVertexShader, lineFragmentShader)
        pointProgram = buildProgram(pointVertexShader, pointFragmentShader)

        buildMesh()
        textureId = loadDefaultTexture()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        screenWidth = width
        screenHeight = height
        val aspect = width.toFloat() / height.toFloat()
        Matrix.frustumM(projectionMatrix, 0, -aspect, aspect, -1f, 1f, 3f, 7f)
    }

    override fun onDrawFrame(gl: GL10?) {
        // Atomically take ownership of the queued upload bitmap. The retained source bitmap is
        // separate, so uploaded memory can be released immediately after GL has consumed it.
        val bitmapToUpload = synchronized(textureBitmapLock) {
            pendingBitmap.also { pendingBitmap = null }
        }
        bitmapToUpload?.let { bmp ->
            try {
                if (!bmp.isRecycled) {
                    if (textureId > 0) GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
                    textureId = uploadTexture(bmp)
                }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, 3f, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        // Update keyframe animation
        keyframeSystem.update()

        // Compute display vertices
        if (editMode) {
            // Edit mode: show user-edited vertices directly
            displayVertices = vertices.copyOf()
        } else {
            // Param mode: apply parameter deformations to original vertices
            displayVertices = parameterSystem.applyDeformations(originalVertices)
            // Update the vertex buffer for rendering
            vertexBuffer = allocateFloatBuffer(displayVertices)
        }

        // 1. Draw mesh boundary (original mesh area)
        if (editMode && showMeshBounds) {
            drawMeshBounds()
        }

        // 2. Draw textured mesh
        drawMesh()

        // 3. Draw grid wireframe
        if (gridVisible || editMode) {
            drawWireframe()
        }

        // 4. Draw vertex points with selection highlight
        if (editMode) {
            drawVertexPoints()
            drawSelectedVertexInfo()
        }
    }

    // ========================
    // Mesh construction
    // ========================

    private fun buildMesh() {
        val cols = gridCols
        val rows = gridRows
        val stride = cols + 1
        val vertexCount = stride * (rows + 1)

        vertices = FloatArray(vertexCount * 3)
        texCoords = FloatArray(vertexCount * 2)

        // Generate grid vertices
        var vi = 0
        var ti = 0
        for (row in 0..rows) {
            for (col in 0..cols) {
                val x = -1f + (2f * col / cols)
                val y = -1f + (2f * row / rows)
                vertices[vi++] = x
                vertices[vi++] = y
                vertices[vi++] = 0f

                texCoords[ti++] = col.toFloat() / cols
                texCoords[ti++] = 1f - (row.toFloat() / rows)
            }
        }

        // Generate triangle indices (2 triangles per quad cell)
        val indexList = mutableListOf<Short>()
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val topLeft = (row * stride + col).toShort()
                val topRight = (row * stride + col + 1).toShort()
                val bottomLeft = ((row + 1) * stride + col).toShort()
                val bottomRight = ((row + 1) * stride + col + 1).toShort()

                // Triangle 1: top-left, bottom-left, top-right
                indexList.add(topLeft)
                indexList.add(bottomLeft)
                indexList.add(topRight)

                // Triangle 2: top-right, bottom-left, bottom-right
                indexList.add(topRight)
                indexList.add(bottomLeft)
                indexList.add(bottomRight)
            }
        }
        indices = indexList.toShortArray()

        // Store original vertices for parameter deformation
        originalVertices = vertices.copyOf()
        displayVertices = vertices.copyOf()

        // Create GL buffers
        vertexBuffer = allocateFloatBuffer(vertices)
        texCoordBuffer = allocateFloatBuffer(texCoords)
        indexBuffer = allocateShortBuffer(indices)
    }

    // ========================
    // Drawing
    // ========================

    private fun drawMesh() {
        GLES20.glUseProgram(meshProgram)

        val posLoc = GLES20.glGetAttribLocation(meshProgram, "aPosition")
        val texLoc = GLES20.glGetAttribLocation(meshProgram, "aTexCoord")
        val mvpLoc = GLES20.glGetUniformLocation(meshProgram, "uMVPMatrix")
        val samplerLoc = GLES20.glGetUniformLocation(meshProgram, "uTexture")

        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvpMatrix, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(samplerLoc, 0)

        GLES20.glDrawElements(
            GLES20.GL_TRIANGLES, indices.size, GLES20.GL_UNSIGNED_SHORT, indexBuffer
        )

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
    }

    private fun drawWireframe() {
        GLES20.glUseProgram(lineProgram)

        val posLoc = GLES20.glGetAttribLocation(lineProgram, "aPosition")
        val mvpLoc = GLES20.glGetUniformLocation(lineProgram, "uMVPMatrix")
        val colorLoc = GLES20.glGetUniformLocation(lineProgram, "uColor")

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(colorLoc, 0.3f, 0.8f, 0.4f, 0.4f)

        GLES20.glEnableVertexAttribArray(posLoc)

        val stride = gridCols + 1
        for (row in 0..gridRows) {
            for (col in 0..gridCols) {
                val i = row * stride + col

                // Horizontal line (right)
                if (col < gridCols) {
                    drawSegment(posLoc, i, i + 1)
                }
                // Vertical line (up)
                if (row < gridRows) {
                    drawSegment(posLoc, i, i + stride)
                }
            }
        }

        GLES20.glDisableVertexAttribArray(posLoc)
    }

    private fun drawSegment(posLoc: Int, i0: Int, i1: Int) {
        val v = displayVertices
        val buf = allocateFloatBuffer(floatArrayOf(
            v[i0 * 3], v[i0 * 3 + 1], v[i0 * 3 + 2],
            v[i1 * 3], v[i1 * 3 + 1], v[i1 * 3 + 2]
        ))
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, buf)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
    }

    private fun drawVertexPoints() {
        GLES20.glUseProgram(pointProgram)

        val posLoc = GLES20.glGetAttribLocation(pointProgram, "aPosition")
        val colorLoc = GLES20.glGetAttribLocation(pointProgram, "aColor")
        val mvpLoc = GLES20.glGetUniformLocation(pointProgram, "uMVPMatrix")
        val sizeLoc = GLES20.glGetUniformLocation(pointProgram, "uPointSize")

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvpMatrix, 0)

        // Point size: larger for better visibility
        val basePtSize = 8f
        val selectedPtSize = 20f
        // Use the base size; selected vertex gets drawn with the crosshair overlay
        GLES20.glUniform1f(sizeLoc, basePtSize)

        val vertexCount = vertices.size / 3
        val colors = FloatArray(vertexCount * 4)

        for (i in 0 until vertexCount) {
            val ci = i * 4
            if (i == selectedVertex) {
                // Selected: bright yellow
                colors[ci] = 1.0f
                colors[ci + 1] = 0.9f
                colors[ci + 2] = 0.0f
                colors[ci + 3] = 1.0f
            } else {
                // Normal: cyan
                colors[ci] = 0.0f
                colors[ci + 1] = 0.85f
                colors[ci + 2] = 0.85f
                colors[ci + 3] = 0.9f
            }
        }

        val posBuf = allocateFloatBuffer(displayVertices)
        val colorBuf = allocateFloatBuffer(colors)

        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, posBuf)

        GLES20.glEnableVertexAttribArray(colorLoc)
        GLES20.glVertexAttribPointer(colorLoc, 4, GLES20.GL_FLOAT, false, 0, colorBuf)

        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, vertexCount)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(colorLoc)
    }

    // ========================
    // Mesh bounds & selection display
    // ========================

    private fun drawMeshBounds() {
        GLES20.glUseProgram(lineProgram)
        val posLoc = GLES20.glGetAttribLocation(lineProgram, "aPosition")
        val mvpLoc = GLES20.glGetUniformLocation(lineProgram, "uMVPMatrix")
        val colorLoc = GLES20.glGetUniformLocation(lineProgram, "uColor")

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvpMatrix, 0)
        // Orange boundary color
        GLES20.glUniform4f(colorLoc, 1.0f, 0.6f, 0.2f, 0.5f)

        GLES20.glEnableVertexAttribArray(posLoc)

        // Draw boundary from original vertices corners
        val stride = gridCols + 1
        val corners = intArrayOf(
            0,                              // top-left
            gridCols,                       // top-right
            gridRows * stride + gridCols,   // bottom-right
            gridRows * stride               // bottom-left
        )

        for (i in 0 until 4) {
            val c0 = corners[i]
            val c1 = corners[(i + 1) % 4]
            val buf = allocateFloatBuffer(floatArrayOf(
                originalVertices[c0 * 3], originalVertices[c0 * 3 + 1], originalVertices[c0 * 3 + 2],
                originalVertices[c1 * 3], originalVertices[c1 * 3 + 1], originalVertices[c1 * 3 + 2]
            ))
            GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, buf)
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
        }

        GLES20.glDisableVertexAttribArray(posLoc)
    }

    /**
     * Returns info about the currently selected vertex for UI display.
     * Returns: (index, x, y) or null if nothing selected.
     */
    fun getSelectedVertexInfo(): Triple<Int, Float, Float>? {
        if (selectedVertex < 0) return null
        val i = selectedVertex * 3
        return Triple(selectedVertex, vertices[i], vertices[i + 1])
    }

    private fun drawSelectedVertexInfo() {
        if (selectedVertex < 0) return

        // Draw a crosshair around the selected vertex
        GLES20.glUseProgram(lineProgram)
        val posLoc = GLES20.glGetAttribLocation(lineProgram, "aPosition")
        val mvpLoc = GLES20.glGetUniformLocation(lineProgram, "uMVPMatrix")
        val colorLoc = GLES20.glGetUniformLocation(lineProgram, "uColor")

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(colorLoc, 1.0f, 1.0f, 0.0f, 0.8f)

        GLES20.glEnableVertexAttribArray(posLoc)

        val i = selectedVertex * 3
        val x = vertices[i]
        val y = vertices[i + 1]
        val z = vertices[i + 2]
        val size = 0.08f

        // Horizontal line
        val hBuf = allocateFloatBuffer(floatArrayOf(x - size, y, z, x + size, y, z))
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, hBuf)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)

        // Vertical line
        val vBuf = allocateFloatBuffer(floatArrayOf(x, y - size, z, x, y + size, z))
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, vBuf)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)

        // Circle (approximation)
        val segments = 16
        val circleBuf = FloatArray(segments * 2 * 3)
        val radius = 0.06f
        for (s in 0 until segments) {
            val a0 = (s.toFloat() / segments) * Math.PI * 2
            val a1 = ((s + 1).toFloat() / segments) * Math.PI * 2
            circleBuf[s * 6] = x + (Math.cos(a0) * radius).toFloat()
            circleBuf[s * 6 + 1] = y + (Math.sin(a0) * radius).toFloat()
            circleBuf[s * 6 + 2] = z
            circleBuf[s * 6 + 3] = x + (Math.cos(a1) * radius).toFloat()
            circleBuf[s * 6 + 4] = y + (Math.sin(a1) * radius).toFloat()
            circleBuf[s * 6 + 5] = z
        }
        val cBuf = allocateFloatBuffer(circleBuf)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, cBuf)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, segments * 2)

        GLES20.glDisableVertexAttribArray(posLoc)
    }

    // ========================
    // Texture loading
    // ========================

    private fun loadDefaultTexture(): Int {
        val size = 512
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)

        // Checkerboard
        val tileSize = size / 8
        val light = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(210, 210, 220)
        }
        val dark = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(170, 170, 185)
        }
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val p = if ((r + c) % 2 == 0) light else dark
                canvas.drawRect(
                    (c * tileSize).toFloat(), (r * tileSize).toFloat(),
                    ((c + 1) * tileSize).toFloat(), ((r + 1) * tileSize).toFloat(), p
                )
            }
        }

        // Center text
        val titlePaint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 48f
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
        canvas.drawText("Ugoki2D", size / 2f, size / 2f - 10f, titlePaint)

        val subPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(180, 180, 200)
            textSize = 24f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
        canvas.drawText("画像を選択してください", size / 2f, size / 2f + 30f, subPaint)

        val id = uploadTexture(bitmap)
        synchronized(textureBitmapLock) {
            sourceBitmap?.recycle()
            sourceBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        bitmap.recycle()
        return id
    }

    private fun uploadTexture(bitmap: Bitmap): Int {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        return textures[0]
    }

    /** Called from UI thread — retains the source image and queues a separate GL upload copy. */
    fun loadBitmapAsTexture(bitmap: Bitmap) {
        val sourceCopy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val uploadCopy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        synchronized(textureBitmapLock) {
            sourceBitmap?.recycle()
            sourceBitmap = sourceCopy
            pendingBitmap?.let { if (!it.isRecycled) it.recycle() }
            pendingBitmap = uploadCopy
        }
    }

    // ========================
    // Touch interaction
    // ========================

    /**
     * Called from GLSurfaceView.onTouchEvent
     * @param screenX raw screen X
     * @param screenY raw screen Y
     * @param action MotionEvent action
     */
    fun onTouch(screenX: Float, screenY: Float, action: Int) {
        // Convert screen coords to world coords (inverse projection)
        val aspect = if (screenHeight > 0) screenWidth.toFloat() / screenHeight.toFloat() else 1f
        val worldX = aspect * (2f * screenX / screenWidth - 1f)
        val worldY = 1f - 2f * screenY / screenHeight

        when (action) {
            android.view.MotionEvent.ACTION_DOWN -> {
                prevTouchX = worldX
                prevTouchY = worldY

                if (editMode) {
                    // Lock selection on touch down — fixed until ACTION_UP
                    selectedVertex = findNearestVertex(worldX, worldY)
                    isDragging = selectedVertex >= 0
                }
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (isDragging && selectedVertex >= 0) {
                    val dx = worldX - prevTouchX
                    val dy = worldY - prevTouchY

                    // Apply delta
                    var newX = vertices[selectedVertex * 3] + dx
                    var newY = vertices[selectedVertex * 3 + 1] + dy

                    // Clamp displacement from original position
                    val origX = originalVertices[selectedVertex * 3]
                    val origY = originalVertices[selectedVertex * 3 + 1]
                    val dispX = newX - origX
                    val dispY = newY - origY
                    val dispLen = Math.sqrt((dispX * dispX + dispY * dispY).toDouble()).toFloat()
                    if (dispLen > maxDisplacement) {
                        val scale = maxDisplacement / dispLen
                        newX = origX + dispX * scale
                        newY = origY + dispY * scale
                    }

                    vertices[selectedVertex * 3] = newX
                    vertices[selectedVertex * 3 + 1] = newY

                    vertexBuffer = allocateFloatBuffer(vertices)
                }
                prevTouchX = worldX
                prevTouchY = worldY
            }
            android.view.MotionEvent.ACTION_UP -> {
                isDragging = false
                // Keep selection visible (don't clear selectedVertex)
            }
        }
    }

    /**
     * Find nearest vertex using screen-space-adaptive hit radius.
     * Selection index is locked once found (not changed during drag).
     */
    private fun findNearestVertex(worldX: Float, worldY: Float): Int {
        val vertexCount = vertices.size / 3
        // Adaptive hit radius: ~15% of the smaller screen dimension in world units
        val hitRadius = if (screenWidth > 0 && screenHeight > 0) {
            val aspect = screenWidth.toFloat() / screenHeight.toFloat()
            (2f * aspect / (screenWidth / dpToPx(40).coerceAtLeast(1))).coerceIn(0.08f, 0.25f)
        } else 0.15f
        val hitRadiusSq = hitRadius * hitRadius

        var nearest = -1
        var minDist = hitRadiusSq

        for (i in 0 until vertexCount) {
            val dx = vertices[i * 3] - worldX
            val dy = vertices[i * 3 + 1] - worldY
            val distSq = dx * dx + dy * dy
            if (distSq < minDist) {
                minDist = distSq
                nearest = i
            }
        }
        return nearest
    }

    private fun dpToPx(dp: Int): Int {
        val density = context.resources.displayMetrics.density
        return (dp * density).toInt()
    }

    /**
     * Reset all vertex positions back to original.
     */
    fun resetMesh() {
        originalVertices.copyInto(vertices)
        vertexBuffer = allocateFloatBuffer(vertices)
        selectedVertex = -1
        isDragging = false
    }

    // ========================
    // State toggles
    // ========================

    fun setEditMode(on: Boolean) {
        editMode = on
        if (!on) {
            selectedVertex = -1
            isDragging = false
        }
    }

    fun setGridVisible(on: Boolean) {
        gridVisible = on
    }

    // ========================
    // Project system access
    // ========================

    fun getGridCols(): Int = gridCols
    fun getGridRows(): Int = gridRows

    fun getTextureCoordinates(): FloatArray = texCoords.copyOf()

    fun getTriangleIndices(): IntArray = IntArray(indices.size) { indices[it].toInt() and 0xFFFF }

    fun getVertices(): FloatArray = vertices.copyOf()

    fun setVertices(newVertices: FloatArray) {
        if (newVertices.size == vertices.size) {
            newVertices.copyInto(vertices)
            originalVertices = vertices.copyOf()
            vertexBuffer = allocateFloatBuffer(vertices)
        }
    }

    fun getOriginalVertices(): FloatArray = originalVertices.copyOf()

    fun setOriginalVertices(newVertices: FloatArray) {
        if (newVertices.size == originalVertices.size) {
            newVertices.copyInto(originalVertices)
        }
    }

    fun getTextureBitmap(): Bitmap? = synchronized(textureBitmapLock) {
        sourceBitmap?.takeUnless { it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, false)
    }

    // ========================
    // Utilities
    // ========================

    private fun allocateFloatBuffer(data: FloatArray): FloatBuffer {
        return ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
    }

    private fun allocateShortBuffer(data: ShortArray): ShortBuffer {
        return ByteBuffer.allocateDirect(data.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .apply {
                put(data)
                position(0)
            }
    }

    companion object {
        fun loadShader(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)

            val compiled = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
            if (compiled[0] == 0) {
                val log = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                throw RuntimeException("Shader compile error: $log")
            }
            return shader
        }

        fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
            val vs = loadShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
            val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)

            val program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, vs)
            GLES20.glAttachShader(program, fs)
            GLES20.glLinkProgram(program)

            val linked = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
            if (linked[0] == 0) {
                val log = GLES20.glGetProgramInfoLog(program)
                GLES20.glDeleteProgram(program)
                throw RuntimeException("Program link error: $log")
            }
            return program
        }
    }
}
