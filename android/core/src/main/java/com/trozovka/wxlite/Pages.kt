package com.trozovka.wxlite

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The look of the full pages (Settings, How to use), the same as in the other apps of the
 * series: a teal bar with a back arrow and the page name, and under it a page that scrolls.
 */
internal object Pages {
    val TEAL_BAR = Color.rgb(0, 105, 92)
    val SLATE = Color.rgb(38, 50, 56)
    val SLATE_RAISED = Color.rgb(55, 71, 79)
    val ON_DARK = Color.rgb(236, 239, 241)
    val QUIET = Color.rgb(176, 190, 197)
    val TEAL_TEXT = Color.rgb(128, 203, 196)

    fun dp(a: Activity, v: Float): Int = (v * a.resources.displayMetrics.density).toInt()

    /**
     * Sets up the page and returns the column to put its content in. The page keeps its place
     * when the phone is turned (the manifest stops the restart; the column simply gets wider).
     * [help] puts the Help button (?) at the right of the bar, where every screen has it.
     */
    fun page(a: Activity, title: String, help: (() -> Unit)? = null): LinearLayout {
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(SLATE)
        }
        val bar = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(TEAL_BAR)
            minimumHeight = dp(a, 56f)
        }
        bar.addView(TextView(a).apply {
            text = "←"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            contentDescription = "Back"
            background = ripple(Color.TRANSPARENT, 0f)
            setOnClickListener { a.finish() }
        }, LinearLayout.LayoutParams(dp(a, 56f), dp(a, 56f)))
        bar.addView(TextView(a).apply {
            text = title
            textSize = 20f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (help != null) bar.addView(helpButton(a, 22f, help), LinearLayout.LayoutParams(dp(a, 56f), dp(a, 56f)))
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val column = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 16f), dp(a, 16f), dp(a, 16f), dp(a, 24f))
        }
        val scroll = ScrollView(a).apply {
            id = View.generateViewId()      // with an id the scroll place is kept
            addView(column)
        }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        a.setContentView(root)
        return column
    }

    /** The Help button (?): top bar, right side, left of Settings, on every screen. Opens How to use. */
    fun helpButton(a: Activity, sizeSp: Float, onClick: () -> Unit): TextView = TextView(a).apply {
        text = "?"
        textSize = sizeSp
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        contentDescription = "Help"
        background = ripple(Color.TRANSPARENT, 0f)
        setOnClickListener { onClick() }
    }

    private fun ripple(color: Int, radiusPx: Float): RippleDrawable {
        val shape = GradientDrawable().apply { setColor(color); cornerRadius = radiusPx }
        val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = radiusPx }
        return RippleDrawable(ColorStateList.valueOf(Color.argb(70, 255, 255, 255)), shape, mask)
    }

    /** A full-width row that looks and acts like a button. Returns the line under the title, to change later. */
    fun row(a: Activity, column: LinearLayout, title: String, subtitle: String?, onClick: () -> Unit): TextView {
        val row = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(a, 60f)
            setPadding(dp(a, 16f), dp(a, 12f), dp(a, 12f), dp(a, 12f))
            background = ripple(SLATE_RAISED, dp(a, 12f).toFloat())
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val texts = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(a).apply {
            text = title
            textSize = 17f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
        })
        val under = TextView(a).apply {
            textSize = 13f
            setTextColor(QUIET)
            text = subtitle.orEmpty()
            visibility = if (subtitle == null) View.GONE else View.VISIBLE
        }
        texts.addView(under)
        // room between the words and the arrow, so a long line wraps before it
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(a, 16f) })
        row.addView(TextView(a).apply { text = "›"; textSize = 26f; setTextColor(QUIET); setPadding(dp(a, 4f), 0, dp(a, 4f), 0) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        column.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(a, 12f)
        })
        return under
    }

    /** A box like a row but not a button: something the page tells, with a line under it. */
    fun panel(a: Activity, column: LinearLayout, title: String, subtitle: String) {
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(a, 60f)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(a, 16f), dp(a, 12f), dp(a, 12f), dp(a, 12f))
            background = GradientDrawable().apply {
                setColor(SLATE)
                setStroke(dp(a, 1.5f), TEAL_TEXT)
                cornerRadius = dp(a, 12f).toFloat()
            }
        }
        box.addView(TextView(a).apply { text = title; textSize = 17f; setTextColor(TEAL_TEXT); setTypeface(typeface, Typeface.BOLD) })
        box.addView(TextView(a).apply { text = subtitle; textSize = 13f; setTextColor(QUIET) })
        column.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(a, 12f)
        })
    }

    fun heading(a: Activity, column: LinearLayout, text: String, topDp: Float = 20f) {
        column.addView(TextView(a).apply {
            this.text = text
            textSize = 15f
            letterSpacing = 0.06f
            setTextColor(TEAL_TEXT)
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(a, topDp)
            bottomMargin = dp(a, 6f)
        })
    }

    fun line(a: Activity, column: LinearLayout, text: CharSequence, sizeSp: Float = 16f, color: Int = ON_DARK): TextView {
        val view = TextView(a).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            setLineSpacing(0f, 1.25f)
        }
        column.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(a, 10f)
        })
        return view
    }
}
