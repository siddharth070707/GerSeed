package com.gerseed.web;

import com.gerseed.ar.logic.GrowthStage;
import com.gerseed.ar.logic.PlantGrowthService;
import com.gerseed.ar.logic.PlantState;
import com.gerseed.ar.logic.SoilMoistureManager;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSProperty;
import org.teavm.jso.typedarrays.Float32Array;
import org.teavm.jso.typedarrays.Uint16Array;

/**
 * TeaVM Java-to-JavaScript bridge exposing GerSeed's pure-Java domain logic
 * ({@link PlantGrowthService}, {@link SoilMoistureManager}, {@link GrowthStage}),
 * {@link WebWateringSimulation}, and {@link WebProceduralMeshes} to the browser WebAR/Three.js UI.
 */
public final class GerSeedWebBridge {

    private static final PlantGrowthService growthService = new PlantGrowthService();
    private static final SoilMoistureManager moistureManager = new SoilMoistureManager();
    private static final WebWateringSimulation wateringSim = new WebWateringSimulation(moistureManager);

    private static float lastBuiltRootProgress = -1.0f;
    private static float lastBuiltStemProgress = -1.0f;

    @JSFunctor
    public interface VoidAction extends JSObject {
        void call();
    }

    @JSFunctor
    public interface BoolAction extends JSObject {
        void call(boolean value);
    }

    @JSFunctor
    public interface BoolReturnAction extends JSObject {
        boolean call();
    }

    @JSFunctor
    public interface TickAction extends JSObject {
        JsSnapshot call(double dtSeconds);
    }

    @JSFunctor
    public interface SnapshotAction extends JSObject {
        JsSnapshot call();
    }

    @JSFunctor
    public interface StaticMeshesAction extends JSObject {
        JsStaticMeshes call();
    }

    @JSFunctor
    public interface DynamicMeshAction extends JSObject {
        JsMesh call(float progress);
    }

    @JSFunctor
    public interface StemTipAction extends JSObject {
        Float32Array call(float progress);
    }

    public interface JsStageInfo extends JSObject {
        @JSProperty void setId(String id);
        @JSProperty void setName(String name);
        @JSProperty void setDescription(String description);
        @JSProperty void setThreshold(float threshold);
        @JSProperty void setOrdinal(int ordinal);
    }

    public interface JsMesh extends JSObject {
        @JSProperty void setPositions(Float32Array positions);
        @JSProperty void setNormals(Float32Array normals);
        @JSProperty void setUvs(Float32Array uvs);
        @JSProperty void setExtra(Float32Array extra);
        @JSProperty void setIndices(Uint16Array indices);
        @JSProperty void setEmpty(boolean empty);
    }

    public interface JsStaticMeshes extends JSObject {
        @JSProperty void setPot(JsMesh pot);
        @JSProperty void setSoil(JsMesh soil);
        @JSProperty void setSeed(JsMesh seed);
        @JSProperty void setLeaf(JsMesh leaf);
        @JSProperty void setWateringCan(JsMesh wateringCan);
        @JSProperty void setDroplet(JsMesh droplet);
        @JSProperty void setSplashRing(JsMesh splashRing);
        @JSProperty void setSoilSurfaceY(float y);
        @JSProperty void setSoilRadius(float r);
    }

