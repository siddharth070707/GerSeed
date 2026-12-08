# GerSeed — Java Architecture & Code Explanation Guide

*Prepared for Faculty Evaluation (Second-Year CSE Reference)*

---

## 1. Project Overview

**GerSeed** is a native Android Augmented Reality (AR) application written **100% in Java** using the **Android SDK**, **Google ARCore (`com.google.ar:core:1.45.0`)**, and **OpenGL ES 2.0**.

When the user points the phone camera at a real-world flat horizontal surface (such as a desk or floor), ARCore tracks the environment, highlights detected horizontal planes, and lets the user tap a surface to place a shaded 3D seed anchored in real-world 3D space.

---

## 2. Java Source File Inventory & Responsibilities

All application source code lives under `app/src/main/java/com/gerseed/ar/` and consists of **8 Java files** organized into three clear layers:

| Layer | File | Responsibility |
| :--- | :--- | :--- |
| **App / UI** | `MainActivity.java` | Entry Activity; connects Android lifecycle, runtime permissions, touch gestures, `GLSurfaceView`, and the top status `TextView`. |
| **State Model** | `GrowthStage.java` | Enum defining the three plant stages (`SEED`, `SPROUT`, `SMALL_PLANT`) and stage progression helper (`next()`). |
| **ARCore Session** | `ar/ArSessionHelper.java` | Checks camera permissions, verifies Google Play Services for AR, creates/configures the ARCore `Session`, and syncs screen rotation via `DisplayManager.DisplayListener`. |
| **Rendering Coordinator** | `render/ArRenderer.java` | `GLSurfaceView.Renderer` implementing the per-frame AR loop: `session.update()`, camera feed drawing, plane drawing, tap raycasting, anchor tracking, and 3D seed rendering. |
| **Camera Background** | `render/BackgroundRenderer.java` | Renders the live phone camera image onto a fullscreen quad using `GL_TEXTURE_EXTERNAL_OES` and ARCore UV coordinate transforms. |
| **Surface Overlay** | `render/PlaneRenderer.java` | Draws actively tracked `HORIZONTAL_UPWARD_FACING` planes as translucent green polygons with borders. |
| **3D Object Mesh** | `render/SeedMeshRenderer.java` | Procedurally builds a 3D ovoid seed mesh (positions, normals, triangle indices) and a grounding shadow disc, and renders them with directional lighting. |
| **GLSL Helper** | `render/ShaderUtil.java` | Compiles vertex/fragment shaders and links OpenGL ES 2.0 shader programs with error diagnostics. |

---

## 3. Java Architecture Diagram

```mermaid
flowchart TD
    UI["MainActivity (UI Thread)<br/>Lifecycle + GestureDetector + Status TextView"]
    HELPER["ArSessionHelper<br/>Camera Permission + ARCore Session + DisplayListener"]
    GLVIEW["GLSurfaceView (GL Thread)"]
    RENDERER["ArRenderer<br/>Per-Frame AR Loop + HitTest + Anchor Sync"]
    ARCORE["Google ARCore SDK<br/>Session / Frame / Plane / Anchor"]
    BG["BackgroundRenderer<br/>Live Camera Quad (OES Texture)"]
    PLANE["PlaneRenderer<br/>Horizontal Surface Highlight"]
    SEED["SeedMeshRenderer<br/>3D Seed Mesh + Shadow Disc"]
    SHADER["ShaderUtil<br/>GLSL Compiler & Linker"]
    STAGE["GrowthStage Enum<br/>SEED / SPROUT / SMALL_PLANT"]

    UI -->|"creates & manages"| HELPER
    UI -->|"queues tap (x, y)"| RENDERER
    UI -->|"hosts"| GLVIEW
    GLVIEW -->|"calls onDrawFrame()"| RENDERER
    RENDERER -->|"status callback (runOnUiThread)"| UI
    RENDERER -->|"queries geometry"| HELPER
    RENDERER -->|"calls update() & hitTest()"| ARCORE
    RENDERER --> BG
    RENDERER --> PLANE
    RENDERER --> SEED
    BG --> SHADER
    PLANE --> SHADER
    SEED --> SHADER
    UI -.->|"prepared state model"| STAGE
```

---

## 4. How the Components Work Together

### A. Android Thread vs. OpenGL Thread
Android separates UI events from OpenGL rendering:
- **`MainActivity`** runs on the **UI thread** (handles `onCreate`, `onResume`, `onPause`, `onDestroy`, permission dialogs, and `GestureDetector` taps).
- **`ArRenderer`** runs on the **GLSurfaceView rendering thread** (60/30 fps OpenGL ES 2.0 loop).
- Screen taps are passed safely across threads using a `ConcurrentLinkedQueue<float[]>` (`queueTap(x, y)`), and status updates return to the UI thread using `runOnUiThread(...)`.

### B. Camera Background & Coordinate Alignment
1. `BackgroundRenderer.createOnGlThread()` creates an OpenGL external texture (`GL_TEXTURE_EXTERNAL_OES`) and gives its ID to `session.setCameraTextureName(...)`.
2. Every frame, `ArSessionHelper.updateSessionDisplayGeometryIfNeeded(session)` passes the phone's current rotation and viewport width/height to ARCore.
3. `ArRenderer.onDrawFrame()` calls `session.update()` (configured with `Config.UpdateMode.BLOCKING` so the camera frame and tracking pose match the exact same timestamp).
4. `BackgroundRenderer.draw(frame)` calls `frame.transformCoordinates2d(...)` to map screen coordinates to camera texture UVs and draws the live camera feed with depth writing disabled.

