package com.dongyi.manhuang

import java.io.File

/**
 * State model for the anniversary client's pre-game scene sequence.
 *
 * This intentionally contains no guessed WIL frame numbers. The 10th-anniversary
 * Data directory must be inspected and each visual role mapped before a scene
 * is allowed to render it.
 */
enum class LegacyFlowStage {
    MAIN_MENU,
    LOGIN,
    REGISTER,
    LOGIN_NOTICE,
    CHARACTER_SELECT,
    GATE_OPENING,
    GAME
}

enum class LegacyFlowAction {
    OPEN_LOGIN,
    OPEN_REGISTER,
    BACK_TO_LOGIN,
    LOGIN_ACCEPTED,
    NOTICE_CONFIRMED,
    CHARACTER_ACCEPTED,
    GATE_ANIMATION_FINISHED,
    BACK_TO_MAIN_MENU
}

class LegacyClientFlowController(
    initialStage: LegacyFlowStage = LegacyFlowStage.MAIN_MENU
) {
    var stage: LegacyFlowStage = initialStage
        private set

    fun dispatch(action: LegacyFlowAction): LegacyFlowStage {
        stage = when (stage to action) {
            LegacyFlowStage.MAIN_MENU to LegacyFlowAction.OPEN_LOGIN -> LegacyFlowStage.LOGIN
            LegacyFlowStage.LOGIN to LegacyFlowAction.OPEN_REGISTER -> LegacyFlowStage.REGISTER
            LegacyFlowStage.REGISTER to LegacyFlowAction.BACK_TO_LOGIN -> LegacyFlowStage.LOGIN
            LegacyFlowStage.LOGIN to LegacyFlowAction.LOGIN_ACCEPTED -> LegacyFlowStage.LOGIN_NOTICE
            LegacyFlowStage.LOGIN_NOTICE to LegacyFlowAction.NOTICE_CONFIRMED -> LegacyFlowStage.CHARACTER_SELECT
            LegacyFlowStage.CHARACTER_SELECT to LegacyFlowAction.CHARACTER_ACCEPTED -> LegacyFlowStage.GATE_OPENING
            LegacyFlowStage.GATE_OPENING to LegacyFlowAction.GATE_ANIMATION_FINISHED -> LegacyFlowStage.GAME
            LegacyFlowStage.LOGIN to LegacyFlowAction.BACK_TO_MAIN_MENU,
            LegacyFlowStage.REGISTER to LegacyFlowAction.BACK_TO_MAIN_MENU -> LegacyFlowStage.MAIN_MENU
            else -> stage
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
 * Roles are semantic, not numeric. Frame indexes remain null until verified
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
}

/**
 * Discovers real local libraries without assuming that a library name or frame
 * index from another client release is valid for the 2010 anniversary client.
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