    public interface JsSnapshot extends JSObject {
        @JSProperty void setSeedPlaced(boolean seedPlaced);
        @JSProperty void setLifecycleStatus(String status);
        @JSProperty void setStageId(String stageId);
        @JSProperty void setStageName(String stageName);
        @JSProperty void setStageDescription(String stageDescription);
        @JSProperty void setStageOrdinal(int ordinal);
        @JSProperty void setElapsedSeconds(float elapsedSeconds);
        @JSProperty void setTotalDurationSeconds(float totalDurationSeconds);
        @JSProperty void setOverallProgress(float overallProgress);
        @JSProperty void setRootProgress(float rootProgress);
        @JSProperty void setStemProgress(float stemProgress);
        @JSProperty void setLeafProgress(float leafProgress);
        @JSProperty void setCanStart(boolean canStart);
        @JSProperty void setCanPause(boolean canPause);
        @JSProperty void setCanResume(boolean canResume);
        @JSProperty void setCanRestart(boolean canRestart);
        @JSProperty void setSoilMoisture(float soilMoisture);
        @JSProperty void setMoistureLabel(String moistureLabel);
        @JSProperty void setWateringActive(boolean wateringActive);
        @JSProperty void setWateringPouring(boolean pouring);
        @JSProperty void setWateringComplete(boolean complete);
        @JSProperty void setCanX(float canX);
        @JSProperty void setCanY(float canY);
        @JSProperty void setCanZ(float canZ);
        @JSProperty void setCanTiltDeg(float canTiltDeg);
        @JSProperty void setCanAlpha(float canAlpha);
        @JSProperty void setDropletData(Float32Array dropletData);
        @JSProperty void setSprayData(Float32Array sprayData);
        @JSProperty void setSplashData(Float32Array splashData);
        @JSProperty void setStages(JSObject stages);
    }

    public static void main(String[] args) {
        registerApi(
                GerSeedWebBridge::setSeedPlaced,
                () -> growthService.startGermination(),
                () -> growthService.pauseGermination(),
                () -> growthService.resumeGermination(),
                GerSeedWebBridge::restartAll,
                () -> wateringSim.startWatering(),
                GerSeedWebBridge::tick,
                GerSeedWebBridge::buildSnapshot,
                GerSeedWebBridge::buildStaticMeshes,
                GerSeedWebBridge::computeRootMeshIfNeeded,
                GerSeedWebBridge::computeStemMeshIfNeeded,
                GerSeedWebBridge::getStemTip
        );
    }

    private static void setSeedPlaced(boolean placed) {
        growthService.setSeedPlaced(placed);
        if (!placed) {
            wateringSim.reset();
        }
    }

    private static void restartAll() {
        growthService.restartGermination();
        wateringSim.reset();
        lastBuiltRootProgress = -1.0f;
        lastBuiltStemProgress = -1.0f;
    }

    private static JsSnapshot tick(double dtSeconds) {
        growthService.update();
        wateringSim.update((float) dtSeconds);
        return buildSnapshot();
    }

