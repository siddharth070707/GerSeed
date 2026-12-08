package com.gerseed.ar.logic;

/**
 * Pure Java visual soil-moisture state manager shared by Android AR and JavaFX.
 * Tracks three visual states (DRY, MOIST, WATERED) with bounded accumulation.
 * Note: This is a visual simulation, not a physical moisture sensor or growth modifier.
 */
public class SoilMoistureManager {

    /** Visual soil moisture categories. */
    public enum MoistureState {
        DRY("Dry"),
        MOIST("Moist"),
        WATERED("Watered");

        private final String displayName;

        MoistureState(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    private static final float MOIST_THRESHOLD = 0.25f;
    private static final float WATERED_THRESHOLD = 0.72f;

    private float moistureLevel = 0.0f;
    private MoistureState state = MoistureState.DRY;

    /** Adds visual moisture in [0.0..1.0], capped to prevent unlimited accumulation. */
    public synchronized void applyWater(float amount) {
        if (amount <= 0.0f) {
            return;
        }
        moistureLevel = Math.min(1.0f, moistureLevel + amount);
        updateState();
    }

    /** Resets soil moisture back to the initial DRY state. */
    public synchronized void reset() {
        moistureLevel = 0.0f;
        state = MoistureState.DRY;
    }

    public synchronized float getMoistureLevel() {
        return moistureLevel;
    }

    public synchronized MoistureState getState() {
        return state;
    }

    private void updateState() {
        if (moistureLevel >= WATERED_THRESHOLD) {
            state = MoistureState.WATERED;
        } else if (moistureLevel >= MOIST_THRESHOLD) {
            state = MoistureState.MOIST;
        } else {
            state = MoistureState.DRY;
        }
    }
}

