package com.gerseed.ar.render;

import android.opengl.Matrix;

import com.gerseed.ar.logic.SoilMoistureManager;

/**
 * Coordinates the interactive 3D watering sequence independently of plant germination:
 * animates the 3D watering can moving into position, tilting to pour from its exact
 * sprinkler nozzle, spawning gravity-driven droplets and soil splashes, updating
 * {@link SoilMoistureManager}, and returning smoothly to its resting position.
 */
public class WateringAnimator {

    public static final int DROPLET_COUNT = 38;
    public static final int SPRAY_COUNT = 24;
    public static final int SPLASH_COUNT = 12;

    private static final float REST_X = 0.235f;
    private static final float REST_Y = 0.000f;
    private static final float REST_Z = 0.020f;

    private static final float POUR_X = 0.175f;
    private static final float POUR_Y = 0.215f;
    private static final float POUR_Z = 0.015f;
    private static final float MAX_TILT_DEG = 40.0f;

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
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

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

    private final float[] localCanMatrix = new float[16];
    private final float[] nozzleAnchorPos = new float[4];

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
    private long lastUpdateNanos = 0L;
    private int splashCursor = 0;
    private int sprayCursor = 0;
    private int seedCounter = 17;

    public WateringAnimator(SoilMoistureManager moistureManager) {
        this.moistureManager = moistureManager;
    }

    /** Starts the watering animation if one is not already active (prevents overlap). */
    public synchronized boolean startWatering() {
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
        lastUpdateNanos = System.nanoTime();
        updateCanPoseAndNozzle();
        return true;
    }

    /** Stops watering and resets moisture, watering can, droplets, and splashes. */
    public synchronized void reset() {
        animating = false;
        pouring = false;
        wateringComplete = false;
        elapsedSec = 0.0f;
        canX = REST_X;
        canY = REST_Y;
        canZ = REST_Z;
        canTiltDeg = 0.0f;
        canAlpha = 0.0f;
        lastUpdateNanos = 0L;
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
    }

    /** Advances watering can motion, nozzle droplet spawning, gravity, splashes, and soil moisture. */
    public synchronized void update() {
        long nowNanos = System.nanoTime();
        if (lastUpdateNanos == 0L) {
            lastUpdateNanos = nowNanos;
            return;
        }
        float dt = (float) ((nowNanos - lastUpdateNanos) / NANOS_PER_SECOND);
        lastUpdateNanos = nowNanos;
        if (dt <= 0.0f) {
            return;
        }
        dt = Math.min(dt, 0.05f);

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

        // Spawn fresh droplets smoothly from the nozzle during the pouring window.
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
        Matrix.setIdentityM(localCanMatrix, 0);
        Matrix.translateM(localCanMatrix, 0, canX, canY, canZ);
        Matrix.rotateM(localCanMatrix, 0, canTiltDeg, 0.0f, 0.0f, 1.0f);
        Matrix.multiplyMV(
                nozzleAnchorPos, 0, localCanMatrix, 0, WateringCanRenderer.NOZZLE_LOCAL_POS, 0);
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

            float clampedR = Math.min(1.0f, radial / PotRenderer.SOIL_RADIUS);
            float soilY = SoilRenderer.evaluateSoilHeight(dropX[i], dropZ[i], clampedR);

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

            if (sprayAge[s] >= SPRAY_LIFETIME_SEC || sprayY[s] <= PotRenderer.SOIL_SURFACE_Y) {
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

        // Spawn across the sprinkler rose disc centered at exact nozzleAnchorPos.
        float angle = randA * (float) (2.0 * Math.PI);
        float roseOffset = randB * 0.011f;

        dropX[i] = nozzleAnchorPos[0] + (float) Math.cos(angle) * roseOffset * 0.6f;
        dropY[i] = nozzleAnchorPos[1] - 0.002f;
        dropZ[i] = nozzleAnchorPos[2] + (float) Math.sin(angle) * roseOffset;

        // Pour outward and downward from the tilted sprinkler rose into the pot soil.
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

    /** Multiplies anchorModelMatrix by the watering can's local animated transform. */
    public synchronized void computeWorldCanMatrix(float[] anchorModelMatrix, float[] outMatrix) {
        Matrix.multiplyMM(outMatrix, 0, anchorModelMatrix, 0, localCanMatrix, 0);
    }

    public synchronized boolean isWatering() {
        return animating;
    }

    public synchronized boolean isPouring() {
        return pouring;
    }

    public synchronized boolean isWateringComplete() {
        return wateringComplete;
    }

    public synchronized float getCanAlpha() {
        return canAlpha;
    }

    public synchronized float getCanX() {
        return canX;
    }

    public synchronized float getCanY() {
        return canY;
    }

    public synchronized float getCanZ() {
        return canZ;
    }

    public synchronized float getSoilMoisture() {
        return moistureManager.getMoistureLevel();
    }

    public synchronized SoilMoistureManager.MoistureState getMoistureState() {
        return moistureManager.getState();
    }

    public synchronized boolean isDropletActive(int index) {
        return dropActive[index];
    }

    public synchronized float getDropletX(int index) {
        return dropX[index];
    }

    public synchronized float getDropletY(int index) {
        return dropY[index];
    }

    public synchronized float getDropletZ(int index) {
        return dropZ[index];
    }

    public synchronized float getDropletScale(int index) {
        return dropScale[index];
    }

    public synchronized float getDropletVerticalStretch(int index) {
        return 1.25f + Math.min(2.1f, Math.max(0.0f, -dropVy[index]) * 1.15f);
    }

    public synchronized boolean isSprayActive(int index) {
        return sprayActive[index];
    }

    public synchronized float getSprayX(int index) {
        return sprayX[index];
    }

    public synchronized float getSprayY(int index) {
        return sprayY[index];
    }

    public synchronized float getSprayZ(int index) {
        return sprayZ[index];
    }

    public synchronized float getSprayAlpha(int index) {
        return 0.72f * (1.0f - Math.min(1.0f, sprayAge[index] / SPRAY_LIFETIME_SEC));
    }

    public synchronized boolean isSplashActive(int index) {
        return splashActive[index];
    }

    public synchronized float getSplashX(int index) {
        return splashX[index];
    }

    public synchronized float getSplashY(int index) {
        return splashY[index];
    }

    public synchronized float getSplashZ(int index) {
        return splashZ[index];
    }

    public synchronized float getSplashNormalizedAge(int index) {
        return Math.min(1.0f, splashAge[index] / SPLASH_LIFETIME_SEC);
    }
}
