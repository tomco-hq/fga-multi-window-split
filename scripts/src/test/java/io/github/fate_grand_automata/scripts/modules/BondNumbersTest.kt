package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.models.BondServant
import kotlin.test.Test
import kotlin.test.assertEquals

/** Unless it says otherwise, the texts are what Tesseract made of the screen with FGA's own training data. */
class BondNumbersTest {
    private fun servants(vararg numbers: Triple<Int, Int, Int>) =
        numbers.mapIndexed { index, (base, bonus, next) -> BondServant(index + 1, base, bonus, next) }

    @Test
    fun readsARealScreen() {
        val text = "+ 2,636(+3,736) + 2,636(+4,063) + 2,636(+2,160) + 2,636(+1,612) + 2,636 (+1,612)\n" +
            "NEXT: 419,632 NEXT: 298,661 NEXT: 95,249 NEXT: 1,225,752 NEXT: 327,894\n"

        assertEquals(
            servants(
                Triple(2636, 3736, 419_632),
                Triple(2636, 4063, 298_661),
                Triple(2636, 2160, 95_249),
                Triple(2636, 1612, 1_225_752),
                Triple(2636, 1612, 327_894),
            ),
            parseBondNumbers(text),
        )
    }

    @Test
    fun skipsMarksInTheGapsBetweenServants() {
        val text = "+ 3,547(+2,095) + 3,547(+2,764) + 3,547(+8,285) + 3,547(+6,848) + 3,547(+8,405)\n" +
            "NEXT: 3,275 NEXT: 12,149 =NEXT:7,877, =9NEXT:740 ~— NEXT: 17,239\n"

        assertEquals(listOf(3275, 12_149, 7877, 740, 17_239), parseBondNumbers(text).map { it.next })
    }

    @Test
    fun readsNumbersWithAMissingOrWrongComma() {
        val text = "+ 5,155(+1,077) + 5,155(+6,456) +5,155(+2,880) + 5,155(+9,233) + 5,155(+7,4.49)\n" +
            "NEXT: 1,268 = NEXT:1058 NEXT: 84,377. = NEXT: 215 NEXT: 380\n"
        val servants = parseBondNumbers(text)

        assertEquals(listOf(1268, 1058, 84_377, 215, 380), servants.map { it.next })
        assertEquals(7449, servants.last().bonus)
    }

    @Test
    fun leavesOutAServantWithoutANumberToTheNextLevel() {
        // Made up: no screenshot of a servant with nothing left to gain yet
        val text = "+ 2,636(+3,736) + 2,636(+4,063) + 2,636(+2,160)\nNEXT: 419,632 NEXT: NEXT: 95,249\n"

        assertEquals(listOf(1, 3), parseBondNumbers(text).map { it.position })
    }

    @Test
    fun skipsEmptySlotsAtTheEnd() {
        // A real screen with slots emptied
        val text = "+ 3,797 (+9,013) + 3,797(+10,897) + 3,797 (+6,961)\n" +
            "NEXT 396,345 NEXT 585,340 NEXT 311,924\n"

        assertEquals(listOf(1, 2, 3), parseBondNumbers(text).map { it.position })
        assertEquals(1, parseBondNumbers("+ 3,797 (+9,013)\nNEXT 396,345\n").size)
    }

    @Test
    fun countsAServantAtMaxWithoutListingThem() {
        // A real screen with one slot emptied, and one swapped for a MAX from another screen
        val text = "+ 3,797 (+9,013) MAX + 3,797 (+6,961) + 3,797 (+8,541)\n" +
            "NEXT 396,345 NEXT 311,924 NEXT 48,371\n"
        val servants = parseBondNumbers(text)

        assertEquals(listOf(1, 3, 4), servants.map { it.position })
        assertEquals(listOf(396_345, 311_924, 48_371), servants.map { it.next })
    }

    @Test
    fun readsServantsWithoutABonus() {
        // Made up, after a real screen from before FGO showed NEXT
        val text = "+ 3,797 (+9,013) + 3,797 (+10,897) + 3,797 + 3,797 MAX\n" +
            "NEXT 396,345 NEXT 585,340 NEXT 311,924 NEXT 48,371\n"
        val servants = parseBondNumbers(text)

        assertEquals(listOf(9013, 10_897, 0, 0), servants.map { it.bonus })
        assertEquals(listOf(3797), servants.map { it.base }.distinct())
    }

    @Test
    fun doesNotTakeAnUnreadableBonusForNone() {
        // Made up
        val text = "+ 3,797 (9 013) + 3,797 (+10,897)\nNEXT 396,345 NEXT 585,340\n"

        assertEquals(emptyList(), parseBondNumbers(text))
    }

    @Test
    fun givesUpWhenTheTwoLinesDoNotMatch() {
        // Made up: the second gain can't be read, so it isn't clear whose numbers the others are
        val text = "+ 2,636(+3,736) + 2,6?6(4 063) + 2,636(+2,160)\nNEXT: 419,632 NEXT: 298,661 NEXT: 95,249\n"

        assertEquals(emptyList(), parseBondNumbers(text))
        assertEquals(emptyList(), parseBondNumbers(""))
    }
}
