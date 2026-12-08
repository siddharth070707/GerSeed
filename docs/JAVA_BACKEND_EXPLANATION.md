# GerSeed — Java Application Logic, Android AR & JavaFX Dashboard Guide

## 1. Architecture Overview

> **Note on "Java Backend" Terminology:** GerSeed does **not** use a remote web server or cloud database. In this project, the Java backend refers to the **local, in-process Java application and business-logic layer** (`com.gerseed.ar.logic`) that manages seed placement state, germination timing, and growth-stage rules independently of any UI framework.

GerSeed follows a clean three-part architecture where **both** the Android AR app and the JavaFX desktop dashboard reuse the exact same pure-Java business-logic classes without code duplication:

```mermaid
flowchart TB
    subgraph LOGIC["Shared Pure-Java Business Logic (app/src/main/java/com/gerseed/ar/logic)"]
        GS["GrowthStage<br/>(5 Stages Enum)"]
        PS["PlantState<br/>(Immutable State Snapshot)"]
        GSM["GrowthStageManager<br/>(Timeline & Stage Rules)"]
        PGS["PlantGrowthService<br/>(Start / Pause / Resume / Restart / Update)"]
        PGS --> GSM
        PGS --> PS
        GSM --> GS
    end

    subgraph ANDROID["Android AR App (app/src/main/java/com/gerseed/ar)"]
        MA["MainActivity"]
        ARH["ar/ArSessionHelper"]
        ARR["render/ArRenderer"]
        GA["render/GerminationAnimator"]
        REND["BackgroundRenderer, PlaneRenderer,<br/>SeedMeshRenderer, RootRenderer,<br/>StemRenderer, LeafRenderer, ShaderUtil"]
        MA --> ARH
        MA --> ARR
        ARR --> GA
        ARR --> REND
        GA -->|"delegates"| PGS
    end

    subgraph JAVAFX["JavaFX Desktop App (GerSeedFXDashboard/src/main/java/com/gerseed/fx)"]
        LN["Launcher"]
        FXA["GerSeedFXApp"]
        PCV["PlantCanvasView"]
        LN --> FXA
        FXA --> PCV
        FXA -->|"calls directly"| PGS
        PCV -->|"renders"| PS
    end
```

---

## 2. Java Source Folder Locations & File Inventory

### A. Shared Business Logic Layer (Pure Java — No Android or JavaFX imports)
Folder: `app/src/main/java/com/gerseed/ar/logic/`

| File | Responsibility |
| :--- | :--- |
| `GrowthStage.java` | Defines the 5 growth stages (`SEED`, `ROOT_DEVELOPMENT`, `SHOOT_EMERGENCE`, `SMALL_PLANT`, `LEAF_DEVELOPMENT`), display titles, descriptions, and `next()`. |
| `PlantState.java` | Immutable snapshot holding `seedPlaced`, `LifecycleStatus` (`IDLE`, `RUNNING`, `PAUSED`, `COMPLETED`), current `GrowthStage`, elapsed time, and `overall`/`root`/`stem`/`leaf` progress values plus button state helpers (`canStart()`, `canPause()`, `canResume()`, `canRestart()`). |
| `GrowthStageManager.java` | Encapsulates the 8.0-second germination schedule (`ROOT` 0.0–2.8s, `STEM` 1.8–5.4s, `LEAF` 4.5–8.0s), smooth-step easing curves, and stage resolution rules. |
| `PlantGrowthService.java` | Thread-safe service managing `setSeedPlaced(...)`, `startGermination()`, `pauseGermination()`, `resumeGermination()`, `restartGermination()`, and `update()` using `System.nanoTime()` so paused time is excluded accurately. |

### B. Android AR Application Layer
Root Java folder: `app/src/main/java/com/gerseed/ar/`

