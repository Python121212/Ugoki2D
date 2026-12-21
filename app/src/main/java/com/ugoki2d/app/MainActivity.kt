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
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.view.TextureView

class MainActivity : Activity() {

    private lateinit var glSurfaceView: UgokiGLSurfaceView
    private lateinit var renderer: UgokiGLRenderer

    private lateinit var paramPanel: View
    private lateinit var editButtons: View
    private lateinit var timelinePanel: View
    private lateinit var vtuberPanel: View
    private lateinit var timeLabel: TextView
    private lateinit var timelineSeekBar: SeekBar

    private var currentMode = Mode.EDIT
    private val projectSystem = ProjectSystem()
    private var cameraTracker: CameraTracker? = null

    private val seekBars = mutableMapOf<String, SeekBar>()
    private val valueLabels = mutableMapOf<String, TextView>()

    private enum class Mode { EDIT, PARAM, ANIM, VTUBER }

    companion object {
        private const val REQUEST_IMAGE_PICK = 1001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val rootLayout = FrameLayout(this)
        glSurfaceView = UgokiGLSurfaceView(this)
        renderer = glSurfaceView.getUgokiRenderer()
        rootLayout.addView(glSurfaceView)
        rootLayout.addView(createOverlayUI())
        setContentView(rootLayout)
    }

