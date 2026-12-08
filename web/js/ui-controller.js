/**
 * GerSeed HUD, Mode Switcher & Camera Controls Controller (`ui-controller.js`)
 * ---------------------------------------------------------------------------
 * Why JavaScript is required here:
 * Manages DOM bindings, ARIA accessibility states, mode tabs (`Camera Marker AR`,
 * `WebXR Surface AR`, `3D Preview (No AR)`), camera device selector, printable
 * Hiro marker modal, and WebXR DOM Overlay controls.
 *
 * All botanical stages, growth timers, button enablement rules, and soil moisture
 * states come directly from the TeaVM-compiled Java snapshot.
 */

export class UiController {
  constructor(handlers) {
    this.handlers = handlers;

    this.modeBadge = document.getElementById('mode-badge');
    this.btnModeMarker = document.getElementById('btn-mode-marker');
    this.btnModeWebxr = document.getElementById('btn-mode-webxr');
    this.btnModePreview = document.getElementById('btn-mode-preview');

    this.cameraToolbar = document.getElementById('camera-toolbar');
    this.markerLockPill = document.getElementById('marker-lock-pill');
    this.cameraDeviceSelect = document.getElementById('camera-device-select');
    this.btnSwitchCamera = document.getElementById('btn-switch-camera');
    this.btnMirrorCamera = document.getElementById('btn-mirror-camera');

    this.statusText = document.getElementById('status-text');
    this.progressPercentText = document.getElementById('progress-percent-text');
    this.progressTrack = document.getElementById('germination-progress-track');
    this.progressFill = document.getElementById('germination-progress-fill');
    this.soilMoistureText = document.getElementById('soil-moisture-text');
    this.wateringStatusText = document.getElementById('watering-status-text');

    this.stagesPopover = document.getElementById('stages-popover');
    this.stagesDrawerBtn = document.getElementById('btn-stages-drawer');
    this.cutawayBtn = document.getElementById('btn-cutaway');
    this.stageDescriptionText = document.getElementById('stage-description-text');
    this.elapsedTimerText = document.getElementById('elapsed-timer-text');
    this.stagesList = document.getElementById('stages-list');
    this.rootPctText = document.getElementById('root-pct-text');
    this.stemPctText = document.getElementById('stem-pct-text');
    this.leafPctText = document.getElementById('leaf-pct-text');
    this.rootProgressFill = document.getElementById('root-progress-fill');
    this.stemProgressFill = document.getElementById('stem-progress-fill');
    this.leafProgressFill = document.getElementById('leaf-progress-fill');

    this.placementCallout = document.getElementById('placement-callout');
    this.calloutMarkerThumb = document.getElementById('callout-marker-thumb');
    this.placementCalloutText = document.getElementById('placement-callout-text');
    this.btnEnableCamera = document.getElementById('btn-enable-camera');
    this.quickPlaceBtn = document.getElementById('btn-quick-place');
    this.linkPrintMarker = document.getElementById('link-print-marker');
    this.btnFallbackPreview = document.getElementById('btn-fallback-preview');
    this.xrCapabilityNote = document.getElementById('xr-capability-note');

    this.markerGuideModal = document.getElementById('marker-guide-modal');
    this.btnMarkerGuide = document.getElementById('btn-marker-guide');
    this.btnCloseMarkerModal = document.getElementById('btn-close-marker-modal');

    this.startBtn = document.getElementById('btn-start-germination');
    this.pauseBtn = document.getElementById('btn-pause');
    this.resumeBtn = document.getElementById('btn-resume');
    this.waterBtn = document.getElementById('btn-water-plant');
    this.restartBtn = document.getElementById('btn-restart');

    this.stageNodes = [];
    this._bindEvents();
  }

