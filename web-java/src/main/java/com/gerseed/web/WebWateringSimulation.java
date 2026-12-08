package com.gerseed.web;

import com.gerseed.ar.logic.SoilMoistureManager;

/**
 * Pure Java watering simulation for the browser WebAR / 3D runtime.
 * Faithfully reproduces {@code com.gerseed.ar.render.WateringAnimator} constants,
 * nozzle kinematics, droplet ballistics, soil splash ripples, and moisture updates
 * without any Android OpenGL dependencies.
 */
public class WebWateringSimulation {

    public static final int DROPLET_COUNT = 38;
    public static final int SPRAY_COUNT = 24;
    public static final int SPLASH_COUNT = 12;

    public static final float SOIL_SURFACE_Y = 0.108f;
    public static final float SOIL_RADIUS = 0.083f;

    public static final float REST_X = 0.235f;
    public static final float REST_Y = 0.000f;
    public static final float REST_Z = 0.020f;

    public static final float POUR_X = 0.175f;
    public static final float POUR_Y = 0.215f;
    public static final float POUR_Z = 0.015f;
    public static final float MAX_TILT_DEG = 40.0f;

    private static final float NOZZLE_LOCAL_X = -0.125f;
    private static final float NOZZLE_LOCAL_Y = 0.105f;
    private static final float NOZZLE_LOCAL_Z = 0.0f;

    private static final float MOVE_IN_END_SEC = 1.00f;
    private static final float TILT_START_SEC = 0.65f;
    private static final float TILT_END_SEC = 1.15f;
    private static final float POUR_START_SEC = 1.05f;
    private static final float POUR_END_SEC = 3.85f;
    private static final float UNTILT_END_SEC = 4.35f;
    private static final float RETURN_START_SEC = 4.10f;
    private static final float RETURN_END_SEC = 5.10f;
    private static final float FADE_OUT_START_SEC = 5.45f;
    private static final float TOTAL_DURATION_SEC = 5.80f;

    private static final float SPLASH_LIFETIME_SEC = 0.36f;
    private static final float SPRAY_LIFETIME_SEC = 0.22f;
    private static final float GRAVITY_MPS2 = 2.65f;
    private static final float MAX_POT_WATER_RADIUS = 0.064f;

    private final SoilMoistureManager moistureManager;

    private final float[] dropX = new float[DROPLET_COUNT];
    private final float[] dropY = new float[DROPLET_COUNT];
    private final float[] dropZ = new float[DROPLET_COUNT];
    private final float[] dropVx = new float[DROPLET_COUNT];
    private final float[] dropVy = new float[DROPLET_COUNT];
    private final float[] dropVz = new float[DROPLET_COUNT];
    private final float[] dropScale = new float[DROPLET_COUNT];
    private final boolean[] dropActive = new boolean[DROPLET_COUNT];

    private final float[] sprayX = new float[SPRAY_COUNT];
    private final float[] sprayY = new float[SPRAY_COUNT];
    private final float[] sprayZ = new float[SPRAY_COUNT];
    private final float[] sprayVx = new float[SPRAY_COUNT];
    private final float[] sprayVy = new float[SPRAY_COUNT];
    private final float[] sprayVz = new float[SPRAY_COUNT];
    private final float[] sprayAge = new float[SPRAY_COUNT];
    private final boolean[] sprayActive = new boolean[SPRAY_COUNT];

    private final float[] splashX = new float[SPLASH_COUNT];
    private final float[] splashY = new float[SPLASH_COUNT];
    private final float[] splashZ = new float[SPLASH_COUNT];
    private final float[] splashAge = new float[SPLASH_COUNT];
    private final boolean[] splashActive = new boolean[SPLASH_COUNT];

    private float nozzleX;
    private float nozzleY;
    private float nozzleZ;

    private boolean animating = false;
    private boolean pouring = false;
    private boolean wateringComplete = false;
    private float elapsedSec = 0.0f;

    private float canX = REST_X;
    private float canY = REST_Y;
    private float canZ = REST_Z;
    private float canTiltDeg = 0.0f;
    private float canAlpha = 0.0f;

