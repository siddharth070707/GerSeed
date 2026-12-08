# GerSeed — Botanical Germination Simulator (Android ARCore • JavaFX • Browser WebAR)

**Live WebAR App:** [https://siddharth070707.github.io/GerSeed/](https://siddharth070707.github.io/GerSeed/)

GerSeed is an interactive botanical germination experience available across three platforms powered by a **single shared pure-Java core** (`com.gerseed.ar.logic`):

1. **Browser WebAR & Interactive 3D (`web/` + `web-java/`)** — Hosted on GitHub Pages with no APK installation required. Uses **TeaVM** to compile the shared Java business logic, watering kinematics, and 3D procedural geometry directly into browser JavaScript, rendered via **Three.js** and **WebXR**.
2. **Native Android AR App (`app/`)** — Built with Java 17, Google ARCore (`1.45.0`), and custom OpenGL ES 2.0 procedural shaders.
3. **Desktop JavaFX Dashboard (`GerSeedFXDashboard/`)** — Real-time 2D botanical cross-section simulator sharing the exact same Java state machine.

---

## Architecture

```mermaid
flowchart TB
    subgraph CORE["Shared Pure-Java Core (app/src/main/java/com/gerseed/ar/logic)"]
        GS["GrowthStage (5 Stages)"]
        PS["PlantState (Immutable Snapshot)"]
        GSM["GrowthStageManager (8s Easing & Stage Rules)"]
        PGS["PlantGrowthService (Start/Pause/Resume/Restart)"]
        SMM["SoilMoistureManager (DRY / MOIST / WATERED)"]
    end

    subgraph WEBJAVA["Web Java Core (web-java/) -> TeaVM 0.17.1"]
        WWS["WebWateringSimulation"]
        WPM["WebProceduralMeshes"]
        BRIDGE["GerSeedWebBridge -> window.GerSeedJava"]
    end

    subgraph WEBAR["Browser WebAR & 3D (web/)"]
        HTML["index.html + styles.css"]
        THREE["scene-builder.js (Three.js + GLSL Shaders)"]
        XR["webxr-ar.js (WebXR immersive-ar + hit-test)"]
        UI["ui-controller.js + app.js (OrbitControls 3D Fallback)"]
    end

    subgraph ANDROID["Android ARCore (app/)"]
        ACT["MainActivity + ArSessionHelper"]
        GL["ArRenderer + OpenGL ES 2.0 Renderers"]
    end

    subgraph FX["JavaFX Desktop (GerSeedFXDashboard/)"]
        FXAPP["GerSeedFXApp + PlantCanvasView"]
    end

    CORE --> WEBJAVA --> WEBAR
    CORE --> ANDROID
    CORE --> FX
```

---

## Features

- **Surface-Tracked WebXR AR (`immersive-ar` + `hit-test`)**: Detects real-world horizontal surfaces on compatible mobile browsers (e.g., Chrome on Android with ARCore), displays a sage placement reticle, and anchors the 3D terracotta pot in real space.
- **Honest Interactive 3D Fallback**: On laptops, desktops, and non-WebXR browsers, launches a studio 3D mode with `OrbitControls` (orbit, zoom, click/tap surface placement) and clearly labels itself as *Interactive 3D Fallback* rather than misrepresenting a flat preview as AR.
- **Procedural 3D Models & Custom GLSL Shaders**:
  - Kiln-fired terracotta flower pot with rim collar, drainage well, and contact shadow.
  - Mounded potting soil with 34 organic soil crumbs and dynamic moisture darkening.
  - Curved fibrous seed with hilum crease and grounding shadow.
  - Dynamic 4-branch taproot & lateral rootlets (inspectable via **Inspect Roots** cutaway toggle).
  - Emerging arched green stem and unfolding veined leaves.
  - Sage-teal watering can with brushed brass sprinkler rose, gravity-driven droplets, splash spray, and expanding soil ripple rings.
- **Full Germination Lifecycle**: `Seed` → `Root Development` → `Shoot Emergence` → `Small Plant` → `Leaf Development` with `Start Germination`, `Pause`, `Resume`, `Water Plant`, and `Restart`.

---

## Project Organization

```text
GerSeed/
├── app/                      # Original Android Java + ARCore + OpenGL ES 2.0 app
├── GerSeedFXDashboard/       # Original cross-platform JavaFX desktop dashboard
├── web-java/                 # Maven + TeaVM module compiling Java core & meshes to JS
├── web/                      # Static WebAR + Three.js application deployed to GitHub Pages
│   ├── index.html
│   ├── css/styles.css
│   ├── assets/icons/
│   └── js/
│       ├── gerseed-java-core.js   # TeaVM-compiled Java core
│       ├── java-bridge.js         # TeaVM initialization & API wrapper
│       ├── scene-builder.js       # Three.js geometry & GLSL shader materials
│       ├── webxr-ar.js            # WebXR immersive-ar hit-test & DOM overlay manager
│       ├── ui-controller.js       # Accessible HUD, stages popover & controls
│       └── app.js                 # Main render/simulation loop & 3D fallback controls
├── docs/                     # Java & WebAR architecture documentation
└── .github/workflows/        # GitHub Actions CI build, test & GitHub Pages deployment
```

See [docs/WEBAR_ARCHITECTURE.md](docs/WEBAR_ARCHITECTURE.md) for detailed documentation of every JavaScript component and why each is required alongside the TeaVM-compiled Java core.

---

## Execution Instructions

### 1. Run the Browser WebAR / 3D App Locally

```bash
# Build & test the Java core and regenerate web/js/gerseed-java-core.js
cd web-java
mvn package
cd ..

# Serve locally (works identically under / or /GerSeed/ subpath)
python3 -m http.server 8080 --directory web
```

Open `http://localhost:8080` in Chrome/Firefox/Edge on desktop, or open the HTTPS GitHub Pages URL (`https://siddharth070707.github.io/GerSeed/`) on an ARCore-capable Android phone to enter WebXR AR.

### 2. Run the JavaFX Desktop Dashboard

```bash
./gradlew -p GerSeedFXDashboard run
```

### 3. Build the Android APK

```bash
./gradlew :app:assembleDebug
```

*(Note: Requires the Android SDK configured locally; `local.properties`, `*.apk`, and signing keys are excluded from Git.)*