  _bindEvents() {
    this.startBtn.addEventListener('click', () => this.handlers.onStart());
    this.pauseBtn.addEventListener('click', () => this.handlers.onPause());
    this.resumeBtn.addEventListener('click', () => this.handlers.onResume());
    this.waterBtn.addEventListener('click', () => this.handlers.onWater());
    this.restartBtn.addEventListener('click', () => this.handlers.onRestart());
    this.quickPlaceBtn.addEventListener('click', () => this.handlers.onQuickPlace());

    this.btnModeMarker.addEventListener('click', () => this.handlers.onSelectMode('marker'));
    this.btnModeWebxr.addEventListener('click', () => this.handlers.onSelectMode('webxr'));
    this.btnModePreview.addEventListener('click', () => this.handlers.onSelectMode('preview'));
    this.btnFallbackPreview.addEventListener('click', () => this.handlers.onSelectMode('preview'));
    this.btnEnableCamera.addEventListener('click', () => this.handlers.onRetryCamera());

    this.btnSwitchCamera.addEventListener('click', () => this.handlers.onSwitchCamera());
    this.cameraDeviceSelect.addEventListener('change', (ev) => {
      if (ev.target.value) {
        this.handlers.onSelectCameraDevice(ev.target.value);
      }
    });
    this.btnMirrorCamera.addEventListener('click', () => {
      const next = this.btnMirrorCamera.getAttribute('aria-pressed') !== 'true';
      this.btnMirrorCamera.setAttribute('aria-pressed', String(next));
      this.handlers.onToggleMirror(next);
    });

    this.cutawayBtn.addEventListener('click', () => {
      const next = this.cutawayBtn.getAttribute('aria-pressed') !== 'true';
      this.cutawayBtn.setAttribute('aria-pressed', String(next));
      this.handlers.onToggleCutaway(next);
    });

    this.stagesDrawerBtn.addEventListener('click', () => {
      const expanded = this.stagesDrawerBtn.getAttribute('aria-expanded') === 'true';
      this.stagesDrawerBtn.setAttribute('aria-expanded', String(!expanded));
      this.stagesPopover.hidden = expanded;
    });

    const toggleMarkerModal = (open) => {
      this.markerGuideModal.hidden = !open;
      this.btnMarkerGuide.setAttribute('aria-expanded', String(open));
    };
    this.btnMarkerGuide.addEventListener('click', () => toggleMarkerModal(this.markerGuideModal.hidden));
    this.btnCloseMarkerModal.addEventListener('click', () => toggleMarkerModal(false));
    this.markerGuideModal.addEventListener('click', (ev) => {
      if (ev.target === this.markerGuideModal) toggleMarkerModal(false);
    });
  }

  setModeState({ mode, webxrSupported, webxrReason, cameraStatus }) {
    this.btnModeMarker.classList.toggle('is-active', mode === 'marker');
    this.btnModeMarker.setAttribute('aria-pressed', String(mode === 'marker'));

    this.btnModeWebxr.classList.toggle('is-active', mode === 'webxr');
    this.btnModeWebxr.setAttribute('aria-pressed', String(mode === 'webxr'));
    this.btnModeWebxr.disabled = !webxrSupported && mode !== 'webxr';
    this.btnModeWebxr.textContent = webxrSupported ? 'WebXR Surface AR' : 'WebXR (Unsupported)';
    this.btnModeWebxr.title = webxrReason;

    this.btnModePreview.classList.toggle('is-active', mode === 'preview');
    this.btnModePreview.setAttribute('aria-pressed', String(mode === 'preview'));

    this.cameraToolbar.hidden = mode !== 'marker';

    if (mode === 'marker') {
      this.modeBadge.className = 'mode-badge mode-badge--marker';
      this.modeBadge.textContent = 'Marker AR • Camera';
      this.modeBadge.title = 'Marker-tracked Augmented Reality using getUserMedia + AR.js Hiro tracking';
    } else if (mode === 'webxr') {
      this.modeBadge.className = 'mode-badge mode-badge--ar';
      this.modeBadge.textContent = 'WebXR AR • Surface';
      this.modeBadge.title = 'Markerless surface-tracked WebXR Augmented Reality session';
    } else {
      this.modeBadge.className = 'mode-badge mode-badge--fallback';
      this.modeBadge.textContent = '3D Preview (No AR)';
      this.modeBadge.title = 'Optional camera-free 3D preview with OrbitControls (not AR)';
    }

    if (cameraStatus) {
      this._syncCameraToolbar(cameraStatus);
    }
    this.xrCapabilityNote.textContent = webxrReason;
  }

