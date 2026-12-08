package com.gerseed.ar.logic;

import com.gerseed.ar.logic.PlantState.LifecycleStatus;

/**
 * Pure Java application service coordinating seed placement, germination lifecycle
 * (start, pause, resume, restart), elapsed-time tracking, and growth-stage state.
 * Shared directly by both the Android AR app and the JavaFX desktop dashboard.
 */
public class PlantGrowthService {

    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private final GrowthStageManager stageManager;

    private boolean seedPlaced = false;
    private LifecycleStatus lifecycleStatus = LifecycleStatus.IDLE;
    private long accumulatedNanos = 0L;
    private long lastResumeNanos = 0L;
    private PlantState cachedState;

    public PlantGrowthService() {
        this(new GrowthStageManager());
    }

    public PlantGrowthService(GrowthStageManager stageManager) {
        this.stageManager = stageManager;
        this.cachedState = buildState(0.0f);
    }

    /** Updates whether a seed has been placed on a surface (required before starting). */
    public synchronized void setSeedPlaced(boolean placed) {
        if (this.seedPlaced == placed) {
            return;
        }
        this.seedPlaced = placed;
        if (!placed) {
            resetInternal();
        } else {
            cachedState = buildState(getCurrentElapsedSecondsLocked(System.nanoTime()));
        }
    }

    /** Starts germination from 0s if a seed is placed and the simulation is idle. */
    public synchronized boolean startGermination() {
        if (!seedPlaced || lifecycleStatus != LifecycleStatus.IDLE) {
            return false;
        }
        accumulatedNanos = 0L;
        lastResumeNanos = System.nanoTime();
        lifecycleStatus = LifecycleStatus.RUNNING;
        cachedState = buildState(0.0f);
        return true;
    }

    /** Pauses active germination while preserving exact elapsed progress. */
    public synchronized boolean pauseGermination() {
        if (lifecycleStatus != LifecycleStatus.RUNNING) {
            return false;
        }
        long nowNanos = System.nanoTime();
        accumulatedNanos += Math.max(0L, nowNanos - lastResumeNanos);
        lifecycleStatus = LifecycleStatus.PAUSED;
        float elapsedSec = stageManager.clampElapsedSeconds((float) (accumulatedNanos / NANOS_PER_SECOND));
        cachedState = buildState(elapsedSec);
        return true;
    }

    /** Resumes germination from the paused timestamp. */
    public synchronized boolean resumeGermination() {
        if (!seedPlaced || lifecycleStatus != LifecycleStatus.PAUSED) {
            return false;
        }
        lastResumeNanos = System.nanoTime();
        lifecycleStatus = LifecycleStatus.RUNNING;
        float elapsedSec = stageManager.clampElapsedSeconds((float) (accumulatedNanos / NANOS_PER_SECOND));
        cachedState = buildState(elapsedSec);
        return true;
    }

    /** Resets germination back to the dormant Seed stage while keeping seed placement intact. */
    public synchronized void restartGermination() {
        resetInternal();
    }

    /** Advances elapsed time when RUNNING and refreshes the immutable {@link PlantState}. */
    public synchronized PlantState update() {
        long nowNanos = System.nanoTime();
        if (lifecycleStatus == LifecycleStatus.RUNNING) {
            float elapsedSec = getCurrentElapsedSecondsLocked(nowNanos);
            if (elapsedSec >= stageManager.getTotalDurationSeconds()) {
                elapsedSec = stageManager.getTotalDurationSeconds();
                accumulatedNanos = (long) (elapsedSec * NANOS_PER_SECOND);
                lifecycleStatus = LifecycleStatus.COMPLETED;
            }
            cachedState = buildState(elapsedSec);
        }
        return cachedState;
    }

    /** Returns the latest immutable {@link PlantState} snapshot. */
    public synchronized PlantState getState() {
        return cachedState;
    }

    private void resetInternal() {
        lifecycleStatus = LifecycleStatus.IDLE;
        accumulatedNanos = 0L;
        lastResumeNanos = 0L;
        cachedState = buildState(0.0f);
    }

    private float getCurrentElapsedSecondsLocked(long nowNanos) {
        long totalNanos = accumulatedNanos;
        if (lifecycleStatus == LifecycleStatus.RUNNING) {
            totalNanos += Math.max(0L, nowNanos - lastResumeNanos);
        }
        return stageManager.clampElapsedSeconds((float) (totalNanos / NANOS_PER_SECOND));
    }

    private PlantState buildState(float elapsedSeconds) {
        float overall = stageManager.computeOverallProgress(elapsedSeconds);
        float root = stageManager.computeRootProgress(elapsedSeconds);
        float stem = stageManager.computeStemProgress(elapsedSeconds);
        float leaf = stageManager.computeLeafProgress(elapsedSeconds);
        GrowthStage stage = stageManager.resolveStage(elapsedSeconds, root, stem, leaf);

        return new PlantState(
                seedPlaced,
                lifecycleStatus,
                stage,
                elapsedSeconds,
                stageManager.getTotalDurationSeconds(),
                overall,
                root,
                stem,
                leaf
        );
    }
}