### C. Surface Detection & Real-World Seed Placement (Anchoring)
1. ARCore detects flat upward-facing surfaces (`Config.PlaneFindingMode.HORIZONTAL`) as `Plane` objects.
2. `PlaneRenderer.drawPlanes(...)` converts each `Plane`'s `FloatBuffer` polygon into a triangle fan and draws it using the camera's `viewProjectionMatrix` (`Projection * View`).
3. When the user taps the screen at `(x, y)`:
   - `ArRenderer.handleTap(frame)` runs `frame.hitTest(x, y)` to cast a 3D ray from the screen tap into the real world.
   - It finds the first `HitResult` intersecting an active, unmerged `HORIZONTAL_UPWARD_FACING` `Plane` inside the plane's polygon.
   - Any old `Anchor` is detached (`clearAnchor()`), and `hit.createAnchor()` creates a new real-world ARCore `Anchor`.
4. Every subsequent frame:
   - `refreshAnchorFromFrame(frame)` checks `frame.getUpdatedAnchors()` and verifies the `Anchor` is still `TrackingState.TRACKING` (pausing cleanly if tracking is interrupted, or clearing if `STOPPED`).
   - `seedAnchor.getPose().toMatrix(anchorModelMatrix, 0)` extracts the 4x4 **Model** matrix of the real-world point.
   - `SeedMeshRenderer.drawSeed(anchorModelMatrix, viewProjectionMatrix)` computes `MVP = Projection * View * Model`. Because `View` moves with the phone camera while `Model` stays fixed at the real-world `Anchor` pose, the 3D seed remains locked in place on the table or floor as the user walks around it.

---

## 5. Step-by-Step Execution Flow

1. **Launch (`MainActivity.onCreate`)**: Inflates `activity_main.xml`, configures `GLSurfaceView` for OpenGL ES 2.0, and attaches `GestureDetector` for tap input.
2. **Resume & Permissions (`MainActivity.onResume`)**:
   - Checks `CAMERA` permission via `ArSessionHelper.hasCameraPermission()`.
   - Ensures Google Play Services for AR is installed via `ArCoreApk.requestInstall(...)`.
   - Creates and configures the ARCore `Session` (`HORIZONTAL` planes, `BLOCKING` update mode) and resumes `session`, `surfaceView`, and `DisplayListener`.
3. **GL Initialization (`ArRenderer.onSurfaceCreated` / `onSurfaceChanged`)**: Compiles GLSL shaders in `BackgroundRenderer`, `PlaneRenderer`, and `SeedMeshRenderer`, and records viewport dimensions.
4. **Per-Frame Loop (`ArRenderer.onDrawFrame`)**:
   - Assigns camera texture ID on first frame and updates display geometry if changed.
   - Calls `activeSession.update()` to obtain the latest `Frame`.
   - Draws live camera background (`BackgroundRenderer`).
   - Checks `camera.getTrackingState() == TrackingState.TRACKING` (handles interruptions safely).
   - Processes queued tap hit-tests (`handleTap`) and refreshes anchor state (`refreshAnchorFromFrame`).
   - Computes `viewProjectionMatrix` from `camera.getProjectionMatrix` and `camera.getViewMatrix`.
   - Draws detected planes (`PlaneRenderer`) and the anchored 3D seed (`SeedMeshRenderer`).
5. **Pause / Exit (`MainActivity.onPause` / `onDestroy`)**: Pauses `GLSurfaceView` before `session.pause()` (preventing concurrent GL/ARCore calls), then detaches the anchor and closes `session` on destroy.

---

## 6. Dependencies & SDK Requirements

Configured in `app/build.gradle`:
- **Language & JDK:** Java 17 (`sourceCompatibility JavaVersion.VERSION_17`, `targetCompatibility JavaVersion.VERSION_17`)
- **Android SDK:** `compileSdk 34`, `minSdk 24`, `targetSdk 34`
- **Build Tool:** Gradle `8.10.2` with Android Gradle Plugin `8.6.1`
- **Libraries:**
  - `com.google.ar:core:1.45.0` — Google ARCore SDK (motion tracking, plane detection, raycast hit-testing, anchors)
  - `androidx.appcompat:appcompat:1.7.0` — AndroidX `AppCompatActivity` and permission utilities
  - `org.jetbrains.kotlin:kotlin-bom:1.8.22` — Maven BOM alignment constraint only (used to prevent duplicate transitive `kotlin-stdlib-jdk7/8` classes pulled internally by AndroidX; zero Kotlin code is used)
- **System / Manifest Features:** `android.permission.CAMERA`, `android.hardware.camera.ar` (`required=true`), OpenGL ES 2.0 (`0x00020000`), and `<meta-data android:name="com.google.ar.core" android:value="required" />`.

---

## 7. Building & Running the Debug APK

From the project root (`GerSeed`):

```powershell
.\gradlew.bat assembleDebug --no-daemon
```

Install onto a USB-connected ARCore-compatible Android phone:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

