import * as THREE from 'three';
import { ArToolkitContext, ArMarkerControls } from 'ar-threex';

/**
 * Marker-Tracked Camera AR Manager (`marker-ar.js`)
 * ---------------------------------------------------------------------------
 * Why JavaScript is required here:
 * `navigator.mediaDevices.getUserMedia`, `enumerateDevices`, `<video>` frame
 * capture, and AR.js (`ArToolkitContext` / `ArMarkerControls`) are browser-only
 * JavaScript APIs.
 *
 * This module implements genuine marker-based 6DoF pose tracking over a live
 * camera stream using `getUserMedia` + AR.js Hiro pattern recognition
 * (`./assets/ar/patt.hiro` + `./assets/ar/camera_para.dat`), supporting both
 * laptop webcams and mobile front/rear cameras.
 */

export class MarkerArManager {
  /**
   * @param {object} options
   * @param {HTMLVideoElement} options.videoEl
   * @param {HTMLElement} options.cameraStageEl
   * @param {THREE.WebGLRenderer} options.renderer
   * @param {THREE.Scene} options.scene
   * @param {THREE.PerspectiveCamera} options.arCamera
   * @param {(status: {active: boolean, markerVisible: boolean, detectedOnce: boolean, facingMode: string, devices: MediaDeviceInfo[], activeDeviceId: string, error: string|null}) => void} options.onStatusChange
   */
  constructor(options) {
    this.videoEl = options.videoEl;
    this.cameraStageEl = options.cameraStageEl;
    this.renderer = options.renderer;
    this.scene = options.scene;
    this.arCamera = options.arCamera;
    this.onStatusChange = options.onStatusChange;

    this.markerRoot = new THREE.Group();
    this.markerRoot.name = 'HiroMarkerRoot';
    this.markerRoot.visible = false;

    this.plantContainer = new THREE.Group();
    // Scale 0.21m pot to ~0.52 marker-widths so pot, leaves, and watering can stay well framed
    this.plantContainer.scale.set(2.5, 2.5, 2.5);
    this.markerRoot.add(this.plantContainer);

    this.arContext = null;
    this.markerControls = null;
    this.stream = null;
    this.active = false;
    this.starting = false;
    this.markerVisible = false;
    this.detectedOnce = false;
    this.facingMode = this._isLikelyMobile() ? 'environment' : 'user';
    this.activeDeviceId = '';
    this.devices = [];
    this.mirrored = false;
    this.lastError = null;
    this.contextReady = false;
  }

  _isLikelyMobile() {
    return /Android|iPhone|iPad|iPod|Mobile/i.test(navigator.userAgent || '');
  }

  getMarkerRoot() {
    return this.markerRoot;
  }

  getPlantContainer() {
    return this.plantContainer;
  }

  isActive() {
    return this.active;
  }

  isMarkerVisible() {
    return this.markerVisible;
  }

  hasDetectedOnce() {
    return this.detectedOnce;
  }

  setMirrored(mirrored) {
    this.mirrored = Boolean(mirrored);
    this.cameraStageEl.classList.toggle('is-mirrored', this.mirrored);
  }

  isMirrored() {
    return this.mirrored;
  }

