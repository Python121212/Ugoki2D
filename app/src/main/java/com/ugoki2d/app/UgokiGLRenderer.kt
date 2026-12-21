package com.ugoki2d.app

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class UgokiGLRenderer(private val context: Context) : GLSurfaceView.Renderer {

    // MVP matrices
    private val mvpMatrix = FloatArray(16)
    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)

    // Shader program
    private var program = 0
    private var positionHandle = 0
    private var texCoordHandle = 0
    private var mvpMatrixHandle = 0
    private var samplerHandle = 0

    // Texture
    private var textureId = -1

    // Mesh grid
    private val gridCols = 10
    private val gridRows = 10
    private lateinit var vertexBuffer: FloatBuffer
    private lateinit var texCoordBuffer: FloatBuffer
    private lateinit var indexBuffer: java.nio.ShortBuffer
    private var indexCount = 0

    // Vertex data (editable)
    private lateinit var vertices: FloatArray
    private lateinit var texCoords: FloatArray

    // Touch interaction
    private var touchX = 0.5f
    private var touchY = 0.5f
    private var isTouching = false

    // Vertex shaders
    private val vertexShaderCode = """
        uniform mat4 uMVPMatrix;
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = uMVPMatrix * aPosition;
            vTexCoord = aTexCoord;
        }
    """.trimIndent()

    private val fragmentShaderCode = """
        precision mediump float;
        uniform sampler2D uTexture;
        varying vec2 vTexCoord;
        void main() {
            gl_FragColor = texture2D(uTexture, vTexCoord);
        }
    """.trimIndent()

    // Color fragment shader (for grid overlay)
    private val gridFragmentShaderCode = """
        precision mediump float;
        uniform vec4 uColor;
        void main() {
            gl_FragColor = uColor;
        }
    """.trimIndent()

    private var gridProgram = 0
    private var gridPositionHandle = 0
    private var gridMvpMatrixHandle = 0
    private var gridColorHandle = 0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.2f, 0.2f, 0.25f, 1.0f)

        // Build shader programs
        program = buildProgram(vertexShaderCode, fragmentShaderCode)
        gridProgram = buildProgram(vertexShaderCode.replace("attribute vec2 aTexCoord;", "").replace("vTexCoord = aTexCoord;", ""), gridFragmentShaderCode)

        // Setup mesh
        buildMesh()

        // Load texture (default placeholder)
        textureId = loadDefaultTexture()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspectRatio = width.toFloat() / height.toFloat()
        Matrix.frustumM(projectionMatrix, 0, -aspectRatio, aspectRatio, -1f, 1f, 3f, 7f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, 3f, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        drawMesh()

        if (isTouching) {
            drawGrid()
        }
    }

    private fun buildMesh() {
        val vertexCount = (gridCols + 1) * (gridRows + 1)
        vertices = FloatArray(vertexCount * 3)
        texCoords = FloatArray(vertexCount * 2)

        var vIdx = 0
        var tIdx = 0
        for (row in 0..gridRows) {
            for (col in 0..gridCols) {
                val x = -1f + (2f * col / gridCols)
                val y = -1f + (2f * row / gridRows)
                vertices[vIdx++] = x
                vertices[vIdx++] = y
                vertices[vIdx++] = 0f

                texCoords[tIdx++] = col.toFloat() / gridCols
                texCoords[tIdx++] = 1f - (row.toFloat() / gridRows)
            }
        }

        // Build index buffer for triangle strip
        val indices = mutableListOf<Short>()
        for (row in 0 until gridRows) {
            for (col in 0..gridCols) {
                val top = (row * (gridCols + 1) + col).toShort()
                val bottom = ((row + 1) * (gridCols + 1) + col).toShort()
                indices.add(top)
                indices.add(bottom)
            }
            // Degenerate triangles for strip continuation
            if (row < gridRows - 1) {
                indices.add(((row + 1) * (gridCols + 1) + gridCols).toShort())
                indices.add(((row + 1) * (gridCols + 1)).toShort())
            }
        }
        indexCount = indices.size

        // Create buffers
        vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        vertexBuffer.put(vertices).position(0)

        texCoordBuffer = ByteBuffer.allocateDirect(texCoords.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        texCoordBuffer.put(texCoords).position(0)

        indexBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
        indexBuffer.put(indices.toShortArray()).position(0)
    }

    private fun drawMesh() {
        GLES20.glUseProgram(program)

        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        texCoordHandle = GLES20.glGetAttribLocation(program, "aTexCoord")
        mvpMatrixHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")
        samplerHandle = GLES20.glGetUniformLocation(program, "uTexture")

        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        GLES20.glEnableVertexAttribArray(texCoordHandle)
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(samplerHandle, 0)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glDrawElements(GLES20.GL_TRIANGLE_STRIP, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer)

        GLES20.glDisableVertexAttribArray(positionHandle)
        GLES20.glDisableVertexAttribArray(texCoordHandle)
    }

    private fun drawGrid() {
        GLES20.glUseProgram(gridProgram)

        gridPositionHandle = GLES20.glGetAttribLocation(gridProgram, "aPosition")
        gridMvpMatrixHandle = GLES20.glGetUniformLocation(gridProgram, "uMVPMatrix")
        gridColorHandle = GLES20.glGetUniformLocation(gridProgram, "uColor")

        GLES20.glEnableVertexAttribArray(gridPositionHandle)
        GLES20.glVertexAttribPointer(gridPositionHandle, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        GLES20.glUniformMatrix4fv(gridMvpMatrixHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(gridColorHandle, 0f, 1f, 0f, 0.5f)

        // Draw wireframe
        val stride = gridCols + 1
        for (row in 0 until gridRows) {
            for (col in 0 until gridCols) {
                val i0 = row * stride + col
                val i1 = i0 + 1
                val i2 = (row + 1) * stride + col
                val i3 = i2 + 1

                drawLine(i0, i1)
                drawLine(i0, i2)
                drawLine(i1, i3)
                drawLine(i2, i3)
            }
        }

        GLES20.glDisableVertexAttribArray(gridPositionHandle)
    }

    private fun drawLine(i0: Int, i1: Int) {
        val lineBuffer = ByteBuffer.allocateDirect(6 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        lineBuffer.put(vertices[i0 * 3])
        lineBuffer.put(vertices[i0 * 3 + 1])
        lineBuffer.put(vertices[i0 * 3 + 2])
        lineBuffer.put(vertices[i1 * 3])
        lineBuffer.put(vertices[i1 * 3 + 1])
        lineBuffer.put(vertices[i1 * 3 + 2])
        lineBuffer.position(0)

        GLES20.glVertexAttribPointer(gridPositionHandle, 3, GLES20.GL_FLOAT, false, 0, lineBuffer)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
    }

    private fun loadDefaultTexture(): Int {
        // Create a checkerboard pattern as default texture
        val size = 256
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val tileSize = size / 8

        val lightPaint = android.graphics.Paint().apply { color = android.graphics.Color.rgb(200, 200, 210) }
        val darkPaint = android.graphics.Paint().apply { color = android.graphics.Color.rgb(160, 160, 170) }

        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val paint = if ((row + col) % 2 == 0) lightPaint else darkPaint
                canvas.drawRect(
                    (col * tileSize).toFloat(), (row * tileSize).toFloat(),
                    ((col + 1) * tileSize).toFloat(), ((row + 1) * tileSize).toFloat(),
                    paint
                )
            }
        }

        // Draw text
        val textPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 32f
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText("Ugoki2D", size / 2f, size / 2f, textPaint)
        val subPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY
            textSize = 18f
            textAlign = android.graphics.Paint.Align.CENTER
        }
        canvas.drawText("Phase 1 - Ready", size / 2f, size / 2f + 30f, subPaint)

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()

        return textures[0]
    }

    fun onTouch(x: Float, y: Float) {
        touchX = x
        touchY = y
        isTouching = true

        // Deform nearest vertex
        val targetX = -1f + 2f * x
        val targetY = 1f - 2f * y
        val radius = 0.3f
        val strength = 0.05f

        for (i in vertices.indices step 3) {
            val dx = vertices[i] - targetX
            val dy = vertices[i + 1] - targetY
            val dist = Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
            if (dist < radius) {
                val factor = strength * (1f - dist / radius)
                vertices[i] += dx * factor
                vertices[i + 1] += dy * factor
            }
        }
        vertexBuffer.put(vertices).position(0)
    }

    fun onTouchEnd(x: Float, y: Float) {
        isTouching = false
    }

    companion object {
        fun loadShader(type: Int, code: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, code)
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

        fun buildProgram(vertexSource: String, fragmentSource: String): Int {
            val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource)
            val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)

            val program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, vertexShader)
            GLES20.glAttachShader(program, fragmentShader)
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
