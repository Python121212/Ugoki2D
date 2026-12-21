package com.ugoki2d.app

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

class UgokiGLSurfaceView(context: Context) : GLSurfaceView(context) {

    private val ugokiRenderer: UgokiGLRenderer

    init {
        setEGLContextClientVersion(2)
        ugokiRenderer = UgokiGLRenderer(context)
        setRenderer(ugokiRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun getUgokiRenderer(): UgokiGLRenderer = ugokiRenderer

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Pass raw screen coordinates and action to renderer
        ugokiRenderer.onTouch(event.x, event.y, event.action)
        return true
    }
}
