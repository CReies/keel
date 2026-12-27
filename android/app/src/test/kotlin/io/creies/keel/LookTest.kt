package io.creies.keel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import io.creies.keel.core.design.charts.litOf
import io.creies.keel.core.design.charts.toneOf
import io.creies.keel.core.design.effects.countOf
import io.creies.keel.core.design.effects.feltAs
import io.creies.keel.core.design.effects.flakeAt
import io.creies.keel.core.design.effects.seedsOf
import io.creies.keel.core.design.theme.Colors
import io.creies.keel.core.design.theme.Feel
import io.creies.keel.core.design.theme.Palette
import io.creies.keel.core.design.theme.Scene
import io.creies.keel.core.design.theme.Season
import io.creies.keel.core.design.theme.THEMES
import io.creies.keel.core.design.theme.behind
import io.creies.keel.core.design.theme.colorOf
import io.creies.keel.core.design.theme.drawingOf
import io.creies.keel.core.design.theme.looksLikeAlert
import io.creies.keel.core.design.theme.on
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.sceneOf
import io.creies.keel.core.design.theme.seasonOf
import io.creies.keel.core.design.theme.wasAdjusted
import io.creies.keel.core.network.json
import io.creies.keel.look.data.Wardrobe
import io.creies.keel.look.domain.ACTIVE
import io.creies.keel.look.domain.ADORNMENTS
import io.creies.keel.look.domain.LookPiece
import io.creies.keel.look.domain.LookPieceChange
import io.creies.keel.look.domain.LookPieces
import io.creies.keel.look.domain.LookState
import io.creies.keel.look.domain.WITH_ADORNMENTS
import io.creies.keel.look.domain.anonymous
import io.creies.keel.look.domain.change
import io.creies.keel.look.domain.isAdorned
import io.creies.keel.look.domain.outfits
import io.creies.keel.look.domain.pending
import io.creies.keel.look.domain.receive
import io.creies.keel.look.domain.toSend
import io.creies.keel.look.domain.worn
import io.creies.keel.look.domain.wornOn
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    @Serializable
    class Chosen(val accent: String? = null, val paper: String? = null, val chart: String? = null)

    @Serializable
    class Shown(
        val paper: String, val sheet: String, val ink: String, val muted: String, val rule: String, val border: String, val track: String, val accent: String, val onAccent: String, val fill: String, val onFill: String,
        val alert: String, val inflow: String, val bar: String, val line: String, val income: String, val spend: String, val hues: List<String>, val onHue: String, val soft: List<String>, val tubes: List<String>,
    ) {
        val all get() = listOf(paper, sheet, ink, muted, rule, border, track, accent, onAccent, fill, onFill, alert, inflow, bar, line, income, spend) + hues + onHue + soft + tubes
    }

    @Serializable
    class Vector(val theme: String, val season: String? = null, val mode: String, val colors: Chosen, val palette: Shown, val behind: List<String>)

    @Serializable
    class Seen(val day: String, val season: String, val scene: String)

    private val Palette.all get() = listOf(paper, sheet, ink, muted, rule, border, track, accent, onAccent, fill, onFill, alert, inflow, bar, line, income, spend) + hues + onHue + soft + tubes

    /** Rounding may differ by one between the two. */
    private fun isSame(a: Color, b: Color) = listOf(0, 8, 16).all { abs((a.toArgb() shr it and 0xff) - (b.toArgb() shr it and 0xff)) <= 1 }

    @Test
    fun theColorsAreThoseOfTheWeb() {
        val vectors = json.decodeFromString(ListSerializer(Vector.serializer()), File("../../themes/vectors.json").readText())
        assertTrue(vectors.size > 30)
        for (v in vectors) {
            val dark = v.mode == "dark"
            val season = v.season?.let { s -> Season.entries.first { it.name.lowercase() == s } }
            val theme = THEMES.first { it.id == v.theme }.let { if (season == null) it else it.on(DAY_OF.getValue(season)) }
            assertEquals(season, theme.season)
            val p = theme.palette(Colors(v.colors.accent, v.colors.paper, v.colors.chart), dark)
            v.behind.map(::colorOf).zip(theme.adornments.of(dark).soft).forEach { (web, soft) -> assertTrue("${v.theme} ${v.season} ${v.mode}: behind is ${p.behind(soft)} and not $web", isSame(web, p.behind(soft))) }
            assertEquals(v.palette.all.size, p.all.size)
            v.palette.all.map(::colorOf).zip(p.all).forEachIndexed { i, (web, app) -> assertTrue("${v.colors.accent} ${v.colors.paper} ${v.colors.chart} ${v.mode}: the $i is $app and not $web", isSame(web, app)) }
        }
    }

    private val DAY_OF = mapOf(Season.Winter to "2027-01-15", Season.Spring to "2027-04-15", Season.Summer to "2027-07-15", Season.Autumn to "2026-10-10")

    @Test
    fun eachDayHasTheSeasonOfTheWeb() {
        val days = json.decodeFromString(ListSerializer(Seen.serializer()), File("../../themes/calendar.json").readText())
        assertTrue(days.size > 30)
        for (d in days) seasonOf(d.day).let { assertEquals(d.day, d.season to d.scene, it.season.name.lowercase() to it.scene.name.lowercase()) }
    }

    @Test
    fun theAdornmentsAreOffUntilTheyAreAskedForOverAnyTheme() {
        assertFalse(LookState().isAdorned)
        assertNull(sceneOf(session, false, "2026-12-24"))
        val on = LookState().change(mapOf(ADORNMENTS to WITH_ADORNMENTS), 1)
        assertTrue(on.isAdorned)
        assertEquals(Scene.Christmas, sceneOf(session, true, "2026-12-24"))
        // They are not a theme, and the first screen has them too without saying whose they are.
        assertEquals(THEMES.size, on.outfits.size)
        assertEquals("keel", on.worn.id)
        assertTrue(on.anonymous().isAdorned)
        assertFalse(on.change(mapOf(ADORNMENTS to null), 2).isAdorned)
    }

    @Test
    fun theOneOfTheSeasonsChangesWithTheDate() {
        val s = LookState().change(mapOf("one" to LookPiece("seasons", "Mi campo", accent = "blue"), ACTIVE to LookPiece("one")), 1)
        assertEquals(DAY_OF.keys.toList(), DAY_OF.values.map { s.wornOn(it).theme.season })
        val halloween = s.wornOn("2026-10-31").theme
        assertEquals(s.wornOn("2026-10-10").theme.light.paper, halloween.light.paper)
        assertEquals(Scene.Halloween, sceneOf(halloween, false, "2026-10-31"))
        assertSame(halloween, s.wornOn("2026-10-31").theme)
    }

    @Test
    fun whatGoesByNeverLeavesTheScreenForGood() {
        for (scene in Scene.entries) {
            val falls = drawingOf(scene).falls
            assertEquals(falls.count, countOf(falls, 390f, 844f))
            seedsOf(falls.count).forEachIndexed { i, seeds ->
                for (seconds in listOf(0f, 1f, 59.5f, 3_600f, 90_000f)) flakeAt(falls, i, seeds, seconds, 390f, 844f).let {
                    assertTrue(it.x in -28f..418f && it.y in -28f..872f && it.scale > 0)
                }
            }
        }
        assertEquals(seedsOf(20).map { it.toList() }, seedsOf(110).take(20).map { it.toList() })
    }

    private val session = THEMES.first()

    @Test
    fun withoutChoosingItIsTheFirstThemeAsItIs() {
        assertSame(session.light, session.palette(Colors(), dark = false))
        // One that this version does not know.
        assertSame(session.dark, session.palette(Colors(accent = "not-yet"), dark = true))
        assertEquals(session.light.accent, session.light.chart())
    }

    @Test
    fun saysWhenAColorHadToChange() {
        assertFalse(wasAdjusted("#7a1fa2", session.palette(Colors("#7a1fa2"), dark = false).accent))
        assertTrue(wasAdjusted("#7a1fa2", session.palette(Colors("#7a1fa2"), dark = true).accent))
        assertFalse(wasAdjusted("blue", Color.Red))
        assertTrue(session.palette(Colors("#d01c1c"), dark = false).looksLikeAlert())
        assertFalse(session.palette(Colors("plum"), dark = true).looksLikeAlert())
    }

    @Test
    fun eachThemeHasItsTouch() {
        val types = listOf(HapticFeedbackType.Confirm, HapticFeedbackType.SegmentTick, HapticFeedbackType.ContextClick, HapticFeedbackType.ToggleOn, HapticFeedbackType.Reject)
        assertEquals(types, types.map { feltAs(it, Feel.Calm) })
        for (feel in Feel.entries - Feel.Calm) {
            assertFalse(types == types.map { feltAs(it, feel) })
            // What goes wrong is felt the same.
            assertEquals(HapticFeedbackType.Reject, feltAs(HapticFeedbackType.Reject, feel))
        }
    }

    @Test
    fun somethingAlwaysHasADot() {
        assertEquals(listOf(0, 1, 5, 10, 10), listOf(0f, 0.001f, 0.5f, 0.99f, 2f).map { litOf(it, 10) })
        // With three colors, few categories look the same.
        val p = THEMES.first { it.id == "dots" }.light
        assertTrue((0 until 8).map { p.toneOf(it) }.map { it.color to it.dot }.toSet().size >= 7)
    }

    private val mine = LookPiece(session.id, "Mío", accent = "#39ff14")

    @Test
    fun aThemeRemembersItsColorsWhileAnotherOneIsInUse() {
        var s = LookState().change(mapOf(session.id to LookPiece(session.id, accent = "blue")), 1)
        s = s.change(mapOf("one" to mine, ACTIVE to LookPiece("one")), 2)
        assertEquals("Mío", s.worn.name)
        assertEquals(Colors("#39ff14"), s.worn.colors)
        s = s.change(mapOf("one" to null, ACTIVE to LookPiece(session.id)), 3)
        assertEquals(Colors("blue"), s.worn.colors)
        assertEquals(THEMES.size, s.outfits.size)
    }

    @Test
    fun theFirstScreenDoesNotSayWhoseItIs() {
        val s = LookState().change(mapOf("one" to mine, "two" to mine.copy(name = "Secreto"), ACTIVE to LookPiece("one")), 2)
        val last = s.anonymous()
        assertEquals(Colors("#39ff14"), last.worn.colors)
        assertFalse(json.encodeToString(LookState.serializer(), last).contains("Mío"))
        assertEquals(THEMES.size, last.outfits.size)
        assertEquals(LookState(), LookState().anonymous())
    }

    @Test
    fun whatKeelAnswersWinsExceptOverWhatChangedMeanwhile() {
        val sent = LookState().change(mapOf("one" to mine, "two" to mine), 1)
        val now = sent.change(mapOf("two" to mine.copy(name = "Otro")), 2)
        val s = now.receive(sent, mapOf("one" to mine.copy(name = "Más nuevo"), "two" to mine))
        assertEquals("Más nuevo", s.pieces["one"]?.value?.name)
        assertEquals("Otro", s.pieces["two"]?.value?.name)
        assertEquals(setOf("two"), s.pending.keys)
        assertTrue(s.copy(sync = false).pending.isEmpty())
        // The clock of the phone went back in between.
        assertEquals(listOf(0L), s.toSend(1).map { it.ago })
    }

    @Test
    fun withoutAConnectionItWaits() = runBlocking {
        var reaches = false
        var sent = emptyList<LookPieceChange>()
        val kept = mutableListOf<LookState>()
        val w = Wardrobe(LookState(), kept::add) { changes ->
            if (!reaches) throw IOException()
            sent = changes
            changes.mapNotNull { c -> c.value?.let { c.key to it } }.toMap()
        }
        w.change(mapOf("one" to mine, ACTIVE to LookPiece("one")), now = 1_000)
        runCatching { w.sync { 2_000 } }
        assertTrue(w.isWaiting)
        assertEquals("Mío", kept.last().worn.name)
        reaches = true
        w.sync { 5_000 }
        assertEquals(listOf(4_000L, 4_000L), sent.map { it.ago })
        assertFalse(w.isWaiting)
        // On its own, it neither sends nor takes.
        w.follow(false)
        w.change(mapOf("one" to null), now = 6_000)
        sent = emptyList()
        w.sync { 7_000 }
        assertTrue(sent.isEmpty())
        assertNull(w.look.value.pieces["one"]?.value)
    }

    @Test
    fun readsWhatTheServerAnswers() {
        val answer = json.decodeFromString(LookPieces.serializer(), """{"pieces":{"active":{"theme":"one"},"one":{"theme":"keel","name":"Mío","accent":"#39ff14","new":1}}}""")
        assertEquals("Mío", LookState().receive(LookState(), answer.pieces).worn.name)
    }
}
