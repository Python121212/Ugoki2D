package com.ugoki2d.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var glSurfaceView: UgokiGLSurfaceView
    private var renderer: UgokiGLRenderer? = null

    companion object {
        private const val REQUEST_IMAGE_PICK = 1001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val rootLayout = FrameLayout(this)

        // OpenGL surface
        glSurfaceView = UgokiGLSurfaceView(this)
        renderer = glSurfaceView.getRenderer() as? UgokiGLRenderer
        rootLayout.addView(glSurfaceView)

        // Overlay UI
        rootLayout.addView(createOverlayUI())

        setContentView(rootLayout)
    }

    private fun createOverlayUI(): View {
        val overlay = FrameLayout(this)
        val dp = { v: Int -> dpToPx(v) }

        // === Bottom-right buttons ===
        val fabContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(20), dp(20))
        }

        // Image picker FAB
        val btnImage = createRoundButton("📷 画像", Color.argb(230, 3, 218, 197)) {
            openImagePicker()
        }
        fabContainer.addView(btnImage)
        fabContainer.addView(spacer(dp(10)))

        // Edit toggle
        val btnEdit = createToggleButton("✏️ 編集", true) { on ->
            renderer?.setEditMode(on)
        }
        fabContainer.addView(btnEdit)
        fabContainer.addView(spacer(dp(10)))

        // Grid toggle
        val btnGrid = createToggleButton("📐 グリッド", true) { on ->
            renderer?.setGridVisible(on)
        }
        fabContainer.addView(btnGrid)

        fabContainer.addView(
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.BOTTOM or Gravity.END }
        )
        val fabLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.END }
        overlay.addView(fabContainer, fabLp)

        // === Top-left: Title ===
        val title = TextView(this).apply {
            text = "Ugoki2D  Phase 2"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.argb(160, 26, 26, 46))
            }
        }
        overlay.addView(title, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.TOP or Gravity.START; setMargins(dp(16), dp(12), 0, 0) })

        // === Top-right: Hint ===
        val hint = TextView(this).apply {
            text = "頂点をタップ→ドラッグで変形"
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        overlay.addView(hint, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.TOP or Gravity.END; setMargins(0, dp(12), dp(16), 0) })

        return overlay
    }

    private fun createRoundButton(label: String, color: Int, onClick: () -> Unit): View {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(20), dpToPx(12), dpToPx(20), dpToPx(12))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(24).toFloat()
                setColor(color)
            }
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        }
    }

    private fun createToggleButton(label: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val activeColor = Color.argb(230, 98, 0, 238)
        val inactiveColor = Color.argb(180, 60, 60, 80)

        return TextView(this).apply {
            var isChecked = initial
            text = "$label  ${if (isChecked) "ON" else "OFF"}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dpToPx(18), dpToPx(10), dpToPx(18), dpToPx(10))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(20).toFloat()
                setColor(if (isChecked) activeColor else inactiveColor)
            }
            gravity = Gravity.CENTER

            setOnClickListener {
                isChecked = !isChecked
                text = "$label  ${if (isChecked) "ON" else "OFF"}"
                background = GradientDrawable().apply {
                    cornerRadius = dpToPx(20).toFloat()
                    setColor(if (isChecked) activeColor else inactiveColor)
                }
                onChange(isChecked)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        }
    }

    private fun spacer(height: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, height)
        }
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics
        ).toInt()
    }

    private fun openImagePicker() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Intent(Intent.ACTION_PICK_IMAGES).apply { type = "image/*" }
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
        }
        startActivityForResult(intent, REQUEST_IMAGE_PICK)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_IMAGE_PICK && resultCode == RESULT_OK) {
            data?.data?.let { uri -> loadImageFromUri(uri) }
        }
    }

    private fun loadImageFromUri(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { stream ->
                val bitmap = android.graphics.BitmapFactory.decodeStream(stream)
                if (bitmap != null) {
                    renderer?.loadBitmapAsTexture(bitmap)
                    bitmap.recycle()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onResume() {
        super.onResume()
        glSurfaceView.onResume()
    }

    override fun onPause() {
        super.onPause()
        glSurfaceView.onPause()
    }
}
