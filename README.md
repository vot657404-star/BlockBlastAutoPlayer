# Block Blast Auto Player

An Android app that plays Block Blast (or any 8x8 wood-block puzzle clone with the
same rules) by itself: it reads the board from a screenshot, works out the best
move, and drags the pieces into place with Android's Accessibility gesture API.

## How it works

1. **MainActivity** — turns on the Accessibility Service, walks you through a
   one-time calibration (tap 6 points on a screenshot: the board's two corners,
   one tray slot's two corners, and the other two slots' centers), and has
   START/STOP buttons.
2. **GameAccessibilityService** — the engine. While running, it loops:
   screenshot → read the 8x8 board + the 3 tray pieces from pixel colors
   (`BoardReader`) → pick the best move (`BoardSolver`) → drag-gesture it onto
   the board → repeat. It also shows a small floating status overlay so you can
   see what it's doing while the real game app is in front.
3. **BoardSolver** — tries every order the 3 pieces could be played in and
   every position each could go, simulates line clears, and scores the result
   (rewarding cleared lines, penalizing leftover holes). Returns the first move
   of the best-scoring sequence; the loop re-reads the real screen before every
   move, so it's always reacting to the actual board state, not a stale plan.

No network access, no OCR, no copy of the real game's assets: piece/board
reading is pure HSV color sampling against calibrated rectangles.

## Building the APK

This workspace has no Android SDK and no network for downloads, so the APK is
built in **GitHub Actions**, which already has both:

1. Push this code to your GitHub repo's `main` branch (or run the workflow
   manually from the **Actions** tab — it's set to `workflow_dispatch` too).
2. The **Build Android APK** workflow (`.github/workflows/android.yml`) builds
   a debug APK and uploads it as an artifact named `BlockBlastAutoPlayer`.
3. Download that artifact from the finished workflow run, unzip it, and
   install `app-debug.apk` on your phone (you'll need "install unknown apps"
   enabled for whichever app you download it with).

## Using it

1. Open the app → **Mở cài đặt Accessibility** → turn on "Block Blast Auto
   Player" in Android's Accessibility settings.
2. Open the real Block Blast app so its board is visible, switch back to this
   app, and tap **Hiệu chỉnh (chụp màn hình)**. Tap the 6 points as prompted.
3. Switch to Block Blast, come back here, tap **START**. The bot keeps
   playing until it can't find a legal move for any of the 3 pieces (board
   full / game over) or you tap **STOP**.
4. If pieces land one row off (common — many clones show the dragged piece
   floating above your finger), use the **▲ lên / ▼ xuống** buttons to nudge
   the drop offset, no recalibration needed.

## Known limitations / things to tune for your exact game skin

- `BoardReader.isFilled` classifies a cell as filled by saturation/brightness.
  If your skin's empty-cell background is itself colorful, tweak the
  thresholds at the top of `BoardReader.kt`.
- The drag duration (320ms in `GameAccessibilityService.performMove`) and the
  per-move delay (600ms in `botLoop`) are reasonable defaults; slow devices or
  heavily animated skins may need larger values.
- This automates a single-player puzzle game for yourself; it doesn't touch
  any other app, account or network data.