    private float nextSpawnCooldown = 0.0f;
    private int spawnCursor = 0;
    private int splashCursor = 0;
    private int sprayCursor = 0;
    private int seedCounter = 17;

    public WebWateringSimulation(SoilMoistureManager moistureManager) {
        this.moistureManager = moistureManager;
        updateCanPoseAndNozzle();
    }

    /** Evaluates the naturally mounded soil surface height at (x, z), matching SoilRenderer. */
    public static float evaluateSoilHeight(float x, float z, float rNorm) {
        float mound = 0.0052f * (1.0f - rNorm * rNorm);
        float edgeDrop = -0.0018f * rNorm * rNorm * rNorm;
        float bump = 0.0026f * (float) Math.sin(x * 82.0 + 0.5) * (float) Math.cos(z * 88.0)
                + 0.0014f * (float) Math.sin(x * 165.0 - z * 145.0);
        return SOIL_SURFACE_Y + mound + edgeDrop + bump * (1.0f - 0.50f * rNorm);
    }

    /** Starts the watering animation if not already active. */
    public boolean startWatering() {
        if (animating) {
            return false;
        }
        animating = true;
        pouring = false;
        wateringComplete = false;
        elapsedSec = 0.0f;
        canX = REST_X;
        canY = REST_Y;
        canZ = REST_Z;
        canTiltDeg = 0.0f;
        canAlpha = 0.0f;
        nextSpawnCooldown = 0.0f;
        updateCanPoseAndNozzle();
        return true;
    }

    /** Stops watering and resets moisture, can pose, droplets, spray, and splashes. */
    public void reset() {
        animating = false;
        pouring = false;
        wateringComplete = false;
        elapsedSec = 0.0f;
        canX = REST_X;
        canY = REST_Y;
        canZ = REST_Z;
        canTiltDeg = 0.0f;
        canAlpha = 0.0f;
        moistureManager.reset();

        for (int i = 0; i < DROPLET_COUNT; i++) {
            dropActive[i] = false;
        }
        for (int s = 0; s < SPRAY_COUNT; s++) {
            sprayActive[s] = false;
        }
        for (int k = 0; k < SPLASH_COUNT; k++) {
            splashActive[k] = false;
        }
        updateCanPoseAndNozzle();
    }

    /** Advances watering animation and particle physics by deltaSeconds. */
    public void update(float deltaSeconds) {
        if (deltaSeconds <= 0.0f) {
            return;
        }
        float dt = Math.min(deltaSeconds, 0.05f);

        if (animating) {
            elapsedSec += dt;
            if (elapsedSec >= TOTAL_DURATION_SEC) {
                elapsedSec = TOTAL_DURATION_SEC;
                animating = false;
                pouring = false;
                canAlpha = 0.0f;
            } else {
                updateCanMotion(dt);
                updateCanPoseAndNozzle();
            }
        }

        if (pouring) {
            nextSpawnCooldown -= dt;
            while (nextSpawnCooldown <= 0.0f) {
                spawnDropletFromNozzle(spawnCursor);
                spawnCursor = (spawnCursor + 1) % DROPLET_COUNT;
                nextSpawnCooldown += 0.022f;
            }
        }

        updateDroplets(dt);
        updateSpray(dt);
        updateSplashes(dt);
    }