  _syncCameraToolbar(cameraStatus) {
    if (cameraStatus.error) {
      this.markerLockPill.className = 'lock-pill lock-pill--searching';
      this.markerLockPill.textContent = 'Camera Unavailable';
    } else if (!cameraStatus.active) {
      this.markerLockPill.className = 'lock-pill lock-pill--searching';
      this.markerLockPill.textContent = 'Awaiting Camera';
    } else if (cameraStatus.markerVisible) {
      this.markerLockPill.className = 'lock-pill lock-pill--locked';
      this.markerLockPill.textContent = 'Hiro Marker Locked';
    } else {
      this.markerLockPill.className = 'lock-pill lock-pill--searching';
      this.markerLockPill.textContent = 'Searching Hiro Marker';
    }

    const devices = cameraStatus.devices || [];
    if (devices.length >= 2) {
      this.cameraDeviceSelect.hidden = false;
      this.cameraDeviceSelect.innerHTML = '';
      devices.forEach((dev, index) => {
        const opt = document.createElement('option');
        opt.value = dev.deviceId;
        opt.textContent = dev.label || `Camera ${index + 1}`;
        opt.selected = dev.deviceId === cameraStatus.activeDeviceId;
        this.cameraDeviceSelect.appendChild(opt);
      });
    } else {
      this.cameraDeviceSelect.hidden = true;
    }

    this.btnMirrorCamera.setAttribute('aria-pressed', String(Boolean(cameraStatus.mirrored)));
    this.btnSwitchCamera.disabled = !cameraStatus.active;
  }

  syncSnapshot(snapshot, { mode, arSurfaceDetected, cameraStatus }) {
    this._ensureStagesBuilt(snapshot.stages);

    const pct = Math.round(snapshot.overallProgress * 100);
    this.progressPercentText.textContent = `${pct}%`;
    this.progressFill.style.width = `${pct}%`;
    this.progressTrack.setAttribute('aria-valuenow', String(pct));

    if (mode === 'marker') {
      this._syncMarkerModeCalloutAndStatus(snapshot, cameraStatus);
    } else if (mode === 'webxr') {
      this._syncWebXrModeCalloutAndStatus(snapshot, arSurfaceDetected);
    } else {
      this._syncPreviewModeCalloutAndStatus(snapshot);
    }

    // Soil moisture & watering status
    const moistureLabel = snapshot.moistureLabel || 'Dry';
    this.soilMoistureText.textContent = `Soil: ${moistureLabel}`;
    this.soilMoistureText.className = `moisture-badge moisture-badge--${moistureLabel.toLowerCase()}`;

    if (!snapshot.seedPlaced) {
      if (mode === 'marker') {
        this.wateringStatusText.textContent = cameraStatus?.active
          ? 'Show Hiro marker to place pot'
          : 'Enable camera to begin Marker AR';
      } else if (mode === 'webxr') {
        this.wateringStatusText.textContent = 'Tap a highlighted surface to place your pot';
      } else {
        this.wateringStatusText.textContent = 'Tap surface to place your pot';
      }
    } else if (snapshot.wateringActive) {
      this.wateringStatusText.textContent = 'Watering plant...';
    } else if (snapshot.wateringComplete) {
      this.wateringStatusText.textContent = 'Watering Complete';
    } else {
      this.wateringStatusText.textContent = 'Tap Water Plant to water';
    }

    // Stage popover details
    this.stageDescriptionText.textContent = snapshot.stageDescription;
    this.elapsedTimerText.textContent = `${snapshot.elapsedSeconds.toFixed(1)} s / ${snapshot.totalDurationSeconds.toFixed(1)} s`;

    const rootPct = Math.round(snapshot.rootProgress * 100);
    const stemPct = Math.round(snapshot.stemProgress * 100);
    const leafPct = Math.round(snapshot.leafProgress * 100);
    this.rootPctText.textContent = `${rootPct}%`;
    this.stemPctText.textContent = `${stemPct}%`;
    this.leafPctText.textContent = `${leafPct}%`;
    this.rootProgressFill.style.width = `${rootPct}%`;
    this.stemProgressFill.style.width = `${stemPct}%`;
    this.leafProgressFill.style.width = `${leafPct}%`;

    const completed = snapshot.lifecycleStatus === 'COMPLETED';
    this.stageNodes.forEach((node, idx) => {
      const stage = snapshot.stages[idx];
      if (idx < snapshot.stageOrdinal || completed) {
        node.className = 'stage-item stage-item--done';
        node.textContent = `✓ ${stage.name}`;
      } else if (idx === snapshot.stageOrdinal) {
        node.className = 'stage-item stage-item--active';
        node.textContent = `● ${stage.name}`;
      } else {
        node.className = 'stage-item';
        node.textContent = `○ ${stage.name}`;
      }
    });

    // Control buttons driven by Java PlantState predicates
    this.startBtn.disabled = !snapshot.canStart;
    this.pauseBtn.disabled = !snapshot.canPause;
    this.resumeBtn.disabled = !snapshot.canResume;
    this.waterBtn.disabled = !snapshot.seedPlaced || snapshot.wateringActive;
    this.restartBtn.disabled = !snapshot.seedPlaced;
  }

