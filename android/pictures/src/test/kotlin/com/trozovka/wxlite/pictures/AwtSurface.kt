package com.trozovka.wxlite.pictures

import com.trozovka.wxlite.chart.ChartSurface
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * [ChartSurface] on a plain picture, with the Java drawing that every
 * computer has. The chart test draws the real chart through it and saves a
 * PNG, so the chart can be looked at without a phone.
 */
class AwtSurface(val width: Int, val height: Int) : ChartSurface {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    private val g = image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
    }
    private var path = Path2D.Float()

    /** How many times each kind of call was made: the tests read these. */
    var texts = ArrayList<String>()

    private fun stroke(width: Float, dash: FloatArray? = null) =
        BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, dash, 0f)

    override fun pathStart() { path = Path2D.Float() }
    override fun pathMove(x: Float, y: Float) = path.moveTo(x, y)
    override fun pathLine(x: Float, y: Float) = path.lineTo(x, y)
    override fun pathClose() = path.closePath()

    override fun pathFill(color: Int, antiAlias: Boolean) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, if (antiAlias) RenderingHints.VALUE_ANTIALIAS_ON else RenderingHints.VALUE_ANTIALIAS_OFF)
        g.color = Color(color, true)
        g.fill(path)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    }

    override fun pathStroke(color: Int, width: Float, dash: FloatArray?) {
        g.color = Color(color, true)
        g.stroke = stroke(width, dash)
        g.draw(path)
    }

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        g.color = Color(color, true)
        g.stroke = stroke(width)
        g.draw(Line2D.Float(x1, y1, x2, y2))
    }

    override fun circle(cx: Float, cy: Float, radius: Float, color: Int, fill: Boolean, width: Float) {
        g.color = Color(color, true)
        val shape = Ellipse2D.Float(cx - radius, cy - radius, radius * 2, radius * 2)
        if (fill) g.fill(shape) else { g.stroke = stroke(width); g.draw(shape) }
    }

    override fun rect(left: Float, top: Float, right: Float, bottom: Float, color: Int, fill: Boolean, width: Float) {
        g.color = Color(color, true)
        val shape = Rectangle2D.Float(left, top, right - left, bottom - top)
        if (fill) g.fill(shape) else { g.stroke = stroke(width); g.draw(shape) }
    }

    private fun font(size: Float, bold: Boolean) = Font("DejaVu Sans", if (bold) Font.BOLD else Font.PLAIN, 1).deriveFont(size)

    override fun text(text: String, x: Float, y: Float, size: Float, color: Int, align: Int, bold: Boolean, halo: Int) {
        texts.add(text)
        val f = font(size, bold)
        g.font = f
        val w = g.fontMetrics.stringWidth(text)
        val left = when (align) { 0 -> x; 2 -> x - w; else -> x - w / 2f }
        if (halo != 0) {
            val outline = f.createGlyphVector(g.fontRenderContext, text).getOutline(left, y)
            g.color = Color(halo, true)
            g.stroke = stroke(size * 0.32f)
            g.draw(outline)
        }
        g.color = Color(color, true)
        g.drawString(text, left, y)
    }

    override fun textWidth(text: String, size: Float, bold: Boolean): Float {
        g.font = font(size, bold)
        return g.fontMetrics.stringWidth(text).toFloat()
    }

    fun save(file: File) {
        file.parentFile?.mkdirs()
        ImageIO.write(image, "png", file)
    }
}
