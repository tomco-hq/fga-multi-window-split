package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.models.BondServant
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Reads the Servant Bond screen that comes up after a battle.
 */
@ScriptScope
class BondScanner @Inject constructor(api: IFgoAutomataApi) : IFgoAutomataApi by api {
    /**
     * Whether a bond check was asked for. It says so only once, so after resuming on the same screen, and in
     * every later run, the bond screen is tapped away as usual. Never while the setting is off, even if it
     * was asked for before that.
     */
    fun takeRequest(): Boolean {
        val isAskedFor = prefs.bondCheckEnabled && prefs.bondCheck
        prefs.bondCheck = false

        return isAskedFor
    }

    /**
     * The numbers can still be fading in or counting, so they have to be the same twice in a row.
     *
     * @return everyone who can still gain bond, or nobody if the numbers can't be read
     */
    fun scan(): List<BondServant> {
        val start = TimeSource.Monotonic.markNow()
        var last = emptyList<BondServant>()

        while (start.elapsedNow() < 5.seconds) {
            val servants = parseBondNumbers(locations.resultBondTextRegion.detectLightText())

            if (servants.isNotEmpty() && servants == last) return servants

            last = servants
            0.5.seconds.wait()
        }

        return emptyList()
    }
}

private const val MAX_BOND = "MAX"

/** Without a bonus there are no brackets, so the next servant or the end of the line has to follow. */
private val gainPattern =
    Regex("""$MAX_BOND|\+ ?(\d[\d,.]*)(?: ?\( ?\+ ?(\d[\d,.]*) ?\)|(?= *(?:\+|$MAX_BOND|\n|$)))""")
private val nextPattern = Regex("""NEXT ?[:.]? ?(\d[\d,.]*)?""")

/**
 * Finds "+ 2,636(+3,736)", or "+ 2,636" without a bonus, and "NEXT: 419,632" for every servant in OCR text of the
 * Servant Bond screen. A servant at the highest bond level only has "MAX", and an empty slot has nothing. OCR adds
 * marks such as "=" in the gaps between servants, so everything else is skipped.
 *
 * @return everyone who can still gain bond, or nobody if the two lines don't have the same number of servants
 */
internal fun parseBondNumbers(text: String): List<BondServant> {
    val gains = gainPattern.findAll(text)
        .mapIndexed { index, gain -> index + 1 to gain }
        .filter { (_, gain) -> gain.value != MAX_BOND }
        .toList()
    val nexts = nextPattern.findAll(text).toList()

    if (gains.size != nexts.size) return emptyList()

    return gains.zip(nexts).mapNotNull { (positionAndGain, next) ->
        val (position, gain) = positionAndGain
        val (base, bonus) = gain.destructured

        BondServant(
            position = position,
            base = base.digits(),
            bonus = bonus.digits(),
            next = next.groupValues[1].digits(),
        ).takeIf { it.next > 0 && it.total > 0 }
    }
}

/** OCR can drop a comma or read it as a full stop, so only the digits count. */
private fun String.digits() = filter { it.isDigit() }.toIntOrNull() ?: 0
