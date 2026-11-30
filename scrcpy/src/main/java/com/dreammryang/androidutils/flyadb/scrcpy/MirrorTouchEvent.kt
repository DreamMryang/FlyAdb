package com.dreammryang.androidutils.flyadb.scrcpy

import android.view.MotionEvent

/**
 * 不可变的线程安全触控事件快照，用于跨线程向远端设备转发触控操作。
 *
 * @property actionMasked 屏蔽指针索引后的动作类型（如 `ACTION_DOWN`、`ACTION_MOVE`）。
 * @property x 触控点 X 坐标。
 * @property y 触控点 Y 坐标。
 * @property pressure 触控压力值（`0.0..1.0`）。
 * @property pointerId 指针 ID。
 * @property actionButton 触发动作的鼠标/手写笔按键。
 * @property buttons 当前按下的按键状态掩码。
 * @property surfaceWidth 触发事件时渲染视图的宽度。
 * @property surfaceHeight 触发事件时渲染视图的高度。
 */
data class MirrorTouchEvent(
    val actionMasked: Int,
    val x: Float,
    val y: Float,
    val pressure: Float,
    val pointerId: Int,
    val actionButton: Int,
    val buttons: Int,
    val surfaceWidth: Int,
    val surfaceHeight: Int,
) {
    /** 当前事件是否为移动事件。 */
    val isMove: Boolean
        get() = actionMasked == MotionEvent.ACTION_MOVE

    companion object {
        /**
         * 从 Android [MotionEvent] 中提取指定指针索引的触控快照。
         *
         * @param event 原始 Android 触控事件。
         * @param surfaceWidth 当前视图宽度。
         * @param surfaceHeight 当前视图高度。
         * @param index 要提取的指针索引，默认为当前动作触发的指针索引。
         * @return 转换后的不可变快照；若动作不受支持或无指针则返回 `null`。
         */
        fun from(
            event: MotionEvent,
            surfaceWidth: Int,
            surfaceHeight: Int,
            index: Int = event.actionIndex,
        ): MirrorTouchEvent? {
            if (ScrcpyProtocol.motionAction(event.actionMasked) == null) return null
            if (event.pointerCount == 0) return null
            val pointerIndex = index.coerceIn(0, event.pointerCount - 1)
            return MirrorTouchEvent(
                actionMasked = event.actionMasked,
                x = event.getX(pointerIndex),
                y = event.getY(pointerIndex),
                pressure = event.getPressure(pointerIndex),
                pointerId = event.getPointerId(pointerIndex),
                actionButton = event.actionButton,
                buttons = event.buttonState,
                surfaceWidth = surfaceWidth,
                surfaceHeight = surfaceHeight,
            )
        }
    }
}
