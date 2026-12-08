package com.gerseed.ar.logic;

/**
 * Pure Java domain manager defining the germination timeline, organ growth curves,
 * and rules for mapping elapsed germination time to {@link GrowthStage}.
 */
public class GrowthStageManager {

    public static final float ROOT_START_SEC = 0.0f;
    public static final float ROOT_END_SEC = 2.8f;

    public static final float STEM_START_SEC = 1.8f;
    public static final float STEM_END_SEC = 5.4f;

    public static final float LEAF_START_SEC = 4.5f;
    public static final float LEAF_END_SEC = 8.0f;

    public static final float TOTAL_DURATION_SEC = 8.0f;

    /** Returns the configured total duration of a full germination cycle in seconds. */
    public float getTotalDurationSeconds() {
        return TOTAL_DURATION_SEC;
    }

    /** Clamps elapsed time to the valid simulation window [0, TOTAL_DURATION_SEC]. */
    public float clampElapsedSeconds(float elapsedSeconds) {
        return Math.max(0.0f, Math.min(TOTAL_DURATION_SEC, elapsedSeconds));
    }

    /** Computes normalized overall germination progress in [0.0..1.0]. */
    public float computeOverallProgress(float elapsedSeconds) {
        return clampElapsedSeconds(elapsedSeconds) / TOTAL_DURATION_SEC;
    }

    /** Computes eased root growth progress in [0.0..1.0]. */
    public float computeRootProgress(float elapsedSeconds) {
        return smoothRange(elapsedSeconds, ROOT_START_SEC, ROOT_END_SEC);
    }

    /** Computes eased stem growth progress in [0.0..1.0]. */
    public float computeStemProgress(float elapsedSeconds) {
        return smoothRange(elapsedSeconds, STEM_START_SEC, STEM_END_SEC);
    }

    /** Computes eased leaf unfolding progress in [0.0..1.0]. */
    public float computeLeafProgress(float elapsedSeconds) {
        return smoothRange(elapsedSeconds, LEAF_START_SEC, LEAF_END_SEC);
    }

    /**
     * Resolves the current {@link GrowthStage} from elapsed time and organ progress.
     */
    public GrowthStage resolveStage(
            float elapsedSeconds,
            float rootProgress,
            float stemProgress,
            float leafProgress) {
        if (elapsedSeconds <= 0.0f) {
            return GrowthStage.SEED;
        }
        if (leafProgress >= 0.15f) {
            return GrowthStage.LEAF_DEVELOPMENT;
        }
        if (stemProgress >= 0.70f) {
            return GrowthStage.SMALL_PLANT;
        }
        if (stemProgress > 0.02f) {
            return GrowthStage.SHOOT_EMERGENCE;
        }
        if (rootProgress > 0.02f) {
            return GrowthStage.ROOT_DEVELOPMENT;
        }
        return GrowthStage.SEED;
    }

    /** Evaluates a smooth Hermite interpolation curve over [startSec, endSec]. */
    private static float smoothRange(float timeSec, float startSec, float endSec) {
        if (timeSec <= startSec) {
            return 0.0f;
        }
        if (timeSec >= endSec) {
            return 1.0f;
        }
        float t = (timeSec - startSec) / (endSec - startSec);
        return t * t * (3.0f - 2.0f * t);
    }
}