    private void updateCanMotion(float dt) {
        if (elapsedSec < 0.35f) {
            canAlpha = smoothstep(0.0f, 0.35f, elapsedSec);
        } else if (elapsedSec >= FADE_OUT_START_SEC) {
            canAlpha = 1.0f - smoothstep(FADE_OUT_START_SEC, TOTAL_DURATION_SEC, elapsedSec);
        } else {
            canAlpha = 1.0f;
        }

        if (elapsedSec <= MOVE_IN_END_SEC) {
            float t = smoothstep(0.0f, MOVE_IN_END_SEC, elapsedSec);
            canX = lerp(REST_X, POUR_X, t);
            canY = lerp(REST_Y, POUR_Y, t);
            canZ = lerp(REST_Z, POUR_Z, t);
        } else if (elapsedSec < RETURN_START_SEC) {
            canX = POUR_X;
            canY = POUR_Y;
            canZ = POUR_Z;
        } else {
            float t = smoothstep(RETURN_START_SEC, RETURN_END_SEC, elapsedSec);
            canX = lerp(POUR_X, REST_X, t);
            canY = lerp(POUR_Y, REST_Y, t);
            canZ = lerp(POUR_Z, REST_Z, t);
        }

        if (elapsedSec < TILT_START_SEC) {
            canTiltDeg = 0.0f;
        } else if (elapsedSec <= TILT_END_SEC) {
            canTiltDeg = MAX_TILT_DEG * smoothstep(TILT_START_SEC, TILT_END_SEC, elapsedSec);
        } else if (elapsedSec < POUR_END_SEC) {
            canTiltDeg = MAX_TILT_DEG;
        } else if (elapsedSec <= UNTILT_END_SEC) {
            canTiltDeg = MAX_TILT_DEG * (1.0f - smoothstep(POUR_END_SEC, UNTILT_END_SEC, elapsedSec));
        } else {
            canTiltDeg = 0.0f;
        }

        pouring = (elapsedSec >= POUR_START_SEC && elapsedSec <= POUR_END_SEC);
        if (pouring) {
            moistureManager.applyWater(dt * 0.22f);
        }
        if (elapsedSec >= RETURN_END_SEC) {
            wateringComplete = true;
        }
    }

    private void updateCanPoseAndNozzle() {
        double rad = Math.toRadians(canTiltDeg);
        float cosR = (float) Math.cos(rad);
        float sinR = (float) Math.sin(rad);
        nozzleX = canX + (NOZZLE_LOCAL_X * cosR - NOZZLE_LOCAL_Y * sinR);
        nozzleY = canY + (NOZZLE_LOCAL_X * sinR + NOZZLE_LOCAL_Y * cosR);
        nozzleZ = canZ + NOZZLE_LOCAL_Z;
    }

    private void updateDroplets(float dt) {
        for (int i = 0; i < DROPLET_COUNT; i++) {
            if (!dropActive[i]) {
                continue;
            }
            dropVy[i] -= GRAVITY_MPS2 * dt;
            dropX[i] += dropVx[i] * dt;
            dropY[i] += dropVy[i] * dt;
            dropZ[i] += dropVz[i] * dt;

            float radial = (float) Math.hypot(dropX[i], dropZ[i]);
            if (radial > MAX_POT_WATER_RADIUS) {
                float scale = MAX_POT_WATER_RADIUS / radial;
                dropX[i] *= scale;
                dropZ[i] *= scale;
                dropVx[i] *= -0.25f;
                dropVz[i] *= -0.25f;
            }

            float clampedR = Math.min(1.0f, radial / SOIL_RADIUS);
            float soilY = evaluateSoilHeight(dropX[i], dropZ[i], clampedR);
            if (dropY[i] <= soilY + 0.002f) {
                triggerSplash(dropX[i], soilY, dropZ[i]);
                dropActive[i] = false;
            }
        }
    }

    private void updateSpray(float dt) {
        for (int s = 0; s < SPRAY_COUNT; s++) {
            if (!sprayActive[s]) {
                continue;
            }
            sprayAge[s] += dt;
            sprayVy[s] -= GRAVITY_MPS2 * dt;
            sprayX[s] += sprayVx[s] * dt;
            sprayY[s] += sprayVy[s] * dt;
            sprayZ[s] += sprayVz[s] * dt;

            if (sprayAge[s] >= SPRAY_LIFETIME_SEC || sprayY[s] <= SOIL_SURFACE_Y) {
                sprayActive[s] = false;
            }
        }
    }

    private void updateSplashes(float dt) {
        for (int k = 0; k < SPLASH_COUNT; k++) {
            if (!splashActive[k]) {
                continue;
            }
            splashAge[k] += dt;
            if (splashAge[k] >= SPLASH_LIFETIME_SEC) {
                splashActive[k] = false;
            }
        }
    }

