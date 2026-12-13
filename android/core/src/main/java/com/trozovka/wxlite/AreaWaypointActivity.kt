package com.trozovka.wxlite

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.trozovka.wxlite.chart.Coordinates
import com.trozovka.wxlite.data.AreaPoint
import com.trozovka.wxlite.data.AreaStore
import com.trozovka.wxlite.data.WaypointInput
import com.trozovka.wxlite.data.WaypointList

/**
 * The route screen: a list of waypoints in degrees and minutes. Add waypoint
 * puts a new one at the end (up to 50), Delete takes one out and Undo puts it
 * back. The chart joins the waypoints in this order, and the weather is
 * downloaded for the sea areas the route passes through.
 */
class AreaWaypointActivity : Activity() {
    private lateinit var areaStore: AreaStore
    private lateinit var list: WaypointList<WaypointRow>
    private lateinit var listBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var countLabel: TextView
    private lateinit var addBtn: Button
    private lateinit var undoBar: LinearLayout
    private lateinit var undoLabel: TextView

    private class WaypointRow(
        val card: LinearLayout,
        val title: TextView,
        val latDeg: EditText,
        val latMin: EditText,
        val latHemi: Button,
        val lonDeg: EditText,
        val lonMin: EditText,
        val lonHemi: Button,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        areaStore = AreaStore(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(TEAL_BAR)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        top.addView(
            TextView(this).apply { text = "Route"; textSize = 20f; setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        countLabel = TextView(this).apply { textSize = 14f; setTextColor(Color.WHITE) }
        top.addView(countLabel)
        top.addView(Pages.helpButton(this, 22f) {
            startActivity(android.content.Intent(this, HowToActivity::class.java).putExtra(MainActivity.EXTRA_TIER, intent.getStringExtra(MainActivity.EXTRA_TIER)))
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
        root.addView(top)

        scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox)

        addBtn = Button(this).apply {
            text = "Add waypoint"
            setOnClickListener { onAddClicked() }
        }
        content.addView(addBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val deleteAllBtn = Button(this).apply {
            text = "Delete all"
            backgroundTintList = android.content.res.ColorStateList.valueOf(MUTED_ORANGE)
            setOnClickListener { onDeleteAllClicked() }
        }
        content.addView(
            deleteAllBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) },
        )
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Shown after a delete, until the next action: what was deleted and the way back.
        undoBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.rgb(55, 71, 79))
            setPadding(dp(16), dp(4), dp(8), dp(4))
            visibility = View.GONE
        }
        undoLabel = TextView(this).apply { textSize = 15f; setTextColor(Color.WHITE) }
        undoBar.addView(undoLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        undoBar.addView(Button(this).apply {
            text = "Undo"
            setOnClickListener { onUndoClicked() }
        })
        root.addView(undoBar)

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
            setBackgroundColor(Color.rgb(38, 50, 56))
        }
        bottom.addView(Button(this).apply {
            text = "Cancel"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(Button(this).apply {
            text = "Save"
            setOnClickListener { onSaveClicked() }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f))
        root.addView(bottom)

        // Start with the saved route, or with one empty waypoint ready to fill in.
        // After a turn of the phone the rows come back as they were typed, saved or not.
        val typed = savedInstanceState?.getStringArrayList(STATE_ROWS)
        list = if (typed != null) {
            WaypointList(typed.map { text ->
                val parts = text.split('|')
                buildRow(null).also { row ->
                    if (parts.size == 6) {
                        row.latDeg.setText(parts[0]); row.latMin.setText(parts[1]); row.latHemi.text = parts[2]
                        row.lonDeg.setText(parts[3]); row.lonMin.setText(parts[4]); row.lonHemi.text = parts[5]
                    }
                }
            })
        } else {
            WaypointList(areaStore.get().map { buildRow(it) })
        }
        if (list.size == 0 && typed == null) list.add(buildRow(null))
        for (row in list.items) listBox.addView(row.card)
        refresh()

        setContentView(root)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_ROWS, ArrayList(list.items.map { row ->
            listOf(row.latDeg.text, row.latMin.text, row.latHemi.text, row.lonDeg.text, row.lonMin.text, row.lonHemi.text).joinToString("|")
        }))
    }

    /** Numbers the waypoints anew and shows how many there are. */
    private fun refresh() {
        list.items.forEachIndexed { i, row -> row.title.text = "Waypoint ${i + 1}" }
        countLabel.text = "${list.size} of ${list.max}"
        addBtn.isEnabled = list.canAdd
        undoBar.visibility = if (list.canUndo) View.VISIBLE else View.GONE
    }

    private fun onAddClicked() {
        list.forgetUndo()
        val row = buildRow(null)
        if (!list.add(row)) {
            Toast.makeText(this, "${list.max} waypoints is the most.", Toast.LENGTH_SHORT).show()
            return
        }
        listBox.addView(row.card)
        refresh()
        row.latDeg.requestFocus()
        scroll.post { scroll.smoothScrollTo(0, row.card.top) }
    }

    private fun onDeleteClicked(row: WaypointRow) {
        val index = list.items.indexOf(row)
        if (index < 0) return
        list.removeAt(index)
        listBox.removeView(row.card)
        undoLabel.text = "Waypoint ${index + 1} deleted"
        refresh()
    }

    private fun onDeleteAllClicked() {
        if (list.size == 0) {
            Toast.makeText(this, "No waypoints to delete.", Toast.LENGTH_SHORT).show()
            return
        }
        val count = list.size
        list.clear()
        listBox.removeAllViews()
        undoLabel.text = if (count == 1) "1 waypoint deleted" else "$count waypoints deleted"
        refresh()
    }

    private fun onUndoClicked() {
        list.undo()
        listBox.removeAllViews()
        for (row in list.items) listBox.addView(row.card)
        refresh()
        Toast.makeText(this, "Put back.", Toast.LENGTH_SHORT).show()
    }

    private fun buildRow(existing: AreaPoint?): WaypointRow {
        // Each waypoint is its own card, so its Delete button can never be taken for the next waypoint's.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(46, 60, 67))
                setStroke(dp(1), Color.rgb(84, 110, 122))
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, dp(6), 0, dp(10)) }
        }

