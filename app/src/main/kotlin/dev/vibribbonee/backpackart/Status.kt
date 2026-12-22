package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.protocol.Packets

/** PICTURE is one the user chose to show now. */
enum class Showing { NOTHING, COVER, PICTURE, NORMAL, BLANK, CLOCK }

data class Status(
    val link: LinkState = LinkState.Off,
    val showing: Showing = Showing.NOTHING,
    val picture: PanelPicture? = null,
    /** 0..1 while a picture is on its way to the backpack. */
    val progress: Float? = null,
    val message: String? = null,
    /** How Last.fm last answered. Null until it has been asked. */
    val lastFm: LastFm? = null,
    /** What is saved on the backpack. Null until asked for with [Action.ListPrograms]. */
    val programs: List<Program>? = null,
    /** Until when a brightness set by hand goes before the daily one, in milliseconds since 1970. */
    val handUntil: Long? = null,
)

/** @param problem why it refused [key], or null when it works. */
data class LastFm(val key: String, val problem: String?)

sealed interface Action {
    class SaveDefault(val picture: PanelPicture) : Action
    /** Shows an animation until the next song or pause. Only sent by the debug build. */
    class Show(val picture: PanelPicture, val name: String) : Action
    data object UseNormal : Action
    /** Frees the space a removed cover took on the backpack. */
    class DropCover(val key: String) : Action
    class Brightness(val level: Int) : Action
    /** Back to the daily brightness, after one set by hand. */
    data object DayBrightness : Action
    data object ListPrograms : Action
    /** Plays these saved programs one after the other when there is nothing else to show. */
    class Loop(val numbers: List<Int>) : Action
    class Power(val on: Boolean) : Action
    class Rotate(val quarters: Int) : Action
    /** What the screen does when the backpack is switched on: 0 off, 1 on, 2 as last time. */
    class PowerOn(val state: Int) : Action
    class HideAfter(val minutes: Int) : Action
    /** The screen on by itself between two times each day (minutes after midnight), or null for always on. */
    class ScreenTimes(val between: Pair<Int, Int>?) : Action
    class SaveProgram(val picture: PanelPicture) : Action
    /** Saves [picture] as program [slot] exactly. */
    class SaveProgramAt(val picture: PanelPicture, val slot: Int) : Action
    /** Saves each of [pictures] as a program and plays them in turn. */
    class SaveAll(val pictures: List<PanelPicture>) : Action
    class DeleteProgram(val number: Int) : Action
    /** Makes a saved program the one for when nothing is playing. */
    class UseProgram(val number: Int) : Action
    /** Plays saved programs [numbers] on every backpack in the party, [stepMs] each, in step ([party.Together]). */
    class PlayTogether(val name: String, val numbers: List<Int>, val stepMs: Long) : Action
    /** Keeps the host's pictures of round [round] on this backpack, to follow it. */
    class Follow(val round: Long, val files: List<ByteArray>) : Action

    /** With [loyContact], it is also kept on LOY's server to get back with that phone or email. */
    class SetPassword(val password: String, val loyContact: String? = null) : Action
    data object RemovePassword : Action
    /** Only sent by the debug build. */
    class Raw(val commands: List<Packets.Command>) : Action
}