  /**
   * Requests camera permission via `getUserMedia`, starts `<video>`, enumerates
   * cameras, and initializes AR.js `ArToolkitContext` + `ArMarkerControls`.
   * @param {{facingMode?: string, deviceId?: string}} [opts]
   */
  async start(opts = {}) {
    if (this.starting) {
      return false;
    }
    this.starting = true;
    this.lastError = null;

    if (!window.isSecureContext) {
      this.starting = false;
      this.lastError = 'Camera AR requires HTTPS (or localhost).';
      this._emitStatus();
      return false;
    }

    if (!navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== 'function') {
      this.starting = false;
      this.lastError = 'Camera access (navigator.mediaDevices.getUserMedia) is unavailable in this browser.';
      this._emitStatus();
      return false;
    }

    if (opts.facingMode) {
      this.facingMode = opts.facingMode;
    }
    if (opts.deviceId !== undefined) {
      this.activeDeviceId = opts.deviceId;
    }

    // Stop any previous stream cleanly before acquiring a new camera stream
    this._stopStreamOnly();

    const constraints = this._buildConstraints();
    let mediaStream;
    try {
      mediaStream = await navigator.mediaDevices.getUserMedia(constraints);
    } catch (err) {
      if (err && (err.name === 'OverconstrainedError' || err.name === 'ConstraintNotSatisfiedError')) {
        try {
          mediaStream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
        } catch (fallbackErr) {
          this.starting = false;
          this.lastError = this._formatCameraError(fallbackErr);
          this._emitStatus();
          return false;
        }
      } else {
        this.starting = false;
        this.lastError = this._formatCameraError(err);
        this._emitStatus();
        return false;
      }
    }

    this.stream = mediaStream;
    this.videoEl.srcObject = mediaStream;
    this.videoEl.setAttribute('playsinline', '');
    this.videoEl.muted = true;

    try {
      await this.videoEl.play();
    } catch (_) {
      // Some browsers resolve play once metadata arrives
    }

    await this._waitForVideoMetadata();

    // Update active device ID & enumerate all available cameras now that permission is granted
    const activeTrack = mediaStream.getVideoTracks()[0];
    if (activeTrack) {
      const settings = activeTrack.getSettings ? activeTrack.getSettings() : {};
      if (settings.deviceId) {
        this.activeDeviceId = settings.deviceId;
      }
      if (settings.facingMode) {
        this.facingMode = settings.facingMode;
      }
    }
    await this._refreshDevices();

    await this._initArToolkit();

    this.active = true;
    this.starting = false;
    this.markerVisible = false;
    this.videoEl.hidden = false;
    this.resize();
    this._emitStatus();
    return true;
  }

  stop() {
    this.active = false;
    this.markerVisible = false;
    this._stopStreamOnly();
    this.videoEl.hidden = true;
    this.videoEl.style.width = '';
    this.videoEl.style.height = '';
    this.renderer.domElement.style.width = '';
    this.renderer.domElement.style.height = '';
    this.markerRoot.visible = false;
    this.setMirrored(false);
    this._emitStatus();
  }

  resetTrackingState() {
    this.detectedOnce = false;
    this.markerVisible = false;
    this.markerRoot.visible = false;
    this._emitStatus();
  }

  async toggleFacingMode() {
    if (this.devices.length >= 2) {
      const currentIdx = this.devices.findIndex((d) => d.deviceId === this.activeDeviceId);
      const nextIdx = (currentIdx + 1) % this.devices.length;
      const nextDevice = this.devices[nextIdx];
      return this.start({ deviceId: nextDevice.deviceId });
    }
    const nextFacing = this.facingMode === 'environment' ? 'user' : 'environment';
    return this.start({ facingMode: nextFacing, deviceId: '' });
  }

  async selectDevice(deviceId) {
    return this.start({ deviceId });
  }

  /**
   * Keeps `<video>` and the Three.js `<canvas>` identically sized with the
   * camera's true aspect ratio (cover fit) so marker projection aligns accurately.
   */
  resize() {
    if (!this.active) {
      return;
    }
    const vidW = this.videoEl.videoWidth || 640;
    const vidH = this.videoEl.videoHeight || 480;
    const vw = window.innerWidth;
    const vh = Math.max(1, window.innerHeight);

    const scale = Math.max(vw / vidW, vh / vidH);
    const dispW = Math.round(vidW * scale);
    const dispH = Math.round(vidH * scale);

    this.videoEl.style.width = `${dispW}px`;
    this.videoEl.style.height = `${dispH}px`;

    const canvas = this.renderer.domElement;
    canvas.style.width = `${dispW}px`;
    canvas.style.height = `${dispH}px`;
    this.renderer.setSize(dispW, dispH, false);

    if (this.contextReady && this.arContext) {
      this._syncProjectionMatrix();
    }
  }

  /**
   * Advances ARToolKit pattern tracking for the current video frame.
   */
  update() {
    if (!this.active || !this.contextReady || !this.arContext) {
      return;
    }
    if (this.videoEl.readyState < HTMLMediaElement.HAVE_ENOUGH_DATA) {
      return;
    }

    this.arContext.update(this.videoEl);
    this._syncProjectionMatrix();

    const nowVisible = Boolean(this.markerRoot.visible);
    if (nowVisible !== this.markerVisible) {
      this.markerVisible = nowVisible;
      if (nowVisible) {
        this.detectedOnce = true;
      }
      this._emitStatus();
    }
  }

