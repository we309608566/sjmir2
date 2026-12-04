package com.dongyi.manhuang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

/**
 * Bridges the Delphi-style control tree to the shared 800x600 scene surface.
 * The root is the logical canvas; every child keeps its local coordinates and
 * native WIL dimensions. SceneCanvasView performs the only device scaling.
 */
class LegacyControlScene(
    val root: LegacyControl = LegacyControl(
        0f,
        0f,
        SceneCanvasView.LOGICAL_WIDTH,
        SceneCanvasView.LOGICAL_HEIGHT
    ),
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
) : GameScene {
    override fun draw(canvas: Canvas, paint: Paint) {
        root.drawTree(canvas, this.paint)
    }

    override fun onPointerDown(x: Float, y: Float): Boolean =
        root.pointerDownScene(x, y)

    override fun onPointerMove(x: Float, y: Float): Boolean =
        root.pointerMoveScene(x, y)

    override fun onPointerUp(x: Float, y: Float): Boolean =
        root.pointerUpScene(x, y)

    override fun onPointerCancel(): Boolean {
        root.pointerCancelScene()
        return true
    }
}

/**
 * A decoded WIL frame with its original header metadata kept alongside the bitmap.
 * drawX/drawY are not discarded during decoding; the caller chooses an explicit
 * anchor and this control applies the source frame's offsets relative to it.
 */
data class LegacyFrameAsset(
    val bitmap: Bitmap,
    val info: WilLibrary.FrameInfo
) {
    init {
        require(bitmap.width == info.width && bitmap.height == info.height) {
            "WIL bitmap dimensions do not match frame metadata"
        }
    }
}

/** Native-size WIL frame positioned from an explicit scene-space anchor. */
class LegacyFrameControl(
    anchorX: Float,
    anchorY: Float,
    frame: LegacyFrameAsset,
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
) : LegacyImageControl(
    anchorX + frame.info.drawX,
    anchorY + frame.info.drawY,
    frame.bitmap,
    paint
) {
    val frameInfo: WilLibrary.FrameInfo = frame.info
    val anchorX: Float = anchorX
    val anchorY: Float = anchorY
}

/**
 * Normal/pressed frames can have different WIL offsets. Their visual origins are
 * calculated from the same anchor so the pressed artwork does not jump.
 */
class LegacyFrameButton(
    anchorX: Float,
    anchorY: Float,
    private val normal: LegacyFrameAsset,
    private val pressed: LegacyFrameAsset,
    private val onClick: () -> Unit,
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
) : LegacyControl(
    anchorX + normal.info.drawX,
    anchorY + normal.info.drawY,
    normal.info.width.toFloat(),
    normal.info.height.toFloat()
) {
    private val anchorX = anchorX
    private val anchorY = anchorY
    var isDown: Boolean = false
        private set

    init {
        hitBitmap = normal.bitmap
        pixelPerfectHit = true
    }

    override fun drawSelf(canvas: Canvas, paint: Paint) {
        val frame = if (isDown) pressed else normal
        canvas.drawBitmap(
            frame.bitmap,
            anchorX - sceneX() + frame.info.drawX,
            anchorY - sceneY() + frame.info.drawY,
            this.paint
        )
    }

    private fun hit(x: Float, y: Float): Boolean {
        val localX = x - (normal.info.drawX - normal.info.drawX)
        val localY = y - (normal.info.drawY - normal.info.drawY)
        if (localX < 0f || localY < 0f ||
            localX >= normal.info.width || localY >= normal.info.height) return false
        return (normal.bitmap.getPixel(localX.toInt(), localY.toInt()) ushr 24) != 0
    }

    override fun onPointerDownLocal(x: Float, y: Float): Boolean {
        isDown = hit(x, y)
        return isDown
    }

    override fun onPointerMoveLocal(x: Float, y: Float): Boolean {
        isDown = hit(x, y)
        return true
    }

    override fun onPointerUpLocal(x: Float, y: Float): Boolean {
        val activate = hit(x, y)
        isDown = false
        if (activate) onClick()
        return true
    }

    override fun onPointerCancelLocal() {
        isDown = false
    }
}
