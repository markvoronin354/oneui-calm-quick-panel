# Calm Quick Panel (One UI 9.5)

Xposed module (legacy API 82, works in Vector) that makes the quick panel / notification shade settle
without the overshoot jiggle added in the latest One UI update. When the panel opens, the tiles,
brightness row and notification cards no longer spread apart and slide back.

Inside System UI only:

- **Damp springs**: any spring with a damping ratio below 1 (androidx / framework SpringForce, Compose
  springs, Samsung spring classes found by name) is made critically damped, so it stops at its target.
- **Clamp curves**: interpolators and easing curves that shoot past 1 are capped at 1.
- **No pull stretch**: overscroll stretch (EdgeEffect, RenderNode stretch) and shade over-expansion are off.

Each part has its own switch in the app.

## Install

1. Install `CalmQuickPanel.apk`. Every build shares one signing key and installs over the previous one.
2. Enable it in Vector for **System UI**.
3. Restart System UI (or reboot).

## Debug

Turn on "Debug log", open the panel a few times, then "Save debug log to Downloads". The log names
each spring and curve that was changed, with its caller, and the view offsets in the shade while it opens.

## Pull-down styles (v0.2.0)

Pick how the panel's rows appear when you pull it down: One UI (unchanged), Cascade, Fade & scale,
3D unfold, Drop in or Weave, at Quick / Normal / Relaxed speed. The app shows a live preview.
Rows (header, tile rows, brightness, buttons, notification cards) are animated with
`View.setAnimationMatrix` and `setTransitionAlpha`, on top of System UI's own motion, top to bottom.
