package dev.vibribbonee.backpackart.party

import dev.vibribbonee.backpackart.party.PartyWire.News2
import dev.vibribbonee.backpackart.play.Feedback
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.News
import dev.vibribbonee.backpackart.play.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PartyWireTest {
    @Test fun inputComesBackAsTheSendersPlayer() {
        val sent = listOf(Input.Down(0), Input.Up(0), Input.Button(0, 2), Input.Aim(0.01f, -0.02f), Input.Tilt(3.5f, -9.1f), Input.Shake(0, 12f), Input.Start)
        val back = sent.map { PartyWire.input(PartyWire.input(it)!!, 2) }
        assertEquals(listOf(Input.Down(2), Input.Up(2), Input.Button(2, 2), Input.Aim(0.01f, -0.02f, 2), Input.Tilt(3.5f, -9.1f, 2), Input.Shake(2, 12f), Input.Start), back)
    }

    @Test fun oddLinesAreIgnoredAndValuesKeptInRange() {
        for (l in listOf("", "X", "A 1", "A NaN 0", "T x y", "B", "K Infinity")) assertNull(l, PartyWire.input(l, 1))
        assertEquals(Input.Aim(1f, -1f, 1), PartyWire.input("A 50 -50", 1))
        assertEquals(Input.Button(1, 31), PartyWire.input("B 400", 1)) // up to the keyboard's keys
    }

    @Test fun tapsReachTallPhonePictures() {
        // Sea battle's phone picture is 104 tall, Lookout's 120: a friend's tap low down must arrive as it is.
        assertEquals(Input.Touch(40, 100, 1), PartyWire.input(PartyWire.input(Input.Touch(40, 100))!!, 1))
        assertEquals(Input.Touch(0, 255, 1), PartyWire.input("P -5 900", 1))
    }

    @Test fun hostNewsRoundTrips() {
        val news = listOf(News2.You(3), News2.Game("SHAKE_RACE"), News2.Game(null), News2.At(Stage(Stage.Step.OVER, 0, 2)), News2.At(Stage(Stage.Step.COUNTDOWN, 3)),
            News2.Doing(Feedback(4, News.POINT)), News2.Doing(null), News2.Players(4))
        assertEquals(news, news.map { PartyWire.decode(PartyWire.encode(it)) })
        assertNull(PartyWire.decode("S NOPE 1 -"))
    }
}
