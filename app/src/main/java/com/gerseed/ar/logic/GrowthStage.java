package com.gerseed.ar.logic;

/**
 * Defines the five biological germination stages tracked across both
 * the GerSeed Android AR app and the GerSeedFXDashboard desktop app.
 */
public enum GrowthStage {
    SEED(
            "Seed",
            "Dormant seed resting on the surface, ready to germinate.",
            0.00f
    ),
    ROOT_DEVELOPMENT(
            "Root Development",
            "Primary taproot and lateral rootlets grow downward to anchor the seed.",
            0.05f
    ),
    SHOOT_EMERGENCE(
            "Shoot Emergence",
            "Green shoot arches upward through the soil toward light.",
            0.25f
    ),
    SMALL_PLANT(
            "Small Plant",
            "Young stem rises and stabilizes as a small developing plant.",
            0.55f
    ),
    LEAF_DEVELOPMENT(
            "Leaf Development",
            "Two true leaves unfold outward to begin photosynthesis.",
            0.70f
    );

    private final String displayName;
    private final String description;
    private final float progressThreshold;

    GrowthStage(String displayName, String description, float progressThreshold) {
        this.displayName = displayName;
        this.description = description;
        this.progressThreshold = progressThreshold;
    }

    /** Returns the user-facing stage title. */
    public String getDisplayName() {
        return displayName;
    }

    /** Returns a short botanical description of this growth stage. */
    public String getDescription() {
        return description;
    }

    /** Returns the normalized overall progress [0.0..1.0] at which this stage begins. */
    public float getProgressThreshold() {
        return progressThreshold;
    }

    /** Returns the next sequential stage, remaining at LEAF_DEVELOPMENT at the end. */
    public GrowthStage next() {
        GrowthStage[] all = values();
        int nextIndex = Math.min(ordinal() + 1, all.length - 1);
        return all[nextIndex];
    }
}

