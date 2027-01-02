package io.github.fate_grand_automata.ui.launcher

sealed class ScriptLauncherResponse {
    data object Cancel : ScriptLauncherResponse()
    data class FP(val limit: Int?) : ScriptLauncherResponse()
    data class Lottery(val giftBox: GiftBox?) : ScriptLauncherResponse()

    data class GiftBox(val maxGoldEmberStackSize: Int, val maxGoldEmberTotalCount: Int) : ScriptLauncherResponse()

    data class CEBomb(val targetRarity: Int) : ScriptLauncherResponse()
    data object SupportImageMaker : ScriptLauncherResponse()
    data object Battle : ScriptLauncherResponse()

    data object ServantEnhancement : ScriptLauncherResponse()

    /** A split preset was picked: close, fit the screenshots to the new game area and open the launcher again. */
    data object Reopen : ScriptLauncherResponse()

    /** As [Reopen], but finds FGO's window on a screenshot while the launcher is closed. */
    data object FindFgo : ScriptLauncherResponse()

    /**
     * Starts the skill upgrade with the levels chosen in the launcher.
     *
     * @param targetLevels one per skill, in skill order
     */
    data class Skill(val targetLevels: List<Int>) : ScriptLauncherResponse()
}

class ScriptLauncherResponseBuilder(val canBuild: () -> Boolean, val build: () -> ScriptLauncherResponse)
