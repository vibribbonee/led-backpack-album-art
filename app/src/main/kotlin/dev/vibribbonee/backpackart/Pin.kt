package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.image.PanelPicture

/** What the user chose to show now, whatever is playing. */
sealed interface Pin {
    class Picture(val picture: PanelPicture) : Pin
    /** One that is saved on the backpack, by its number. The app does not know what it looks like. */
    data class Program(val number: Int) : Pin
    data object Clock : Pin
    /** These two run on the backpack itself. @param end when it is at zero, in milliseconds since 1970 */
    data class Countdown(val end: Long) : Pin
    data class Stopwatch(val start: Long) : Pin
    /** A game the backpack runs itself; the phone is the gamepad. A new [round] starts it again. */
    data class Game(val game: Games, val round: Long) : Pin
    /** A game the phone runs and draws on the backpack, LED by LED. */
    data class Live(val game: dev.vibribbonee.backpackart.play.LiveGames, val setup: dev.vibribbonee.backpackart.play.Setup, val round: Long) : Pin
}

/** The games the backpack has built in, by their number. */
enum class Games(val id: Int) { TETRIS(0), SNAKE(1) }

/** A picture saved on the backpack. */
data class Program(val number: Int, val kind: Kind, val key: String = "") { enum class Kind { OTHER_APP, COVER, NORMAL, SAVED } }
