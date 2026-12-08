package com.gerseed.fx;

import com.gerseed.ar.logic.GrowthStage;
import com.gerseed.ar.logic.PlantGrowthService;
import com.gerseed.ar.logic.PlantState;
import com.gerseed.ar.logic.SoilMoistureManager;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.util.EnumMap;
import java.util.Map;

/**
 * JavaFX desktop dashboard demonstrating plant germination and watering visuals
 * using the exact same pure-Java business logic ({@link PlantGrowthService}) as the Android AR app.
 */
public class GerSeedFXApp extends Application {

    private static final float WATER_DURATION_SEC = 4.0f;

    private final PlantGrowthService growthService = new PlantGrowthService();
    private final SoilMoistureManager moistureManager = new SoilMoistureManager();
    private final Map<GrowthStage, Label> stageRowLabels = new EnumMap<>(GrowthStage.class);

    private PlantCanvasView plantCanvas;
    private Label statusBadgeLabel;
    private Label currentStageTitleLabel;
    private Label currentStageDescLabel;
    private Label timerLabel;
    private Label wateringStatusLabel;
    private Label overallPercentLabel;
    private ProgressBar overallProgressBar;
    private ProgressBar rootProgressBar;
    private ProgressBar stemProgressBar;
    private ProgressBar leafProgressBar;

    private Button startButton;
    private Button pauseButton;
    private Button resumeButton;
    private Button waterButton;
    private Button restartButton;

