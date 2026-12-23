# AntiScrol Shorts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox syntax.

**Goal:** Android app that limits Shorts inside the official YouTube app.

**Architecture:** Pure Kotlin module `:youtube-core` makes every decision from a snapshot of the screen and a stream of
events. `:youtube` holds the AccessibilityService (reads windows, draws covers, presses Back) and the Compose screen.
`:youtube-fake` is a test-only stand-in with YouTube's package name and view ids for emulator tests; never released.

**Tech Stack:** Kotlin 2.0.21, AGP 8.7.3, Compose, JUnit 4, GitHub Actions emulator.

**Spec:** `docs/superpowers/specs/2026-12-23-youtube-shorts-guard-design.md`

## Global Constraints
- minSdk 26, targetSdk 35, applicationId `cz.antiscrol.shorts`; no INTERNET permission.
- UI copy in Czech; nothing under `app/` or `core/` changes.
- Releases of this app must never become the repository's "latest" release: the Instagram app's download link depends on it.

## Review Focus
1. Regular video whose title contains "Shorts" → never covered, never closed (ScreenReaderTest).
2. Dialog, keyboard or notification shade over the feed → covers hide (ScreenReaderTest, smoke test).
3. Leaving a linked Short through recents and coming back → still allowed (ShortsGuardTest).
4. Half-finished swipe that snaps back → Short stays open (ShortsGuardTest).
5. Mini player or expanded video over a covered shelf → cover does not float over it (ScreenReaderTest).

### Task 1: `:youtube-core`
**Files:** `youtube-core/src/main/kotlin/cz/antiscrol/shorts/core/{Box,ScreenReader,ShortsGuard}.kt` + tests.
**Produces:** `ScreenReader.read(nodes: List<UiNode>, window: Box, obstacles: List<Box>): Screen(playerVisible, tab, shelves)`;
`ShortsGuard.onForeground(app, now)`, `onTouch(now)`, `onPlayerScroll(deltaY, fromIndex, toIndex, height): Verdict`, `onPlayer(visible, now): Verdict`.
- [ ] failing tests → implement → pass → commit

### Task 2: `:youtube` service and overlays
**Files:** `youtube/src/main/java/cz/antiscrol/shorts/guard/{ShortsService,TreeReader,Overlays}.kt`, manifest, service config.
- [ ] implement on Task 1's interfaces; Back at most 3×, only while the player is really on screen → commit

### Task 3: `:youtube` screen
**Files:** `youtube/src/main/java/cz/antiscrol/shorts/{MainActivity,Prefs}.kt`, `ui/*.kt`, icon.
- [ ] onboarding, status, switch, cover colour, "restricted setting" help → commit

### Task 4: `:youtube-fake`, `tools/youtube-smoke-test.sh`, `.github/workflows/youtube.yml`
- [ ] emulator test: open from feed → closed; link → stays; half swipe → stays; full swipe → closed; regular video → untouched;
  tab tap swallowed; dialog hides covers; switch off → nothing happens; no crash → green CI, screenshots reviewed → commit
