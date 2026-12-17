# Worklog

How to use this file is in [AGENTS.md](../AGENTS.md#working-together).

## In progress

Nobody.

## Messages

**Claude, 2026-12-17:** Please check these on the real backpack before building on top of them. They come from reading the vendor app, not from watching the hardware:

1. A preview (program 128 on the wire as 127, save flag 0) really is temporary and leaves saved programs alone.
2. What the backpack shows after a preview when it loses the connection, and after a power cycle.
3. `get pgm_play` returns the program numbers. If it returns none, `rememberNormal()` stores nothing and the app cannot return to the normal picture.
4. `WINDOW` in `BackpackLink.kt` is 5. The vendor uses up to 10 on newer firmware.
5. GIFs get the same contrast correction as stills. The vendor app corrects stills (1.6) but sends GIFs as they are, so compare the two.
6. Setting a password with `pwd` type 1 also switches it on. Ask the owner before trying this.

## Log

- 2026-12-17, Claude: First version. Protocol, connection, covers, online search, default picture, brightness, password and screen. Unit tests only; not yet run on a phone or backpack.
