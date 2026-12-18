package com.armsx2

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.min

/** Plays the branded cold-start animation, or a user-selected video, then hands off to Main. */
class BootSplashActivity : ComponentActivity() {
    private var launchedMain = false
    private var preview = false
    private var rootView: View? = null
    private val timeoutRunnable = Runnable { launchMainAndFinish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The black boot theme matches both the branded view and the custom video background.
        super.onCreate(savedInstanceState)
        applyImmersiveUi()

        preview = intent?.getBooleanExtra(BootIntro.EXTRA_PREVIEW, false) == true
        val prefs = getSharedPreferences("ARMSX2", MODE_PRIVATE)
        val bootLogoEnabled = prefs.getBoolean("ui.bootLogo", true)
        if (!preview && (!bootLogoEnabled || playedThisProcess)) {
            launchMainAndFinish()
            return
        }
        if (!preview) playedThisProcess = true

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = launchMainAndFinish()
        })

        val custom = BootIntro.customFile(this).takeIf { it.length() > 0L }
        if (custom == null) {
            showBrandedIntro()
            return
        }

        setContentView(R.layout.activity_boot_splash)
        rootView = findViewById(R.id.boot_splash_root)
        val video = findViewById<VideoView>(R.id.boot_splash_video)
        rootView?.apply {
            setOnClickListener { launchMainAndFinish() }
            postDelayed(timeoutRunnable, HARD_TIMEOUT_MS)
        }
        video.setOnClickListener { launchMainAndFinish() }
        video.setOnPreparedListener { player ->
            player.isLooping = false
            rootView?.removeCallbacks(timeoutRunnable)
            val runFor = (player.duration.toLong().coerceAtLeast(0L) + 2_000L)
                .coerceIn(HARD_TIMEOUT_MS, CUSTOM_MAX_MS)
            rootView?.postDelayed(timeoutRunnable, runFor)
            video.start()
        }
        val videoRoot = rootView
        video.setOnCompletionListener { if (rootView === videoRoot) launchMainAndFinish() }
        video.setOnErrorListener { _, _, _ ->
            if (!launchedMain && rootView === videoRoot) showBrandedIntro()
            true
        }
        video.setVideoPath(custom.absolutePath)
    }

    private fun showBrandedIntro() {
        rootView?.removeCallbacks(timeoutRunnable)
        val animate = ValueAnimator.areAnimatorsEnabled()
        // Respect disabled system animations. Preview still shows a static title briefly.
        if (!animate && !preview) {
            launchMainAndFinish()
            return
        }
        val view = AnnStartupView(this, animate, BRAND_DURATION_MS)
        rootView = view
        view.setOnClickListener { launchMainAndFinish() }
        setContentView(view)
        view.postDelayed(timeoutRunnable, if (animate) BRAND_DURATION_MS else STATIC_PREVIEW_MS)
    }

    override fun onDestroy() {
        rootView?.removeCallbacks(timeoutRunnable)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveUi()
    }

    private fun applyImmersiveUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun launchMainAndFinish() {
        if (launchedMain) return
        launchedMain = true
        rootView?.removeCallbacks(timeoutRunnable)
        if (preview) {
            // Main is already running underneath; closing returns to App settings.
            finish()
            return
        }
        val launch = Intent(this, Main::class.java)
        intent?.let { source ->
            launch.action = source.action
            if (source.data != null || source.type != null) launch.setDataAndType(source.data, source.type)
            source.categories?.forEach(launch::addCategory)
            source.extras?.let(launch::putExtras)
            source.clipData?.let(launch::setClipData)
            launch.addFlags(
                source.flags and (
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                    ),
            )
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(launch)
        finish()
        // overrideActivityTransition is API 34 (Android 14); on 13 and below it
        // throws NoSuchMethodError (crashed the splash on the Retroid). Fall back to
        // the deprecated overridePendingTransition there.
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private companion object {
        var playedThisProcess = false
        const val BRAND_DURATION_MS = 1_050L
        const val STATIC_PREVIEW_MS = 650L
        const val HARD_TIMEOUT_MS = 6000L
        // Longest a custom intro may hold the app. Tap and Back always skip sooner.
        const val CUSTOM_MAX_MS = 60_000L
    }
}

/** Canvas-only intro: no graphics assets, media decoder, or network required. */
private class AnnStartupView(context: Context, private val animate: Boolean, private val durationMs: Long) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pill = RectF()
    private val startedAt = SystemClock.uptimeMillis()
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)

    init {
        contentDescription = "ANNUMSX2"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.BLACK)
        val progress = if (animate) ((SystemClock.uptimeMillis() - startedAt).toFloat() / durationMs).coerceIn(0f, 1f) else 1f
        val enter = (progress * 2.6f).coerceAtMost(1f)
        val ease = 1f - (1f - enter) * (1f - enter) * (1f - enter)
        val scale = min(width, height) / 400f
        if (scale <= 0f) return
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(scale, scale)

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(23, 32, 59)
        paint.alpha = (225 * ease).toInt()
        val radius = 37f + 19f * ease
        canvas.drawCircle(-10f * ease, -47f, radius, paint)
        paint.color = Color.rgb(101, 225, 233)
        paint.alpha = (224 * ease).toInt()
        canvas.drawCircle(52f + 10f * ease, -89f + 7f * ease, 11f + 4f * ease, paint)
        paint.color = Color.rgb(169, 147, 255)
        paint.alpha = (232 * ease).toInt()
        canvas.drawCircle(-62f, -5f - 8f * ease, 7f, paint)

        // Crossed, pill-shaped strokes give the intro the same soft geometry as the updater badge.
        paint.color = Color.rgb(142, 228, 244)
        paint.alpha = (255 * ease).toInt()
        pill.set(-37f, -53f, 19f, -41f)
        canvas.save()
        canvas.rotate(45f, -9f, -47f)
        canvas.drawRoundRect(pill, 6f, 6f, paint)
        canvas.restore()
        canvas.save()
        canvas.rotate(-45f, -9f, -47f)
        canvas.drawRoundRect(pill, 6f, 6f, paint)
        canvas.restore()

        paint.textAlign = Paint.Align.CENTER
        paint.typeface = bold
        paint.textSize = 38f
        paint.color = Color.WHITE
        paint.alpha = (255 * ease).toInt()
        canvas.drawText("ANNUMSX2", 0f, 61f + 9f * (1f - ease), paint)
        paint.strokeWidth = 3f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.rgb(124, 201, 231)
        paint.alpha = (190 * ease).toInt()
        if (animate) canvas.drawLine(-40f, 81f, -40f + 80f * progress, 81f, paint)
        canvas.restore()
        if (animate && progress < 1f) postInvalidateOnAnimation()
    }
}
