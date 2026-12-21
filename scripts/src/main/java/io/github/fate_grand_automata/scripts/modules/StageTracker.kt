package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.lib_automata.Region
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class StageTracker @Inject constructor(api: IFgoAutomataApi, private val state: BattleState) : IFgoAutomataApi by api {
    // The locations the wave counter was cut out with. Turning the phone replaces them.
    private var snapshotLocations: Locations? = null

    // In script pixels. More would let the total in "1/3" pass for the wave.
    private val slackAfterTurn = 10

    fun checkCurrentStage() {
        if (didStageChange()) {
            state.nextStage()

            takeStageSnapshot()
        } else if (snapshotLocations !== locations) {
            // Still the same wave. Later checks compare against the counter as it is cut out from now on.
            takeStageSnapshot()
        }
    }

    private fun didStageChange(): Boolean {
        // Font of stage count number is different per region
        val snapshot = state.stageCountSnapshot
            ?: return true

        /* The counter's place is measured from the Battle Menu button, which is found again after a turn and
           can come out a pixel different. That alone fails the match and would skip to the next wave's
           skills, so the first check after a turn looks a little around the counter too. */
        val currentLocations = locations
        val turned = snapshotLocations !== currentLocations
        val region = currentLocations.battle.master.stageCountRegion
            .let { if (turned) it.withSlack(slackAfterTurn) else it }

        val matched = if (prefs.stageCounterNew) {
            // Take a screenshot of stage counter region on current screen and extract white pixels
            region
                .getPattern("STAGE-COUNTER")
                .use { it.threshold(stageCounterThreshold) }
                .use { currentWithThreshold ->
                    // Matching the images which have background filtered out
                    val (image, template) = if (turned) {
                        currentWithThreshold to snapshot
                    } else {
                        snapshot to currentWithThreshold
                    }

                    image.findBestMatch(template, prefs.platformPrefs.minSimilarity) != null
                }
        } else {
            // Compare last screenshot with current screen to determine if stage changed or not.
            region.exists(
                snapshot,
                similarity = prefs.stageCounterSimilarity,
            )
        }

        // Turned during this very check, so it looked in the old place
        if (!matched && locations !== currentLocations) {
            return didStageChange()
        }

        return !matched
    }

    private fun Region.withSlack(slack: Int) = Region(x - slack, y - slack, width + 2 * slack, height + 2 * slack)

    private val stageCounterThreshold = 0.67

    private fun takeStageSnapshot() {
        snapshotLocations = locations
        val snapshot = locations.battle.master.stageCountRegion.getPattern("WAVE:${state.stage}")

        // Only there when the same wave is cut out again
        state.stageCountSnapshot?.close()
        state.stageCountSnapshot = if (prefs.stageCounterNew) {
            // Extract white pixels from the image which gets rid of the background.
            snapshot.use { it.threshold(stageCounterThreshold) }
        } else {
            snapshot
        }
    }
}
