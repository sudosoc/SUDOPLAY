package com.sudosoc.sudoplay.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One ready-made setting of a single section. */
class SectionPreset(val name: String, val patch: (FxState) -> FxState)

/**
 * The independent parts of the sound engine. Each has its own switch, its own ready presets and its own saved presets;
 * applying or switching one never changes the values of another.
 */
enum class FxSection(val id: String) {
    Param("peq"), Device("dev"), Preamp("pre"), Bass("bass"), Loud("loud"), Surround("virt"), Width("width"),
    Reverb("reverb"), Echo("echo"), Comp("comp"), Balance("bal");

    fun isOn(s: FxState): Boolean = when (this) {
        Param -> s.pOn; Device -> s.devOn; Preamp -> s.preOn; Bass -> s.bassOn; Loud -> s.loudOn; Surround -> s.virtOn
        Width -> s.widthOn; Reverb -> s.reverbOn; Echo -> s.echoOn; Comp -> s.compOn; Balance -> s.balOn
    }

    private fun flag(s: FxState, on: Boolean): FxState = when (this) {
        Param -> s.copy(pOn = on); Device -> s.copy(devOn = on); Preamp -> s.copy(preOn = on); Bass -> s.copy(bassOn = on)
        Loud -> s.copy(loudOn = on); Surround -> s.copy(virtOn = on); Width -> s.copy(widthOn = on); Reverb -> s.copy(reverbOn = on)
        Echo -> s.copy(echoOn = on); Comp -> s.copy(compOn = on); Balance -> s.copy(balOn = on)
    }

    /** The section switch. Turning a section on also turns the sound engine on, otherwise nothing would be heard. */
    fun switch(s: FxState, on: Boolean): FxState = flag(s, on).copy(enabled = s.enabled || on, preset = "")

    /** [into] with only this section's values copied from [from]. */
    fun values(from: FxState, into: FxState): FxState = when (this) {
        Param -> into.copy(pf = from.pf, pg = from.pg, pq = from.pq, pt = from.pt, pe = from.pe, pAuto = from.pAuto)
        // a preset made on a phone with another band count keeps the current levels
        Device -> if (into.levels.isEmpty() || from.levels.size == into.levels.size) into.copy(levels = from.levels) else into
        Preamp -> into.copy(preamp = from.preamp)
        Bass -> into.copy(bass = from.bass)
        Loud -> into.copy(loud = from.loud)
        Surround -> into.copy(virt = from.virt, virtMode = from.virtMode)
        Width -> into.copy(width = from.width)
        Reverb -> into.copy(room = from.room, damp = from.damp, reverbMix = from.reverbMix)
        Echo -> into.copy(echoMs = from.echoMs, echoFb = from.echoFb, echoMix = from.echoMix)
        Comp -> into.copy(compAmt = from.compAmt)
        Balance -> into.copy(balance = from.balance, swapCh = from.swapCh)
    }

    /** Load this section from [from] and switch it on. */
    fun take(from: FxState, into: FxState): FxState = switch(values(from, into), true)

    /** True when the section currently holds exactly the values of [from] (used to highlight the active preset). */
    fun matches(current: FxState, from: FxState): Boolean = isOn(current) && values(from, current) == current
}

object FxSections {
    private fun rv(n: String, room: Int, damp: Int, mix: Int) = SectionPreset(n) { it.copy(room = room, damp = damp, reverbMix = mix) }
    private fun ec(n: String, ms: Int, fb: Int, mix: Int) = SectionPreset(n) { it.copy(echoMs = ms, echoFb = fb, echoMix = mix) }
    private fun sr(n: String, v: Int, mode: Int) = SectionPreset(n) { it.copy(virt = v, virtMode = mode) }

