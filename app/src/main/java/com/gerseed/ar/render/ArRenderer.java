package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;

import com.gerseed.ar.R;
import com.gerseed.ar.ar.ArSessionHelper;
import com.gerseed.ar.logic.GrowthStage;
import com.gerseed.ar.logic.PlantState;
import com.gerseed.ar.logic.PlantState.LifecycleStatus;
import com.gerseed.ar.logic.SoilMoistureManager;
import com.gerseed.ar.logic.SoilMoistureManager.MoistureState;
import com.google.ar.core.Anchor;
import com.google.ar.core.Camera;
import com.google.ar.core.Frame;
import com.google.ar.core.HitResult;
import com.google.ar.core.Plane;
import com.google.ar.core.Session;
import com.google.ar.core.Trackable;
import com.google.ar.core.TrackingState;
import com.google.ar.core.exceptions.CameraNotAvailableException;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Main OpenGL ES 2.0 renderer coordinating ARCore frame updates, plane detection,
 * tap-to-place pot anchoring, plant germination, 3D watering can, and water effects.
 */
public class ArRenderer implements GLSurfaceView.Renderer {

    private static final String TAG = "GerSeedArRenderer";
    private static final float NEAR_CLIP = 0.1f;
    private static final float FAR_CLIP = 100.0f;

    /** Callback used to update the status banner, moisture state, progress, and buttons. */
    public interface UiListener {
        void onUiStateChanged(
                int statusStringResId,
                int wateringStatusResId,
                MoistureState moistureState,
                boolean seedPlaced,
                LifecycleStatus lifecycleStatus,
                int progressPercent,
                boolean wateringActive
        );
    }

    private final ArSessionHelper sessionHelper;
    private final UiListener uiListener;
    private final BackgroundRenderer backgroundRenderer = new BackgroundRenderer();
    private final PlaneRenderer planeRenderer = new PlaneRenderer();
    private final PotRenderer potRenderer = new PotRenderer();
    private final SoilRenderer soilRenderer = new SoilRenderer();
    private final SeedMeshRenderer seedMeshRenderer = new SeedMeshRenderer();
    private final RootRenderer rootRenderer = new RootRenderer();
    private final StemRenderer stemRenderer = new StemRenderer();
    private final LeafRenderer leafRenderer = new LeafRenderer();
    private final WateringCanRenderer wateringCanRenderer = new WateringCanRenderer();
    private final WaterRenderer waterRenderer = new WaterRenderer();

    private final SoilMoistureManager soilMoistureManager = new SoilMoistureManager();
    private final GerminationAnimator germinationAnimator = new GerminationAnimator();
    private final WateringAnimator wateringAnimator = new WateringAnimator(soilMoistureManager);

    private final ConcurrentLinkedQueue<float[]> queuedTaps = new ConcurrentLinkedQueue<>();
    private final float[] projectionMatrix = new float[16];
    private final float[] viewMatrix = new float[16];
    private final float[] viewProjectionMatrix = new float[16];
    private final float[] anchorModelMatrix = new float[16];
    private final float[] plantModelMatrix = new float[16];
    private final float[] canWorldMatrix = new float[16];
    private final float[] stemTipPos = new float[3];

    private volatile Session session;
    private Anchor seedAnchor;
    private boolean textureAssigned = false;
    private float planeFadeAlpha = 1.0f;
    private long lastFrameNanos = 0L;

    private int lastStatusResId = -1;
    private int lastWateringStatusResId = -1;
    private MoistureState lastMoistureState = null;
    private boolean lastSeedPlaced = false;
    private LifecycleStatus lastLifecycleStatus = null;
    private int lastProgressPercent = -1;
    private boolean lastWateringActive = false;

    public ArRenderer(ArSessionHelper sessionHelper, UiListener uiListener) {
        this.sessionHelper = sessionHelper;
        this.uiListener = uiListener;
    }

    /** Associates the active ARCore Session with this renderer and marks texture/viewport dirty. */
    public void setSession(Session session) {
        this.session = session;
        this.textureAssigned = false;
        sessionHelper.markViewportChanged();
    }

    /** Queues a screen-space tap (x, y) from the UI thread for processing on the GL thread. */
    public void queueTap(float x, float y) {
        queuedTaps.offer(new float[]{x, y});
    }

