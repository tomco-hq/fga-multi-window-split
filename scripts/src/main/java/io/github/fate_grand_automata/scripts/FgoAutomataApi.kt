package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.locations.LocationsProvider
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.AutomataApi
import javax.inject.Inject

class FgoAutomataApi @Inject constructor(
    automataApi: AutomataApi,
    override val prefs: IPreferences,
    override val images: IImageLoader,
    private val locationsProvider: LocationsProvider,
    override val messages: IScriptMessages,
) : IFgoAutomataApi,
    AutomataApi by automataApi {
    // Looked up every time, because turning the phone during a run replaces them
    override val locations: Locations get() = locationsProvider.current
}
