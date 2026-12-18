package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.enums.CardAffinityEnum
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.TeamSlot
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class CardParser @Inject constructor(api: IFgoAutomataApi, private val servantTracker: ServantTracker) :
    IFgoAutomataApi by api {

    private fun CommandCard.Face.affinity(): CardAffinityEnum {
        val region = locations.attack.affinityRegion(this)

        if (images[Images.Weak] in region) {
            return CardAffinityEnum.Weak
        }

        if (images[Images.Resist] in region) {
            return CardAffinityEnum.Resist
        }

        return CardAffinityEnum.Normal
    }

    private fun CommandCard.Face.isStunned(): Boolean {
        val stunRegion = locations.attack.typeRegion(this).copy(
            y = 930,
            width = 248,
            height = 188,
        )

        return listOf(
            images[Images.Stun],
            images[Images.Immobilized],
            images[Images.StunBuster],
            images[Images.StunArts],
            images[Images.StunQuick],
        ) in stunRegion
    }

    private fun CommandCard.Face.type(): CardTypeEnum {
        val region = locations.attack.typeRegion(this)

        if (images[Images.Buster] in region) {
            return CardTypeEnum.Buster
        }

        if (images[Images.Arts] in region) {
            return CardTypeEnum.Arts
        }

        if (images[Images.Quick] in region) {
            return CardTypeEnum.Quick
        }

        return CardTypeEnum.Unknown
    }

    private val critImages = listOf(
        10 to Images.Crit10,
        20 to Images.Crit20,
        30 to Images.Crit30,
        40 to Images.Crit40,
        50 to Images.Crit50,
        60 to Images.Crit60,
        70 to Images.Crit70,
        80 to Images.Crit80,
        90 to Images.Crit90,
        100 to Images.Crit100,
    )

    /**
     * Matches the crit number images against one card's crit area and keeps the best score.
     *
     * The digits share one font, so a wrong number can score up to about 0.88 against a card, which is above
     * the usual similarity setting, while a right one from a blurry source scored as low as 0.84. On 30 cards
     * from six screenshots the best score was the right number every time, so the best one wins. Cards with
     * no number scored about 0.2, hence the much lower [CRIT_MIN_SIMILARITY] for there being a number at all.
     *
     * @return the percent and how it was read, or null when no image matched well enough
     */
    private fun CommandCard.Face.critByImage(): Pair<Int, String>? =
        locations.attack.critRegion(this).getPattern("crit $this").use { area ->
            critImages
                .mapNotNull { (percent, image) ->
                    area.find(images[image], CRIT_MIN_SIMILARITY)?.let { percent to it.score }
                }
                .maxByOrNull { (_, score) -> score }
                ?.let { (percent, score) -> percent to "image %.2f".format(score) }
        }

    /**
     * Reads the crit chance FGO prints above each card: by image where one exists for that number, else by
     * OCR. Stunned cards are skipped, and a card with no number shown counts as 0.
     */
    fun readCritRates(cards: List<ParsedCard>): List<ParsedCard> {
        val readings = mutableMapOf<CommandCard.Face, String>()

        val withCrit = cards.map { card ->
            val percent = if (card.isStunned) {
                readings[card.card] = "stunned"
                0
            } else {
                card.card.critByImage()
                    ?.let { (percent, how) ->
                        readings[card.card] = how
                        percent
                    }
                    ?: run {
                        val text = locations.attack.critRegion(card.card).detectText()
                        readings[card.card] = "OCR '${text.trim()}'"
                        parseCritPercent(text) ?: 0
                    }
            }

            card.copy(critPercent = percent)
        }

        messages.log(ScriptLog.CritRates(withCrit.associate { it.card to it.critPercent }, readings))

        return withCrit
    }

    private companion object {
        const val CRIT_MIN_SIMILARITY = 0.7
    }

    fun parse(): List<ParsedCard> {
        val cardsGroupedByServant = servantTracker.faceCardsGroupedByServant()

        val cards = CommandCard.Face.list
            .map {
                val stunned = it.isStunned()
                val type = if (stunned) {
                    CardTypeEnum.Unknown
                } else {
                    it.type()
                }
                val affinity = if (type == CardTypeEnum.Unknown) {
                    CardAffinityEnum.Normal // Couldn't detect card type, so don't care about affinity
                } else {
                    it.affinity()
                }

                val servant = cardsGroupedByServant
                    .filterValues { cards -> it in cards }
                    .keys
                    .firstOrNull()
                    ?: TeamSlot.Unknown

                val fieldSlot = servantTracker.deployed
                    .entries
                    .firstOrNull { (_, teamSlot) -> teamSlot == servant }
                    ?.key

                ParsedCard(
                    card = it,
                    isStunned = stunned,
                    type = type,
                    affinity = affinity,
                    servant = servant,
                    fieldSlot = fieldSlot,
                )
            }

        var unknownCardTypes = false
        var unknownServants = false
        val failedToDetermine = cards
            .filter {
                when {
                    it.isStunned -> false

                    it.type == CardTypeEnum.Unknown -> {
                        unknownCardTypes = true
                        true
                    }

                    it.servant is TeamSlot.Unknown && !prefs.skipServantFaceCardCheck -> {
                        unknownServants = true
                        true
                    }

                    else -> false
                }
            }
            .map { it.card }

        if (failedToDetermine.isNotEmpty()) {
            messages.notify(
                ScriptNotify.FailedToDetermineCards(failedToDetermine, unknownCardTypes, unknownServants),
            )
        }

        return cards
    }
}
