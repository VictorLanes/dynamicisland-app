package com.victorlanes.dynamicisland

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Date
import kotlin.math.min

/** A "pílula" preta + as duas camadas de conteúdo (compacta e expandida). */
@SuppressLint("ViewConstructor")
class IslandView(ctx: Context) : FrameLayout(ctx) {

    private val density = ctx.resources.displayMetrics.density
    fun dp(v: Int): Int = (v * density + 0.5f).toInt()

    private val bg = GradientDrawable().apply { setColor(Color.BLACK) }

    // ---- camada compacta (ícone à esquerda da câmera, info à direita)
    val compact = LinearLayout(ctx)
    private val cIcon = ImageView(ctx)
    private val cLeft = TextView(ctx)
    private val cRight = TextView(ctx)
    private val cDot = View(ctx)

    // ---- camada expandida (cartão da notificação)
    val expanded = LinearLayout(ctx)
    private val eIcon = ImageView(ctx)
    private val eApp = TextView(ctx)
    private val eTime = TextView(ctx)
    private val eTitle = TextView(ctx)
    private val eText = TextView(ctx)
    private val eActions = LinearLayout(ctx)

    var onActionClick: ((IslandAction) -> Unit)? = null

    init {
        background = bg
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
        clipChildren = true

        // compacta
        compact.orientation = LinearLayout.HORIZONTAL
        compact.gravity = Gravity.CENTER_VERTICAL
        compact.setPadding(dp(10), 0, dp(12), 0)
        cIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        roundClip(cIcon, dp(6))
        compact.addView(cIcon, LinearLayout.LayoutParams(dp(20), dp(20)))
        cLeft.setTextColor(Color.WHITE)
        cLeft.textSize = 12f
        cLeft.typeface = Typeface.DEFAULT_BOLD
        cLeft.maxLines = 1
        compact.addView(cLeft, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6) })
        compact.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        cRight.setTextColor(Color.WHITE)
        cRight.textSize = 12f
        cRight.typeface = Typeface.DEFAULT_BOLD
        cRight.maxLines = 1
        compact.addView(cRight, LinearLayout.LayoutParams(-2, -2))
        cDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.GREEN) }
        compact.addView(cDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { leftMargin = dp(4) })
        compact.alpha = 0f
        addView(compact, LayoutParams(dp(200), dp(32), Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        // expandida
        expanded.orientation = LinearLayout.VERTICAL
        expanded.setPadding(dp(16), dp(14), dp(16), dp(16))

        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.TOP
        eIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        roundClip(eIcon, dp(12))
        row.addView(eIcon, LinearLayout.LayoutParams(dp(44), dp(44)))

        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        val header = LinearLayout(ctx)
        header.orientation = LinearLayout.HORIZONTAL
        eApp.setTextColor(0xFF9A9AA0.toInt())
        eApp.textSize = 12f
        eApp.maxLines = 1
        eApp.ellipsize = TextUtils.TruncateAt.END
        header.addView(eApp, LinearLayout.LayoutParams(0, -2, 1f))
        eTime.setTextColor(0xFF9A9AA0.toInt())
        eTime.textSize = 12f
        header.addView(eTime, LinearLayout.LayoutParams(-2, -2))
        col.addView(header)
        eTitle.setTextColor(Color.WHITE)
        eTitle.textSize = 15f
        eTitle.typeface = Typeface.DEFAULT_BOLD
        eTitle.maxLines = 1
        eTitle.ellipsize = TextUtils.TruncateAt.END
        col.addView(eTitle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(1) })
        eText.setTextColor(0xFFDCDCE0.toInt())
        eText.textSize = 14f
        eText.maxLines = 4
        eText.ellipsize = TextUtils.TruncateAt.END
        eText.setLineSpacing(0f, 1.1f)
        col.addView(eText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
        expanded.addView(row, LinearLayout.LayoutParams(-1, -2))

        eActions.orientation = LinearLayout.HORIZONTAL
        expanded.addView(eActions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        expanded.alpha = 0f
        addView(expanded, LayoutParams(dp(300), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }

    private fun roundClip(v: View, radius: Int) {
        v.background = GradientDrawable().apply { cornerRadius = radius.toFloat(); setColor(0xFF2C2C2E.toInt()) }
        v.outlineProvider = ViewOutlineProvider.BACKGROUND
        v.clipToOutline = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bg.cornerRadius = min(h / 2f, dp(36).toFloat())
        invalidateOutline()
    }

    fun setCalibration(on: Boolean) {
        if (on) bg.setStroke(dp(1), 0xFFFF453A.toInt()) else bg.setStroke(0, Color.TRANSPARENT)
    }

    fun setLayerSizes(compactW: Int, compactH: Int, expandedW: Int) {
        (compact.layoutParams as LayoutParams).let {
            if (it.width != compactW || it.height != compactH) {
                it.width = compactW; it.height = compactH; compact.layoutParams = it
            }
        }
        (expanded.layoutParams as LayoutParams).let {
            if (it.width != expandedW) {
                it.width = expandedW; expanded.layoutParams = it
            }
        }
    }

    fun measureExpanded(width: Int): Int {
        expanded.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        return expanded.measuredHeight
    }

    fun bindCompact(icon: Drawable?, left: String?, leftColor: Int, right: String?, rightColor: Int, dot: Int?) {
        cIcon.setImageDrawable(icon)
        cIcon.visibility = if (icon != null) VISIBLE else GONE
        cLeft.text = left ?: ""
        cLeft.setTextColor(leftColor)
        cLeft.visibility = if (left.isNullOrEmpty()) GONE else VISIBLE
        cRight.text = right ?: ""
        cRight.setTextColor(rightColor)
        cRight.visibility = if (right.isNullOrEmpty()) GONE else VISIBLE
        if (dot != null) {
            (cDot.background as GradientDrawable).setColor(dot)
            cDot.visibility = VISIBLE
        } else {
            cDot.visibility = GONE
        }
    }

    fun bindExpanded(e: IslandEvent, hideContent: Boolean) {
        eIcon.setImageDrawable(e.largeIcon ?: e.appIcon)
        eApp.text = e.appName
        val age = System.currentTimeMillis() - e.time
        eTime.text = if (age < 60_000) "agora" else DateFormat.getTimeFormat(context).format(Date(e.time))
        if (hideContent) {
            eTitle.text = e.appName
            eText.text = "Nova notificação"
        } else {
            eTitle.text = e.title.ifEmpty { e.appName }
            eText.text = e.text
        }
        eText.visibility = if (eText.text.isNullOrEmpty()) GONE else VISIBLE

        eActions.removeAllViews()
        val acts = if (hideContent) emptyList() else e.actions
        eActions.visibility = if (acts.isEmpty()) GONE else VISIBLE
        acts.forEachIndexed { i, a ->
            val b = TextView(context)
            b.text = a.title
            b.setTextColor(Color.WHITE)
            b.textSize = 13f
            b.typeface = Typeface.DEFAULT_BOLD
            b.gravity = Gravity.CENTER
            b.maxLines = 1
            b.ellipsize = TextUtils.TruncateAt.END
            b.setPadding(dp(8), dp(9), dp(8), dp(9))
            b.background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat(); setColor(0xFF2C2C2E.toInt())
            }
            b.setOnClickListener { onActionClick?.invoke(a) }
            eActions.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (i > 0) leftMargin = dp(8)
            })
        }
    }
}
