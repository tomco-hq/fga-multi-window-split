package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.FgoAutomataApi
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.RefittableGameAreaManager
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.locations.LocationsProvider
import io.github.fate_grand_automata.scripts.models.CardPriorityPerWave
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.ServantPriorityPerWave
import io.github.fate_grand_automata.scripts.models.TeamSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.AutomataApi
import io.github.lib_automata.Location
import io.github.lib_automata.Match
import io.github.lib_automata.Pattern
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.RealScale
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration

/** Reading the crit chance above each card, and ordering cards by it. */
class CritRatesTest {
    private class Picture(val image: Images) : Pattern by mockk(relaxed = true)

    /** The crit area of a card, where each picture in [scores] matches that well. */
    private class CritArea(private val scores: Map<Images, Double>) : Pattern by mockk(relaxed = true) {
        override fun findBestMatch(template: Pattern, similarity: Double) = scores[(template as Picture).image]
            ?.takeIf { it >= similarity }
            ?.let { Match(Region(0, 0, 1, 1), it) }
    }

    private val pictureScores = mutableMapOf<CommandCard.Face, Map<Images, Double>>()
    private val ocrTexts = mutableMapOf<CommandCard.Face, String>()

    private val screen: AutomataApi = object : AutomataApi {
        override fun Region.getPattern(tag: String): Pattern = CritArea(pictureScores[cardAt(this)].orEmpty())
        override fun Region.detectText(outlinedText: Boolean, upscale: Boolean) = ocrTexts[cardAt(this)].orEmpty()

        override fun <T> useSameSnapIn(block: () -> T) = block()
        override fun <T> useColor(block: () -> T) = block()
        override fun Duration.wait(applyMultiplier: Boolean) = Unit
        override fun Location.click(times: Int) = Unit
        override fun Region.exists(image: Pattern, timeout: Duration, similarity: Double?) = false
        override fun Region.waitVanish(image: Pattern, timeout: Duration, similarity: Double?) = true
        override fun Region.findAll(pattern: Pattern, similarity: Double?) = emptyList<Match>()
        override fun Region.isWhite() = false
        override fun Region.isBlack() = false
        override fun Region.detectLightText() = ""
        override fun Map<Pattern, Region>.exists(timeout: Duration, similarity: Double?, requireAll: Boolean) = false
    }

    private val pictures = object : IImageLoader by mockk(relaxed = true) {
        override fun get(img: Images, gameServer: GameServer?): Pattern = Picture(img)
    }

    private val preferences = mockk<IPreferences> { every { gameServer } returns GameServers.default }
    private val scriptMessages = mockk<IScriptMessages>(relaxed = true)
    private val gameArea = RefittableGameAreaManager(Size(2160, 926)) { Location() }

    private val api: IFgoAutomataApi = FgoAutomataApi(
        screen,
        preferences,
        pictures,
        LocationsProvider(
            gameAreaManager = gameArea,
            scale = RealScale(gameArea),
            prefs = preferences,
            platformImpl = mockk<PlatformImpl> { every { canLongSwipe } returns true },
            images = pictures,
            automataApi = screen,
            messages = scriptMessages,
        ),
        scriptMessages,
    )

    private fun cardAt(region: Region): CommandCard.Face =
        CommandCard.Face.list.single { api.locations.attack.critRegion(it) == region }

    private fun card(face: CommandCard.Face, type: CardTypeEnum = CardTypeEnum.Buster, critPercent: Int = 0) =
        ParsedCard(face, TeamSlot.A, fieldSlot = null, type = type, critPercent = critPercent)

    private fun read(vararg cards: ParsedCard) = CardParser(api, mockk<ServantTracker>())
        .readCritRates(cards.toList())
        .map { it.critPercent }