    private void spawnDropletFromNozzle(int i) {
        float randA = nextPseudoRandom();
        float randB = nextPseudoRandom();
        float randC = nextPseudoRandom();
        float randD = nextPseudoRandom();

        float angle = randA * (float) (2.0 * Math.PI);
        float roseOffset = randB * 0.011f;

        dropX[i] = nozzleX + (float) Math.cos(angle) * roseOffset * 0.6f;
        dropY[i] = nozzleY - 0.002f;
        dropZ[i] = nozzleZ + (float) Math.sin(angle) * roseOffset;

        dropVx[i] = -0.11f + (randC - 0.5f) * 0.06f;
        dropVy[i] = -0.24f - randD * 0.14f;
        dropVz[i] = (float) Math.sin(angle) * 0.045f + (randB - 0.5f) * 0.03f;
        dropScale[i] = 0.50f + randD * 0.65f;
        dropActive[i] = true;
    }

    private void triggerSplash(float x, float y, float z) {
        splashX[splashCursor] = x;
        splashY[splashCursor] = y + 0.003f;
        splashZ[splashCursor] = z;
        splashAge[splashCursor] = 0.0f;
        splashActive[splashCursor] = true;
        splashCursor = (splashCursor + 1) % SPLASH_COUNT;

        for (int p = 0; p < 2; p++) {
            float angle = nextPseudoRandom() * (float) (2.0 * Math.PI);
            float speed = 0.05f + nextPseudoRandom() * 0.07f;
            sprayX[sprayCursor] = x;
            sprayY[sprayCursor] = y + 0.004f;
            sprayZ[sprayCursor] = z;
            sprayVx[sprayCursor] = (float) Math.cos(angle) * speed;
            sprayVy[sprayCursor] = 0.22f + nextPseudoRandom() * 0.20f;
            sprayVz[sprayCursor] = (float) Math.sin(angle) * speed;
            sprayAge[sprayCursor] = 0.0f;
            sprayActive[sprayCursor] = true;
            sprayCursor = (sprayCursor + 1) % SPRAY_COUNT;
        }
    }

    private float nextPseudoRandom() {
        seedCounter = (seedCounter * 1664525 + 1013904223) & 0x7FFFFFFF;
        return (seedCounter % 10000) / 10000.0f;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (x <= edge0) {
            return 0.0f;
        }
        if (x >= edge1) {
            return 1.0f;
        }
        float t = (x - edge0) / (edge1 - edge0);
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public boolean isWatering() { return animating; }
    public boolean isPouring() { return pouring; }
    public boolean isWateringComplete() { return wateringComplete; }
    public float getElapsedSec() { return elapsedSec; }
    public float getCanX() { return canX; }
    public float getCanY() { return canY; }
    public float getCanZ() { return canZ; }
    public float getCanTiltDeg() { return canTiltDeg; }
    public float getCanAlpha() { return canAlpha; }

    public float getSoilMoisture() { return moistureManager.getMoistureLevel(); }
    public SoilMoistureManager.MoistureState getMoistureState() { return moistureManager.getState(); }

    public boolean isDropletActive(int index) { return dropActive[index]; }
    public float getDropletX(int index) { return dropX[index]; }
    public float getDropletY(int index) { return dropY[index]; }
    public float getDropletZ(int index) { return dropZ[index]; }
    public float getDropletScale(int index) { return dropScale[index]; }
    public float getDropletVerticalStretch(int index) {
        return 1.25f + Math.min(2.1f, Math.max(0.0f, -dropVy[index]) * 1.15f);
    }

    public boolean isSprayActive(int index) { return sprayActive[index]; }
    public float getSprayX(int index) { return sprayX[index]; }
    public float getSprayY(int index) { return sprayY[index]; }
    public float getSprayZ(int index) { return sprayZ[index]; }
    public float getSprayAlpha(int index) {
        return 0.72f * (1.0f - Math.min(1.0f, sprayAge[index] / SPRAY_LIFETIME_SEC));
    }

    public boolean isSplashActive(int index) { return splashActive[index]; }
    public float getSplashX(int index) { return splashX[index]; }
    public float getSplashY(int index) { return splashY[index]; }
    public float getSplashZ(int index) { return splashZ[index]; }
    public float getSplashNormalizedAge(int index) {
        return Math.min(1.0f, splashAge[index] / SPLASH_LIFETIME_SEC);
    }
}
