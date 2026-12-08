import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { initJavaCore } from './java-bridge.js';
import { buildGerSeedRig, buildStudioEnvironment } from './scene-builder.js';
import { MarkerArManager } from './marker-ar.js';
import { WebXrArManager } from './webxr-ar.js';
import { UiController } from './ui-controller.js';

/**
 * GerSeed Web Application Entry Point (`app.js`)
 * ---------------------------------------------------------------------------
 * Orchestrates three explicitly distinct modes over the compiled Java core:
 * 1. `marker`  (Primary AR): `getUserMedia` live camera + AR.js Hiro pattern tracking.
 * 2. `webxr`   (Surface AR): WebXR `immersive-ar` + `hit-test` + `dom-overlay`.
 * 3. `preview` (Optional 3D): Camera-free Three.js OrbitControls studio preview.
 */

function bootstrap() {
  const javaCore = initJavaCore();

  const cameraStageEl = document.getElementById('camera-stage');
  const videoEl = document.getElementById('ar-camera-video');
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

  // Camera used for 3D Preview and WebXR modes
  const previewCamera = new THREE.PerspectiveCamera(
    45,
    window.innerWidth / Math.max(1, window.innerHeight),
    0.05,
    40
  );

  // Calibrated projection camera driven by AR.js ArToolkitContext in Marker AR mode
  const markerCamera = new THREE.Camera();
  scene.add(markerCamera);

  const hemiLight = new THREE.HemisphereLight(0xd9efe0, 0x1e2c24, 1.1);
  scene.add(hemiLight);
  const keyLight = new THREE.DirectionalLight(0xfff5e8, 1.2);
  keyLight.position.set(0.5, 1.2, 0.6);
  scene.add(keyLight);

  const controls = new OrbitControls(previewCamera, canvas);
  controls.enableDamping = true;
  controls.dampingFactor = 0.07;
  controls.minDistance = 0.24;
  controls.maxDistance = 1.45;
  controls.maxPolarAngle = Math.PI * 0.485;
  controls.minPolarAngle = 0.12;

  function applyResponsivePreviewCamera(targetX = 0, targetZ = 0) {
    const aspect = window.innerWidth / Math.max(1, window.innerHeight);
    const distScale = aspect < 0.75 ? 1.4 : 1.34;
    previewCamera.position.set(
      targetX + 0.34 * distScale,
      0.4 * distScale,
      targetZ + 0.58 * distScale
    );
    controls.target.set(targetX, 0.175, targetZ);
    controls.update();
  }
  applyResponsivePreviewCamera(0, 0);

  const studioEnv = buildStudioEnvironment();
  studioEnv.group.visible = false;
  scene.add(studioEnv.group);

  const rig = buildGerSeedRig(javaCore);
  scene.add(rig.anchorGroup);
  scene.add(rig.reticleGroup);

  let activeMode = 'marker'; // Primary default mode is Camera Marker AR
  let reticleFadeAlpha = 1.0;
  let lastTimeMs = performance.now();
  let xrSupport = { supported: false, reason: 'Checking WebXR availability...' };
  let lastCameraStatus = {
    active: false,
    markerVisible: false,
    detectedOnce: false,
    facingMode: 'user',
    devices: [],
    activeDeviceId: '',
    mirrored: false,
    error: null
  };

  const ui = new UiController({
    onStart: () => javaCore.startGermination(),
    onPause: () => javaCore.pauseGermination(),
    onResume: () => javaCore.resumeGermination(),
    onWater: () => javaCore.waterPlant(),
    onRestart: () => javaCore.restartGermination(),
    onToggleCutaway: (enabled) => rig.setCutawayMode(enabled),
    onQuickPlace: () => {
      if (activeMode !== 'preview') return;
      placePotAtFallbackPoint(new THREE.Vector3(0, 0, 0));
    },
    onRetryCamera: () => {
      if (activeMode === 'marker') {
        markerManager.start();
      }
    },
    onSwitchCamera: () => markerManager.toggleFacingMode(),
    onSelectCameraDevice: (deviceId) => markerManager.selectDevice(deviceId),
    onToggleMirror: (mirrored) => {
      markerManager.setMirrored(mirrored);
      lastCameraStatus.mirrored = mirrored;
    },
    onSelectMode: (targetMode) => switchMode(targetMode)
  });

  const markerManager = new MarkerArManager({
    videoEl,
    cameraStageEl,
    renderer,
    scene,
    arCamera: markerCamera,
    onStatusChange: (status) => {
      lastCameraStatus = status;
      if (activeMode === 'marker' && status.markerVisible && !javaCore.getSnapshot().seedPlaced) {
        javaCore.setSeedPlaced(true);
      }
      refreshModeUi();
    }
  });
  scene.add(markerManager.getMarkerRoot());

  const xrManager = new WebXrArManager({
    renderer,
    overlayRoot,
    reticleGroup: rig.reticleGroup,
    anchorGroup: rig.anchorGroup,
    onPlaceAnchor: () => {
      javaCore.setSeedPlaced(true);
    },
    onSessionStart: () => {
      activeMode = 'webxr';
      studioEnv.group.visible = false;
      controls.enabled = false;
      mountRigOnWorldScene();
      javaCore.setSeedPlaced(false);
      rig.anchorGroup.visible = false;
      reticleFadeAlpha = 1.0;
      refreshModeUi();
    },
    onSessionEnd: () => {
      if (activeMode === 'webxr') {
        switchMode('marker');
      }
    }
  });

  function mountRigOnMarker() {
    markerManager.getPlantContainer().add(rig.anchorGroup);
    rig.anchorGroup.position.set(0, 0, 0);
    rig.anchorGroup.rotation.set(0, 0, 0);
    rig.anchorGroup.scale.set(1, 1, 1);
  }

  function mountRigOnWorldScene() {
    scene.add(rig.anchorGroup);
    rig.anchorGroup.position.set(0, 0, 0);
    rig.anchorGroup.rotation.set(0, 0, 0);
    rig.anchorGroup.scale.set(1, 1, 1);
  }

  function resetRendererToViewport() {
    const w = window.innerWidth;
    const h = Math.max(1, window.innerHeight);
    previewCamera.aspect = w / h;
    previewCamera.updateProjectionMatrix();
    renderer.setSize(w, h, false);
  }

  function refreshModeUi() {
    ui.setModeState({
      mode: activeMode,
      webxrSupported: xrSupport.supported,
      webxrReason: xrSupport.reason,
      cameraStatus: lastCameraStatus
    });
  }

  async function switchMode(targetMode) {
    if (targetMode === activeMode && targetMode !== 'webxr') {
      return;
    }

    if (xrManager.isActive() && targetMode !== 'webxr') {
      await xrManager.endSession();
    }

    if (targetMode === 'webxr') {
      markerManager.stop();
      mountRigOnWorldScene();
      try {
        await xrManager.startSession();
      } catch (err) {
        xrSupport = {
          supported: false,
          reason: `Could not start WebXR AR (${err.message}).`
        };
        await switchMode('marker');
      }
      return;
    }

    activeMode = targetMode;
    javaCore.restartGermination();
    javaCore.setSeedPlaced(false);

    if (targetMode === 'marker') {
      studioEnv.group.visible = false;
      controls.enabled = false;
      canvas.style.cursor = 'default';
      rig.reticleGroup.visible = false;
      mountRigOnMarker();
      markerManager.resetTrackingState();
      refreshModeUi();
      await markerManager.start();
    } else {
      // Optional 3D Studio Preview (non-AR)
      markerManager.stop();
      resetRendererToViewport();
      mountRigOnWorldScene();
      studioEnv.group.visible = true;
      controls.enabled = true;
      canvas.style.cursor = 'grab';
      rig.reticleGroup.position.set(0, 0, 0);
      rig.reticleGroup.rotation.set(0, 0, 0);
      rig.reticleGroup.scale.set(1, 1, 1);
      reticleFadeAlpha = 1.0;
      applyResponsivePreviewCamera(0, 0);
      refreshModeUi();
    }
  }

  function placePotAtFallbackPoint(point) {
    const maxR = 0.24;
    const radial = Math.hypot(point.x, point.z);
    const px = radial > maxR ? (point.x * maxR) / radial : point.x;
    const pz = radial > maxR ? (point.z * maxR) / radial : point.z;

    rig.anchorGroup.position.set(px, 0, pz);
    rig.anchorGroup.rotation.set(0, 0, 0);
    rig.reticleGroup.position.set(px, 0, pz);
    controls.target.set(px, 0.175, pz);
    javaCore.setSeedPlaced(true);
  }

  // Fallback preview raycasting (distinguishes tap/click from camera orbit drag)
  const raycaster = new THREE.Raycaster();
  const pointerDownPos = { x: 0, y: 0 };

  canvas.addEventListener('pointerdown', (ev) => {
    pointerDownPos.x = ev.clientX;
    pointerDownPos.y = ev.clientY;
  });

  canvas.addEventListener('pointerup', (ev) => {
    if (activeMode !== 'preview') return;
    const dx = ev.clientX - pointerDownPos.x;
    const dy = ev.clientY - pointerDownPos.y;
    if (Math.hypot(dx, dy) > 6) return;

    const rect = canvas.getBoundingClientRect();
    const ndc = new THREE.Vector2(
      ((ev.clientX - rect.left) / rect.width) * 2 - 1,
      -((ev.clientY - rect.top) / rect.height) * 2 + 1
    );
    raycaster.setFromCamera(ndc, previewCamera);
    const hits = raycaster.intersectObject(studioEnv.hitTarget, false);
    if (hits.length > 0) {
      placePotAtFallbackPoint(hits[0].point);
    }
  });

  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      const snap = javaCore.getSnapshot();
      if (snap.lifecycleStatus === 'RUNNING') {
        javaCore.pauseGermination();
      }
    }
  });

  window.addEventListener('resize', () => {
    if (activeMode === 'webxr') return;
    if (activeMode === 'marker') {
      markerManager.resize();
    } else {
      resetRendererToViewport();
      applyResponsivePreviewCamera(rig.anchorGroup.position.x, rig.anchorGroup.position.z);
    }
  });

  // Check WebXR capability cleanly in background
  xrManager.checkSupport().then((result) => {
    xrSupport = result;
    refreshModeUi();
  });

  // Boot directly into Primary Marker-Tracked Camera AR mode
  mountRigOnMarker();
  controls.enabled = false;
  refreshModeUi();
  markerManager.start();

  // Main render & Java simulation loop
  renderer.setAnimationLoop((timeMs, xrFrame) => {
    const dt = Math.min(0.05, Math.max(0.0, (timeMs - lastTimeMs) / 1000));
    lastTimeMs = timeMs;

    if (activeMode === 'webxr' && xrFrame) {
      xrManager.updateFrame(xrFrame);
    } else if (activeMode === 'marker') {
      markerManager.update();
    } else if (activeMode === 'preview') {
      controls.update();
    }

    const snapshot = javaCore.tick(dt);
    rig.syncFromJavaSnapshot(snapshot);

    if (activeMode === 'marker') {
      rig.reticleGroup.visible = false;
    } else {
      if (snapshot.seedPlaced) {
        reticleFadeAlpha = Math.max(0.0, reticleFadeAlpha - dt * 1.8);
      } else {
        reticleFadeAlpha = Math.min(1.0, reticleFadeAlpha + dt * 2.0);
      }
      const shouldShowReticle =
        reticleFadeAlpha > 0.01 &&
        (activeMode !== 'webxr' || xrManager.isSurfaceDetected());
      rig.reticleGroup.visible = shouldShowReticle;
      if (shouldShowReticle) {
        if (activeMode === 'preview') {
          const pulse = 0.96 + 0.04 * Math.sin(timeMs * 0.004);
          rig.reticleGroup.scale.set(pulse, 1, pulse);
        }
        const { fillMat, ringMat, dotMat } = rig.reticleGroup.userData;
        fillMat.opacity = 0.18 * reticleFadeAlpha;
        ringMat.opacity = 0.72 * reticleFadeAlpha;
        dotMat.opacity = 0.85 * reticleFadeAlpha;
      }
    }

    ui.syncSnapshot(snapshot, {
      mode: activeMode,
      arSurfaceDetected: xrManager.isSurfaceDetected(),
      cameraStatus: lastCameraStatus
    });

    const activeCam = activeMode === 'marker' ? markerCamera : previewCamera;
    renderer.render(scene, activeCam);
  });

  // Verification / debug handle
  window.__GERSEED_APP__ = {
    javaCore,
    rig,
    markerManager,
    xrManager,
    switchMode,
    getMode: () => activeMode,
    placeCenter: () => placePotAtFallbackPoint(new THREE.Vector3(0, 0, 0))
  };
}

bootstrap();
