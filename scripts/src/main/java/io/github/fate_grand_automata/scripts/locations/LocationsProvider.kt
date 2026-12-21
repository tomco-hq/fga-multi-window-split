package io.github.fate_grand_automata.scripts.locations

import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.RefittableGameAreaManager
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.AutomataApi
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.Scale
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Hands out [Locations] that fit the game area as it is now. They are worked out once and kept, so they have to
 * be made again when [RefittableGameAreaManager.refit] changes the area. All of them are, because the ones in
 * [MasterLocations] also depend on where the Battle Menu button was found.
 */
@ScriptScope
class LocationsProvider @Inject constructor(
    private val gameAreaManager: RefittableGameAreaManager,
    private val scale: Scale,
    private val prefs: IPreferences,
    private val platformImpl: PlatformImpl,
    private val images: IImageLoader,
    private val automataApi: AutomataApi,
    private val messages: IScriptMessages,
) {
    private var madeForRevision = gameAreaManager.revision
    private var locations = make()

    val current: Locations
        get() {
            val revision = gameAreaManager.revision

            if (revision != madeForRevision) {
                locations = make()
                madeForRevision = revision
            }

            return locations
        }

    private fun make(): Locations {
        val transforms = ScriptAreaTransforms(prefs, scale, gameAreaManager, platformImpl)

        return Locations(
            scriptAreaTransforms = transforms,
            fp = FPLocations(transforms),
            lottery = LotteryLocations(transforms),
            support = SupportScreenLocations(transforms),
            attack = AttackScreenLocations(transforms),
            battle = BattleScreenLocations(
                scriptAreaTransforms = transforms,
                master = MasterLocations(transforms, images, automataApi, messages),
            ),
            servant = ServantLevelLocations(transforms),
            skill = SkillLocations(transforms),
        )
    }
}