  _buildConstraints() {
    if (this.activeDeviceId) {
      return {
        video: {
          deviceId: { exact: this.activeDeviceId },
          width: { ideal: 1280 },
          height: { ideal: 720 }
        },
        audio: false
      };
    }
    return {
      video: {
        facingMode: { ideal: this.facingMode },
        width: { ideal: 1280 },
        height: { ideal: 720 }
      },
      audio: false
    };
  }

  _waitForVideoMetadata() {
    if (this.videoEl.videoWidth > 0 && this.videoEl.readyState >= 1) {
      return Promise.resolve();
    }
    return new Promise((resolve) => {
      let settled = false;
      const done = () => {
        if (settled) return;
        settled = true;
        resolve();
      };
      this.videoEl.addEventListener('loadedmetadata', done, { once: true });
      setTimeout(done, 1500);
    });
  }

  async _refreshDevices() {
    if (!navigator.mediaDevices?.enumerateDevices) {
      return;
    }
    try {
      const all = await navigator.mediaDevices.enumerateDevices();
      this.devices = all.filter((d) => d.kind === 'videoinput');
    } catch (_) {
      this.devices = [];
    }
  }

  async _initArToolkit() {
    const vidW = this.videoEl.videoWidth || 640;
    const vidH = this.videoEl.videoHeight || 480;

    // Rebuild ArToolkitContext cleanly when video dimensions change
    this.contextReady = false;
    this.arContext = new ArToolkitContext({
      cameraParametersUrl: './assets/ar/camera_para.dat',
      detectionMode: 'mono',
      maxDetectionRate: 30,
      canvasWidth: vidW,
      canvasHeight: vidH
    });

    await new Promise((resolve) => {
      this.arContext.init(() => {
        this.contextReady = true;
        this._syncProjectionMatrix();
        resolve();
      });
    });

    if (this.markerControls) {
      try {
        this.markerControls.dispose?.();
      } catch (_) {}
    }

    this.markerControls = new ArMarkerControls(this.arContext, this.markerRoot, {
      type: 'pattern',
      patternUrl: './assets/ar/patt.hiro',
      changeMatrixMode: 'modelViewMatrix',
      smooth: true,
      smoothCount: 5,
      smoothTolerance: 0.01,
      smoothThreshold: 2
    });
  }

  _syncProjectionMatrix() {
    if (!this.arContext) return;
    const proj = this.arContext.getProjectionMatrix();
    if (proj) {
      this.arCamera.projectionMatrix.copy(proj);
      this.arCamera.projectionMatrixInverse.copy(proj).invert();
    }
  }

  _stopStreamOnly() {
    if (this.stream) {
      for (const track of this.stream.getTracks()) {
        track.stop();
      }
      this.stream = null;
    }
    if (this.videoEl.srcObject) {
      this.videoEl.srcObject = null;
    }
  }

  _formatCameraError(err) {
    if (!err) {
      return 'Unable to access the camera.';
    }
    const name = err.name || '';
    if (name === 'NotAllowedError' || name === 'PermissionDeniedError') {
      return 'Camera permission was denied. Allow camera access in your browser settings and click Retry Camera.';
    }
    if (name === 'NotFoundError' || name === 'DevicesNotFoundError') {
      return 'No camera hardware was detected on this device. You can connect a webcam or switch to 3D Studio Preview.';
    }
    if (name === 'NotReadableError' || name === 'TrackStartError') {
      return 'Camera is currently busy in another app or tab. Close the other camera stream and click Retry Camera.';
    }
    return `Camera initialization failed (${err.message || name}).`;
  }

  _emitStatus() {
    this.onStatusChange({
      active: this.active,
      markerVisible: this.markerVisible,
      detectedOnce: this.detectedOnce,
      facingMode: this.facingMode,
      devices: this.devices,
      activeDeviceId: this.activeDeviceId,
      mirrored: this.mirrored,
      error: this.lastError
    });
  }
}
