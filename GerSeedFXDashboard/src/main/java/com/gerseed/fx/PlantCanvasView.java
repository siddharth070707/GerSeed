package com.gerseed.fx;

import com.gerseed.ar.logic.PlantState;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * Custom JavaFX Canvas component that renders an animated 2D botanical cross-section
 * inside a terracotta pot driven directly by the shared {@link PlantState} plus watering visuals.
 */
public class PlantCanvasView extends Canvas {

    public PlantCanvasView(double width, double height) {
        super(width, height);
    }

    /** Redraws the background, terracotta pot cutaway, soil, plant organs, and water droplets. */
    public void render(
            PlantState state,
            float soilMoisture,
            boolean wateringActive,
            float wateringElapsedSec) {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        GraphicsContext gc = getGraphicsContext2D();
        double soilY = h * 0.64;
        double centerX = w * 0.50;

        drawBackdrop(gc, w, h, soilY);
        drawPotShadow(gc, centerX, h * 0.90);
        drawPotCutawaySoil(gc, centerX, soilY, h * 0.89, soilMoisture);
        drawTaprootAndRootlets(gc, centerX, soilY, state.getRootProgress());
        drawSeed(gc, centerX, soilY);

        double[] stemTip = drawStem(gc, centerX, soilY, state.getStemProgress());
        drawLeaves(gc, stemTip[0], stemTip[1], state.getLeafProgress());
        drawPotRimAndWalls(gc, centerX, soilY, h * 0.89);

        if (wateringActive) {
            drawWaterEffect(gc, centerX, soilY, wateringElapsedSec);
        }

        drawStageTag(gc, state);
    }

    private void drawBackdrop(GraphicsContext gc, double w, double h, double soilY) {
        LinearGradient bg = new LinearGradient(
                0, 0, 0, h, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web("#101E18")),
                new Stop(0.75, Color.web("#192D24")),
                new Stop(1.0, Color.web("#111915"))
        );
        gc.setFill(bg);
        gc.fillRect(0, 0, w, h);