    private static JsSnapshot buildSnapshot() {
        PlantState state = growthService.getState();
        GrowthStage stage = state.getCurrentStage();
        JsSnapshot snap = createObject();

        snap.setSeedPlaced(state.isSeedPlaced());
        snap.setLifecycleStatus(state.getLifecycleStatus().name());
        snap.setStageId(stage.name());
        snap.setStageName(stage.getDisplayName());
        snap.setStageDescription(stage.getDescription());
        snap.setStageOrdinal(stage.ordinal());
        snap.setElapsedSeconds(state.getElapsedSeconds());
        snap.setTotalDurationSeconds(state.getTotalDurationSeconds());
        snap.setOverallProgress(state.getOverallProgress());
        snap.setRootProgress(state.getRootProgress());
        snap.setStemProgress(state.getStemProgress());
        snap.setLeafProgress(state.getLeafProgress());
        snap.setCanStart(state.canStart());
        snap.setCanPause(state.canPause());
        snap.setCanResume(state.canResume());
        snap.setCanRestart(state.canRestart() || wateringSim.getSoilMoisture() > 0.0f);

        snap.setSoilMoisture(wateringSim.getSoilMoisture());
        snap.setMoistureLabel(wateringSim.getMoistureState().getDisplayName());
        snap.setWateringActive(wateringSim.isWatering());
        snap.setWateringPouring(wateringSim.isPouring());
        snap.setWateringComplete(wateringSim.isWateringComplete());
        snap.setCanX(wateringSim.getCanX());
        snap.setCanY(wateringSim.getCanY());
        snap.setCanZ(wateringSim.getCanZ());
        snap.setCanTiltDeg(wateringSim.getCanTiltDeg());
        snap.setCanAlpha(wateringSim.getCanAlpha());

        // Pack active droplets: [x, y, z, scale, stretchY] * count
        int activeDrops = 0;
        for (int i = 0; i < WebWateringSimulation.DROPLET_COUNT; i++) {
            if (wateringSim.isDropletActive(i)) {
                activeDrops++;
            }
        }
        Float32Array dropArr = Float32Array.create(activeDrops * 5);
        int dIdx = 0;
        for (int i = 0; i < WebWateringSimulation.DROPLET_COUNT; i++) {
            if (wateringSim.isDropletActive(i)) {
                dropArr.set(dIdx++, wateringSim.getDropletX(i));
                dropArr.set(dIdx++, wateringSim.getDropletY(i));
                dropArr.set(dIdx++, wateringSim.getDropletZ(i));
                dropArr.set(dIdx++, wateringSim.getDropletScale(i));
                dropArr.set(dIdx++, wateringSim.getDropletVerticalStretch(i));
            }
        }
        snap.setDropletData(dropArr);

        // Pack active spray: [x, y, z, alpha] * count
        int activeSpray = 0;
        for (int s = 0; s < WebWateringSimulation.SPRAY_COUNT; s++) {
            if (wateringSim.isSprayActive(s)) {
                activeSpray++;
            }
        }
        Float32Array sprayArr = Float32Array.create(activeSpray * 4);
        int sIdx = 0;
        for (int s = 0; s < WebWateringSimulation.SPRAY_COUNT; s++) {
            if (wateringSim.isSprayActive(s)) {
                sprayArr.set(sIdx++, wateringSim.getSprayX(s));
                sprayArr.set(sIdx++, wateringSim.getSprayY(s));
                sprayArr.set(sIdx++, wateringSim.getSprayZ(s));
                sprayArr.set(sIdx++, wateringSim.getSprayAlpha(s));
            }
        }
        snap.setSprayData(sprayArr);

        // Pack active splashes: [x, y, z, normalizedAge] * count
        int activeSplash = 0;
        for (int k = 0; k < WebWateringSimulation.SPLASH_COUNT; k++) {
            if (wateringSim.isSplashActive(k)) {
                activeSplash++;
            }
        }
        Float32Array splashArr = Float32Array.create(activeSplash * 4);
        int kIdx = 0;
        for (int k = 0; k < WebWateringSimulation.SPLASH_COUNT; k++) {
            if (wateringSim.isSplashActive(k)) {
                splashArr.set(kIdx++, wateringSim.getSplashX(k));
                splashArr.set(kIdx++, wateringSim.getSplashY(k));
                splashArr.set(kIdx++, wateringSim.getSplashZ(k));
                splashArr.set(kIdx++, wateringSim.getSplashNormalizedAge(k));
            }
        }
        snap.setSplashData(splashArr);

        JSObject stageArr = createArray();
        for (GrowthStage gs : GrowthStage.values()) {
            JsStageInfo info = createObject();
            info.setId(gs.name());
            info.setName(gs.getDisplayName());
            info.setDescription(gs.getDescription());
            info.setThreshold(gs.getProgressThreshold());
            info.setOrdinal(gs.ordinal());
            pushArray(stageArr, info);
        }
        snap.setStages(stageArr);
        return snap;
    }

    private static JsStaticMeshes buildStaticMeshes() {
        JsStaticMeshes bundle = createObject();
        bundle.setPot(toJsMesh(WebProceduralMeshes.buildPotMesh()));
        bundle.setSoil(toJsMesh(WebProceduralMeshes.buildSoilMesh()));
        bundle.setSeed(toJsMesh(WebProceduralMeshes.buildSeedMesh()));
        bundle.setLeaf(toJsMesh(WebProceduralMeshes.buildLeafMesh()));
        bundle.setWateringCan(toJsMesh(WebProceduralMeshes.buildWateringCanMesh()));
        bundle.setDroplet(toJsMesh(WebProceduralMeshes.buildDropletMesh()));
        bundle.setSplashRing(toJsMesh(WebProceduralMeshes.buildSplashRingMesh()));
        bundle.setSoilSurfaceY(WebProceduralMeshes.SOIL_SURFACE_Y);
        bundle.setSoilRadius(WebProceduralMeshes.SOIL_RADIUS);
        return bundle;
    }

