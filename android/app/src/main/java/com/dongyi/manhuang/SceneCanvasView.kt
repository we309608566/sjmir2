package com.dongyi.manhuang

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * Shared 800x600 logical game surface. Scene coordinates are independent of device pixels;
 * the surface preserves aspect ratio and centers the viewport (letterbox/pillarbox).
 */
interface GameScene {
    fun onEnter() {}
    fun onLeave() {}
    fun draw(canvas: Canvas, paint: Paint)
    fun onPointerDown(x: Float, y: Float): Boolean = false
    fun onPointerMove(x: Float, y: Float): Boolean = false
    fun onPointerUp(x: Float, y: Float): Boolean = false
    fun onPointerCancel(): Boolean = false
}

class SceneCanvasView(context: Context) : View(context) {
    companion object {
        const val LOGICAL_WIDTH = 800f
        const val LOGICAL_HEIGHT = 600f
    }

    private val scenePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var activeScene: GameScene? = null
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var pointerCaptured = false

    init {
        setBackgroundColor(Color.BLACK)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun setScene(scene: GameScene) {
        if (activeScene === scene) return
        activeScene?.onLeave()
        activeScene = scene
        scene.onEnter()
        invalidate()
    }

    fun currentScene(): GameScene? = activeScene

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scale = min(w / LOGICAL_WIDTH, h / LOGICAL_HEIGHT).coerceAtLeast(0.001f)
        offsetX = (w - LOGICAL_WIDTH * scale) / 2f
        offsetY = (h - LOGICAL_HEIGHT * scale) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.BLACK)
        val save = canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)
        activeScene?.draw(canvas, scenePaint)
        canvas.restoreToCount(save)
    }

    private fun logicalX(x: Float) = (x - offsetX) / scale
    private fun logicalY(y: Float) = (y - offsetY) / scale

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val scene = activeScene ?: return false
        val x = logicalX(event.x)
        val y = logicalY(event.y)
        val handled = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Ignore touches in the letterbox/pillarbox area instead of mapping them
                // to out-of-canvas coordinates and accidentally capturing a control.
                val insideCanvas = x >= 0f && y >= 0f &&
                    x < LOGICAL_WIDTH && y < LOGICAL_HEIGHT
                pointerCaptured = insideCanvas && scene.onPointerDown(x, y)
                pointerCaptured
            }
            MotionEvent.ACTION_MOVE -> pointerCaptured && scene.onPointerMove(x, y)
            MotionEvent.ACTION_UP -> {
                val wasCaptured = pointerCaptured
                pointerCaptured = false
                if (wasCaptured) {
                    scene.onPointerUp(x, y)
                    performClick()
                }
                wasCaptured
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasCaptured = pointerCaptured
                pointerCaptured = false
                if (wasCaptured) scene.onPointerCancel()
                wasCaptured
            }
            else -> false
        }
        if (handled) invalidate()
        return handled
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

/** Sprite draw helper shared by all scenes; source frame and destination are explicit. */
object ScenePainter {
    fun sprite(
        canvas: Canvas,
        paint: Paint,
        bitmap: Bitmap,
        x: Float,
        y: Float,
        width: Float = bitmap.width.toFloat(),
        height: Float = bitmap.height.toFloat(),
        alpha: Int = 255
    ) {
        paint.alpha = alpha.coerceIn(0, 255)
        canvas.drawBitmap(bitmap, null, RectF(x, y, x + width, y + height), paint)
        paint.alpha = 255
    }

    fun frame(
        canvas: Canvas,
        paint: Paint,
        bitmap: Bitmap,
        source: Rect,
        destination: RectF,
        alpha: Int = 255
    ) {
        paint.alpha = alpha.coerceIn(0, 255)
        canvas.drawBitmap(bitmap, source, destination, paint)
        paint.alpha = 255
    }
}

/**
 * A scene-owned image button. The owner supplies real WIL frames for normal/hover/pressed
 * states; this class deliberately does not substitute Android widgets or invent asset IDs.
 */
class SceneImageButton(
    val bounds: RectF,
    private val normal: Bitmap,
    private val pressed: Bitmap = normal,
    private val onClick: () -> Unit
) {
    private var pointerCaptured = false
    private var isPressed = false

    fun draw(canvas: Canvas, paint: Paint) {
        val frame = if (isPressed) pressed else normal
        ScenePainter.sprite(canvas, paint, frame, bounds.left, bounds.top, bounds.width(), bounds.height())
    }

    fun pointerDown(x: Float, y: Float): Boolean {
        pointerCaptured = bounds.contains(x, y)
        isPressed = pointerCaptured
        return pointerCaptured
    }

    /** Mirrors the original control's captured-pointer visual feedback. */
    fun pointerMove(x: Float, y: Float): Boolean {
        if (!pointerCaptured) return false
        isPressed = bounds.contains(x, y)
        return true
    }

    fun pointerUp(x: Float, y: Float): Boolean {
        val activate = pointerCaptured && bounds.contains(x, y)
        pointerCaptured = false
        isPressed = false
        if (activate) onClick()
        return activate
    }

    fun cancel() {
        pointerCaptured = false
        isPressed = false
    }
}

/** Owns scene transitions and guarantees leave-before-enter ordering. */
class SceneManager(private val surface: SceneCanvasView) {
    private var current: GameScene? = null

    fun changeTo(next: GameScene) {
        if (current === next) return
        current = next
        surface.setScene(next)
    }

    fun currentScene(): GameScene? = current

    fun close() {
        current = null
        surface.setScene(EmptyGameScene)
    }
}

object EmptyGameScene : GameScene {
    override fun draw(canvas: Canvas, paint: Paint) { canvas.drawColor(Color.BLACK) }
}
