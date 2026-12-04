package com.dongyi.manhuang

/** Classic Mir2 player action layout from lzxsz/MIR2 Actor.pas (THumanAction / HA). */
object CharacterAnimationSpec {
    data class Action(
        val id: Int,
        val label: String,
        val start: Int,
        val frameCount: Int,
        val skippedSlots: Int,
        val frameDurationMs: Int,
        /** Original TActionInfo.usetick; movement cadence, not animation frame delay. */
        val movementTicks: Int
    )

    // Values below are copied from the HA record in Actor.pas.
    // RushLeft/RushRight intentionally share the run block but use different local starts.
    val actions = listOf(
        Action(0, "站立", 0, 4, 4, 200, 0),
        Action(1, "行走", 64, 6, 2, 90, 2),
        Action(2, "跑步", 128, 6, 2, 120, 3),
        Action(3, "左冲", 128, 3, 5, 120, 3),
        Action(4, "右冲", 131, 3, 5, 120, 3),
        Action(5, "战斗姿态", 192, 1, 0, 200, 0),
        Action(6, "普通攻击", 200, 6, 2, 85, 0),
        Action(7, "重击", 264, 6, 2, 90, 0),
        Action(8, "强力攻击", 328, 8, 0, 70, 0),
        Action(9, "施法准备", 192, 6, 4, 70, 0),
        Action(10, "施法", 392, 6, 2, 60, 0),
        Action(11, "坐下", 456, 2, 0, 300, 0),
        Action(12, "受击", 472, 3, 5, 70, 0),
        Action(13, "死亡", 536, 4, 4, 120, 0)
    )

    fun frameIndex(action: Action, direction: Int, frame: Int, gender: Int): Int {
        require(direction in 0..7) { "Direction must be 0..7" }
        require(frame in 0 until action.frameCount) { "Frame is outside the action range" }
        require(gender in 0..1) { "Gender/dress must be 0 or 1" }
        return gender * 600 + action.start +
            direction * (action.frameCount + action.skippedSlots) + frame
    }
}
