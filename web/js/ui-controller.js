/**
 * GerSeed HUD & Accessibility Controller (`ui-controller.js`)
 * ---------------------------------------------------------------------------
 * Why JavaScript is required here:
 * DOM manipulation, ARIA attributes, WebXR DOM Overlay controls, and
 * responsive browser event wiring run in the browser DOM layer.
 *
 * All status rules, growth stage names/descriptions, organ progress values,
 * button enablement predicates (`canStart`, `canPause`, `canResume`, `canRestart`),
 * and soil moisture states come directly from the TeaVM-compiled Java snapshot.
 */

export class UiController {
  constructor(handlers) {
    this.handlers = handlers;

    this.modeBadge = document.getElementById('mode-badge');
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
    this.placementCalloutText = document.getElementById('placement-callout-text');
    this.quickPlaceBtn = document.getElementById('btn-quick-place');
    this.enterArCalloutBtn = document.getElementById('btn-enter-ar');
    this.xrCapabilityNote = document.getElementById('xr-capability-note');

    this.startBtn = document.getElementById('btn-start-germination');
    this.pauseBtn = document.getElementById('btn-pause');
    this.resumeBtn = document.getElementById('btn-resume');
    this.waterBtn = document.getElementById('btn-water-plant');
    this.restartBtn = document.getElementById('btn-restart');
    this.xrToggleBtn = document.getElementById('btn-xr-toggle');
    this.secondaryRow = this.waterBtn.closest('.dock-row--secondary');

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
    this.enterArCalloutBtn.addEventListener('click', () => this.handlers.onToggleAr());
    this.xrToggleBtn.addEventListener('click', () => this.handlers.onToggleAr());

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
  }

  setXrCapability({ supported, reason, active }) {
    if (active) {
      this.modeBadge.className = 'mode-badge mode-badge--ar';
      this.modeBadge.textContent = 'WebXR AR';
      this.modeBadge.title = 'Live surface-tracked WebXR Augmented Reality session';
      this.quickPlaceBtn.hidden = true;
      this.enterArCalloutBtn.hidden = true;
      this.xrToggleBtn.hidden = false;
      this.xrToggleBtn.textContent = 'Exit AR';
      this.secondaryRow.classList.add('has-ar');
      this.xrCapabilityNote.textContent = 'Surface-tracked WebXR AR active.';
      return;
    }

    this.modeBadge.className = 'mode-badge mode-badge--fallback';
    this.modeBadge.textContent = supported ? '3D Studio • AR Ready' : 'Interactive 3D Fallback';
    this.modeBadge.title = reason;
    this.quickPlaceBtn.hidden = false;

    if (supported) {
      this.enterArCalloutBtn.hidden = false;
      this.xrToggleBtn.hidden = false;
      this.xrToggleBtn.textContent = 'Enter AR';
      this.secondaryRow.classList.add('has-ar');
    } else {
      this.enterArCalloutBtn.hidden = true;
      this.xrToggleBtn.hidden = true;
      this.secondaryRow.classList.remove('has-ar');
    }
    this.xrCapabilityNote.textContent = reason;
  }

  syncSnapshot(snapshot, { arActive, arSurfaceDetected }) {
    this._ensureStagesBuilt(snapshot.stages);

    const pct = Math.round(snapshot.overallProgress * 100);
    this.progressPercentText.textContent = `${pct}%`;
    this.progressFill.style.width = `${pct}%`;
    this.progressTrack.setAttribute('aria-valuenow', String(pct));

    // Status message matching Android strings.xml
    if (!snapshot.seedPlaced) {
      if (arActive) {
        this.statusText.textContent = arSurfaceDetected
          ? 'Flat surface detected — tap to place pot'
          : 'Move device slowly over a flat surface';
      } else {
        this.statusText.textContent = 'Tap surface to place pot';
      }
      this.placementCallout.hidden = false;
      this.placementCalloutText.textContent = arActive
        ? arSurfaceDetected
          ? 'Surface detected! Tap the sage reticle to anchor your terracotta pot.'
          : 'Point your camera at a well-lit floor, desk, or tabletop.'
        : 'Click or tap the highlighted surface (or press Place Pot) to begin.';
    } else {
      this.placementCallout.hidden = true;
      if (snapshot.lifecycleStatus === 'PAUSED') {
        this.statusText.textContent = 'Stage: Paused';
      } else if (snapshot.lifecycleStatus === 'COMPLETED') {
        this.statusText.textContent = 'Stage: Leaf Development (Complete)';
      } else {
        this.statusText.textContent = `Stage: ${snapshot.stageName}`;
      }
    }

    // Soil moisture & watering status
    const moistureLabel = snapshot.moistureLabel || 'Dry';
    this.soilMoistureText.textContent = `Soil: ${moistureLabel}`;
    this.soilMoistureText.className = `moisture-badge moisture-badge--${moistureLabel.toLowerCase()}`;

    if (!snapshot.seedPlaced) {
      this.wateringStatusText.textContent = arActive
        ? 'Tap a highlighted surface to place your pot'
        : 'Tap surface to place your pot';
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
