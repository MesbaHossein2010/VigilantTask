package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.data.local.FocusMode
import com.example.focus.formatCountdown

/**
 * Steady, non-flashing full-screen blocking shield rendered via TYPE_ACCESSIBILITY_OVERLAY.
 *
 * Uses FLAG_NOT_FOCUSABLE so it NEVER steals Accessibility rootInActiveWindow focus from the
 * underlying app (preventing the self-hide strobe loop where the overlay detects its own package
 * and hides/re-shows endlessly), while still intercepting all touches over the blocked app.
 */
internal class FocusShieldOverlayManager(
    private val service: AccessibilityService,
    private val onGoHome: () -> Unit,
    private val onReturnToFocus: () -> Unit,
    private val onOpenDialer: () -> Unit,
) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var rootView: View? = null
    private var kickerView: TextView? = null
    private var titleView: TextView? = null
    private var messageView: TextView? = null
    private var timerView: TextView? = null
    private var primaryBtn: Button? = null
    private var focusTimerBtn: Button? = null
    private var isAdded = false
    private var currentMode: FocusMode = FocusMode.STRICT_LOCKDOWN

    var currentBlockedPackage: String? = null
        private set

    val isShowing: Boolean
        get() = isAdded && rootView != null

    fun show(
        blockedPackage: String,
        kicker: String,
        title: String,
        message: String,
        remainingMillis: Long,
        focusMode: FocusMode,
        isHardBlock: Boolean,
    ) {
        if (!isAdded || rootView == null) {
            attachOverlay()
        }
        currentBlockedPackage = blockedPackage
        currentMode = focusMode

        val accentHex = if (isHardBlock) "#EF4444" else "#F59E0B"
        val badgeBg = if (isHardBlock) "#2B1518" else "#2A2112"
        kickerView?.apply {
            text = kicker.uppercase()
            setTextColor(Color.parseColor(accentHex))
            background = roundedBg(badgeBg, cornerDp = 99f, strokeHex = accentHex)
        }
        titleView?.text = title
        messageView?.text = message
        timerView?.text = "${formatCountdown(remainingMillis)} remaining"

        if (focusMode == FocusMode.BLOCK_SELECTED_APPS) {
            // Digital Wellbeing style: Go Back Home exits smoothly; Focus Timer opens Vigil
            primaryBtn?.apply {
                text = "Go Back Home"
                setOnClickListener { onGoHome() }
            }
            focusTimerBtn?.visibility = View.VISIBLE
        } else {
            primaryBtn?.apply {
                text = "Return to Focus Lock"
                setOnClickListener { onReturnToFocus() }
            }
            focusTimerBtn?.visibility = View.GONE
        }
    }

    fun updateCountdown(remainingMillis: Long) {
        if (!isShowing) return
        timerView?.text = "${formatCountdown(remainingMillis)} remaining"
    }

    fun hide() {
        val view = rootView
        isAdded = false
        currentBlockedPackage = null
        rootView = null
        kickerView = null
        titleView = null
        messageView = null
        timerView = null
        primaryBtn = null
        focusTimerBtn = null

        if (view != null) {
            runCatching { windowManager.removeViewImmediate(view) }
                .onFailure { runCatching { windowManager.removeView(view) } }
        }
    }

    private fun attachOverlay() {
        val context = service
        val outer = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#FA0D1117"))
            isClickable = true
            isFocusable = false
            isFocusableInTouchMode = false
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg("#161B22", cornerDp = 26f, strokeHex = "#30363D")
            val padH = dp(24)
            val padV = dp(28)
            setPadding(padH, padV, padH, padV)
        }

        val kicker = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        kickerView = kicker

        val title = TextView(context).apply {
            setTextColor(Color.parseColor("#F0F6FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(8))
        }
        titleView = title

        val message = TextView(context).apply {
            setTextColor(Color.parseColor("#9DA7B3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        messageView = message

        val timer = TextView(context).apply {
            setTextColor(Color.parseColor("#E6EDF3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            background = roundedBg("#21262D", cornerDp = 14f, strokeHex = "#30363D")
            setPadding(dp(16), dp(9), dp(16), dp(9))
        }
        timerView = timer

        val primary = Button(context).apply {
            text = "Go Back Home"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = roundedBg("#EF4444", cornerDp = 16f)
            minHeight = dp(50)
            setOnClickListener {
                if (currentMode == FocusMode.BLOCK_SELECTED_APPS) onGoHome() else onReturnToFocus()
            }
        }
        primaryBtn = primary

        val secondaryRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val timerBtn = Button(context).apply {
            text = "Focus Timer"
            isAllCaps = false
            setTextColor(Color.parseColor("#E6EDF3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = roundedBg("#21262D", cornerDp = 14f, strokeHex = "#3B434E")
            minHeight = dp(48)
            setOnClickListener { onReturnToFocus() }
        }
        focusTimerBtn = timerBtn

        val callBtn = Button(context).apply {
            text = "Phone Call"
            isAllCaps = false
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = roundedBg("#0F241D", cornerDp = 14f, strokeHex = "#1E5E45")
            minHeight = dp(48)
            setOnClickListener { onOpenDialer() }
        }

        secondaryRow.addView(
            timerBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            },
        )
        secondaryRow.addView(
            callBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )

        card.addView(kicker, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        card.addView(title, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        card.addView(message, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        card.addView(
            timer,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(18)
                bottomMargin = dp(22)
            },
        )
        card.addView(
            primary,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
                bottomMargin = dp(10)
            },
        )
        card.addView(
            secondaryRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )

        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ).apply {
            val hMargin = dp(22)
            setMargins(hMargin, dp(24), hMargin, dp(24))
        }
        outer.addView(card, cardParams)

        ViewCompat.setOnApplyWindowInsetsListener(outer) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // FLAG_NOT_FOCUSABLE keeps the overlay from becoming rootInActiveWindow (which caused strobe loops)
        // while keeping all buttons clickable and blocking touches to the app behind it.
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.FILL
        }

        val added = runCatching {
            windowManager.addView(outer, lp)
            true
        }.getOrDefault(false)

        if (added) {
            rootView = outer
            isAdded = true
        }
    }

    private fun roundedBg(fillHex: String, cornerDp: Float, strokeHex: String? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                cornerDp,
                service.resources.displayMetrics,
            )
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) {
                setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            service.resources.displayMetrics,
        ).toInt()
}
