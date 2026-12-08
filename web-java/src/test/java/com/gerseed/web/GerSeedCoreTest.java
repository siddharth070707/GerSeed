package com.gerseed.web;

import com.gerseed.ar.logic.GrowthStage;
import com.gerseed.ar.logic.PlantGrowthService;
import com.gerseed.ar.logic.PlantState;
import com.gerseed.ar.logic.PlantState.LifecycleStatus;
import com.gerseed.ar.logic.SoilMoistureManager;
import com.gerseed.ar.logic.SoilMoistureManager.MoistureState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the shared pure-Java domain logic, watering simulation,
 * and procedural 3D mesh builders compiled for the GerSeed WebAR app.
 */
class GerSeedCoreTest {

    @Test
    void plantGrowthRequiresSeedPlacementAndTransitionsThroughStages() {
        PlantGrowthService service = new PlantGrowthService();
        assertFalse(service.startGermination(), "Should not start before seed is placed");
        assertEquals(LifecycleStatus.IDLE, service.getState().getLifecycleStatus());

        service.setSeedPlaced(true);
        assertTrue(service.getState().canStart());
        assertTrue(service.startGermination());
        assertEquals(LifecycleStatus.RUNNING, service.getState().getLifecycleStatus());

        assertTrue(service.pauseGermination());
        assertEquals(LifecycleStatus.PAUSED, service.getState().getLifecycleStatus());
        assertTrue(service.getState().canResume());

        assertTrue(service.resumeGermination());
        assertEquals(LifecycleStatus.RUNNING, service.getState().getLifecycleStatus());

        service.restartGermination();
        assertEquals(LifecycleStatus.IDLE, service.getState().getLifecycleStatus());
        assertEquals(GrowthStage.SEED, service.getState().getCurrentStage());
        assertTrue(service.getState().isSeedPlaced());
    }

    @Test
    void growthStageManagerCoversAllFiveStagesAcrossEightSeconds() {
        com.gerseed.ar.logic.GrowthStageManager gsm = new com.gerseed.ar.logic.GrowthStageManager();
        assertEquals(8.0f, gsm.getTotalDurationSeconds(), 1e-4f);

        assertEquals(GrowthStage.SEED, resolveAt(gsm, 0.0f));
        assertEquals(GrowthStage.ROOT_DEVELOPMENT, resolveAt(gsm, 1.0f));
        assertEquals(GrowthStage.SHOOT_EMERGENCE, resolveAt(gsm, 2.5f));
        assertEquals(GrowthStage.SMALL_PLANT, resolveAt(gsm, 4.4f));
        assertEquals(GrowthStage.LEAF_DEVELOPMENT, resolveAt(gsm, 6.0f));
        assertEquals(1.0f, gsm.computeOverallProgress(8.0f), 1e-4f);
        assertEquals(1.0f, gsm.computeRootProgress(8.0f), 1e-4f);
        assertEquals(1.0f, gsm.computeStemProgress(8.0f), 1e-4f);
        assertEquals(1.0f, gsm.computeLeafProgress(8.0f), 1e-4f);
    }

    @Test
    void wateringSimulationPoursSpawnsDropletsAndUpdatesSoilMoisture() {
        SoilMoistureManager moisture = new SoilMoistureManager();
        WebWateringSimulation sim = new WebWateringSimulation(moisture);

        assertEquals(MoistureState.DRY, sim.getMoistureState());
        assertTrue(sim.startWatering());
        assertFalse(sim.startWatering(), "Duplicate watering start should be ignored while active");

        boolean sawPouring = false;
        boolean sawDroplets = false;
        boolean sawSplashes = false;

        for (int i = 0; i < 200; i++) {
            sim.update(0.03f);
            if (sim.isPouring()) {
                sawPouring = true;
            }
            for (int d = 0; d < WebWateringSimulation.DROPLET_COUNT; d++) {
                if (sim.isDropletActive(d)) {
                    sawDroplets = true;
                }
            }
            for (int s = 0; s < WebWateringSimulation.SPLASH_COUNT; s++) {
                if (sim.isSplashActive(s)) {
                    sawSplashes = true;
                }
            }
        }

        assertTrue(sawPouring, "Can should tilt and pour");
        assertTrue(sawDroplets, "Droplets should spawn from the rose nozzle");
        assertTrue(sawSplashes, "Droplets should splash on the soil surface");
        assertFalse(sim.isWatering(), "Watering should complete after 5.8s");
        assertTrue(sim.isWateringComplete());
        assertTrue(sim.getSoilMoisture() >= 0.5f, "Soil moisture should increase during pouring");
        assertNotEquals(MoistureState.DRY, sim.getMoistureState());

        sim.reset();
        assertEquals(0.0f, sim.getSoilMoisture(), 1e-4f);
        assertEquals(MoistureState.DRY, sim.getMoistureState());
        assertFalse(sim.isWateringComplete());
    }

    @Test
    void proceduralMeshesProduceValidNonEmptyGeometry() {
        assertValidMesh(WebProceduralMeshes.buildPotMesh(), true, false);
        assertValidMesh(WebProceduralMeshes.buildSoilMesh(), false, false);
        assertValidMesh(WebProceduralMeshes.buildSeedMesh(), true, false);
        assertValidMesh(WebProceduralMeshes.buildLeafMesh(), true, false);
        assertValidMesh(WebProceduralMeshes.buildWateringCanMesh(), true, true);
        assertValidMesh(WebProceduralMeshes.buildDropletMesh(), false, false);
        assertValidMesh(WebProceduralMeshes.buildSplashRingMesh(), false, false);

        assertEquals(0, WebProceduralMeshes.computeRootGeometry(0.0f).indices.length);
        assertValidMesh(WebProceduralMeshes.computeRootGeometry(0.8f), false, true);

        assertEquals(0, WebProceduralMeshes.computeStemGeometry(0.0f).indices.length);
        assertValidMesh(WebProceduralMeshes.computeStemGeometry(0.9f), false, true);

        float[] tip = WebProceduralMeshes.getStemTipPosition(1.0f);
        assertEquals(3, tip.length);
        assertTrue(tip[1] > 0.20f, "Full stem tip should rise above 0.20m");
    }

    private static GrowthStage resolveAt(com.gerseed.ar.logic.GrowthStageManager gsm, float t) {
        return gsm.resolveStage(
                t,
                gsm.computeRootProgress(t),
                gsm.computeStemProgress(t),
                gsm.computeLeafProgress(t)
        );
    }

    private static void assertValidMesh(
            WebProceduralMeshes.MeshData mesh, boolean expectUv, boolean expectExtra) {
        assertNotNull(mesh);
        assertTrue(mesh.positions.length > 0 && mesh.positions.length % 3 == 0);
        assertEquals(mesh.positions.length, mesh.normals.length);
        assertTrue(mesh.indices.length > 0 && mesh.indices.length % 3 == 0);
        int vertexCount = mesh.positions.length / 3;
        for (int idx : mesh.indices) {
            assertTrue(idx >= 0 && idx < vertexCount, "Index out of bounds: " + idx);
        }
        if (expectUv) {
            assertNotNull(mesh.uvs);
            assertEquals(vertexCount * 2, mesh.uvs.length);
        }
        if (expectExtra) {
            assertNotNull(mesh.extra);
            assertEquals(vertexCount, mesh.extra.length);
        }
    }
}
