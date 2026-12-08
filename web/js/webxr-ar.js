/**
 * WebXR Augmented Reality Session Manager (`webxr-ar.js`)
 * ---------------------------------------------------------------------------
 * Why JavaScript is required here:
 * The browser WebXR Device API (`navigator.xr`, `XRSession`, `XRHitTestSource`,
 * `XRReferenceSpace`) is a JavaScript-only browser API with no native Java
 * equivalent in browsers.
 *
 * This module performs honest capability detection for `immersive-ar` and
 * manages real surface-tracked WebXR hit-testing, DOM overlay interaction
 * guards (`beforexrselect`), and 3D anchor placement. It never misrepresents
 * plain camera feeds or 3D fallback previews as surface-tracked AR.
 */

export class WebXrArManager {
  /**
   * @param {object} options
   * @param {import('three').WebGLRenderer} options.renderer
   * @param {HTMLElement} options.overlayRoot
   * @param {import('three').Group} options.reticleGroup
   * @param {import('three').Group} options.anchorGroup
   * @param {(placedPose: object) => void} options.onPlaceAnchor
   * @param {() => void} options.onSessionStart
   * @param {() => void} options.onSessionEnd
   */
  constructor(options) {
    this.renderer = options.renderer;
    this.overlayRoot = options.overlayRoot;
    this.reticleGroup = options.reticleGroup;
    this.anchorGroup = options.anchorGroup;
    this.onPlaceAnchor = options.onPlaceAnchor;
    this.onSessionStart = options.onSessionStart;
    this.onSessionEnd = options.onSessionEnd;

    this.session = null;
    this.hitTestSource = null;
    this.hitTestSourceRequested = false;
    this.lastHitMatrix = null;
    this.surfaceDetected = false;
    this.arSupported = false;
    this.supportReason = '';

    this._onBeforeXrSelect = (ev) => {
      if (ev.target && ev.target.closest && ev.target.closest('button, .hud-card, .placement-callout')) {
        ev.preventDefault();
      }
    };
  }

  /**
   * Checks whether true surface-tracked WebXR `immersive-ar` is supported.
   * @returns {Promise<{supported: boolean, reason: string}>}
   */
  async checkSupport() {
    if (!window.isSecureContext) {
      this.arSupported = false;
      this.supportReason = 'WebXR AR requires HTTPS (or localhost). Running Interactive 3D Fallback.';
      return { supported: false, reason: this.supportReason };
    }
    if (!('xr' in navigator) || typeof navigator.xr?.isSessionSupported !== 'function') {
      this.arSupported = false;
      this.supportReason =
        'WebXR is not available in this browser. Running Interactive 3D Fallback.';
      return { supported: false, reason: this.supportReason };
    }
    try {
      const supported = await navigator.xr.isSessionSupported('immersive-ar');
      this.arSupported = Boolean(supported);
      this.supportReason = supported
        ? 'WebXR immersive-ar with surface hit-testing is supported on this device.'
        : 'This device/browser does not support WebXR immersive-ar. Running Interactive 3D Fallback.';
      return { supported: this.arSupported, reason: this.supportReason };
    } catch (err) {
      this.arSupported = false;
      this.supportReason = `WebXR check unavailable (${err.message}). Running Interactive 3D Fallback.`;
      return { supported: false, reason: this.supportReason };
    }
  }

  isActive() {
    return this.session !== null;
  }

  isSurfaceDetected() {
    return this.surfaceDetected;
  }

  async startSession() {
    if (this.session) {
      return;
    }
    if (!navigator.xr) {
      throw new Error('navigator.xr is unavailable.');
    }

    const sessionInit = {
      requiredFeatures: ['hit-test'],
      optionalFeatures: ['dom-overlay', 'local-floor'],
      domOverlay: { root: this.overlayRoot }
    };

    const session = await navigator.xr.requestSession('immersive-ar', sessionInit);
    this.session = session;
    this.hitTestSourceRequested = false;
    this.hitTestSource = null;
    this.lastHitMatrix = null;
    this.surfaceDetected = false;

    this.overlayRoot.addEventListener('beforexrselect', this._onBeforeXrSelect);
    session.addEventListener('select', () => this._handleSelect());
    session.addEventListener('end', () => this._handleSessionEnd());

    this.renderer.xr.setReferenceSpaceType('local');
    await this.renderer.xr.setSession(session);
    this.onSessionStart();
  }

  async endSession() {
    if (this.session) {
      await this.session.end();
    }
  }

  /**
   * Updates WebXR hit-test reticle tracking on each XR frame.
   * @param {XRFrame} frame
   */
  updateFrame(frame) {
    if (!this.session || !frame) {
      return;
    }

    if (!this.hitTestSourceRequested) {
      this.hitTestSourceRequested = true;
      this.session.requestReferenceSpace('viewer').then((viewerSpace) => {
        if (!this.session) return;
        this.session.requestHitTestSource({ space: viewerSpace }).then((source) => {
          this.hitTestSource = source;
        }).catch(() => {
          this.hitTestSource = null;
        });
      }).catch(() => {
        this.hitTestSourceRequested = false;
      });
    }

    const referenceSpace = this.renderer.xr.getReferenceSpace();
    if (this.hitTestSource && referenceSpace) {
      const results = frame.getHitTestResults(this.hitTestSource);
      if (results.length > 0) {
        const hit = results[0];
        const pose = hit.getPose(referenceSpace);
        if (pose) {
          this.surfaceDetected = true;
          this.lastHitMatrix = pose.transform.matrix;
          this.reticleGroup.matrixAutoUpdate = false;
          this.reticleGroup.matrix.fromArray(pose.transform.matrix);
          this.reticleGroup.matrixWorldNeedsUpdate = true;
          return;
        }
      }
    }

    this.surfaceDetected = false;
    this.lastHitMatrix = null;
  }

  _handleSelect() {
    if (!this.lastHitMatrix) {
      return;
    }
    this.anchorGroup.position.setFromMatrixPosition(
      this.reticleGroup.matrix
    );
    this.anchorGroup.rotation.set(0, 0, 0);
    this.anchorGroup.updateMatrixWorld(true);
    this.onPlaceAnchor({ matrix: this.lastHitMatrix });
  }

  _handleSessionEnd() {
    this.overlayRoot.removeEventListener('beforexrselect', this._onBeforeXrSelect);
    if (this.hitTestSource) {
      try {
        this.hitTestSource.cancel();
      } catch (_) {
        // Ignore cleanup errors on already closed session
      }
    }
    this.hitTestSource = null;
    this.hitTestSourceRequested = false;
    this.lastHitMatrix = null;
    this.surfaceDetected = false;
    this.session = null;
    this.reticleGroup.matrixAutoUpdate = true;
    this.onSessionEnd();
  }
}
