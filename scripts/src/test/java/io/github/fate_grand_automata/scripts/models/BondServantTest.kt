package io.github.fate_grand_automata.scripts.models

import kotlin.test.Test
import kotlin.test.assertEquals

class BondServantTest {
    private fun servant(base: Int = 2636, bonus: Int, next: Int) =
        BondServant(position = 1, base = base, bonus = bonus, next = next)

    private val servants = listOf(
        servant(bonus = 3736, next = 419_632),
        servant(bonus = 4063, next = 298_661),
        servant(bonus = 2160, next = 95_249),
        servant(bonus = 1612, next = 1_225_752),
        servant(bonus = 1612, next = 327_894),
    )

    @Test
    fun worksOutTheBonus() {
        assertEquals(listOf(142, 154, 82, 61, 61), servants.map { it.bonusPercent })
        assertEquals(0, servant(base = 0, bonus = 50, next = 1000).bonusPercent)
    }

    @Test
    fun worksOutTheRunsLeft() {
        assertEquals(listOf(66, 45, 20, 289, 78), servants.map { it.runsLeft })
    }

    @Test
    fun aRunThatFitsExactlyIsTheLastOne() {
        assertEquals(1, servant(base = 900, bonus = 100, next = 1000).runsLeft)
        assertEquals(2, servant(base = 900, bonus = 100, next = 1001).runsLeft)
    }

    @Test
    fun countsTheRunsLeftUntilTheLimit() {
        val report = BondReport(servants, runsDone = 15)

        assertEquals(15, report.runsLeftUntil(30))
        assertEquals(0, report.runsLeftUntil(15))
        assertEquals(0, report.runsLeftUntil(10))
    }
}