  _syncMarkerModeCalloutAndStatus(snapshot, cameraStatus) {
    this.quickPlaceBtn.hidden = true;
    this.linkPrintMarker.hidden = false;
    this.btnFallbackPreview.hidden = false;

    if (cameraStatus?.error) {
      this.statusText.textContent = 'Camera permission or device required';
      this.placementCallout.hidden = false;
      this.calloutMarkerThumb.hidden = true;
      this.btnEnableCamera.hidden = false;
      this.btnEnableCamera.textContent = 'Retry Camera';
      this.placementCalloutText.textContent = cameraStatus.error;
      return;
    }

    if (!cameraStatus?.active) {
      this.statusText.textContent = 'Allow camera access for Marker AR';
      this.placementCallout.hidden = false;
      this.calloutMarkerThumb.hidden = false;
      this.btnEnableCamera.hidden = false;
      this.btnEnableCamera.textContent = 'Enable Camera AR';
      this.placementCalloutText.textContent =
        'GerSeed uses your webcam or mobile camera with AR.js Hiro marker tracking—not an unanchored overlay.';
      return;
    }

    this.btnEnableCamera.hidden = true;

    if (!snapshot.seedPlaced || !cameraStatus.markerVisible) {
      this.statusText.textContent = snapshot.seedPlaced
        ? 'Marker lost — aim camera back at Hiro marker'
        : 'Point camera at the Hiro marker';
      this.placementCallout.hidden = snapshot.seedPlaced;
      this.calloutMarkerThumb.hidden = false;
      this.placementCalloutText.textContent =
        'Hold a printed Hiro marker (or open Printable Marker on a second screen) 25–60 cm from your camera.';
      return;
    }

    this.placementCallout.hidden = true;
    this.statusText.textContent = this._formatStageTitle(snapshot);
  }

  _syncWebXrModeCalloutAndStatus(snapshot, arSurfaceDetected) {
    this.calloutMarkerThumb.hidden = true;
    this.btnEnableCamera.hidden = true;
    this.quickPlaceBtn.hidden = true;
    this.linkPrintMarker.hidden = true;
    this.btnFallbackPreview.hidden = true;

    if (!snapshot.seedPlaced) {
      this.statusText.textContent = arSurfaceDetected
        ? 'Flat surface detected — tap to place pot'
        : 'Move device slowly over a flat surface';
      this.placementCallout.hidden = false;
      this.placementCalloutText.textContent = arSurfaceDetected
        ? 'Surface detected! Tap the sage reticle to anchor your terracotta pot.'
        : 'Point your camera at a well-lit floor, desk, or tabletop.';
    } else {
      this.placementCallout.hidden = true;
      this.statusText.textContent = this._formatStageTitle(snapshot);
    }
  }

  _syncPreviewModeCalloutAndStatus(snapshot) {
    this.calloutMarkerThumb.hidden = true;
    this.btnEnableCamera.hidden = true;
    this.linkPrintMarker.hidden = true;
    this.btnFallbackPreview.hidden = true;
    this.quickPlaceBtn.hidden = false;

    if (!snapshot.seedPlaced) {
      this.statusText.textContent = '3D Preview — Tap surface to place pot';
      this.placementCallout.hidden = false;
      this.placementCalloutText.textContent =
        'Optional 3D Preview (no camera). Click the studio surface or press Place Pot at Center.';
    } else {
      this.placementCallout.hidden = true;
      this.statusText.textContent = this._formatStageTitle(snapshot);
    }
  }

  _formatStageTitle(snapshot) {
    if (snapshot.lifecycleStatus === 'PAUSED') {
      return 'Stage: Paused';
    }
    if (snapshot.lifecycleStatus === 'COMPLETED') {
      return 'Stage: Leaf Development (Complete)';
    }
    return `Stage: ${snapshot.stageName}`;
  }

  _ensureStagesBuilt(stages) {
    if (this.stageNodes.length > 0 || !stages) {
      return;
    }
    this.stagesList.innerHTML = '';
    for (const s of stages) {
      const li = document.createElement('li');
      li.className = 'stage-item';
      li.textContent = `○ ${s.name}`;
      this.stagesList.appendChild(li);
      this.stageNodes.push(li);
    }
  }
}
