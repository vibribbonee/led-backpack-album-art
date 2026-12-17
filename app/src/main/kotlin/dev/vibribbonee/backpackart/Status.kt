package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.protocol.Packets

/** PICTURE is one the user chose to show now. */
enum class Showing { NOTHING, COVER, PICTURE, NORMAL, BLANK }

data class Status(
    val link: LinkState = LinkState.Off,
    val showing: Showing = Showing.NOTHING,
    val picture: PanelPicture? = null,
    /** 0..1 while a picture is on its way to the backpack. */
    val progress: Float? = null,
    val message: String? = null,
    /** How Last.fm last answered. Null until it has been asked. */
    val lastFm: LastFm? = null,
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
    class SetPassword(val password: String) : Action
    data object RemovePassword : Action
    /** Only sent by the debug build. */
    class Raw(val commands: List<Packets.Command>) : Action
}