    @Test
    fun theBestPictureWins() {
        // Numbers in the same font look alike, so a wrong one can score nearly as well
        pictureScores[CommandCard.Face.A] = mapOf(Images.Crit60 to 0.88, Images.Crit80 to 0.91, Images.Crit90 to 0.85)
        pictureScores[CommandCard.Face.B] = mapOf(Images.Crit10 to 0.84, Images.Crit100 to 0.75)

        assertEquals(listOf(80, 10), read(card(CommandCard.Face.A), card(CommandCard.Face.B)))
    }

    @Test
    fun textIsReadWhereNoPictureMatches() {
        pictureScores[CommandCard.Face.A] = mapOf(Images.Crit50 to 0.69)
        ocrTexts[CommandCard.Face.A] = " 35%\n"

        assertEquals(listOf(35), read(card(CommandCard.Face.A)))
    }

    @Test
    fun aCardWithoutANumberHasNoCritChance() {
        pictureScores[CommandCard.Face.A] = mapOf(Images.Crit50 to 0.2)

        assertEquals(listOf(0), read(card(CommandCard.Face.A)))
    }

    @Test
    fun stunnedCardsAreNotRead() {
        pictureScores[CommandCard.Face.A] = mapOf(Images.Crit100 to 0.99)

        assertEquals(listOf(0), read(card(CommandCard.Face.A).copy(isStunned = true)))
    }

    @Test
    fun onlyPercentagesUpTo100AreTakenFromText() {
        assertEquals(20, parseCritPercent("20%"))
        assertEquals(100, parseCritPercent("x 100 %"))
        assertEquals(30, parseCritPercent("130% 30%"))
        for (text in listOf("", "20", "%", "130%")) {
            assertNull(parseCritPercent(text), text)
        }
    }

    @Test
    fun critChanceOnlyOrdersCardsOfEqualPriority() {
        val cards = listOf(
            card(CommandCard.Face.A, CardTypeEnum.Arts, critPercent = 20),
            card(CommandCard.Face.B, CardTypeEnum.Buster, critPercent = 10),
            card(CommandCard.Face.C, CardTypeEnum.Arts, critPercent = 90),
            card(CommandCard.Face.D, CardTypeEnum.Buster, critPercent = 10),
            card(CommandCard.Face.E, CardTypeEnum.Buster, critPercent = 50),
        )

        val sorted = FaceCardPriority(CardPriorityPerWave.default, ServantPriorityPerWave.default)
            .sort(cards, stage = 0, useServantPriority = false)
            .map { it.card }

        // Buster goes before Arts, and B and D are equal, so they stay as dealt
        assertEquals(
            listOf(
                CommandCard.Face.E,
                CommandCard.Face.B,
                CommandCard.Face.D,
                CommandCard.Face.C,
                CommandCard.Face.A,
            ),
            sorted,
        )
    }

    @Test
    fun critIsOnlyReadInWavesThatUseIt() {
        val parsed = listOf(card(CommandCard.Face.A))
        val withCrit = listOf(card(CommandCard.Face.A, critPercent = 70))
        val parser = mockk<CardParser> {
            every { parse() } returns parsed
            every { readCritRates(parsed) } returns withCrit
        }
        val state = BattleState()

        fun critPerWave(vararg critTiebreakPerWave: Boolean): Int {
            val config = mockk<IBattleConfig> { every { critTiebreak } returns critTiebreakPerWave.toList() }

            return Card(api, mockk(), state, mockk(), mockk(), parser, mockk(), config)
                .readCommandCards()
                .single()
                .critPercent
        }

        state.nextStage()
        assertEquals(0, critPerWave())
        assertEquals(0, critPerWave(false, true))

        state.nextStage()
        assertEquals(70, critPerWave(false, true))

        // Waves past the end use the last value
        state.nextStage()
        assertEquals(70, critPerWave(false, true))
    }

    @Test
    fun onlyCritPicturesLeaveOutTheirTransparentParts() {
        // Other pictures have transparency too, but their scores and limits count on it being ignored
        val leavingOut = Images.entries.filter { it.ignoresTransparent }

        assertEquals(Images.entries.filter { it.name.startsWith("Crit") }, leavingOut)
        assertEquals(10, leavingOut.size)
    }
}