| File | Responsibility |
| :--- | :--- |
| `MainActivity.java` | Android entry `AppCompatActivity`; handles runtime `CAMERA` permission, touch taps, `GLSurfaceView`, lifecycle (`onResume`/`onPause`/`onDestroy`), and Start/Pause/Resume/Restart buttons. |
| `ar/ArSessionHelper.java` | Checks Google Play Services for AR, creates/configures ARCore `Session` (`HORIZONTAL` planes, `BLOCKING` mode), and syncs display rotation via `DisplayManager.DisplayListener`. |
| `render/ArRenderer.java` | `GLSurfaceView.Renderer` running the per-frame ARCore loop, raycast tap hit-testing, anchor syncing, and coordinating the 3D renderers. |
| `render/GerminationAnimator.java` | Lightweight adapter bridging `PlantGrowthService` into the Android GL render loop. |
| `render/BackgroundRenderer.java` | Draws the live phone camera feed using `GL_TEXTURE_EXTERNAL_OES` and `Frame.transformCoordinates2d`. |
| `render/PlaneRenderer.java` | Renders detected `HORIZONTAL_UPWARD_FACING` planes as translucent green polygons. |
| `render/SeedMeshRenderer.java` | Procedurally builds and shades the 3D curved seed mesh and soft elliptical shadow. |
| `render/RootRenderer.java` | Procedurally animates the 3D taproot and two lateral rootlets growing downward beneath the seed. |
| `render/StemRenderer.java` | Procedurally animates the curved 3D green stem rising upward and provides its tip position for leaf attachment. |
| `render/LeafRenderer.java` | Procedurally builds and animates two 3D curved leaves unfolding at the stem tip. |
| `render/ShaderUtil.java` | Compiles GLSL ES 2.0 vertex/fragment shaders and links GPU shader programs. |

### C. JavaFX Desktop Dashboard (`GerSeedFXDashboard`)
Folder: `GerSeedFXDashboard/src/main/java/com/gerseed/fx/`

| File | Responsibility |
| :--- | :--- |
| `Launcher.java` | Standard `main(String[] args)` entry class that launches `GerSeedFXApp`, allowing Eclipse to run JavaFX on the Java 17 classpath without extra VM arguments. |
| `GerSeedFXApp.java` | Builds the JavaFX dashboard UI (header badge, animated viewport, 5-stage stepper, overall & organ progress bars, and `Start Germination`, `Pause`, `Resume`, `Restart` buttons) backed by `PlantGrowthService`. |
| `PlantCanvasView.java` | Custom JavaFX `Canvas` rendering the sky, layered soil, seed, downward root system, rising green stem, and unfolding leaves driven by `PlantState`. |

---

## 3. How Android AR, Business Logic & JavaFX Work Together

1. **Single Source of Truth:** `PlantGrowthService` and `GrowthStageManager` contain zero Android (`android.*`), ARCore (`com.google.ar.*`), OpenGL, or JavaFX (`javafx.*`) imports.
2. **Android AR Execution:** `MainActivity` captures taps and button clicks -> `ArRenderer` anchors the seed in real-world 3D space via ARCore -> `GerminationAnimator` delegates timing and stage state to `PlantGrowthService` -> `RootRenderer`, `StemRenderer`, and `LeafRenderer` draw 3D OpenGL ES 2.0 geometry relative to the ARCore `Anchor`.
3. **JavaFX Desktop Execution:** `GerSeedFXApp` instantiates `PlantGrowthService`, drives it every frame via JavaFX `AnimationTimer`, updates the 5-stage checklist and `ProgressBar` controls from `PlantState`, and passes `PlantState` to `PlantCanvasView` to animate the 2D botanical cross-section.

---

## 4. Locating `.java` Files in the Repository

1. Open the repository root (`GerSeed/`).
2. Navigate to `app/src/main/java/com/gerseed/ar/`:
   - Open `logic/` for `GrowthStage.java`, `PlantState.java`, `GrowthStageManager.java`, `PlantGrowthService.java`, `SoilMoistureManager.java`.
   - Open `ar/` for `ArSessionHelper.java`.
   - Open `render/` for `ArRenderer.java`, `GerminationAnimator.java`, `BackgroundRenderer.java`, `PlaneRenderer.java`, `SeedMeshRenderer.java`, `RootRenderer.java`, `StemRenderer.java`, `LeafRenderer.java`, `PotRenderer.java`, `SoilRenderer.java`, `WateringCanRenderer.java`, `WateringAnimator.java`, `WaterRenderer.java`, `ShaderUtil.java`.
3. For the JavaFX desktop files, open `GerSeedFXDashboard/src/main/java/com/gerseed/fx/`.
4. For the WebAR Java-to-JS bridge, open `web-java/src/main/java/com/gerseed/web/`.

---

## 5. Building the Android Debug APK

From the repository root:

```bash
./gradlew :app:assembleDebug --no-daemon
```

Output APK:
`app/build/outputs/apk/debug/app-debug.apk`

---

## 6. Running `GerSeedFXDashboard` via Gradle

From the repository root:

```bash
./gradlew -p GerSeedFXDashboard run --no-daemon
```

