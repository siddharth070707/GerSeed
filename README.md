# GerSeed — Botanical Germination Simulator (Marker AR • WebXR AR • Android • JavaFX)

**Live WebAR App:** [https://siddharth070707.github.io/GerSeed/](https://siddharth070707.github.io/GerSeed/)  
**Printable Hiro AR Marker:** [https://siddharth070707.github.io/GerSeed/marker.html](https://siddharth070707.github.io/GerSeed/marker.html)

GerSeed is an interactive botanical germination experience across browser WebAR, native Android ARCore, and desktop JavaFX, all powered by a **single shared pure-Java core** (`com.gerseed.ar.logic`).

---

## Tracking & Preview Modes (Clear Distinction)

| Mode | Technology | Availability | Tracking Behavior |
| :--- | :--- | :--- | :--- |
| **Camera Marker AR (Primary)** | `getUserMedia` + AR.js (`ArToolkitContext` / `ArMarkerControls`) + Three.js | Laptop webcams & mobile front/rear cameras | Real-time 6DoF 3D pose tracking locked onto a physical Hiro marker (`patt.hiro`) over live video. |
| **WebXR Surface AR** | WebXR Device API (`immersive-ar` + `hit-test` + `dom-overlay`) + Three.js | Compatible mobile browsers (e.g., Chrome on Android with ARCore) | Markerless real-world horizontal surface detection and tap-to-place 3D anchoring. |
| **3D Preview (Optional)** | Three.js `OrbitControls` (no camera) | Any desktop or mobile browser | Interactive camera-free 3D viewport for inspecting models when no camera/marker is handy (explicitly non-AR). |

*GerSeed never misrepresents unanchored camera overlays or 3D previews as tracked AR.*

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
        MARKER["marker-ar.js (getUserMedia + AR.js Hiro Tracking)"]
        XR["webxr-ar.js (WebXR immersive-ar hit-test)"]
        THREE["scene-builder.js (Three.js + GLSL Shaders)"]
        UI["ui-controller.js + app.js (Mode Switcher & 3D Preview)"]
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

- **Camera-Based Marker AR (`getUserMedia` + AR.js):**
  - Supports both laptop webcams and mobile cameras with front/rear camera switching (`Switch Cam` + multi-camera selector) and horizontal mirror toggle.
  - Clear camera permission & hardware error handling (`NotAllowedError`, `NotFoundError`, `NotReadableError`, `OverconstrainedError`).
  - Built-in **Marker Guide** modal and print-ready Hiro marker sheet (`web/marker.html` + `web/assets/ar/hiro.png`).
- **WebXR Surface-Tracked AR:** Markerless horizontal plane detection with sage placement reticle and DOM Overlay controls on ARCore-enabled WebXR browsers.
- **Procedural 3D Models & Custom GLSL Shaders:** Terracotta pot, mounded potting soil with 34 soil crumbs and dynamic moisture darkening, curved fibrous seed, 4-branch taproot & lateral rootlets (inspectable via **Inspect Roots** cutaway toggle), emerging arched stem, veined leaves, sage-teal watering can with brushed brass rose, gravity-driven water droplets, spray, and soil splash ripples.
- **Full Germination Lifecycle:** `Seed` → `Root Development` → `Shoot Emergence` → `Small Plant` → `Leaf Development` with `Start Germination`, `Pause`, `Resume`, `Water Plant`, and `Restart`.

---

## Project Organization

```text
GerSeed/
├── app/                      # Original Android Java + ARCore + OpenGL ES 2.0 app
├── GerSeedFXDashboard/       # Original cross-platform JavaFX desktop dashboard
├── web-java/                 # Maven + TeaVM module compiling Java core & meshes to JS
├── web/                      # Static WebAR + Three.js application deployed to GitHub Pages
│   ├── index.html
│   ├── marker.html                # Printable Hiro AR marker sheet
│   ├── css/styles.css
│   ├── assets/
│   │   ├── ar/                    # camera_para.dat, patt.hiro, hiro.png
│   │   └── icons/gerseed-icon.svg
│   └── js/
│       ├── gerseed-java-core.js   # TeaVM-compiled Java core
│       ├── java-bridge.js         # TeaVM initialization & API wrapper
│       ├── marker-ar.js           # getUserMedia + AR.js Hiro marker tracking
│       ├── webxr-ar.js            # WebXR immersive-ar hit-test & DOM overlay manager
│       ├── scene-builder.js       # Three.js geometry & GLSL shader materials
│       ├── ui-controller.js       # Accessible HUD, mode switcher & marker guide
│       └── app.js                 # Main render/simulation loop
├── docs/                     # Java & WebAR architecture documentation
└── .github/workflows/        # GitHub Actions CI build, test & GitHub Pages deployment
```

See [docs/WEBAR_ARCHITECTURE.md](docs/WEBAR_ARCHITECTURE.md) for documentation of all JavaScript components and why each is required alongside the TeaVM-compiled Java core.

---

## Execution Instructions

### 1. Run the Browser WebAR App Locally

```bash
# Build & test the Java core and regenerate web/js/gerseed-java-core.js
cd web-java
mvn package
cd ..

# Serve locally on localhost (secure context required for getUserMedia camera access)
python3 -m http.server 8080 --directory web
```

1. Open `http://localhost:8080` in Chrome/Firefox/Edge.
2. Print or open `http://localhost:8080/marker.html` on a phone/tablet screen.
3. Grant camera permission and aim at the Hiro marker (or use **WebXR Surface AR** on an ARCore phone via HTTPS GitHub Pages, or **3D Preview (No AR)** when no camera/marker is present).

### 2. Run the JavaFX Desktop Dashboard

```bash
./gradlew -p GerSeedFXDashboard run
```

### 3. Build the Android APK

```bash
./gradlew :app:assembleDebug
```