    public void startGermination() {
        if (seedAnchor != null) {
            germinationAnimator.start();
        }
    }

    public void pauseGermination() {
        germinationAnimator.pause();
    }

    public void resumeGermination() {
        if (seedAnchor != null) {
            germinationAnimator.resume();
        }
    }

    /** Pauses active germination when the Android activity leaves the foreground. */
    public void pauseIfRunning() {
        if (germinationAnimator.isRunning()) {
            germinationAnimator.pause();
        }
    }

    /** Resets both germination and watering/moisture states while keeping the pot anchored. */
    public void restartGermination() {
        germinationAnimator.restart();
        wateringAnimator.reset();
    }

    /** Triggers the 3D watering can & water animation when the pot is placed. */
    public void waterPlant() {
        if (seedAnchor != null) {
            wateringAnimator.startWatering();
        }
    }

    /** Detaches and clears the ARCore anchor and resets animation states. */
    public void clearAnchor() {
        if (seedAnchor != null) {
            seedAnchor.detach();
            seedAnchor = null;
        }
        germinationAnimator.setSeedPlaced(false);
        wateringAnimator.reset();
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.05f, 0.08f, 0.06f, 1.0f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);

        backgroundRenderer.createOnGlThread();
        planeRenderer.createOnGlThread();
        potRenderer.createOnGlThread();
        soilRenderer.createOnGlThread();
        seedMeshRenderer.createOnGlThread();
        rootRenderer.createOnGlThread();
        stemRenderer.createOnGlThread();
        leafRenderer.createOnGlThread();
        wateringCanRenderer.createOnGlThread();
        waterRenderer.createOnGlThread();
        textureAssigned = false;
        lastFrameNanos = 0L;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        sessionHelper.onSurfaceChanged(width, height);
    }

    /** Runs every frame on the GL thread following the strict 11-step AR rendering order. */
    @Override
    public void onDrawFrame(GL10 gl) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);

        Session activeSession = this.session;
        if (activeSession == null) {
            return;
        }

        if (!textureAssigned) {
            activeSession.setCameraTextureName(backgroundRenderer.getTextureId());
            textureAssigned = true;
        }

        sessionHelper.updateSessionDisplayGeometryIfNeeded(activeSession);

        Frame frame;
        try {
            frame = activeSession.update();
        } catch (CameraNotAvailableException e) {
            Log.e(TAG, "Camera not available during AR update", e);
            return;
        }

        // 1. AR camera background
        backgroundRenderer.draw(frame);

        Camera camera = frame.getCamera();
        if (camera.getTrackingState() != TrackingState.TRACKING) {
            PlantState pausedState = germinationAnimator.getPlantState();
            notifyUi(
                    seedAnchor != null
                            ? R.string.status_tracking_paused
                            : R.string.status_searching_surface,
                    resolveWateringStatus(seedAnchor != null),
                    wateringAnimator.getMoistureState(),
                    false,
                    pausedState.getLifecycleStatus(),
                    Math.round(pausedState.getOverallProgress() * 100.0f),
                    false
            );
            return;
        }

        handleTap(frame);
        refreshAnchorFromFrame(frame);
        updatePlaneFadeAlpha();
        PlantState plantState = germinationAnimator.update();
        wateringAnimator.update();

        camera.getProjectionMatrix(projectionMatrix, 0, NEAR_CLIP, FAR_CLIP);
        camera.getViewMatrix(viewMatrix, 0);
        Matrix.multiplyMM(viewProjectionMatrix, 0, projectionMatrix, 0, viewMatrix, 0);

        // 2. AR plane visualization
        Collection<Plane> planes = activeSession.getAllTrackables(Plane.class);
        planeRenderer.drawPlanes(planes, viewProjectionMatrix, planeFadeAlpha);

        renderAnchoredScene(planes, plantState);
    }

    private void updatePlaneFadeAlpha() {
        long nowNanos = System.nanoTime();
        float dt = (lastFrameNanos == 0L)
                ? 0.016f
                : Math.min(0.05f, Math.max(0.0f, (nowNanos - lastFrameNanos) / 1_000_000_000.0f));
        lastFrameNanos = nowNanos;

        boolean anchorStable =
                seedAnchor != null && seedAnchor.getTrackingState() == TrackingState.TRACKING;
        if (anchorStable) {
            planeFadeAlpha = Math.max(0.0f, planeFadeAlpha - dt * 1.1f);
        } else {
            planeFadeAlpha = Math.min(1.0f, planeFadeAlpha + dt * 2.0f);
        }
    }

    private void refreshAnchorFromFrame(Frame frame) {
        if (seedAnchor == null) {
            return;
        }
        for (Anchor updatedAnchor : frame.getUpdatedAnchors()) {
            if (updatedAnchor.equals(seedAnchor)) {
                seedAnchor = updatedAnchor;
                break;
            }
        }
        if (seedAnchor.getTrackingState() == TrackingState.STOPPED) {
            clearAnchor();
        }
    }

    private void handleTap(Frame frame) {
        float[] tap = queuedTaps.poll();
        if (tap == null) {
            return;
        }
        queuedTaps.clear();

        List<HitResult> hitResults = frame.hitTest(tap[0], tap[1]);
        for (HitResult hit : hitResults) {
            Trackable trackable = hit.getTrackable();
            if (trackable instanceof Plane) {
                Plane plane = (Plane) trackable;
                if (PlaneRenderer.isTrackableHorizontalPlane(plane)
                        && plane.isPoseInPolygon(hit.getHitPose())) {
                    if (seedAnchor != null) {
                        seedAnchor.detach();
                    }
                    seedAnchor = hit.createAnchor();
                    germinationAnimator.setSeedPlaced(true);
                    break;
                }
            }
        }
    }

    /**
     * Renders all 3D objects attached to the single ARCore anchor in exact order:
     * 3. Pot -> 4. Soil -> 5. Roots -> 6. Seed -> 7. Stem -> 8. Leaves
     * -> 9. Watering Can -> 10. Water & Splashes -> 11. Shadows.
     */
    private void renderAnchoredScene(Collection<Plane> planes, PlantState plantState) {
        if (seedAnchor != null) {
            TrackingState anchorState = seedAnchor.getTrackingState();
            if (anchorState == TrackingState.TRACKING) {
                seedAnchor.getPose().toMatrix(anchorModelMatrix, 0);

                System.arraycopy(anchorModelMatrix, 0, plantModelMatrix, 0, 16);
                Matrix.translateM(plantModelMatrix, 0, 0.0f, PotRenderer.SOIL_SURFACE_Y + 0.002f, 0.0f);

                // 3. Flower pot
                potRenderer.drawPot(anchorModelMatrix, viewProjectionMatrix);

                // 4. Soil
                soilRenderer.drawSoil(
                        anchorModelMatrix, viewProjectionMatrix, wateringAnimator.getSoilMoisture());

                // 5. Roots
                rootRenderer.drawRoot(
                        plantModelMatrix, viewProjectionMatrix, plantState.getRootProgress());

                // 6. Seed
                seedMeshRenderer.drawSeed(plantModelMatrix, viewProjectionMatrix);

                // 7. Stem
                float stemProgress = plantState.getStemProgress();
                stemRenderer.drawStem(plantModelMatrix, viewProjectionMatrix, stemProgress);

                // 8. Leaves
                float leafProgress = plantState.getLeafProgress();
                if (leafProgress > 0.01f) {
                    stemRenderer.getTipPosition(stemProgress, stemTipPos);
                    leafRenderer.drawLeaves(
                            plantModelMatrix, viewProjectionMatrix, stemTipPos, leafProgress);
                }

                // 9. Watering can
                float canAlpha = wateringAnimator.getCanAlpha();
                if (canAlpha > 0.01f) {
                    wateringAnimator.computeWorldCanMatrix(anchorModelMatrix, canWorldMatrix);
                    wateringCanRenderer.drawCan(canWorldMatrix, viewProjectionMatrix, canAlpha);
                }

                // 10. Water and splash effects
                waterRenderer.drawWater(anchorModelMatrix, viewProjectionMatrix, wateringAnimator);

                // 11. Shadows
                potRenderer.drawShadow(anchorModelMatrix, viewProjectionMatrix);
                seedMeshRenderer.drawShadow(plantModelMatrix, viewProjectionMatrix);
                if (canAlpha > 0.01f) {
                    wateringCanRenderer.drawShadow(
                            anchorModelMatrix,
                            viewProjectionMatrix,
                            wateringAnimator.getCanX(),
                            wateringAnimator.getCanY(),
                            wateringAnimator.getCanZ(),
                            canAlpha
                    );
                }

                notifyUi(
                        resolveStageStatus(plantState),
                        resolveWateringStatus(true),
                        wateringAnimator.getMoistureState(),
                        true,
                        plantState.getLifecycleStatus(),
                        Math.round(plantState.getOverallProgress() * 100.0f),
                        wateringAnimator.isWatering()
                );
            } else if (anchorState == TrackingState.PAUSED) {
                notifyUi(
                        R.string.status_tracking_paused,
                        resolveWateringStatus(true),
                        wateringAnimator.getMoistureState(),
                        false,
                        plantState.getLifecycleStatus(),
                        Math.round(plantState.getOverallProgress() * 100.0f),
                        false
                );
            } else {
                clearAnchor();
                notifyUi(
                        hasTrackedPlane(planes)
                                ? R.string.status_surface_detected
                                : R.string.status_searching_surface,
                        R.string.watering_hint_place,
                        MoistureState.DRY,
                        false,
                        LifecycleStatus.IDLE,
                        0,
                        false
                );
            }
        } else if (hasTrackedPlane(planes)) {
            notifyUi(
                    R.string.status_surface_detected,
                    R.string.watering_hint_place,
                    MoistureState.DRY,
                    false,
                    LifecycleStatus.IDLE,
                    0,
                    false
            );
        } else {
            notifyUi(
                    R.string.status_searching_surface,
                    R.string.watering_hint_place,
                    MoistureState.DRY,
                    false,
                    LifecycleStatus.IDLE,
                    0,
                    false
            );
        }
    }

    private int resolveStageStatus(PlantState state) {
        if (state.isPaused()) {
            return R.string.status_stage_paused;
        }
        if (state.isCompleted()) {
            return R.string.status_stage_complete;
        }
        GrowthStage stage = state.getCurrentStage();
        switch (stage) {
            case ROOT_DEVELOPMENT:
                return R.string.status_stage_root;
            case SHOOT_EMERGENCE:
                return R.string.status_stage_shoot;
            case SMALL_PLANT:
                return R.string.status_stage_small_plant;
            case LEAF_DEVELOPMENT:
                return R.string.status_stage_leaf;
            case SEED:
            default:
                return R.string.status_seed_placed;
        }
    }

    private int resolveWateringStatus(boolean potPlaced) {
        if (!potPlaced) {
            return R.string.watering_hint_place;
        }
        if (wateringAnimator.isWatering()) {
            return R.string.watering_active;
        }
        if (wateringAnimator.isWateringComplete()) {
            return R.string.watering_complete;
        }
        return R.string.watering_ready;
    }

    private boolean hasTrackedPlane(Collection<Plane> planes) {
        for (Plane plane : planes) {
            if (PlaneRenderer.isTrackableHorizontalPlane(plane)) {
                return true;
            }
        }
        return false;
    }

    private void notifyUi(
            int statusResId,
            int wateringResId,
            MoistureState moistureState,
            boolean seedPlaced,
            LifecycleStatus lifecycleStatus,
            int progressPercent,
            boolean wateringActive) {
        if (uiListener == null) {
            return;
        }
        if (statusResId != lastStatusResId
                || wateringResId != lastWateringStatusResId
                || moistureState != lastMoistureState
                || seedPlaced != lastSeedPlaced
                || lifecycleStatus != lastLifecycleStatus
                || progressPercent != lastProgressPercent
                || wateringActive != lastWateringActive) {
            lastStatusResId = statusResId;
            lastWateringStatusResId = wateringResId;
            lastMoistureState = moistureState;
            lastSeedPlaced = seedPlaced;
            lastLifecycleStatus = lifecycleStatus;
            lastProgressPercent = progressPercent;
            lastWateringActive = wateringActive;
            uiListener.onUiStateChanged(
                    statusResId,
                    wateringResId,
                    moistureState,
                    seedPlaced,
                    lifecycleStatus,
                    progressPercent,
                    wateringActive
            );
        }
    }
}
