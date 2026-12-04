package com.dongyi.manhuang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/**
 * Delphi-style control tree for the original 800x600 scene.
 *
 * Child coordinates are relative to their parent. Drawing and hit testing use the same
 * accumulated offsets, so moving a panel also moves every child and its hit region.
 * Bitmaps are drawn at native pixel size unless an explicit scale is supplied.
 */
open class LegacyControl(
    var x: Float,
    var y: Float,
    var width: Float,
    var height: Float
) {
    var parent: LegacyControl? = null
        private set
    val children: MutableList<LegacyControl> = mutableListOf()
    var visible: Boolean = true
    var enabled: Boolean = true
    var hitBitmap: Bitmap? = null
    var pixelPerfectHit: Boolean = false

    private var captured: LegacyControl? = null

    fun addChild(child: LegacyControl) {
        require(child !== this) { "A control cannot parent itself" }
        child.parent?.children?.remove(child)
        child.parent = this
        children.add(child)
    }

    fun removeChild(child: LegacyControl) {
        if (children.remove(child)) child.parent = null
    }

    fun sceneX(): Float = (parent?.sceneX() ?: 0f) + x
    fun sceneY(): Float = (parent?.sceneY() ?: 0f) + y

    protected open fun drawSelf(canvas: Canvas, paint: Paint) {}

    fun drawTree(canvas: Canvas, paint: Paint) {
        if (!visible) return
        val save = canvas.save()
        canvas.translate(x, y)
        drawSelf(canvas, paint)
        // Later children are visually above earlier children and receive input first.
        children.forEach { it.drawTree(canvas, paint) }
        canvas.restoreToCount(save)
    }

    protected open fun onPointerDownLocal(x: Float, y: Float): Boolean = false
    protected open fun onPointerMoveLocal(x: Float, y: Float): Boolean = false
    protected open fun onPointerUpLocal(x: Float, y: Float): Boolean = false
    protected open fun onPointerCancelLocal() {}

    private fun containsScene(px: Float, py: Float): Boolean {
        if (!visible || !enabled) return false
        val lx = px - sceneX()
        val ly = py - sceneY()
        if (lx < 0f || ly < 0f || lx >= width || ly >= height) return false
        return true
    }

    private fun pixelHit(px: Float, py: Float): Boolean {
        if (!pixelPerfectHit) return true
        val bitmap = hitBitmap ?: return true
        if (bitmap.width <= 0 || bitmap.height <= 0 || width <= 0f || height <= 0f) return false
        val lx = px - sceneX()
        val ly = py - sceneY()
        val bx = (lx / width * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val by = (ly / height * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        return (bitmap.getPixel(bx, by) ushr 24) != 0
    }

    private fun deepestHit(px: Float, py: Float): LegacyControl? {
        // Parent bounds gate traversal, but transparent parent pixels must not block
        // child controls layered above the panel artwork.
        if (!containsScene(px, py)) return null
        for (child in children.asReversed()) {
            child.deepestHit(px, py)?.let { return it }
        }
        return if (pixelHit(px, py)) this else null
    }

    /** Call on the scene root with coordinates already converted to 800x600 space. */
    fun pointerDownScene(px: Float, py: Float): Boolean {
        captured?.onPointerCancelLocal()
        captured = null
        val target = deepestHit(px, py) ?: return false
        val handled = target.onPointerDownLocal(px - target.sceneX(), py - target.sceneY())
        if (handled) captured = target
        return handled
    }

    fun pointerMoveScene(px: Float, py: Float): Boolean {
        val target = captured ?: return false
        return target.onPointerMoveLocal(px - target.sceneX(), py - target.sceneY())
    }

    fun pointerUpScene(px: Float, py: Float): Boolean {
        val target = captured ?: return false
        captured = null
        return target.onPointerUpLocal(px - target.sceneX(), py - target.sceneY())
    }

    fun pointerCancelScene() {
        captured?.onPointerCancelLocal()
        captured = null
    }
}

/** A bitmap control that preserves the WIL frame's original pixel dimensions. */
open class LegacyImageControl(
    x: Float,
    y: Float,
    val bitmap: Bitmap,
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
    private val scaleX: Float = 1f,
    private val scaleY: Float = 1f
) : LegacyControl(x, y, bitmap.width * scaleX, bitmap.height * scaleY) {
    init {
        hitBitmap = bitmap
        pixelPerfectHit = true
    }

    override fun drawSelf(canvas: Canvas, paint: Paint) {
        canvas.drawBitmap(bitmap, null, RectF(0f, 0f, width, height), this.paint)
    }
}

/** Normal/pressed WIL frames with Delphi TDButton-like captured pointer behavior. */
class LegacyImageButton(
    x: Float,
    y: Float,
    private val normalFrame: Bitmap,
    private val pressedFrame: Bitmap = normalFrame,
    private val onClick: () -> Unit,
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
) : LegacyControl(x, y, normalFrame.width.toFloat(), normalFrame.height.toFloat()) {
    var isDown: Boolean = false
        private set

    init {
        hitBitmap = normalFrame
        pixelPerfectHit = true
    }

    override fun drawSelf(canvas: Canvas, paint: Paint) {
        val frame = if (isDown) pressedFrame else normalFrame
        canvas.drawBitmap(frame, null, RectF(0f, 0f, width, height), this.paint)
    }

    private fun isInsideImage(x: Float, y: Float): Boolean {
        if (x < 0f || y < 0f || x >= width || y >= height) return false
        if (width <= 0f || height <= 0f) return false
        val bx = (x / width * normalFrame.width).toInt().coerceIn(0, normalFrame.width - 1)
        val by = (y / height * normalFrame.height).toInt().coerceIn(0, normalFrame.height - 1)
        return (normalFrame.getPixel(bx, by) ushr 24) != 0
    }

    override fun onPointerDownLocal(x: Float, y: Float): Boolean {
        isDown = isInsideImage(x, y)
        return isDown
    }

    override fun onPointerMoveLocal(x: Float, y: Float): Boolean {
        isDown = isInsideImage(x, y)
        return true
    }

    override fun onPointerUpLocal(x: Float, y: Float): Boolean {
        val activate = isInsideImage(x, y)
        isDown = false
        if (activate) onClick()
        return true
    }

    override fun onPointerCancelLocal() {
        isDown = false
    }
}