    private static JsMesh computeRootMeshIfNeeded(float progress) {
        if (progress <= 0.01f) {
            lastBuiltRootProgress = -1.0f;
            return emptyJsMesh();
        }
        if (Math.abs(progress - lastBuiltRootProgress) <= 0.002f) {
            return null;
        }
        lastBuiltRootProgress = progress;
        return toJsMesh(WebProceduralMeshes.computeRootGeometry(progress));
    }

    private static JsMesh computeStemMeshIfNeeded(float progress) {
        if (progress <= 0.01f) {
            lastBuiltStemProgress = -1.0f;
            return emptyJsMesh();
        }
        if (Math.abs(progress - lastBuiltStemProgress) <= 0.002f) {
            return null;
        }
        lastBuiltStemProgress = progress;
        return toJsMesh(WebProceduralMeshes.computeStemGeometry(progress));
    }

    private static Float32Array getStemTip(float progress) {
        float[] tip = WebProceduralMeshes.getStemTipPosition(progress);
        Float32Array arr = Float32Array.create(3);
        arr.set(0, tip[0]);
        arr.set(1, tip[1]);
        arr.set(2, tip[2]);
        return arr;
    }

    private static JsMesh emptyJsMesh() {
        JsMesh mesh = createObject();
        mesh.setEmpty(true);
        return mesh;
    }

    private static JsMesh toJsMesh(WebProceduralMeshes.MeshData data) {
        JsMesh mesh = createObject();
        mesh.setEmpty(data.indices.length == 0);
        mesh.setPositions(toFloat32Array(data.positions));
        mesh.setNormals(toFloat32Array(data.normals));
        mesh.setUvs(data.uvs != null ? toFloat32Array(data.uvs) : null);
        mesh.setExtra(data.extra != null ? toFloat32Array(data.extra) : null);
        mesh.setIndices(toUint16Array(data.indices));
        return mesh;
    }

    private static Float32Array toFloat32Array(float[] src) {
        Float32Array arr = Float32Array.create(src.length);
        for (int i = 0; i < src.length; i++) {
            arr.set(i, src[i]);
        }
        return arr;
    }

    private static Uint16Array toUint16Array(int[] src) {
        Uint16Array arr = Uint16Array.create(src.length);
        for (int i = 0; i < src.length; i++) {
            arr.set(i, src[i]);
        }
        return arr;
    }

    @JSBody(script = "return {};")
    private static native <T extends JSObject> T createObject();

    @JSBody(script = "return [];")
    private static native JSObject createArray();

    @JSBody(params = {"arr", "item"}, script = "arr.push(item);")
    private static native void pushArray(JSObject arr, JSObject item);

    @JSBody(
            params = {
                    "setSeedPlaced", "startGermination", "pauseGermination", "resumeGermination",
                    "restartGermination", "waterPlant", "tick", "getSnapshot",
                    "buildStaticMeshes", "computeRootMeshIfNeeded", "computeStemMeshIfNeeded", "getStemTip"
            },
            script = "window.GerSeedJava = {" +
                    "setSeedPlaced: setSeedPlaced," +
                    "startGermination: startGermination," +
                    "pauseGermination: pauseGermination," +
                    "resumeGermination: resumeGermination," +
                    "restartGermination: restartGermination," +
                    "waterPlant: waterPlant," +
                    "tick: tick," +
                    "getSnapshot: getSnapshot," +
                    "buildStaticMeshes: buildStaticMeshes," +
                    "computeRootMeshIfNeeded: computeRootMeshIfNeeded," +
                    "computeStemMeshIfNeeded: computeStemMeshIfNeeded," +
                    "getStemTip: getStemTip" +
                    "};"
    )
    private static native void registerApi(
            BoolAction setSeedPlaced,
            BoolReturnAction startGermination,
            BoolReturnAction pauseGermination,
            BoolReturnAction resumeGermination,
            VoidAction restartGermination,
            BoolReturnAction waterPlant,
            TickAction tick,
            SnapshotAction getSnapshot,
            StaticMeshesAction buildStaticMeshes,
            DynamicMeshAction computeRootMeshIfNeeded,
            DynamicMeshAction computeStemMeshIfNeeded,
            StemTipAction getStemTip
    );
}
