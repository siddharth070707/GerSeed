import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { initJavaCore } from './java-bridge.js';
import { buildGerSeedRig, buildStudioEnvironment } from './scene-builder.js';
import { WebXrArManager } from './webxr-ar.js';
import { UiController } from './ui-controller.js';

/**
 * GerSeed Web Application Entry Point (`app.js`)
 * ---------------------------------------------------------------------------
 * Coordinates:
 * 1. The TeaVM-compiled Java core (`window.GerSeedJava`) for plant growth,
 *    soil moisture, watering physics, and procedural 3D meshes.
 * 2. Three.js WebGL2/WebGL rendering, OrbitControls, and raycast surface
 *    placement in Interactive 3D Fallback mode.
 * 3. Honest WebXR `immersive-ar` hit-testing and DOM Overlay sessions on
 *    compatible mobile browsers.
 */

function bootstrap() {
  const javaCore = initJavaCore();

  const canvas = document.getElementById('ar-canvas');
  const overlayRoot = document.getElementById('hud-overlay');

  const renderer = new THREE.WebGLRenderer({
    canvas,
    antialias: true,
    alpha: true,
    powerPreference: 'high-performance'
  });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
  renderer.setSize(window.innerWidth, window.innerHeight, false);
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.xr.enabled = true;

  const scene = new THREE.Scene();

  const camera = new THREE.PerspectiveCamera(
    45,
    window.innerWidth / Math.max(1, window.innerHeight),
    0.05,
    40
  );

  function applyResponsiveCamera(targetX = 0, targetZ = 0) {
    const aspect = window.innerWidth / Math.max(1, window.innerHeight);
    const distScale = aspect < 0.75 ? 1.40 : 1.34;
    camera.position.set(
      targetX + 0.34 * distScale,
      0.40 * distScale,
      targetZ + 0.58 * distScale
    );
    controls.target.set(targetX, 0.175, targetZ);
    controls.update();
  }

  // Subtle ambient + key lighting for the studio table disc (custom plant shaders compute their own lighting)
  const hemiLight = new THREE.HemisphereLight(0xd9efe0, 0x1e2c24, 1.1);
  scene.add(hemiLight);
  const keyLight = new THREE.DirectionalLight(0xfff5e8, 1.2);
  keyLight.position.set(0.5, 1.2, 0.6);
  scene.add(keyLight);

  const controls = new OrbitControls(camera, canvas);
  controls.enableDamping = true;
  controls.dampingFactor = 0.07;
  controls.minDistance = 0.24;
  controls.maxDistance = 1.45;
  controls.maxPolarAngle = Math.PI * 0.485;
  controls.minPolarAngle = 0.12;
  applyResponsiveCamera(0, 0);

  const studioEnv = buildStudioEnvironment();
  scene.add(studioEnv.group);

  const rig = buildGerSeedRig(javaCore);
  scene.add(rig.anchorGroup);
  scene.add(rig.reticleGroup);

  let reticleFadeAlpha = 1.0;
  let lastTimeMs = performance.now();
  let xrSupport = { supported: false, reason: 'Checking WebXR availability...' };

  const ui = new UiController({
    onStart: () => javaCore.startGermination(),
    onPause: () => javaCore.pauseGermination(),
    onResume: () => javaCore.resumeGermination(),
    onWater: () => javaCore.waterPlant(),
    onRestart: () => javaCore.restartGermination(),
    onToggleCutaway: (enabled) => rig.setCutawayMode(enabled),
    onQuickPlace: () => {
      if (xrManager.isActive()) return;
      placePotAtFallbackPoint(new THREE.Vector3(0, 0, 0));
    },
    onToggleAr: async () => {
      try {
        if (xrManager.isActive()) {
          await xrManager.endSession();
        } else {
          await xrManager.startSession();
        }
      } catch (err) {
        ui.setXrCapability({
          supported: false,
          active: false,
          reason: `Could not start WebXR AR (${err.message}). Continuing in Interactive 3D Fallback.`
        });
      }
    }
  });

  const xrManager = new WebXrArManager({
    renderer,
    overlayRoot,
    reticleGroup: rig.reticleGroup,
    anchorGroup: rig.anchorGroup,
    onPlaceAnchor: () => {
      javaCore.setSeedPlaced(true);
    },
    onSessionStart: () => {
      studioEnv.group.visible = false;
      controls.enabled = false;
      javaCore.setSeedPlaced(false);
      rig.anchorGroup.visible = false;
      reticleFadeAlpha = 1.0;
      ui.setXrCapability({ ...xrSupport, active: true });
    },
    onSessionEnd: () => {
      studioEnv.group.visible = true;
      controls.enabled = true;
      javaCore.setSeedPlaced(false);
      rig.anchorGroup.position.set(0, 0, 0);
      rig.reticleGroup.position.set(0, 0, 0);
      rig.reticleGroup.rotation.set(0, 0, 0);
      rig.reticleGroup.scale.set(1, 1, 1);
      reticleFadeAlpha = 1.0;
      applyResponsiveCamera(0, 0);
      ui.setXrCapability({ ...xrSupport, active: false });
    }
  });

  function placePotAtFallbackPoint(point) {
    const maxR = 0.24;
    const radial = Math.hypot(point.x, point.z);
    const px = radial > maxR ? (point.x * maxR) / radial : point.x;
    const pz = radial > maxR ? (point.z * maxR) / radial : point.z;

    rig.anchorGroup.position.set(px, 0, pz);
    rig.anchorGroup.rotation.set(0, 0, 0);
    rig.reticleGroup.position.set(px, 0, pz);
    controls.target.set(px, 0.14, pz);
    javaCore.setSeedPlaced(true);
  }

  // Fallback mode pointer raycasting (distinguishes tap/click from camera orbit drag)
  const raycaster = new THREE.Raycaster();
  const pointerDownPos = { x: 0, y: 0 };

  canvas.addEventListener('pointerdown', (ev) => {
    pointerDownPos.x = ev.clientX;
    pointerDownPos.y = ev.clientY;
  });

  canvas.addEventListener('pointerup', (ev) => {
    if (xrManager.isActive()) return;
    const dx = ev.clientX - pointerDownPos.x;
    const dy = ev.clientY - pointerDownPos.y;
    if (Math.hypot(dx, dy) > 6) {
      return; // User orbited/dragged camera
    }

    const rect = canvas.getBoundingClientRect();
    const ndc = new THREE.Vector2(
      ((ev.clientX - rect.left) / rect.width) * 2 - 1,
      -((ev.clientY - rect.top) / rect.height) * 2 + 1
    );
    raycaster.setFromCamera(ndc, camera);
    const hits = raycaster.intersectObject(studioEnv.hitTarget, false);
    if (hits.length > 0) {
      placePotAtFallbackPoint(hits[0].point);
    }
  });

  // Pause active germination if tab goes to background (matches Android MainActivity.onPause)
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      const snap = javaCore.getSnapshot();
      if (snap.lifecycleStatus === 'RUNNING') {
        javaCore.pauseGermination();
      }
    }
  });

  window.addEventListener('resize', () => {
    if (xrManager.isActive()) return;
    const w = window.innerWidth;
    const h = Math.max(1, window.innerHeight);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
    renderer.setSize(w, h, false);
    applyResponsiveCamera(rig.anchorGroup.position.x, rig.anchorGroup.position.z);
  });

  // Detect honest WebXR AR capability
  xrManager.checkSupport().then((result) => {
    xrSupport = result;
    ui.setXrCapability({ ...result, active: xrManager.isActive() });
  });

  // Main render & Java simulation loop
  renderer.setAnimationLoop((timeMs, xrFrame) => {
    const dt = Math.min(0.05, Math.max(0.0, (timeMs - lastTimeMs) / 1000));
    lastTimeMs = timeMs;

    const arActive = xrManager.isActive();
    if (arActive && xrFrame) {
      xrManager.updateFrame(xrFrame);
    } else {
      controls.update();
    }

    const snapshot = javaCore.tick(dt);
    rig.syncFromJavaSnapshot(snapshot);

    // Smooth reticle fade matching ArRenderer.updatePlaneFadeAlpha()
    if (snapshot.seedPlaced) {
      reticleFadeAlpha = Math.max(0.0, reticleFadeAlpha - dt * 1.8);
    } else {
      reticleFadeAlpha = Math.min(1.0, reticleFadeAlpha + dt * 2.0);
    }

    const shouldShowReticle =
      reticleFadeAlpha > 0.01 && (!arActive || xrManager.isSurfaceDetected());
    rig.reticleGroup.visible = shouldShowReticle;
    if (shouldShowReticle) {
      const pulse = 0.96 + 0.04 * Math.sin(timeMs * 0.004);
      if (!arActive) {
        rig.reticleGroup.scale.set(pulse, 1, pulse);
      }
      const { fillMat, ringMat, dotMat } = rig.reticleGroup.userData;
      fillMat.opacity = 0.18 * reticleFadeAlpha;
      ringMat.opacity = 0.72 * reticleFadeAlpha;
      dotMat.opacity = 0.85 * reticleFadeAlpha;
    }

    ui.syncSnapshot(snapshot, {
      arActive,
      arSurfaceDetected: xrManager.isSurfaceDetected()
    });

    renderer.render(scene, camera);
  });

  // Expose debug handle for automated browser verification without altering normal gameplay
  window.__GERSEED_APP__ = {
    javaCore,
    rig,
    xrManager,
    placeCenter: () => placePotAtFallbackPoint(new THREE.Vector3(0, 0, 0))
  };
}

bootstrap();
