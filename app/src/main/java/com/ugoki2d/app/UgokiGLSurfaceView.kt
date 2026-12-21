package com.ugoki2d.app

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

class UgokiGLSurfaceView(context: Context) : GLSurfaceView(context) {

    private val renderer: UgokiGLRenderer

    init {
        setEGLContextClientVersion(2)
        renderer = UgokiGLRenderer(context)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x / width
        val y = event.y / height

        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                renderer.onTouch(x, y)
            }
            MotionEvent.ACTION_UP -> {
                renderer.onTouchEnd(x, y)
            }
        }
        return true
    }
}
