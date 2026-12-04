package com.dongyi.manhuang

import java.io.File

/**
 * Protocol-driven client flow. A stage advances only after the corresponding
 * server response or local animation completion has actually occurred.
 *
 * Order: server selection -> login -> gate opening -> character selection /
 * creation -> start request -> game-server connection -> notice -> game data.
 */
enum class LegacyFlowStage {
    SERVER_SELECT,
    LOGIN,
    REGISTER,
    GATE_OPENING,
    WAITING_CHARACTER_LIST,
    CHARACTER_SELECT,
    CHARACTER_CREATING,
    CHARACTER_CREATE_PENDING,
    GAME_SERVER_CONNECTING,
    WAITING_NOTICE,
    LOGIN_NOTICE,
    WAITING_GAME_DATA,
    GAME
}

enum class LegacyFlowAction {
    SERVER_SELECTED,
    OPEN_REGISTER,
    BACK_TO_LOGIN,
    LOGIN_ACCEPTED,
    LOGIN_REJECTED,
    GATE_ANIMATION_FINISHED,
    CHARACTER_LIST_RECEIVED,
    OPEN_CHARACTER_CREATION,
    CANCEL_CHARACTER_CREATION,
    SUBMIT_CHARACTER_CREATION,
    CHARACTER_CREATED,
    START_SELECTED_CHARACTER,
    GAME_SERVER_CONNECTED,
    NOTICE_RECEIVED,
    NOTICE_CONFIRMED,
    GAME_DATA_RECEIVED,
    CONNECTION_FAILED,
    BACK_TO_SERVER_SELECT
}

class LegacyClientFlowController(
    initialStage: LegacyFlowStage = LegacyFlowStage.SERVER_SELECT
) {
    var stage: LegacyFlowStage = initialStage
        private set

    private var gateAnimationFinished = false
    private var characterListReceived = false

    fun dispatch(action: LegacyFlowAction): LegacyFlowStage {
        when (stage to action) {
            LegacyFlowStage.SERVER_SELECT to LegacyFlowAction.SERVER_SELECTED ->
                stage = LegacyFlowStage.LOGIN

            LegacyFlowStage.LOGIN to LegacyFlowAction.OPEN_REGISTER ->
                stage = LegacyFlowStage.REGISTER
            LegacyFlowStage.REGISTER to LegacyFlowAction.BACK_TO_LOGIN ->
                stage = LegacyFlowStage.LOGIN
            LegacyFlowStage.LOGIN to LegacyFlowAction.LOGIN_REJECTED ->
                stage = LegacyFlowStage.LOGIN
            LegacyFlowStage.LOGIN to LegacyFlowAction.LOGIN_ACCEPTED -> {
                gateAnimationFinished = false
                characterListReceived = false
                stage = LegacyFlowStage.GATE_OPENING
            }

            LegacyFlowStage.GATE_OPENING to LegacyFlowAction.GATE_ANIMATION_FINISHED -> {
                gateAnimationFinished = true
                stage = if (characterListReceived) {
                    LegacyFlowStage.CHARACTER_SELECT
                } else {
                    LegacyFlowStage.WAITING_CHARACTER_LIST
                }
            }
            LegacyFlowStage.GATE_OPENING to LegacyFlowAction.CHARACTER_LIST_RECEIVED -> {
                characterListReceived = true
                if (gateAnimationFinished) stage = LegacyFlowStage.CHARACTER_SELECT
            }
            LegacyFlowStage.WAITING_CHARACTER_LIST to LegacyFlowAction.CHARACTER_LIST_RECEIVED ->
                stage = LegacyFlowStage.CHARACTER_SELECT

            LegacyFlowStage.CHARACTER_SELECT to LegacyFlowAction.OPEN_CHARACTER_CREATION ->
                stage = LegacyFlowStage.CHARACTER_CREATING
            LegacyFlowStage.CHARACTER_CREATING to LegacyFlowAction.CANCEL_CHARACTER_CREATION ->
                stage = LegacyFlowStage.CHARACTER_SELECT
            LegacyFlowStage.CHARACTER_CREATING to LegacyFlowAction.SUBMIT_CHARACTER_CREATION ->
                stage = LegacyFlowStage.CHARACTER_CREATE_PENDING
            LegacyFlowStage.CHARACTER_CREATE_PENDING to LegacyFlowAction.CHARACTER_CREATED ->
                stage = LegacyFlowStage.CHARACTER_SELECT

            LegacyFlowStage.CHARACTER_SELECT to LegacyFlowAction.START_SELECTED_CHARACTER ->
                stage = LegacyFlowStage.GAME_SERVER_CONNECTING
            LegacyFlowStage.GAME_SERVER_CONNECTING to LegacyFlowAction.GAME_SERVER_CONNECTED ->
                stage = LegacyFlowStage.WAITING_NOTICE
            LegacyFlowStage.WAITING_NOTICE to LegacyFlowAction.NOTICE_RECEIVED ->
                stage = LegacyFlowStage.LOGIN_NOTICE
            LegacyFlowStage.LOGIN_NOTICE to LegacyFlowAction.NOTICE_CONFIRMED ->
                stage = LegacyFlowStage.WAITING_GAME_DATA
            LegacyFlowStage.WAITING_GAME_DATA to LegacyFlowAction.GAME_DATA_RECEIVED ->
                stage = LegacyFlowStage.GAME

            LegacyFlowStage.GAME_SERVER_CONNECTING to LegacyFlowAction.CONNECTION_FAILED,
            LegacyFlowStage.WAITING_NOTICE to LegacyFlowAction.CONNECTION_FAILED,
            LegacyFlowStage.WAITING_GAME_DATA to LegacyFlowAction.CONNECTION_FAILED ->
                stage = LegacyFlowStage.CHARACTER_SELECT

            LegacyFlowStage.LOGIN to LegacyFlowAction.BACK_TO_SERVER_SELECT,
            LegacyFlowStage.REGISTER to LegacyFlowAction.BACK_TO_SERVER_SELECT ->
                stage = LegacyFlowStage.SERVER_SELECT

            else -> Unit
        }
        return stage
    }
}