    private boolean wateringActive = false;
    private boolean wateringComplete = false;
    private float wateringElapsedSec = 0.0f;
    private long lastFrameNanos = 0L;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primaryStage) {
        growthService.setSeedPlaced(true);

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #0E1713;");
        root.setPadding(new Insets(18));

        root.setTop(buildHeader());
        root.setCenter(buildCenterCanvasPanel());
        root.setRight(buildSideDashboard());
        root.setBottom(buildControlsBar());

        Scene scene = new Scene(root, 1060, 680);
        primaryStage.setTitle("GerSeedFXDashboard — Potted Plant Germination Simulator");
        primaryStage.setMinWidth(940);
        primaryStage.setMinHeight(620);
        primaryStage.setScene(scene);
        primaryStage.show();

        refreshDashboard(growthService.getState());
        startRenderLoop();
    }

    private HBox buildHeader() {
        VBox titles = new VBox(3);
        Label title = new Label("GerSeed FX Dashboard");
        title.setFont(Font.font("System", FontWeight.BOLD, 22));
        title.setTextFill(Color.web("#E8F5E9"));

        Label subtitle = new Label(
                "Desktop Potted Plant Simulation \u2022 Shared Java Logic (PlantGrowthService & GrowthStageManager)");
        subtitle.setFont(Font.font("System", 12.5));
        subtitle.setTextFill(Color.web("#8FB89A"));
        titles.getChildren().addAll(title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        statusBadgeLabel = new Label("READY");
        statusBadgeLabel.setFont(Font.font("System", FontWeight.BOLD, 12));
        statusBadgeLabel.setPadding(new Insets(6, 14, 6, 14));
        statusBadgeLabel.setStyle(
                "-fx-background-color: #1F352A; -fx-text-fill: #A5D6A7; -fx-background-radius: 16;");

        HBox header = new HBox(12, titles, spacer, statusBadgeLabel);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(0, 0, 14, 0));
        return header;
    }

    private VBox buildCenterCanvasPanel() {
        plantCanvas = new PlantCanvasView(640, 480);
        VBox container = new VBox(plantCanvas);
        container.setAlignment(Pos.CENTER);
        container.setStyle(
                "-fx-background-color: #15221C; -fx-border-color: #273D31; "
                        + "-fx-border-radius: 12; -fx-background-radius: 12;");
        container.setPadding(new Insets(8));
        BorderPane.setMargin(container, new Insets(0, 16, 0, 0));
        return container;
    }

    private VBox buildSideDashboard() {
        VBox panel = new VBox(12);
        panel.setPrefWidth(340);

        VBox stageCard = createCard();
        Label stageHeader = createSectionTitle("CURRENT GROWTH STAGE");
        currentStageTitleLabel = new Label("Seed");
        currentStageTitleLabel.setFont(Font.font("System", FontWeight.BOLD, 20));
        currentStageTitleLabel.setTextFill(Color.web("#81C784"));

        currentStageDescLabel = new Label("");
        currentStageDescLabel.setWrapText(true);
        currentStageDescLabel.setFont(Font.font("System", 12.5));
        currentStageDescLabel.setTextFill(Color.web("#CFE3D4"));

        timerLabel = new Label("Elapsed: 0.0 s / 8.0 s");
        timerLabel.setFont(Font.font("System", FontWeight.SEMI_BOLD, 12));
        timerLabel.setTextFill(Color.web("#90B49B"));

        wateringStatusLabel = new Label("Soil dry — tap Water Plant anytime");
        wateringStatusLabel.setFont(Font.font("System", FontWeight.SEMI_BOLD, 12));
        wateringStatusLabel.setTextFill(Color.web("#81D4FA"));

        stageCard.getChildren().addAll(
                stageHeader,
                currentStageTitleLabel,
                currentStageDescLabel,
                timerLabel,
                wateringStatusLabel
        );

        VBox timelineCard = createCard();
        timelineCard.getChildren().add(createSectionTitle("GERMINATION STAGES"));
        for (GrowthStage stage : GrowthStage.values()) {
            Label row = new Label("\u25CB  " + stage.getDisplayName());
            row.setFont(Font.font("System", 13.5));
            row.setTextFill(Color.web("#8FA896"));
            stageRowLabels.put(stage, row);
            timelineCard.getChildren().add(row);
        }

        VBox progressCard = createCard();
        HBox progressTop = new HBox();
        Label progressTitle = createSectionTitle("OVERALL PROGRESS");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        overallPercentLabel = new Label("0%");
        overallPercentLabel.setFont(Font.font("System", FontWeight.BOLD, 13));
        overallPercentLabel.setTextFill(Color.web("#A5D6A7"));
        progressTop.getChildren().addAll(progressTitle, spacer, overallPercentLabel);

        overallProgressBar = createStyledBar(16, "#4CAF50");
        rootProgressBar = createStyledBar(8, "#E6DEC3");
        stemProgressBar = createStyledBar(8, "#66BB6A");
        leafProgressBar = createStyledBar(8, "#8BC34A");

        progressCard.getChildren().addAll(
                progressTop,
                overallProgressBar,
                createMiniRow("Root development", rootProgressBar),
                createMiniRow("Shoot & stem", stemProgressBar),
                createMiniRow("Leaf unfolding", leafProgressBar)
        );

        panel.getChildren().addAll(stageCard, timelineCard, progressCard);
        return panel;
    }

    private HBox buildControlsBar() {
        startButton = createActionButton("Start Germination", "#2E7D32");
        pauseButton = createActionButton("Pause", "#EF6C00");
        resumeButton = createActionButton("Resume", "#0277BD");
        waterButton = createActionButton("Water Plant", "#0288D1");
        restartButton = createActionButton("Restart", "#455A64");

        startButton.setOnAction(e -> growthService.startGermination());
        pauseButton.setOnAction(e -> growthService.pauseGermination());
        resumeButton.setOnAction(e -> growthService.resumeGermination());
        waterButton.setOnAction(e -> {
            wateringActive = true;
            wateringComplete = false;
            wateringElapsedSec = 0.0f;
        });
        restartButton.setOnAction(e -> {
            growthService.restartGermination();
            wateringActive = false;
            wateringComplete = false;
            wateringElapsedSec = 0.0f;
            moistureManager.reset();
        });

        HBox controls = new HBox(
                10, startButton, pauseButton, resumeButton, waterButton, restartButton);
        controls.setAlignment(Pos.CENTER);
        controls.setPadding(new Insets(16, 0, 2, 0));
        return controls;
    }

    private void startRenderLoop() {
        AnimationTimer timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (lastFrameNanos > 0L) {
                    float dt = Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000.0f);
                    if (wateringActive) {
                        wateringElapsedSec += dt;
                        moistureManager.applyWater(dt * 0.22f);
                        if (wateringElapsedSec >= WATER_DURATION_SEC) {
                            wateringActive = false;
                            wateringComplete = true;
                        }
                    }
                }
                lastFrameNanos = now;

                PlantState state = growthService.update();
                refreshDashboard(state);
            }
        };
        timer.start();
    }

    private void refreshDashboard(PlantState state) {
        plantCanvas.render(
                state, moistureManager.getMoistureLevel(), wateringActive, wateringElapsedSec);

        GrowthStage currentStage = state.getCurrentStage();
        currentStageTitleLabel.setText(currentStage.getDisplayName());
        currentStageDescLabel.setText(currentStage.getDescription());
        timerLabel.setText(String.format(
                "Elapsed: %.1f s / %.1f s",
                state.getElapsedSeconds(),
                state.getTotalDurationSeconds()
        ));

        String moistureText = "Soil: " + moistureManager.getState().getDisplayName();
        if (wateringActive) {
            wateringStatusLabel.setText(moistureText + "  \u2022  Watering pot...");
        } else if (wateringComplete) {
            wateringStatusLabel.setText(moistureText + "  \u2022  Watering Complete");
        } else {
            wateringStatusLabel.setText(moistureText + "  \u2022  Tap Water Plant anytime");
        }

        int pct = Math.round(state.getOverallProgress() * 100.0f);
        overallPercentLabel.setText(pct + "%");
        overallProgressBar.setProgress(state.getOverallProgress());
        rootProgressBar.setProgress(state.getRootProgress());
        stemProgressBar.setProgress(state.getStemProgress());
        leafProgressBar.setProgress(state.getLeafProgress());

        statusBadgeLabel.setText(state.getLifecycleStatus().name());

        for (GrowthStage stage : GrowthStage.values()) {
            Label label = stageRowLabels.get(stage);
            if (stage.ordinal() < currentStage.ordinal() || state.isCompleted()) {
                label.setText("\u2713  " + stage.getDisplayName());
                label.setFont(Font.font("System", FontWeight.NORMAL, 13.5));
                label.setTextFill(Color.web("#81C784"));
            } else if (stage == currentStage) {
                label.setText("\u25CF  " + stage.getDisplayName());
                label.setFont(Font.font("System", FontWeight.BOLD, 13.5));
                label.setTextFill(Color.web("#FFFFFF"));
            } else {
                label.setText("\u25CB  " + stage.getDisplayName());
                label.setFont(Font.font("System", FontWeight.NORMAL, 13.5));
                label.setTextFill(Color.web("#7B9483"));
            }
        }

        startButton.setDisable(!state.canStart());
        pauseButton.setDisable(!state.canPause());
        resumeButton.setDisable(!state.canResume());
        waterButton.setDisable(wateringActive);
        restartButton.setDisable(!state.canRestart() && moistureManager.getMoistureLevel() <= 0.0f);
    }

    private VBox createCard() {
        VBox card = new VBox(8);
        card.setPadding(new Insets(14));
        card.setStyle(
                "-fx-background-color: #15221C; -fx-border-color: #273D31; "
                        + "-fx-border-radius: 12; -fx-background-radius: 12;");
        return card;
    }

    private Label createSectionTitle(String text) {
        Label label = new Label(text);
        label.setFont(Font.font("System", FontWeight.BOLD, 11));
        label.setTextFill(Color.web("#7FA58B"));
        return label;
    }

    private ProgressBar createStyledBar(double height, String accentHex) {
        ProgressBar bar = new ProgressBar(0.0);
        bar.setMaxWidth(Double.MAX_VALUE);
        bar.setPrefHeight(height);
        bar.setStyle("-fx-accent: " + accentHex + "; -fx-control-inner-background: #23372D;");
        return bar;
    }

    private VBox createMiniRow(String title, ProgressBar bar) {
        Label label = new Label(title);
        label.setFont(Font.font("System", 11.5));
        label.setTextFill(Color.web("#B6CEBE"));
        return new VBox(3, label, bar);
    }

    private Button createActionButton(String text, String colorHex) {
        Button btn = new Button(text);
        btn.setFont(Font.font("System", FontWeight.BOLD, 13));
        btn.setPrefWidth(155);
        btn.setPrefHeight(40);
        btn.setStyle(
                "-fx-background-color: " + colorHex + "; -fx-text-fill: #FFFFFF; "
                        + "-fx-background-radius: 8; -fx-cursor: hand;");
        return btn;
    }
}