        val headerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(this).apply { textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD) }
        headerRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val deleteBtn = Button(this).apply {
            text = "Delete"
            isAllCaps = false
            isSingleLine = true
            textSize = 14f
            // Muted orange: clearly "remove" but not alarming.
            backgroundTintList = android.content.res.ColorStateList.valueOf(MUTED_ORANGE)
        }
        headerRow.addView(deleteBtn, LinearLayout.LayoutParams(dp(BUTTON_DP), LinearLayout.LayoutParams.WRAP_CONTENT))
        card.addView(headerRow)

        val latDm = existing?.let { Coordinates.decimalToDegMin(it.lat) }
        val lonDm = existing?.let { Coordinates.decimalToDegMin(it.lon) }

        val latDeg = degreesInput(maxLength = 2, hint = "dd")
        val latMin = minutesInput(hint = "mm.m")
        val latHemi = hemisphereButton(if (latDm?.positive == false) "S" else "N", "N", "S")
        latDm?.let {
            latDeg.setText(it.degrees.toString())
            latMin.setText("%.1f".format(java.util.Locale.US, it.minutes))
        }
        autoAdvance(latDeg, latMin, maxLength = 2)
        card.addView(coordinateRow("Lat", latDeg, latMin, latHemi))

        val lonDeg = degreesInput(maxLength = 3, hint = "ddd")
        val lonMin = minutesInput(hint = "mm.m")
        val lonHemi = hemisphereButton(if (lonDm?.positive == false) "W" else "E", "E", "W")
        lonDm?.let {
            lonDeg.setText(it.degrees.toString())
            lonMin.setText("%.1f".format(java.util.Locale.US, it.minutes))
        }
        autoAdvance(lonDeg, lonMin, maxLength = 3)
        card.addView(coordinateRow("Lon", lonDeg, lonMin, lonHemi))

        val row = WaypointRow(card, title, latDeg, latMin, latHemi, lonDeg, lonMin, lonHemi)
        deleteBtn.setOnClickListener { onDeleteClicked(row) }
        return row
    }

    private fun coordinateRow(label: String, degrees: EditText, minutes: EditText, hemisphere: Button): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply { text = label }, LinearLayout.LayoutParams(dp(LABEL_DP), LinearLayout.LayoutParams.WRAP_CONTENT))
        row.addView(degrees)
        row.addView(TextView(this).apply { text = "°" })
        row.addView(minutes)
        row.addView(TextView(this).apply { text = "'" })
        // The spacer pushes N/S and E/W to the right edge, in one column with Delete.
        row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(hemisphere, LinearLayout.LayoutParams(dp(BUTTON_DP), LinearLayout.LayoutParams.WRAP_CONTENT))
        return row
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun degreesInput(maxLength: Int, hint: String): EditText = EditText(this).apply {
        this.hint = hint
        inputType = InputType.TYPE_CLASS_NUMBER
        filters = arrayOf(InputFilter.LengthFilter(maxLength))
        setEms(maxLength)
    }

    private fun minutesInput(hint: String): EditText = EditText(this).apply {
        this.hint = hint
        // Takes a comma as well as a point, for phones set to a language that writes 12,5.
        keyListener = DigitsKeyListener.getInstance("0123456789.,")
        setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        filters = arrayOf(InputFilter.LengthFilter(4))
        setEms(4)
    }

    /** Changes between the two hemisphere letters on each press: N to S, E to W. */
    private fun hemisphereButton(initial: String, positiveLabel: String, negativeLabel: String): Button =
        Button(this).apply {
            text = initial
            setOnClickListener {
                this.text = if (this.text == positiveLabel) negativeLabel else positiveLabel
            }
        }

    /** Moves on to the minutes as soon as the degrees are full, so there is nothing to tap between them. */
    private fun autoAdvance(degreesField: EditText, minutesField: EditText, maxLength: Int) {
        degreesField.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if ((s?.length ?: 0) >= maxLength && degreesField.hasFocus()) {
                        minutesField.requestFocus()
                    }
                }
            },
        )
    }

    private fun onSaveClicked() {
        val typed = list.items.map { row ->
            WaypointInput.Typed(
                row.latDeg.text.toString(), row.latMin.text.toString(), row.latHemi.text == "N",
                row.lonDeg.text.toString(), row.lonMin.text.toString(), row.lonHemi.text == "E",
            )
        }
        when (val result = WaypointInput.check(typed)) {
            is WaypointInput.Result.Problem -> {
                // Not saved: say which waypoint and what is missing, and put the cursor there.
                val row = list.items[result.index]
                val box = when (result.box) {
                    WaypointInput.Box.LAT_DEG -> row.latDeg
                    WaypointInput.Box.LAT_MIN -> row.latMin
                    WaypointInput.Box.LON_DEG -> row.lonDeg
                    WaypointInput.Box.LON_MIN -> row.lonMin
                }
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                box.requestFocus()
                box.error = result.message
                scroll.post { scroll.smoothScrollTo(0, row.card.top) }
            }
            is WaypointInput.Result.Ok -> {
                areaStore.save(result.points)
                Toast.makeText(this, WaypointInput.savedMessage(result.points.size), Toast.LENGTH_SHORT).show()
                setResult(RESULT_OK)
                finish()
            }
        }
    }

    companion object {
        private const val STATE_ROWS = "rows"
        private const val BUTTON_DP = 88
        private const val LABEL_DP = 44
        private val MUTED_ORANGE = Color.rgb(201, 123, 74)
        private val TEAL_BAR = Color.rgb(0, 105, 92)
    }
}
