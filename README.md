# Snowdrop

A small collection of Christmas-themed 2D games for Android, drawn entirely with the
Jetpack Compose `Canvas` / drawing APIs: no image assets, no game engine. Every
character, building and effect is built from paths, shapes, gradients and text drawn
each frame.

## Games

### Snowball Toss (current)
A candy-cane slingshot game set on a bright winter day.

- **Pull back anywhere and let go** to throw; a dotted line previews the arc.
- Elves pop up from behind snow forts on the ground and on icy ledges: **+1**.
- A golden bauble drifts across the sky now and then: **+5**.
- Spare the reindeer: hitting one costs **−2**.
- 60-second rounds; targets pop up faster and stay up shorter as time runs out.

### Sleigh Flyer
A side-scroller over a snowy village at night.

- **Drag up and down** to steer the sleigh, **tap** to drop a present.
- Presents fall while the houses scroll past, so drop them ahead of the chimney: **+1** per house.
- Crashing into a roof, chimney, storm cloud or the ground ends the run.

To switch games, change the composable called in
[`SnowdropApp.kt`](app/src/main/java/com/klaudjoshkurta/snowdrop/SnowdropApp.kt)
between `SnowballGame()` and `SleighGame()`.

## How it works

Each game is split into two files:

- **`*GameState.kt`**: plain Kotlin game logic: physics, spawning, collisions, scoring and
  game phases (`Ready → Playing → GameOver`). World objects live in ordinary fields; only
  the score, phase and a per-frame `tick` counter are Compose state.
- **`*Game.kt`**: the composable: game loop, touch input and rendering.

Key techniques:

- **Game loop:** `LaunchedEffect` + `withFrameNanos` advances the state once per display frame.
- **Draw-only invalidation:** the draw lambda reads `state.tick`, so each frame triggers a
  redraw without recomposition.
- **`Modifier.drawWithCache`:** size-dependent objects (gradients, scenery paths) are built
  once per size change; only `onDrawBehind` runs every frame.
- **`DrawScope`:** `drawPath`, `drawCircle`, `drawRoundRect`, `drawArc`, `drawLine`;
  transforms with `translate` / `rotate`; `clipRect` to hide characters behind walls;
  `Brush` gradients for glows and shading; `PathEffect.dashPathEffect` for candy-cane stripes.
- **Text on canvas:** `rememberTextMeasurer` + `drawText` for the HUD, score pop-ups and menus.
- **Input:** `pointerInput` with `awaitEachGesture` for drag, tap and slingshot gestures.
- **Edge-to-edge:** `WindowInsets.safeDrawing` keeps the HUD and play area clear of system bars.

## Technologies

| Technology | Version |
| --- | --- |
| Kotlin | 2.2.10 |
| Jetpack Compose (BOM) | 2026.02.01 |
| Compose UI, UI Graphics, Foundation | via BOM |
| Material 3 (theme) | via BOM |
| AndroidX Activity Compose | 1.13.0 |
| AndroidX Core KTX | 1.19.1 |
| AndroidX Lifecycle Runtime KTX | 2.11.1 |
| Android Gradle Plugin | 9.5.3 |
| Gradle (Kotlin DSL, version catalog) | |
| JUnit 4, AndroidX Test, Espresso, Compose UI Test | test dependencies |

- **Min SDK:** 24 (Android 7.0)
- **Target SDK:** 37
- **Java target:** 11

## Project structure

```
app/src/main/java/com/klaudjoshkurta/snowdrop/
├── MainActivity.kt            # Entry point, edge-to-edge setup
├── SnowdropApp.kt             # Chooses which game to show
├── ui/theme/                  # Material 3 theme
└── game/
    ├── SnowballGame.kt        # Snowball Toss: rendering + input
    ├── SnowballGameState.kt   # Snowball Toss: logic
    ├── SleighGame.kt          # Sleigh Flyer: rendering + input
    └── SleighGameState.kt     # Sleigh Flyer: logic
```

## Building and running

1. Open the project in Android Studio.
2. Run the `app` configuration on a device or emulator, or from the command line:

   ```bash
   ./gradlew :app:installDebug
   ```

Each game also has a `@Preview` you can open in Android Studio's Split/Design view.