    /** Ready presets of the single-value and effect sections. The two equalizers have their own curve lists. */
    fun builtIn(s: FxSection): List<SectionPreset> = when (s) {
        FxSection.Reverb -> listOf(
            rv("Bathroom", 18, 20, 30), rv("Small room", 28, 60, 14), rv("Room", 35, 55, 20), rv("Bedroom", 30, 75, 18),
            rv("Vocal booth", 20, 70, 12), rv("Studio", 50, 40, 24), rv("Live stage", 58, 35, 28), rv("Club", 55, 50, 32),
            rv("Chamber", 62, 45, 26), rv("Mosque", 82, 38, 34), rv("Hall", 75, 40, 32), rv("Concert hall", 80, 32, 38),
            rv("Church", 88, 30, 42), rv("Cathedral", 95, 25, 50), rv("Arena", 90, 45, 40), rv("Cave", 92, 12, 55),
            rv("Soft air", 60, 80, 15), rv("Dreamy", 85, 55, 60),
        )
        FxSection.Echo -> listOf(
            ec("Doubler", 55, 5, 30), ec("Slapback", 110, 15, 28), ec("Small bounce", 160, 20, 22), ec("Radio show", 210, 25, 25),
            ec("Karaoke", 260, 40, 40), ec("Delay", 320, 35, 30), ec("Soft tail", 380, 45, 18), ec("Stadium", 450, 40, 30),
            ec("Long", 600, 50, 35), ec("Canyon", 720, 55, 38), ec("Space", 850, 62, 40), ec("Infinite", 950, 78, 35),
        )
        FxSection.Surround -> listOf(
            sr("Subtle", 250, 0), sr("Wider", 450, 0), sr("Immersive", 700, 0), sr("Maximum", 1000, 0),
            sr("Headphones light", 350, 1), sr("Headphones 3D", 700, 1), sr("Headphones cinema", 900, 1),
            sr("Speakers light", 350, 2), sr("Speakers wide", 700, 2), sr("Car cabin", 550, 2),
        )
        FxSection.Width -> listOf(0 to "Mono", 50 to "Narrow", 80 to "Focused", 100 to "Original", 115 to "Slightly wide", 130 to "Wide", 150 to "Wider", 170 to "Very wide", 200 to "Extreme")
            .map { (v, n) -> SectionPreset(n) { it.copy(width = v) } }
        FxSection.Bass -> listOf(100 to "Hint", 200 to "Light", 350 to "Warm", 500 to "Punchy", 650 to "Deep", 800 to "Heavy", 900 to "Club", 1000 to "Maximum")
            .map { (v, n) -> SectionPreset(n) { it.copy(bass = v) } }
        FxSection.Loud -> listOf(100 to "A touch", 200 to "Fuller", 350 to "Louder", 500 to "Outdoors", 700 to "Car", 850 to "Very loud", 1000 to "Maximum")
            .map { (v, n) -> SectionPreset(n) { it.copy(loud = v) } }
        FxSection.Preamp -> listOf(0 to "0 dB", -15 to "−1.5 dB", -30 to "−3 dB", -45 to "−4.5 dB", -60 to "−6 dB", -90 to "−9 dB", -120 to "−12 dB")
            .map { (v, n) -> SectionPreset(n) { it.copy(preamp = v) } }
        FxSection.Comp -> listOf(15 to "Gentle", 30 to "Podcast", 40 to "Speech", 50 to "Balanced", 60 to "Movie night", 70 to "Night", 85 to "Sleeping house", 100 to "Flat as can be")
            .map { (v, n) -> SectionPreset(n) { it.copy(compAmt = v) } }
        FxSection.Balance -> listOf(
            SectionPreset("Centre") { it.copy(balance = 0, swapCh = false) },
            SectionPreset("Slightly left") { it.copy(balance = -20, swapCh = false) }, SectionPreset("Slightly right") { it.copy(balance = 20, swapCh = false) },
            SectionPreset("Left ear only") { it.copy(balance = -100, swapCh = false) }, SectionPreset("Right ear only") { it.copy(balance = 100, swapCh = false) },
            SectionPreset("Swapped") { it.copy(balance = 0, swapCh = true) },
        )
        FxSection.Param, FxSection.Device -> emptyList()
    }

    private fun key(s: FxSection) = "fx_sec_" + s.id

    fun loadUser(prefs: SharedPreferences, s: FxSection): List<Pair<String, FxState>> = decode(prefs.getString(key(s), null))
    fun saveUser(prefs: SharedPreferences, s: FxSection, list: List<Pair<String, FxState>>) { prefs.edit().putString(key(s), encode(list)).apply() }

    fun encode(list: List<Pair<String, FxState>>): String =
        JSONArray().also { a -> list.forEach { a.put(JSONObject().put("n", it.first).put("s", it.second.toJson())) } }.toString()

    fun decode(text: String?): List<Pair<String, FxState>> = runCatching {
        val a = JSONArray(text ?: "[]")
        List(a.length()) { val o = a.getJSONObject(it); o.getString("n") to FxState.fromJson(o.getString("s")) }
    }.getOrDefault(emptyList())
}