    private fun createOverlayUI(): View {
        val overlay = FrameLayout(this)
        val dp = { v: Int -> dpToPx(v) }

        // === Top bar ===
        val topBar = createTopBar()
        overlay.addView(topBar, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(8), dp(8), dp(8), 0) })

        // === Left side: Param panel (sidebar style) ===
        paramPanel = createParamPanel()
        paramPanel.visibility = View.GONE
        overlay.addView(paramPanel, FrameLayout.LayoutParams(
            dp(220), FrameLayout.LayoutParams.MATCH_PARENT
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            setMargins(0, dp(44), 0, dp(56))
        })

        // === Right side: Edit buttons ===
        editButtons = createEditButtons()
        overlay.addView(editButtons, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.END; setMargins(0, 0, dp(8), dp(60)) })

        // === Bottom: Timeline panel ===
        timelinePanel = createTimelinePanel()
        timelinePanel.visibility = View.GONE
        overlay.addView(timelinePanel, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM; setMargins(dp(8), 0, dp(8), dp(8)) })

        // === Left side: VTuber panel (sidebar style) ===
        vtuberPanel = createVtuberPanel()
        vtuberPanel.visibility = View.GONE
        overlay.addView(vtuberPanel, FrameLayout.LayoutParams(
            dp(220), FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            setMargins(0, dp(44), 0, 0)
        })

        return overlay
    }

    // ============================================================
    // Top bar with mode switcher
    // ============================================================
    private fun createTopBar(): View {
        val dp = { v: Int -> dpToPx(v) }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.argb(210, 22, 22, 42))
            }
        }

        val title = TextView(this).apply {
            text = "Ugoki2D"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        bar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // Mode buttons
        val modes = listOf(
            Triple("編集", Mode.EDIT, Color.argb(230, 98, 0, 238)),
            Triple("パラメータ", Mode.PARAM, Color.argb(230, 3, 180, 160)),
            Triple("アニメ", Mode.ANIM, Color.argb(230, 220, 120, 0)),
            Triple("VTuber", Mode.VTUBER, Color.argb(230, 220, 50, 80))
        )

        val modeButtons = mutableListOf<TextView>()

        for ((label, mode, activeColor) in modes) {
            val btn = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(14), dp(5), dp(14), dp(5))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (mode == currentMode) activeColor else Color.argb(120, 80, 80, 100))
                }
                gravity = Gravity.CENTER
                setOnClickListener { switchMode(mode) }
            }
            modeButtons.add(btn)
            bar.addView(btn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4), 0, 0, 0) })
        }

        // Store buttons for updating active state
        this.modeButtons = modeButtons
        this.modeButtonModes = modes.map { it.second }
        this.modeButtonColors = modes.map { it.third }

        return bar
    }

    private var modeButtons = mutableListOf<TextView>()
    private var modeButtonModes = listOf<Mode>()
    private var modeButtonColors = listOf<Int>()

    private fun switchMode(mode: Mode) {
        currentMode = mode
        val dp = { v: Int -> dpToPx(v) }

        // Update mode buttons
        for (i in modeButtons.indices) {
            val btn = modeButtons[i]
            val m = modeButtonModes[i]
            val c = modeButtonColors[i]
            btn.background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(if (m == mode) c else Color.argb(120, 80, 80, 100))
            }
        }

        // Toggle panels
        paramPanel.visibility = if (mode == Mode.PARAM) View.VISIBLE else View.GONE
        editButtons.visibility = if (mode == Mode.EDIT) View.VISIBLE else View.GONE
        timelinePanel.visibility = if (mode == Mode.ANIM) View.VISIBLE else View.GONE
        vtuberPanel.visibility = if (mode == Mode.VTUBER) View.VISIBLE else View.GONE

        // Renderer mode
        renderer.setEditMode(mode == Mode.EDIT)

        // Stop animation when switching away
        if (mode != Mode.ANIM) {
            renderer.keyframeSystem.pause()
        }

        // Stop camera when leaving VTuber mode
        if (mode != Mode.VTUBER) {
            cameraTracker?.stop()
        }
    }

    // ============================================================
    // Edit mode buttons (right side)
    // ============================================================
    private fun createEditButtons(): View {
        val dp = { v: Int -> dpToPx(v) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val btnImage = makeButton("画像", Color.argb(230, 3, 218, 197)) { _ ->
            openImagePicker()
        }
        container.addView(btnImage)
        container.addView(spacer(dp(8)))

        val btnGrid = makeToggle("グリッド", true) { on ->
            renderer.setGridVisible(on)
        }
        container.addView(btnGrid)
        container.addView(spacer(dp(8)))

        // Mesh reset button
        val btnReset = makeButton("リセット", Color.argb(200, 200, 80, 80)) { _ ->
            renderer.resetMesh()
            Toast.makeText(this@MainActivity, "メッシュをリセット", Toast.LENGTH_SHORT).show()
        }
        container.addView(btnReset)

        // Selected vertex info display
        container.addView(spacer(dp(8)))
        val selInfo = TextView(this).apply {
            text = "選択: なし"
            setTextColor(Color.argb(200, 255, 255, 200))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(Color.argb(150, 40, 40, 60))
            }
        }
        container.addView(selInfo)

        // Periodic update of selection info
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        handler.post(object : Runnable {
            override fun run() {
                val info = renderer.getSelectedVertexInfo()
                selInfo.text = if (info != null) {
                    "#${info.first}  X:%.2f Y:%.2f".format(info.second, info.third)
                } else {
                    "選択: なし"
                }
                handler.postDelayed(this, 100)
            }
        })

        return container
    }

    // ============================================================
    // Parameter panel (left side)
    // ============================================================
    private fun createParamPanel(): View {
        val dp = { v: Int -> dpToPx(v) }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.argb(220, 22, 22, 42))
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        // Header
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(TextView(this).apply {
            text = "パラメータ"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        header.addView(makeSmallButton("リセット", Color.argb(100, 255, 50, 50)) {
            renderer.parameterSystem.resetAll()
            updateAllSliders()
        })
        container.addView(header)

        // Scrollable parameter list
        val scrollView = ScrollView(this)
        val paramList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        for (param in renderer.parameterSystem.parameters) {
            paramList.addView(createParamSlider(param))
        }

        scrollView.addView(paramList)
        container.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        return container
    }

    private fun createParamSlider(param: UgokiParameter): View {
        val dp = { v: Int -> dpToPx(v) }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(1), 0, dp(1))
        }

        val labelRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        labelRow.addView(TextView(this).apply {
            text = param.name
            setTextColor(Color.argb(220, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val valueText = TextView(this).apply {
            text = "%.2f".format(param.currentValue)
            setTextColor(Color.argb(180, 150, 200, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.END
        }
        valueLabels[param.id] = valueText
        labelRow.addView(valueText)
        row.addView(labelRow)

        val sb = SeekBar(this).apply {
            max = 1000
            progress = valToProgress(param.currentValue, param.minValue, param.maxValue)
            setPadding(dp(2), 0, dp(2), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val v = progressToVal(p, param.minValue, param.maxValue)
                        param.currentValue = v
                        valueText.text = "%.2f".format(v)
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        seekBars[param.id] = sb
        row.addView(sb)
        return row
    }

    private fun updateAllSliders() {
        for (param in renderer.parameterSystem.parameters) {
            seekBars[param.id]?.progress = valToProgress(param.currentValue, param.minValue, param.maxValue)
            valueLabels[param.id]?.text = "%.2f".format(param.currentValue)
        }
    }

    // ============================================================
    // Timeline panel (bottom)
    // ============================================================
    private fun createTimelinePanel(): View {
        val dp = { v: Int -> dpToPx(v) }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.argb(230, 22, 22, 42))
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        // Control row: Play / Stop / Add Keyframe / Time
        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnPlay = makeSmallButton("再生", Color.argb(200, 50, 200, 100)) {
            val ks = renderer.keyframeSystem
            if (ks.isPlaying) ks.pause() else ks.play()
        }
        controlRow.addView(btnPlay)
        controlRow.addView(hSpacer(dp(6)))

        val btnStop = makeSmallButton("停止", Color.argb(200, 200, 80, 80)) {
            renderer.keyframeSystem.stop()
            timelineSeekBar.progress = 0
            timeLabel.text = "0.00s"
            updateAllSliders()
        }
        controlRow.addView(btnStop)
        controlRow.addView(hSpacer(dp(6)))

        val btnAddKey = makeSmallButton("+ KF", Color.argb(200, 220, 180, 0)) {
            val ks = renderer.keyframeSystem
            ks.addKeyframeAll(ks.currentTime)
        }
        controlRow.addView(btnAddKey)
        controlRow.addView(hSpacer(dp(6)))

        val btnClear = makeSmallButton("消去", Color.argb(150, 255, 100, 100)) {
            renderer.keyframeSystem.clearAll()
            timelineSeekBar.progress = 0
            timeLabel.text = "0.00s"
        }
        controlRow.addView(btnClear)

        controlRow.addView(LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 0, 1f)
        })

        timeLabel = TextView(this).apply {
            text = "0.00s / 5.0s"
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        controlRow.addView(timeLabel)

        container.addView(controlRow)

        // Timeline seek bar
        timelineSeekBar = SeekBar(this).apply {
            max = 1000
            progress = 0
            setPadding(dp(4), dp(4), dp(4), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val time = (p / 1000f) * renderer.keyframeSystem.totalDuration
                        renderer.keyframeSystem.seekTo(time)
                        timeLabel.text = "%.2fs / %.1fs".format(time, renderer.keyframeSystem.totalDuration)
                        updateAllSliders()
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar) {
                    renderer.keyframeSystem.pause()
                }
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        container.addView(timelineSeekBar)

        // Periodic UI update via handler
        startTimeUpdater()

        return container
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val timeUpdater = object : Runnable {
        override fun run() {
            if (currentMode == Mode.ANIM && renderer.keyframeSystem.isPlaying) {
                val ks = renderer.keyframeSystem
                val progress = (ks.currentTime / ks.totalDuration * 1000).toInt().coerceIn(0, 1000)
                timelineSeekBar.progress = progress
                timeLabel.text = "%.2fs / %.1fs".format(ks.currentTime, ks.totalDuration)
                updateAllSliders()
            }
            handler.postDelayed(this, 50)
        }
    }

    private fun startTimeUpdater() {
        handler.post(timeUpdater)
    }

    // ============================================================
    // VTuber panel
    // ============================================================
    private fun createVtuberPanel(): View {
        val dp = { v: Int -> dpToPx(v) }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.argb(220, 22, 22, 42))
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        // Header
        container.addView(TextView(this).apply {
            text = "VTuber モード"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        })

        // Tracking toggle
        val btnTrack = makeButton("トラッキング開始", Color.argb(230, 220, 50, 80)) {
            if (cameraTracker == null) {
                cameraTracker = CameraTracker(this@MainActivity, renderer.parameterSystem)
            }
            val tracker = cameraTracker!!
            if (tracker.isActive) {
                tracker.stop()
                (it as TextView).text = "トラッキング開始"
                it.background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(Color.argb(230, 220, 50, 80))
                }
            } else {
                // Check camera permission
                if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), 100)
                    return@makeButton
                }
                // Create a hidden TextureView for camera
                val textureView = TextureView(this@MainActivity)
                val lp = FrameLayout.LayoutParams(1, 1)
                (glSurfaceView.parent as FrameLayout).addView(textureView, lp)
                tracker.start(textureView)
                (it as TextView).text = "トラッキング停止"
                it.background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(Color.argb(230, 80, 200, 80))
                }
                Toast.makeText(this@MainActivity, "トラッキング中", Toast.LENGTH_SHORT).show()
            }
        }
        container.addView(btnTrack)
        container.addView(spacer(dp(6)))

        // Sensitivity slider
        val sensRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sensRow.addView(TextView(this).apply {
            text = "感度"
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val sensSeek = SeekBar(this).apply {
            max = 300
            progress = 150
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    cameraTracker?.sensitivity = p / 100f
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        sensRow.addView(sensSeek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3f))
        container.addView(sensRow)

        // Project buttons
        container.addView(spacer(dp(8)))
        val projRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        projRow.addView(makeSmallButton("保存", Color.argb(200, 60, 140, 200)) {
            val ok = projectSystem.save(this@MainActivity, renderer)
            Toast.makeText(this@MainActivity, if (ok) "保存しました" else "保存に失敗", Toast.LENGTH_SHORT).show()
        })
        projRow.addView(hSpacer(dp(6)))

        projRow.addView(makeSmallButton("読込", Color.argb(200, 140, 100, 200)) {
            val ok = projectSystem.load(this@MainActivity, renderer)
            if (ok) {
                updateAllSliders()
                Toast.makeText(this@MainActivity, "読み込みました", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@MainActivity, "保存データがありません", Toast.LENGTH_SHORT).show()
            }
        })
        projRow.addView(hSpacer(dp(6)))

        projRow.addView(makeSmallButton("書出", Color.argb(200, 200, 160, 50)) {
            val path = projectSystem.exportAnimation(this@MainActivity, renderer)
            if (path != null) {
                Toast.makeText(this@MainActivity, "書出: $path", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@MainActivity, "書出に失敗", Toast.LENGTH_SHORT).show()
            }
        })

        container.addView(projRow)

        return container
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == 100 && results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "カメラ権限が許可されました。再度トラッキングを開始してください。", Toast.LENGTH_LONG).show()
        }
    }

    // ============================================================
    // UI helpers
    // ============================================================

    private fun makeButton(label: String, color: Int, onClick: (View) -> Unit): View {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(18), dpToPx(8), dpToPx(18), dpToPx(8))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(20).toFloat()
                setColor(color)
            }
            gravity = Gravity.CENTER
            setOnClickListener { v -> onClick(v) }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        }
    }

    private fun makeToggle(label: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val on = Color.argb(230, 98, 0, 238)
        val off = Color.argb(160, 60, 60, 80)
        return TextView(this).apply {
            var checked = initial
            text = "$label ${if (checked) "ON" else "OFF"}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dpToPx(16), dpToPx(6), dpToPx(16), dpToPx(6))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(16).toFloat()
                setColor(if (checked) on else off)
            }
            gravity = Gravity.CENTER
            setOnClickListener {
                checked = !checked
                text = "$label ${if (checked) "ON" else "OFF"}"
                background = GradientDrawable().apply {
                    cornerRadius = dpToPx(16).toFloat()
                    setColor(if (checked) on else off)
                }
                onChange(checked)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        }
    }

    private fun makeSmallButton(label: String, color: Int, onClick: () -> Unit): View {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(color)
            }
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }
    }

    private fun spacer(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, height)
    }

    private fun hSpacer(width: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(width, 0)
    }

    private fun dpToPx(dp: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics
    ).toInt()

    private fun valToProgress(value: Float, min: Float, max: Float): Int =
        (((value - min) / (max - min)) * 1000).toInt().coerceIn(0, 1000)

    private fun progressToVal(progress: Int, min: Float, max: Float): Float =
        min + (progress / 1000f) * (max - min)

    // ============================================================
    // Image picker
    // ============================================================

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

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(timeUpdater)
    }
}
