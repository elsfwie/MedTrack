package com.example.medtrack.alarm

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import com.example.medtrack.R

class PatientAlarmOverlay(
    private val context: Context
) {
    private val appContext = context.applicationContext
    private val windowManager =
        appContext.getSystemService(WindowManager::class.java)

    private var rootView: View? = null
    private var titleView: TextView? = null
    private var snoozeButton: TextView? = null
    private var currentOnSnooze: (() -> Unit)? = null
    private var currentOnOpenMedTrack: (() -> Unit)? = null

    val isShowing: Boolean
        get() = rootView != null

    fun showOrUpdate(
        medicineTitle: String,
        onOpenMedTrack: () -> Unit,
        onSnooze: () -> Unit
    ): Boolean {
        if (!Settings.canDrawOverlays(appContext)) {
            return false
        }

        val displayTitle = medicineTitle.trim().ifEmpty { "Medication Reminder" }
        currentOnOpenMedTrack = onOpenMedTrack
        currentOnSnooze = onSnooze

        if (rootView != null) {
            titleView?.text = displayTitle
            snoozeButton?.isEnabled = true
            snoozeButton?.text = "Snooze 5 mins"
            return true
        }

        val view = buildOverlayView(displayTitle)

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        return try {
            windowManager.addView(view, params)
            view.post { view.requestFocus() }
            rootView = view
            true
        } catch (exception: Exception) {
            Log.e(TAG, "Cannot add fullscreen alarm overlay.", exception)
            rootView = null
            titleView = null
            snoozeButton = null
            false
        }
    }

    fun hide() {
        val view = rootView ?: return
        rootView = null
        titleView = null
        snoozeButton = null
        currentOnSnooze = null
        currentOnOpenMedTrack = null
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: Exception) {
        }
    }

    private fun buildOverlayView(medicineTitle: String): View {
        val bgColor = Color.parseColor("#FFFFFF")
        val primaryColor = Color.parseColor("#568189")
        val secondaryColor = Color.parseColor("#D5F3F3")
        val tertiaryColor = Color.parseColor("#0C3740")
        val borderColor = Color.parseColor("#BBDCDC")

        val container = object : LinearLayout(appContext) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                // Blokir tombol Back agar overlay tidak bisa ditutup lewat Back
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(bgColor)
            setPadding(dp(28), dp(64), dp(28), dp(40))
            isFocusable = true
            isFocusableInTouchMode = true
            @Suppress("DEPRECATION")
            systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                )
        }

        // Top section: Badge + Clock
        val topSection = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val badge = TextView(appContext).apply {
            text = "Medication Alarm"
            setTextColor(tertiaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(secondaryColor)
                setStroke(dp(1), borderColor)
            }
        }
        topSection.addView(
            badge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val clock = TextClock(appContext).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            setTextColor(tertiaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        topSection.addView(
            clock,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        )

        container.addView(
            topSection,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // Middle spacer + Medicine card
        val middleWrapper = FrameLayout(appContext)
        val card = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(32), dp(24), dp(32))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(2), borderColor)
            }
            elevation = dp(3).toFloat()
        }

        val iconCircle = FrameLayout(appContext).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(secondaryColor)
            }
        }
        val pillIcon = ImageView(appContext).apply {
            setImageResource(R.drawable.pill)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iconCircle.addView(
            pillIcon,
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER)
        )
        card.addView(
            iconCircle,
            LinearLayout.LayoutParams(dp(84), dp(84))
        )

        val medTitle = TextView(appContext).apply {
            text = medicineTitle
            setTextColor(tertiaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        titleView = medTitle
        card.addView(
            medTitle,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(22)
            }
        )

        val subtitle = TextView(appContext).apply {
            text = "Time to take your medicine."
            setTextColor(primaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(null, Typeface.NORMAL)
            gravity = Gravity.CENTER
        }
        card.addView(
            subtitle,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        )

        middleWrapper.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        container.addView(
            middleWrapper,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        // Bottom buttons: Open MedTrack + Snooze 5 mins (NO dismiss)
        val buttonSection = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
        }

        val openBtn = TextView(appContext).apply {
            text = "Open MedTrack"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(primaryColor)
            }
            setOnClickListener {
                currentOnOpenMedTrack?.invoke()
            }
        }
        buttonSection.addView(
            openBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            )
        )

        val snoozeBtn = TextView(appContext).apply {
            text = "Snooze 5 mins"
            setTextColor(tertiaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(secondaryColor)
            }
            setOnClickListener {
                isEnabled = false
                text = "Snoozing..."
                currentOnSnooze?.invoke()
            }
        }
        snoozeButton = snoozeBtn
        buttonSection.addView(
            snoozeBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            ).apply {
                topMargin = dp(12)
            }
        )

        container.addView(
            buttonSection,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        return container
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            appContext.resources.displayMetrics
        ).toInt()

    private companion object {
        const val TAG = "PatientAlarm"
    }
}
