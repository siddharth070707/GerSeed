package com.gerseed.ar.render;

import com.gerseed.ar.logic.GrowthStage;
import com.gerseed.ar.logic.PlantGrowthService;
import com.gerseed.ar.logic.PlantState;

/**
 * Bridges the pure-Java {@link PlantGrowthService} to the Android OpenGL render loop.
 * Delegates all timing, pause/resume, and growth-stage rules without duplicating logic.
 */
public class GerminationAnimator {

    private final PlantGrowthService growthService;

    public GerminationAnimator() {
        this(new PlantGrowthService());
    }

    public GerminationAnimator(PlantGrowthService growthService) {
        this.growthService = growthService;
    }

    public void setSeedPlaced(boolean placed) {
        growthService.setSeedPlaced(placed);
    }

    public void start() {
        growthService.startGermination();
    }

    public void pause() {
        growthService.pauseGermination();
    }

    public void resume() {
        growthService.resumeGermination();
    }

    public void restart() {
        growthService.restartGermination();
    }

    public PlantState update() {
        return growthService.update();
    }

    public PlantState getPlantState() {
        return growthService.getState();
    }

    public float getRootProgress() {
        return growthService.getState().getRootProgress();
    }

    public float getStemProgress() {
        return growthService.getState().getStemProgress();
    }

    public float getLeafProgress() {
        return growthService.getState().getLeafProgress();
    }

    public boolean isRunning() {
        return growthService.getState().isRunning();
    }

    public boolean isPaused() {
        return growthService.getState().isPaused();
    }

    public boolean isCompleted() {
        return growthService.getState().isCompleted();
    }

    public GrowthStage getGrowthStage() {
        return growthService.getState().getCurrentStage();
    }
}
