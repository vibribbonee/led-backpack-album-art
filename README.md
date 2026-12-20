# Backpack Art

Android app that shows the cover of the song you are playing on an LED backpack, the kind that normally uses LOY SPACE or LOY PLAY.

> **Status: early.** The packets match the vendor app's in tests, but see [docs/WORKLOG.md](docs/WORKLOG.md) for what has been tried on a real backpack.

## What it does

- Shows the current cover from the music apps you choose, read on the phone. No account or internet needed.
- Asks the first time an app plays whether its covers should show, so videos do not end up on your backpack by surprise.
- Turns on and off from Quick Settings (add the **Backpack Art** tile) or its notification.
- Returns to the backpack's normal picture when the music stops, or goes dark or shows the time if you prefer.
- Saves your own image, GIF or short video on the backpack as that normal picture.
- Your own GIF, picture or video for a song or a whole album, from a file or a link.
- Shows text, a picture, a GIF, a video, your own drawing, an emoji, a light pattern, a clock, a scoreboard, a countdown or a stopwatch right away, without a song. Text can scroll, rise, blink, pulse, wave, type itself, come word by word, go through the rainbow, or have snow or bubbles behind it, in eight fonts (one of them pixel letters), aligned left, centre or right, in one colour, colourful rows or columns, or a gradient, sideways, on a dark background colour or over a moving fire, plasma, rain, starfield, ripples or lava lamp.
- Three picture styles: sharp (the default), smooth, and pixel for pixel art. Contrast is adjustable, with a preview.
- Can follow songs playing around you (Pixel phones with Now Playing) and what is being cast on your Wi-Fi. Both are new, off by default and not yet tried with a real song or Cast device.
- Searches GIPHY for a GIF to show, with your own free GIPHY key. Off until you paste one; only your search words go to GIPHY.
- Plays Tetris and Snake on the backpack, with your phone as the gamepad.
- Has games of its own that the phone draws on the backpack:
  - For two to four people on one phone: reaction duel, quick draw, tug of war, and Game night, which plays them in a row for stars.
  - Sea battle across two phones in party mode, each on its own backpack too.
  - Board games against a friend or the phone: tic-tac-toe, four in a row, Reversi, checkers, 9×9 Go, and dots and boxes.
  - Light cycles for 2 to 4 riders, or against the phone.
  - Code breaker and a five-letter word guess, alone or up to 4 taking turns on one secret.
  - Solo: Simon says, colour words, target shooting by pointing the phone, a tilt maze, and hangman (the phone picks a word, or a friend types one in).
  - Eights, our own card game in the Crazy Eights family, with draw-two, skip and turn-back cards: everyone holds their cards on their own phone in party mode, or the phone goes round, or you play against the phone.
  - Two-screen games, with the backpack as the top screen and the phone as the bottom one: spot the difference, memory pairs (a turned card shows only on the backpack), and a sliding puzzle.
  - Lookout: the backpack shows who to find, and your phone shows a moving crowd to find them in. It uses our own pixel creatures, or pictures you choose, which stay on your phone.
  - Across two backpacks: rally (bat and ball, the ball flies from one backpack to the other; each phone runs the ball on its own side) and sea battle (each backpack shows its own sea). A friend's backpack joins in by itself.
  - Star swarm: a space shooter of our own, steered with a thumb stick.
  - Hot or cold: hide the backpack; a picture fades in as your phone gets closer to it (by its Bluetooth signal), with steadiness, range and "close is here" to tune it.
  - Party games for several phones: whack a mole, shooting range, shake race, raise draw, tile hop (hop tile to tile with a thumb stick; three hops lock a tile), draw together, and colour hunt (photograph something the colour on the backpack).
  - The phone's whole screen becomes the controls; for board games it shows the board under your finger.