/** A WIL/WIX pair found in the user's original client Data directory. */
data class LegacyLibraryCandidate(
    val baseName: String,
    val wil: File,
    val wix: File,
    val bytes: Long
)

/**
 * Roles are semantic, not numeric. Frame indexes remain unmapped until verified
 * against the 10th-anniversary resource set and the user's approved screenshots.
 */
data class LegacySceneAssetMap(
    val stoneGateBackground: LegacyLibraryCandidate? = null,
    val mainMenuStoneSlab: LegacyLibraryCandidate? = null,
    val modeButtons: LegacyLibraryCandidate? = null,
    val loginPanel: LegacyLibraryCandidate? = null,
    val registrationPanel: LegacyLibraryCandidate? = null,
    val loginNoticeBoard: LegacyLibraryCandidate? = null,
    val noticeConfirmButton: LegacyLibraryCandidate? = null,
    val gateOpeningFrames: List<Int> = emptyList()
) {
    val isMainMenuMapped: Boolean
        get() = stoneGateBackground != null && mainMenuStoneSlab != null && modeButtons != null

    val isLoginMapped: Boolean
        get() = stoneGateBackground != null && loginPanel != null

    val isRegistrationMapped: Boolean
        get() = stoneGateBackground != null && registrationPanel != null

    val isNoticeMapped: Boolean
        get() = loginNoticeBoard != null && noticeConfirmButton != null

    val hasTenFrameGateAnimation: Boolean
        get() = gateOpeningFrames.size == 10
}

/**
 * Discovers real local libraries without assuming that library names or frame
 * indexes from another client release are valid for the 10th-anniversary client.
 */
object LegacyResourceDiscovery {
    private val preferredLibraryNames = listOf(
        "ChrSel", "Prguse", "Prguse2", "Title", "Login", "Notice", "NoticeBoard"
    )

    fun findPairedLibraries(dataDirectory: File): List<LegacyLibraryCandidate> {
        if (!dataDirectory.isDirectory) return emptyList()
        val files = dataDirectory.walkTopDown()
            .filter { it.isFile && (it.extension.equals("wil", true) || it.extension.equals("wix", true)) }
            .toList()
        val wilByBase = files.filter { it.extension.equals("wil", true) }
            .associateBy { canonical(it) }
        val wixByBase = files.filter { it.extension.equals("wix", true) }
            .associateBy { canonical(it) }

        return wilByBase.keys.intersect(wixByBase.keys)
            .mapNotNull { key ->
                val wil = wilByBase[key] ?: return@mapNotNull null
                val wix = wixByBase[key] ?: return@mapNotNull null
                LegacyLibraryCandidate(
                    baseName = wil.nameWithoutExtension,
                    wil = wil,
                    wix = wix,
                    bytes = wil.length() + wix.length()
                )
            }
            .sortedWith(
                compareBy<LegacyLibraryCandidate> {
                    val index = preferredLibraryNames.indexOfFirst { name ->
                        name.equals(it.baseName, ignoreCase = true)
                    }
                    if (index < 0) Int.MAX_VALUE else index
                }.thenBy { it.baseName.lowercase() }
            )
    }

    private fun canonical(file: File): String =
        file.nameWithoutExtension.lowercase().replace(" ", "")
}