        // Subtle studio table line beneath the pot
        gc.setStroke(Color.web("#2E463A", 0.7));
        gc.setLineWidth(2.0);
        gc.strokeLine(0, h * 0.89, w, h * 0.89);
    }

    private void drawPotShadow(GraphicsContext gc, double centerX, double baseY) {
        gc.setFill(Color.web("#000000", 0.42));
        gc.fillOval(centerX - 110, baseY - 12, 220, 24);
    }

    private void drawPotCutawaySoil(
            GraphicsContext gc, double centerX, double soilY, double baseY, float moisture) {
        double topHalfW = 92;
        double botHalfW = 68;

        Color dryTop = Color.web("#4A3121");
        Color wetTop = Color.web("#25160D");
        Color soilTop = dryTop.interpolate(wetTop, moisture);
        Color soilBot = Color.web("#1A100A");

        LinearGradient soilGrad = new LinearGradient(
                0, soilY, 0, baseY - 8, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, soilTop),
                new Stop(1.0, soilBot)
        );
        gc.setFill(soilGrad);
        gc.beginPath();
        gc.moveTo(centerX - topHalfW, soilY + 6);
        gc.quadraticCurveTo(centerX, soilY - 6, centerX + topHalfW, soilY + 6);
        gc.lineTo(centerX + botHalfW, baseY - 8);
        gc.lineTo(centerX - botHalfW, baseY - 8);
        gc.closePath();
        gc.fill();

        // Subtle soil particles
        gc.setFill(Color.web("#6B4C35", 0.35 * (1.0 - 0.5 * moisture)));
        for (int i = 0; i < 24; i++) {
            double px = centerX - 74 + ((i * 37 + 11) % 148);
            double py = soilY + 10 + ((i * 29 + 7) % 85);
            gc.fillOval(px, py, 3, 2.5);
        }
    }

    private void drawPotRimAndWalls(
            GraphicsContext gc, double centerX, double soilY, double baseY) {
        double rimTopY = soilY - 18;
        double rimBotY = soilY + 4;

        // Left & right ceramic side outlines + rim collar
        LinearGradient clay = new LinearGradient(
                centerX - 108, 0, centerX + 108, 0, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web("#9A472A")),
                new Stop(0.35, Color.web("#C96B44")),
                new Stop(0.75, Color.web("#B35837")),
                new Stop(1.0, Color.web("#7E361E"))
        );

        gc.setStroke(clay);
        gc.setLineWidth(7.0);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.strokeLine(centerX - 96, rimBotY, centerX - 72, baseY - 4);
        gc.strokeLine(centerX + 96, rimBotY, centerX + 72, baseY - 4);
        gc.strokeLine(centerX - 72, baseY - 4, centerX + 72, baseY - 4);

        // Thick rounded terracotta upper collar
        gc.setFill(clay);
        gc.fillRoundRect(centerX - 108, rimTopY, 216, 24, 10, 10);
        gc.setStroke(Color.web("#E08B63", 0.45));
        gc.setLineWidth(1.8);
        gc.strokeRoundRect(centerX - 107, rimTopY + 1, 214, 22, 9, 9);
    }

    private void drawTaprootAndRootlets(
            GraphicsContext gc, double centerX, double soilY, float rootProgress) {
        if (rootProgress <= 0.01f) {
            return;
        }

        double maxDepth = 92.0 * rootProgress;
        double startY = soilY + 4;
        double endY = startY + maxDepth;
        double endX = centerX + Math.sin(rootProgress * 3.0) * 9.0;

        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setStroke(Color.web("#E6DEC3"));
        gc.setLineWidth(2.0 + 4.0 * rootProgress);
        gc.beginPath();
        gc.moveTo(centerX - 3, startY);
        gc.bezierCurveTo(
                centerX + 12 * rootProgress, startY + maxDepth * 0.35,
                centerX - 14 * rootProgress, startY + maxDepth * 0.70,
                endX, endY
        );
        gc.stroke();

        if (rootProgress > 0.35f) {
            float b1 = Math.min(1.0f, (rootProgress - 0.35f) / 0.55f);
            double by = startY + maxDepth * 0.40;
            gc.setStroke(Color.web("#D6CCA9"));
            gc.setLineWidth(1.6 + 1.4 * b1);
            gc.beginPath();
            gc.moveTo(centerX + 2, by);
            gc.quadraticCurveTo(centerX - 24 * b1, by + 10 * b1, centerX - 42 * b1, by + 26 * b1);
            gc.stroke();
        }

        if (rootProgress > 0.55f) {
            float b2 = Math.min(1.0f, (rootProgress - 0.55f) / 0.45f);
            double by = startY + maxDepth * 0.60;
            gc.setStroke(Color.web("#D6CCA9"));
            gc.setLineWidth(1.4 + 1.3 * b2);
            gc.beginPath();
            gc.moveTo(centerX - 2, by);
            gc.quadraticCurveTo(centerX + 24 * b2, by + 10 * b2, centerX + 40 * b2, by + 22 * b2);
            gc.stroke();
        }
    }

    private void drawSeed(GraphicsContext gc, double centerX, double soilY) {
        gc.setFill(Color.web("#000000", 0.35));
        gc.fillOval(centerX - 26, soilY - 4, 52, 10);

        gc.save();
        gc.translate(centerX, soilY - 8);
        gc.rotate(-28);

        RadialGradient coat = new RadialGradient(
                0, 0, -5, -5, 28, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web("#B07A43")),
                new Stop(0.55, Color.web("#7B4721")),
                new Stop(1.0, Color.web("#42220D"))
        );
        gc.setFill(coat);
        gc.fillOval(-21, -12, 42, 24);

        gc.setStroke(Color.web("#2B1507", 0.8));
        gc.setLineWidth(2.0);
        gc.strokeArc(-12, -6, 24, 12, 200, 140, javafx.scene.shape.ArcType.OPEN);
        gc.restore();
    }

    private double[] drawStem(
            GraphicsContext gc, double centerX, double soilY, float stemProgress) {
        double baseX = centerX + 5;
        double baseY = soilY - 12;
        if (stemProgress <= 0.01f) {
            return new double[]{baseX, baseY};
        }

        double maxHeight = getHeight() * 0.42 * stemProgress;
        double tipX = centerX + Math.sin(stemProgress * Math.PI * 0.6) * 6.0;
        double tipY = baseY - maxHeight;

        double arch = (1.0 - 0.55 * stemProgress) * 28.0;
        LinearGradient stemGrad = new LinearGradient(
                baseX, baseY, tipX, tipY, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web("#3B7D31")),
                new Stop(1.0, Color.web("#7CCB53"))
        );
        gc.setStroke(stemGrad);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineWidth(4.5 + 3.2 * stemProgress);
        gc.beginPath();
        gc.moveTo(baseX, baseY);
        gc.bezierCurveTo(
                baseX + arch, baseY - maxHeight * 0.38,
                tipX - arch * 0.35, baseY - maxHeight * 0.78,
                tipX, tipY
        );
        gc.stroke();

        return new double[]{tipX, tipY};
    }

    private void drawLeaves(
            GraphicsContext gc, double tipX, double tipY, float leafProgress) {
        if (leafProgress <= 0.01f) {
            return;
        }

        double scale = 0.20 + 0.80 * leafProgress;
        double leftAngle = -80.0 + 52.0 * leafProgress;
        double rightAngle = -100.0 - 52.0 * leafProgress;

        drawSingleLeaf(gc, tipX, tipY, leftAngle, scale, true);
        drawSingleLeaf(gc, tipX, tipY, rightAngle, scale * 0.94, false);
    }

    private void drawSingleLeaf(
            GraphicsContext gc,
            double originX,
            double originY,
            double angleDeg,
            double scale,
            boolean flip) {
        gc.save();
        gc.translate(originX, originY);
        gc.rotate(angleDeg);
        gc.scale(scale, flip ? scale : -scale);

        LinearGradient leafFill = new LinearGradient(
                0, 0, 76, 0, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web("#357A2C")),
                new Stop(1.0, Color.web("#6FD14E"))
        );
        gc.setFill(leafFill);
        gc.beginPath();
        gc.moveTo(0, 0);
        gc.bezierCurveTo(22, -24, 54, -22, 78, 0);
        gc.bezierCurveTo(54, 18, 22, 16, 0, 0);
        gc.closePath();
        gc.fill();

        gc.setStroke(Color.web("#A8E67A", 0.85));
        gc.setLineWidth(1.6);
        gc.beginPath();
        gc.moveTo(3, 0);
        gc.quadraticCurveTo(38, -3, 72, 0);
        gc.stroke();

        gc.restore();
    }

    private void drawWaterEffect(
            GraphicsContext gc, double centerX, double soilY, float wateringElapsedSec) {
        // Pouring translucent water stream from upper-right into pot soil
        gc.setStroke(Color.web("#81D4FA", 0.55));
        gc.setLineWidth(4.5);
        gc.beginPath();
        gc.moveTo(centerX + 86, 54);
        gc.quadraticCurveTo(centerX + 26, 120, centerX + 18, soilY - 2);
        gc.stroke();

        // Animated falling translucent droplets inside the pot width
        for (int i = 0; i < 14; i++) {
            double phase = (wateringElapsedSec * 1.9 + i * 0.17) % 1.0;
            double dx = centerX + 14 + Math.sin(i * 2.1) * 34.0 * phase;
            double dy = 70 + (soilY - 72) * (phase * phase);
            gc.setFill(Color.web("#B3E5FC", 0.72 * (1.0 - 0.3 * phase)));
            gc.fillOval(dx - 3, dy - 5, 6, 10);
        }

        // Splash ripple on soil
        double ripple = (wateringElapsedSec * 2.4) % 1.0;
        gc.setStroke(Color.web("#E1F5FE", 0.65 * (1.0 - ripple)));
        gc.setLineWidth(1.8);
        gc.strokeOval(centerX + 18 - 22 * ripple, soilY - 5 * ripple, 44 * ripple, 10 * ripple);
    }

    private void drawStageTag(GraphicsContext gc, PlantState state) {
        gc.setFill(Color.web("#0A130F", 0.75));
        gc.fillRoundRect(16, 16, 240, 38, 12, 12);

        gc.setFill(Color.web("#A5D6A7"));
        gc.setFont(Font.font("System", FontWeight.BOLD, 14));
        gc.fillText("Stage: " + state.getCurrentStage().getDisplayName(), 30, 40);
    }
}