- Four tabs: Now (what is on the backpack), Play (every game, on shelves), Make (saved pictures, text, pictures, drawing, light and the other tools) and Settings.
- A sand box: pour sand, water, plants, fire, oil, salt, lava, ice, gunpowder, spouts and torches with your finger, and watch them flow, grow, burn and blow up on the backpack.
- Sea battle on one backpack: fleets hidden on the phone, every shot on the backpack. Pass the phone between two, or play the phone.
- Picture and GIF search on Openverse and Wikimedia Commons (no key), KLIPY or GIPHY (your own free key), or LOY's own library as a guest. Off until you turn it on.
- Spares the backpack's storage on request: moving covers too long to send at once are cut short instead of saved, and the app counts what it has saved.
- Live light effects worked out on the phone, so they never repeat: fire, plasma, rain, a starfield, water ripples, falling sand, a lava lamp, liquid that follows how you hold the phone, and the Game of Life. Tap the preview to stir them up. Loops the backpack plays on its own are still there, and any live effect can be saved as one.
- Shows a QR code: a link, any text, or a Wi-Fi login guests can scan.
- Draw with mirroring left-right and top-bottom, boxes, a colour picker, and flips, and make animations frame by frame.
- Ride mode in Bike signs: speed, distance and time from the phone's location (asked only when you switch it on), and your speed on the backpack if you like.
- Star favourite pictures in the library: they come first there and on the widget. Put 2–4 together on one screen.
- Pick several search results at once.
- Brightness that follows sunrise and sunset.
- Notification flashes: a chosen app's icon for 3 s, never the message.
- Save the backpack's password to a file you choose, and unlock from it.
- Backpacks that support it can choose what the screen does when switched on: off, on, or as before.
- Bike signs: turn arrows, hazards, a reverse light and a brake light you hold, with a rear light in between. Backpacks with a signal-wire input (they say `car_linkage`) can keep these signs as the programs the wires switch to.
- Long-press pictures in the library to pick several, then save them all on the backpack, playing in turn.
- Fortune ball, coin, dice, slots and a wheel with your own choices.
- Share a picture or video from any app to show it on the backpack.
- A picture or emoji with a line of text below it.
- A home-screen widget with your newest library pictures: one tap shows one.
- Party mode: friends join with the app, or from any browser by scanning a QR code, on the same Wi-Fi or your phone's hotspot. A friend with a backpack of their own can show the game on it too.
- Optionally looks for missing covers online (Deezer, TheAudioDB, MusicBrainz) and animated ones (Apple Music, no account needed; many albums have none). Last.fm is an extra source for animated covers if you have an API key from a paid Last.fm Pro account. All off by default.
- Sets the brightness, or lets it follow a curve through the day that you draw yourself. Moving the slider holds until the next time point.
- Shows, deletes and adds pictures saved on the backpack, and chooses which ones loop when nothing is playing. Pictures saved with this app have a preview and can be downloaded again.
- Turns the screen on and off, and rotates it.
- Estimates how full the power bank is and warns when it gets low. Off by default; a rough guess at first, which improves when you tell it the real level.
- Shows the same on an LED panel, next to the backpack or without one. Turn on **LED panel** under Displays, where each display can be switched off or forgotten. Works with panels that normally use iPixel Color; only a 32x32 one has been tried. Stills are not stored on it; moving covers replace its stored picture.
- Sets, uses or removes the backpack's own 6-digit password.

Covers are sent as a temporary preview and do not use up your saved programs. Animations over about 19 KB do not fit in a preview, so the app saves up to 8 of them in free programs and reuses those.

## Install

You need Android 12 or newer. Download the APK from the [latest release](https://github.com/vibribbonee/led-backpack-album-art/releases/latest) and install it, then:

1. Disconnect the backpack in LOY SPACE. Only one app can be connected at a time.
2. Tap **Choose backpack** and allow Nearby devices.
3. Tap **Open settings** and allow notification access. Android requires it for reading the current song; the app ignores your notifications, except Now Playing's if you turn on songs playing nearby. If the switch is greyed out, open the app's info page, then ⋮ → **Allow restricted settings**.

Tap **Disconnect** when you want to use LOY SPACE again. **Show album art** off keeps the backpack connected for pictures and games.

The app tells you about new versions and installs them when you tap **Update**. The first time, Android asks you to allow installs from this app. For this it asks GitHub for the latest release when you open the app, at most twice a day; you can turn that off under **About and updates**.

## Password

LOY SPACE sends the password you choose, with your phone number, to the vendor's server so it can be recovered. This app sends it only to the backpack and stores it on your phone, so write it down. There is no known way to reset a forgotten one from this app.

## Build

```bash
./gradlew testDebugUnitTest assembleRelease
```

Needs JDK 17+ and the Android SDK. Without a signing key the release build uses your debug key.

## Make your own

Want to send your own pictures from a script or another app? [Make your own things for the backpack](docs/MAKE-YOUR-OWN.md) explains how it works in plain steps, with a small Python example.

## More

[Bluetooth protocol](docs/PROTOCOL.md) · [LED panels](docs/PANEL.md) · [Roadmap](docs/ROADMAP.md) · [Working on this with an AI](AGENTS.md)

Not affiliated with the makers of LOY SPACE or the backpack. [MIT license](LICENSE). Claude assisted with development, testing and documentation.
