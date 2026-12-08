package com.gerseed.ar.logic;

/**
 * Immutable snapshot of the plant's current seed placement, lifecycle status,
 * active growth stage, and organ-level germination progress values.
 */
public final class PlantState {

    /** Execution state of the germination simulation. */
    public enum LifecycleStatus {
        IDLE,
        RUNNING,
        PAUSED,
        COMPLETED
    }

    private final boolean seedPlaced;
    private final LifecycleStatus lifecycleStatus;
    private final GrowthStage currentStage;
    private final float elapsedSeconds;
    private final float totalDurationSeconds;
    private final float overallProgress;
    private final float rootProgress;
    private final float stemProgress;
    private final float leafProgress;

    public PlantState(
            boolean seedPlaced,
            LifecycleStatus lifecycleStatus,
            GrowthStage currentStage,
            float elapsedSeconds,
            float totalDurationSeconds,
            float overallProgress,
            float rootProgress,
            float stemProgress,
            float leafProgress) {
        this.seedPlaced = seedPlaced;
        this.lifecycleStatus = lifecycleStatus;
        this.currentStage = currentStage;
        this.elapsedSeconds = elapsedSeconds;
        this.totalDurationSeconds = totalDurationSeconds;
        this.overallProgress = overallProgress;
        this.rootProgress = rootProgress;
        this.stemProgress = stemProgress;
        this.leafProgress = leafProgress;
    }

    public boolean isSeedPlaced() {
        return seedPlaced;
    }

    public LifecycleStatus getLifecycleStatus() {
        return lifecycleStatus;
    }

    public GrowthStage getCurrentStage() {
        return currentStage;
    }

    public float getElapsedSeconds() {
        return elapsedSeconds;
    }

    public float getTotalDurationSeconds() {
        return totalDurationSeconds;
    }

    public float getOverallProgress() {
        return overallProgress;
    }

    public float getRootProgress() {
        return rootProgress;
    }

    public float getStemProgress() {
        return stemProgress;
    }

    public float getLeafProgress() {
        return leafProgress;
    }

    public boolean isRunning() {
        return lifecycleStatus == LifecycleStatus.RUNNING;
    }

    public boolean isPaused() {
        return lifecycleStatus == LifecycleStatus.PAUSED;
    }

    public boolean isCompleted() {
        return lifecycleStatus == LifecycleStatus.COMPLETED;
    }

    public boolean canStart() {
        return seedPlaced && lifecycleStatus == LifecycleStatus.IDLE;
    }

    public boolean canPause() {
        return lifecycleStatus == LifecycleStatus.RUNNING;
    }

    public boolean canResume() {
        return seedPlaced && lifecycleStatus == LifecycleStatus.PAUSED;
    }

    public boolean canRestart() {
        return seedPlaced && lifecycleStatus != LifecycleStatus.IDLE;
    }
}

