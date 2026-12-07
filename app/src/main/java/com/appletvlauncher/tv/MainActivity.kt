package com.appletvlauncher.tv

import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        const val EXTRA_LAUNCH_ACTION = "extra_launch_action"
        const val ACTION_HOME = "home"
        const val ACTION_INPUTS = "inputs"
        const val ACTION_SETTINGS = "settings"
    }

    private lateinit var typography: Typography
    private lateinit var repo: AppRepository
    private lateinit var homeAdapter: AppCardAdapter

    private lateinit var rootContainer: FrameLayout
    private lateinit var ambientBackdrop: View
    private lateinit var rvHome: RecyclerView
    private lateinit var sidePaneOverlay: View
    private lateinit var sidePaneCard: FrameLayout
    private lateinit var ivSidePaneBlur: ImageView
    private lateinit var tvSidePaneTitle: TextView
    private lateinit var rvSidePane: RecyclerView

    private var showHidden = false
    private var pendingAction: String? = null
    private var cachedInputs: List<Pair<String, String>> = emptyList()
    private var lastAmbientKey: String? = null
    private var blurBitmap: Bitmap? = null
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val clockRunnable = object : Runnable {
        override fun run() {
            homeAdapter.updateClock(clockFormat.format(Date()))
            clockHandler.postDelayed(this, 15_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        typography = Typography(this)
        repo = AppRepository(this)
        repo.onPosterFetched = { runOnUiThread { reloadApps() } }

        rootContainer = findViewById(R.id.rootContainer)
        ambientBackdrop = findViewById(R.id.ambientBackdrop)
        sidePaneOverlay = findViewById(R.id.sidePaneOverlay)
        sidePaneCard = findViewById(R.id.sidePaneCard)
        ivSidePaneBlur = findViewById(R.id.ivSidePaneBlur)
        tvSidePaneTitle = findViewById(R.id.tvSidePaneTitle)
        rvSidePane = findViewById(R.id.rvSidePane)

        val paneRadiusPx = 28f * resources.displayMetrics.density
        sidePaneCard.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, paneRadiusPx)
            }
        }
        sidePaneCard.clipToOutline = true

        tvSidePaneTitle.typeface = typography.displaySemibold
        tvSidePaneTitle.textSize = if (repo.isLargeText()) 23f else 20f
        rvSidePane.layoutManager = LinearLayoutManager(this)
        sidePaneOverlay.setOnClickListener { hideSidePane() }

        homeAdapter = AppCardAdapter(
            typography = typography,
            isTopShelf = false,
            onClick = { launchApp(it.packageName) },
            onLongClick = { showAppActions(it) },
            onContinueClick = { launchContinue(it) },
            onContinueFocused = { updateAmbientBackdrop(it) },
            onInputsClick = { openInputs() },
            onSettingsClick = { openSettingsMenu() }
        ).apply {
            textScale = if (repo.isLargeText()) 1.15f else 1.0f
        }

        rvHome = findViewById(R.id.rvHome)
        val gridLayoutManager = GridLayoutManager(this, 6)
        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return when (homeAdapter.getItemViewType(position)) {
                    AppCardAdapter.VIEW_TYPE_HEADER,
                    AppCardAdapter.VIEW_TYPE_CONTINUE,
                    AppCardAdapter.VIEW_TYPE_TOP_SHELF -> 6
                    else -> 1
                }
            }
        }
        rvHome.layoutManager = gridLayoutManager
        rvHome.setHasFixedSize(true)
        rvHome.setItemViewCacheSize(4)
        rvHome.recycledViewPool.setMaxRecycledViews(AppCardAdapter.VIEW_TYPE_APP, 12)
        rvHome.adapter = homeAdapter

        reloadApps()
        refreshInputsCacheAsync()
        pendingAction = intent?.getStringExtra(EXTRA_LAUNCH_ACTION)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAction = intent?.getStringExtra(EXTRA_LAUNCH_ACTION)
    }

    override fun onResume() {
        super.onResume()
        clockHandler.removeCallbacks(clockRunnable)
        clockHandler.post(clockRunnable)
        val action = pendingAction
        pendingAction = null
        when (action) {
            ACTION_INPUTS -> {
                openInputs()
                return
            }
            ACTION_SETTINGS -> {
                openSettingsMenu()
                return
            }
            ACTION_HOME -> {
                if (sidePaneOverlay.visibility == View.VISIBLE) hideSidePane()
            }
        }
        reloadApps()
    }

    override fun onPause() {
        super.onPause()
        clockHandler.removeCallbacks(clockRunnable)
    }

    override fun onBackPressed() {
        if (sidePaneOverlay.visibility == View.VISIBLE) {
            hideSidePane()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_MENU -> {
                if (sidePaneOverlay.visibility == View.VISIBLE) hideSidePane() else openSettingsMenu()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun showSidePane(title: String, rows: List<Pair<String, () -> Unit>>) {
        captureBlurredPaneBackdrop()
        tvSidePaneTitle.text = title
        tvSidePaneTitle.textSize = if (repo.isLargeText()) 23f else 20f
        rvSidePane.adapter = SidePaneAdapter(rows)
        sidePaneOverlay.visibility = View.VISIBLE
        sidePaneOverlay.alpha = 0f
        sidePaneCard.visibility = View.VISIBLE
        sidePaneCard.alpha = 0f
        sidePaneCard.translationX = -80f
        sidePaneOverlay.animate().alpha(1f).setDuration(130).start()
        sidePaneCard.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(150)
            .setInterpolator(DecelerateInterpolator())
            .start()
        rvSidePane.post { rvSidePane.getChildAt(0)?.requestFocus() }
    }

    private fun hideSidePane() {
        sidePaneCard.animate()
            .alpha(0f)
            .setDuration(120)
            .start()
        sidePaneOverlay.animate()
            .alpha(0f)
            .setDuration(120)
            .withEndAction {
                sidePaneOverlay.visibility = View.GONE
                sidePaneCard.visibility = View.GONE
                ivSidePaneBlur.setImageDrawable(null)
                blurBitmap?.recycle()
                blurBitmap = null
            }
            .start()
    }

    private fun captureBlurredPaneBackdrop() {
        val rw = rootContainer.width
        val rh = rootContainer.height
        if (rw <= 0 || rh <= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val density = resources.displayMetrics.density
        val paneLeft = (24f * density).toInt()
        val paneTop = (24f * density).toInt()
        val paneW = (300f * density).toInt()
        val paneH = (rh - 48f * density).toInt().coerceAtLeast(1)

        val loc = IntArray(2)
        rootContainer.getLocationInWindow(loc)
        val srcRect = Rect(
            loc[0] + paneLeft,
            loc[1] + paneTop,
            loc[0] + paneLeft + paneW,
            loc[1] + paneTop + paneH
        )

        val scale = 0.16f
        val bw = (paneW * scale).toInt().coerceAtLeast(16)
        val bh = (paneH * scale).toInt().coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)

        try {
            PixelCopy.request(window, srcRect, bmp, { result ->
                if (result == PixelCopy.SUCCESS && sidePaneOverlay.visibility == View.VISIBLE) {
                    Thread {
                        val blurred = gaussianBlur(bmp, 22f)
                        runOnUiThread {
                            if (sidePaneOverlay.visibility == View.VISIBLE) {
                                ivSidePaneBlur.setImageBitmap(blurred)
                                blurBitmap?.recycle()
                                blurBitmap = blurred
                            } else {
                                blurred.recycle()
                            }
                        }
                    }.start()
                } else {
                    bmp.recycle()
                }
            }, clockHandler)
        } catch (_: Exception) {
            bmp.recycle()
        }
    }

    @Suppress("DEPRECATION")
    private fun gaussianBlur(src: Bitmap, radius: Float): Bitmap {
        return try {
            val rs = RenderScript.create(this)
            val input = Allocation.createFromBitmap(rs, src)
            val output = Allocation.createTyped(rs, input.type)
            val script = ScriptIntrinsicBlur.create(rs, Element.U8_4(rs))
            script.setRadius(radius.coerceIn(1f, 25f))
            script.setInput(input)
            script.forEach(output)
            val outBmp = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            output.copyTo(outBmp)
            input.destroy()
            output.destroy()
            script.destroy()
            rs.destroy()
            src.recycle()
            outBmp
        } catch (_: Exception) {
            src
        }
    }

    /**
     * Samples an 8x8 grid on a worker thread from the focused Continue Watching artwork
     * for subtle tvOS 27 ambient color bleed behind the Dock and header.
     */
    private fun updateAmbientBackdrop(item: ContinueItem?) {
        if (item == null) return
        val key = "${item.packageName}:${item.title}"
        if (key == lastAmbientKey) return
        lastAmbientKey = key
        val drawable: Drawable = item.poster ?: item.fallbackIcon ?: return
        val existingBitmap = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap

        Thread {
            try {
                val bmp = if (existingBitmap != null && !existingBitmap.isRecycled) {
                    Bitmap.createScaledBitmap(existingBitmap, 8, 8, false)
                } else {
                    val clone = drawable.constantState?.newDrawable()?.mutate() ?: return@Thread
                    Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).also { b ->
                        val c = Canvas(b)
                        clone.setBounds(0, 0, 8, 8)
                        clone.draw(c)
                    }
                }
                var bestColor = Color.parseColor("#182B49")
                var bestScore = -1f
                val hsv = FloatArray(3)
                for (y in 0 until 8) {
                    for (x in 0 until 8) {
                        val p = bmp.getPixel(x, y)
                        Color.colorToHSV(p, hsv)
                        val score = hsv[1] * 0.7f + hsv[2] * 0.3f
                        if (hsv[2] > 0.18f && score > bestScore) {
                            bestScore = score
                            bestColor = p
                        }
                    }
                }
                bmp.recycle()
                val glowTop = Color.argb(
                    42,
                    (Color.red(bestColor) * 0.28f).toInt(),
                    (Color.green(bestColor) * 0.28f).toInt(),
                    (Color.blue(bestColor) * 0.28f).toInt()
                )
                val glowMid = Color.argb(
                    16,
                    (Color.red(bestColor) * 0.16f).toInt(),
                    (Color.green(bestColor) * 0.16f).toInt(),
                    (Color.blue(bestColor) * 0.16f).toInt()
                )
                runOnUiThread {
                    ambientBackdrop.alpha = 0f
                    ambientBackdrop.background = GradientDrawable().apply {
                        gradientType = GradientDrawable.RADIAL_GRADIENT
                        gradientRadius = 900f
                        setGradientCenter(0.35f, 0.28f)
                        colors = intArrayOf(glowTop, glowMid, Color.TRANSPARENT)
                    }
                    ambientBackdrop.animate().alpha(0.32f).setDuration(260).start()
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private inner class SidePaneAdapter(
        private val rows: List<Pair<String, () -> Unit>>
    ) : RecyclerView.Adapter<SidePaneAdapter.VH>() {

        inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv) {
            init {
                tv.typeface = typography.medium
                tv.textSize = if (repo.isLargeText()) 18f else 15f
                tv.setOnFocusChangeListener { _, hasFocus ->
                    tv.setTextColor(if (hasFocus) Color.BLACK else Color.parseColor("#EBEBF5"))
                    tv.typeface = if (hasFocus) typography.semibold else typography.medium
                }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_side_pane_row, parent, false) as TextView
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val (label, action) = rows[position]
            holder.tv.text = label
            holder.tv.setOnClickListener {
                hideSidePane()
                action()
            }
        }

        override fun getItemCount(): Int = rows.size
    }

    private val reloadExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun reloadApps() {
        reloadExecutor.execute {
            val (topShelf, grid) = repo.loadApps(includeHidden = showHidden)
            val continueList = repo.loadContinueWatching(topShelf + grid)
            val timeStr = clockFormat.format(Date())
            val userLabel = getActiveUserLabel()
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                homeAdapter.submitUnified(continueList, topShelf, grid, timeStr, userLabel)
                if (lastAmbientKey == null) {
                    updateAmbientBackdrop(continueList.firstOrNull())
                }
            }
        }
    }

    private fun getActiveUserLabel(): String {
        val prefs = getSharedPreferences("apple_tv_launcher_prefs", Context.MODE_PRIVATE)
        val saved = prefs.getString("active_user_email", null)
        if (!saved.isNullOrBlank()) return saved.substringBefore("@")
        return try {
            val am = getSystemService(Context.ACCOUNT_SERVICE) as? AccountManager
            val email = am?.getAccountsByType("com.google")?.firstOrNull()?.name
            if (!email.isNullOrBlank()) email.substringBefore("@") else "TV"
        } catch (_: Exception) {
            "TV"
        }
    }

    private fun launchContinue(item: ContinueItem) {
        if (!item.intentUri.isNullOrEmpty()) {
            try {
                val intent = Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                repo.recordRecent(item.packageName)
                return
            } catch (_: Exception) {
            }
        }
        launchApp(item.packageName)
    }

    private fun launchApp(packageName: String, bypassLock: Boolean = false) {
        if (!bypassLock && repo.isLocked(packageName)) {
            showSidePane(
                "已鎖定",
                listOf(
                    "確認開啟" to { launchApp(packageName, bypassLock = true) },
                    "取消" to { }
                )
            )
            return
        }
        val pm = packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            repo.recordRecent(packageName)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }
    }

    private fun refreshInputsCacheAsync() {
        Thread {
            val tvInputManager = getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            val inputs = tvInputManager?.tvInputList
                ?.filter { it.isPassthroughInput }
                ?.map { it.loadLabel(this).toString() to it.id }
                ?.sortedBy { it.first }
                .orEmpty()
            if (inputs.isNotEmpty()) {
                cachedInputs = inputs
            }
        }.start()
    }

    private fun openInputs() {
        val inputs = cachedInputs.ifEmpty {
            val tvInputManager = getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            tvInputManager?.tvInputList
                ?.filter { it.isPassthroughInput }
                ?.map { it.loadLabel(this).toString() to it.id }
                ?.sortedBy { it.first }
                .orEmpty()
                .also { cachedInputs = it }
        }

        if (inputs.isEmpty()) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
            return
        }

        val rows = inputs.map { (label, inputId) ->
            label to {
                startActivity(
                    Intent(this, TvInputActivity::class.java)
                        .putExtra(TvInputActivity.EXTRA_INPUT_ID, inputId)
                        .putExtra(TvInputActivity.EXTRA_INPUT_LABEL, label)
                )
            }
        }
        showSidePane("訊號源", rows)
    }

    private fun openSettingsMenu() {
        val hiddenLabel = if (showHidden) "隱藏已隱藏的 App" else "顯示已隱藏的 App"
        val textLabel = if (repo.isLargeText()) "文字大小：大" else "文字大小：標準"
        val currentUser = getActiveUserLabel()
        showSidePane(
            "選單",
            listOf(
                "使用者：$currentUser" to {
                    val am = getSystemService(Context.ACCOUNT_SERVICE) as? AccountManager
                    val accounts = try {
                        am?.getAccountsByType("com.google")?.map { it.name }.orEmpty()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    if (accounts.size > 1) {
                        val idx = accounts.indexOfFirst { it.substringBefore("@") == currentUser }
                        val next = accounts[(idx + 1) % accounts.size]
                        getSharedPreferences("apple_tv_launcher_prefs", Context.MODE_PRIVATE)
                            .edit().putString("active_user_email", next).apply()
                        reloadApps()
                    } else {
                        startActivity(Intent(Settings.ACTION_SYNC_SETTINGS))
                    }
                },
                "訊號源" to { openInputs() },
                "系統設定 (Android Settings)" to {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                },
                textLabel to {
                    val large = repo.toggleLargeText()
                    homeAdapter.textScale = if (large) 1.15f else 1.0f
                    tvSidePaneTitle.textSize = if (large) 23f else 20f
                    reloadApps()
                },
                hiddenLabel to {
                    showHidden = !showHidden
                    reloadApps()
                }
            )
        )
    }

    private fun showAppActions(item: AppItem) {
        val rows = mutableListOf<Pair<String, () -> Unit>>()
        rows.add(
            (if (item.isPinned) "從頂部 Dock 移除" else "釘選到頂部 Dock") to {
                repo.togglePin(item.packageName)
                reloadApps()
            }
        )
        if (item.isPinned) {
            rows.add("向左移動" to {
                repo.movePinned(item.packageName, -1)
                reloadApps()
            })
            rows.add("向右移動" to {
                repo.movePinned(item.packageName, 1)
                reloadApps()
            })
        }
        val isHidden = repo.getHiddenPackages().contains(item.packageName)
        rows.add(
            (if (isHidden) "取消隱藏" else "隱藏此 App") to {
                repo.toggleHidden(item.packageName)
                reloadApps()
            }
        )
        val isLocked = repo.isLocked(item.packageName)
        rows.add(
            (if (isLocked) "解除 App 鎖定" else "鎖定此 App") to {
                repo.toggleLocked(item.packageName)
            }
        )
        rows.add(
            "應用程式資訊" to {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${item.packageName}")
                })
            }
        )
        showSidePane(item.label, rows)
    }
}
