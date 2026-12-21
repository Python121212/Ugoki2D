package com.ugoki2d.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var glSurfaceView: UgokiGLSurfaceView
    private lateinit var renderer: UgokiGLRenderer

    // UI elements
    private lateinit var paramPanel: LinearLayout
    private lateinit var editButtons: LinearLayout
    private var isParamMode = false

    companion object {
        private const val REQUEST_IMAGE_PICK = 1001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val rootLayout = FrameLayout(this)

        // OpenGL surface
        glSurfaceView = UgokiGLSurfaceView(this)
        renderer = glSurfaceView.getUgokiRenderer()
        rootLayout.addView(glSurfaceView)

        // Overlay UI
        rootLayout.addView(createOverlayUI())

        setContentView(rootLayout)
    }

    private fun createOverlayUI(): View {
        val overlay = FrameLayout(this)
        val dp = { v: Int -> dpToPx(v) }

        // === Top bar ===
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.argb(200, 26, 26, 46))
            }
        }

        val title = TextView(this).apply {
            text = "Ugoki2D  Phase 3"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        topBar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // Mode switcher: Edit / Param
        val btnMode = TextView(this).apply {
            text = "EDIT"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(6), dp(16), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(230, 98, 0, 238))
            }
            gravity = Gravity.CENTER
            setOnClickListener {
                isParamMode = !isParamMode
                if (isParamMode) {
                    text = "PARAM"
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(Color.argb(230, 3, 218, 197))
                    }
                    renderer.setEditMode(false)
                    paramPanel.visibility = View.VISIBLE
                    editButtons.visibility = View.GONE
                } else {
                    text = "EDIT"
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(Color.argb(230, 98, 0, 238))
                    }
                    renderer.setEditMode(true)
                    paramPanel.visibility = View.GONE
                    editButtons.visibility = View.VISIBLE
                }
            }
        }
        topBar.addView(btnMode)

        overlay.addView(topBar, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(12), dp(8), dp(12), 0) })

        // === Bottom-left: Param sliders panel ===
        paramPanel = createParamPanel()
        paramPanel.visibility = View.GONE
        val paramLp = FrameLayout.LayoutParams(
            dp(280),
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            setMargins(dp(12), 0, 0, dp(12))
        }
        // Limit max height
        paramLp.height = dp(350)
        overlay.addView(paramPanel, paramLp)

        // === Bottom-right: Edit mode buttons ===
        editButtons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(16), dp(16))
        }

        val btnImage = createRoundButton("Image", Color.argb(230, 3, 218, 197)) {
            openImagePicker()
        }
        editButtons.addView(btnImage)
        editButtons.addView(spacer(dp(8)))

        val btnEdit = createToggleButton("Edit", true) { on ->
            renderer.setEditMode(on)
        }
        editButtons.addView(btnEdit)
        editButtons.addView(spacer(dp(8)))

        val btnGrid = createToggleButton("Grid", true) { on ->
            renderer.setGridVisible(on)
        }
        editButtons.addView(btnGrid)

        overlay.addView(editButtons, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.END })

        return overlay
    }

    private fun createParamPanel(): LinearLayout {
        val dp = { v: Int -> dpToPx(v) }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.argb(220, 20, 20, 40))
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        val headerText = TextView(this).apply {
            text = "Parameters"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }
        header.addView(headerText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val btnReset = TextView(this).apply {
            text = "Reset"
            setTextColor(Color.argb(200, 255, 180, 180))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.argb(100, 255, 50, 50))
            }
            setOnClickListener {
                renderer.parameterSystem.resetAll()
                updateAllSliders()
            }
        }
        header.addView(btnReset)
        container.addView(header)

        // Scrollable parameter list
        val scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
        }

        val paramList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Create a slider for each parameter
        for (param in renderer.parameterSystem.parameters) {
            val row = createParamSlider(param)
            paramList.addView(row)
        }

        scrollView.addView(paramList)
        container.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0, 1f
        ))

        return container
    }

    // Store seekbars for reset functionality
    private val seekBars = mutableMapOf<String, SeekBar>()
    private val valueLabels = mutableMapOf<String, TextView>()

    private fun createParamSlider(param: UgokiParameter): View {
        val dp = { v: Int -> dpToPx(v) }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(2))
        }

        // Label + value row
        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val label = TextView(this).apply {
            text = param.name
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        labelRow.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val valueText = TextView(this).apply {
            text = formatValue(param.currentValue, param.minValue, param.maxValue)
            setTextColor(Color.argb(180, 180, 220, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.END
        }
        valueLabels[param.id] = valueText
        labelRow.addView(valueText)

        row.addView(labelRow)

        // SeekBar
        val seekBar = SeekBar(this).apply {
            max = 1000
            progress = valueToProgress(param.currentValue, param.minValue, param.maxValue)
            setPadding(dp(4), 0, dp(4), 0)

            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val value = progressToValue(progress, param.minValue, param.maxValue)
                        param.currentValue = value
                        valueText.text = formatValue(value, param.minValue, param.maxValue)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }
        seekBars[param.id] = seekBar
        row.addView(seekBar)

        return row
    }

    private fun updateAllSliders() {
        for (param in renderer.parameterSystem.parameters) {
            seekBars[param.id]?.progress = valueToProgress(param.currentValue, param.minValue, param.maxValue)
            valueLabels[param.id]?.text = formatValue(param.currentValue, param.minValue, param.maxValue)
        }
    }

    private fun valueToProgress(value: Float, min: Float, max: Float): Int {
        return (((value - min) / (max - min)) * 1000).toInt().coerceIn(0, 1000)
    }

    private fun progressToValue(progress: Int, min: Float, max: Float): Float {
        return min + (progress / 1000f) * (max - min)
    }

    private fun formatValue(value: Float, min: Float, max: Float): String {
        return "%.2f".format(value)
    }

    // ========================
    // Helpers
    // ========================

    private fun createRoundButton(labelText: String, color: Int, onClick: () -> Unit): View {
        return TextView(this).apply {
            text = labelText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(20), dpToPx(10), dpToPx(20), dpToPx(10))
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

    private fun createToggleButton(labelText: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val activeColor = Color.argb(230, 98, 0, 238)
        val inactiveColor = Color.argb(180, 60, 60, 80)

        return TextView(this).apply {
            var isChecked = initial
            text = "$labelText  ${if (isChecked) "ON" else "OFF"}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dpToPx(18), dpToPx(8), dpToPx(18), dpToPx(8))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(20).toFloat()
                setColor(if (isChecked) activeColor else inactiveColor)
            }
            gravity = Gravity.CENTER

            setOnClickListener {
                isChecked = !isChecked
                text = "$labelText  ${if (isChecked) "ON" else "OFF"}"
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

    // ========================
    // Image picker
    // ========================

    private fun openImagePicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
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
                    renderer.loadBitmapAsTexture(bitmap)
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
