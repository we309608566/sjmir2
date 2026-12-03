package com.dongyi.manhuang

/** Classic Mir2 player action layout from lzxsz/MIR2 Actor.pas (THumanAction / HA). */
object CharacterAnimationSpec {
    data class Action(
        val id: Int,
        val label: String,
        val start: Int,
        val frameCount: Int,
        val skippedSlots: Int,
        val frameDurationMs: Int
    )

    val actions = listOf(
        Action(0, "站立", 0, 4, 4, 200),
        Action(1, "行走", 64, 6, 2, 90),
        Action(2, "跑步", 128, 6, 2, 120),
        Action(3, "战斗姿态", 192, 1, 0, 200),
        Action(4, "普通攻击", 200, 6, 2, 85),
        Action(5, "重击", 264, 6, 2, 90),
        Action(6, "强力攻击", 328, 8, 0, 70),
        Action(7, "施法准备", 192, 6, 4, 70),
        Action(8, "施法", 392, 6, 2, 60),
        Action(9, "坐下", 456, 2, 0, 300),
        Action(10, "受击", 472, 3, 5, 70),
        Action(11, "死亡", 536, 4, 4, 120)
    )

    fun frameIndex(action: Action, direction: Int, frame: Int, gender: Int): Int {
        require(direction in 0..7) { "Direction must be 0..7" }
        require(frame in 0 until action.frameCount) { "Frame is outside the action range" }
        require(gender in 0..1) { "Gender/dress must be 0 or 1" }
        return gender * 600 + action.start +
            direction * (action.frameCount + action.skippedSlots) + frame
    }
}
