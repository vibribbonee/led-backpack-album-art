package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.image.PanelPicture

/** What the user chose to show now, whatever is playing. */
sealed interface Pin {
    class Picture(val picture: PanelPicture) : Pin
    /** One that is saved on the backpack, by its number. The app does not know what it looks like. */
    data class Program(val number: Int) : Pin
    data object Clock : Pin
}

/** A picture saved on the backpack. */
data class Program(val number: Int, val kind: Kind) { enum class Kind { OTHER_APP, COVER, NORMAL, SAVED } }
