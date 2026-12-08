package com.gerseed.ar;

import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.gerseed.ar.ar.ArSessionHelper;
import com.gerseed.ar.logic.PlantState.LifecycleStatus;
import com.gerseed.ar.logic.SoilMoistureManager.MoistureState;
import com.gerseed.ar.render.ArRenderer;
import com.google.ar.core.Session;
import com.google.ar.core.exceptions.CameraNotAvailableException;

/**
 * Entry Activity for GerSeed: connects Android's lifecycle, touch input, and
 * plant germination + watering can controls with ARCore and OpenGL ES 2.0.
 */
public class MainActivity extends AppCompatActivity {

    private GLSurfaceView surfaceView;
    private TextView statusText;
    private TextView progressPercentText;
    private TextView soilMoistureText;
    private TextView wateringStatusText;
    private ProgressBar germinationProgressBar;

    private Button startButton;
    private Button pauseButton;
    private Button resumeButton;
    private Button waterButton;
    private Button restartButton;

    private ArSessionHelper sessionHelper;
    private ArRenderer arRenderer;
    private Session session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        surfaceView = findViewById(R.id.ar_surface_view);
        statusText = findViewById(R.id.status_text);
        progressPercentText = findViewById(R.id.progress_percent_text);
        soilMoistureText = findViewById(R.id.soil_moisture_text);
        wateringStatusText = findViewById(R.id.watering_status_text);
        germinationProgressBar = findViewById(R.id.germination_progress_bar);

        startButton = findViewById(R.id.btn_start_germination);
        pauseButton = findViewById(R.id.btn_pause);
        resumeButton = findViewById(R.id.btn_resume);
        waterButton = findViewById(R.id.btn_water_plant);
        restartButton = findViewById(R.id.btn_restart);

        sessionHelper = new ArSessionHelper(this);
        arRenderer = new ArRenderer(
                sessionHelper,
                (statusResId, wateringResId, moistureState, seedPlaced,
                 lifecycleStatus, progressPercent, wateringActive) ->
                        runOnUiThread(() -> updateControls(
                                statusResId,
                                wateringResId,
                                moistureState,
                                seedPlaced,
                                lifecycleStatus,
                                progressPercent,
                                wateringActive
                        ))
        );

        configureSurfaceView();
        configureTapGesture();
        configureButtons();
        updateControls(
                R.string.status_searching_surface,
                R.string.watering_hint_place,
                MoistureState.DRY,
                false,
                LifecycleStatus.IDLE,
                0,
                false
        );
    }

    private void updateControls(
            int statusResId,
            int wateringResId,
            MoistureState moistureState,
            boolean seedPlaced,
            LifecycleStatus lifecycleStatus,
            int progressPercent,
            boolean wateringActive) {
        statusText.setText(statusResId);
        wateringStatusText.setText(wateringResId);
        soilMoistureText.setText(getString(R.string.soil_moisture_format, moistureState.getDisplayName()));
        germinationProgressBar.setProgress(progressPercent);
        progressPercentText.setText(progressPercent + "%");

        setButtonEnabled(startButton, seedPlaced && lifecycleStatus == LifecycleStatus.IDLE);
        setButtonEnabled(pauseButton, seedPlaced && lifecycleStatus == LifecycleStatus.RUNNING);
        setButtonEnabled(resumeButton, seedPlaced && lifecycleStatus == LifecycleStatus.PAUSED);
        setButtonEnabled(waterButton, seedPlaced && !wateringActive);
        setButtonEnabled(restartButton, seedPlaced);
    }

    private static void setButtonEnabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1.0f : 0.45f);
    }

    /** Configures the OpenGL ES 2.0 context and continuous rendering loop. */
    private void configureSurfaceView() {
        surfaceView.setPreserveEGLContextOnPause(true);
        surfaceView.setEGLContextClientVersion(2);
        surfaceView.setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        surfaceView.setRenderer(arRenderer);
        surfaceView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
    }

    /** Forwards single-tap screen coordinates to the AR renderer for plane hit-testing. */
    private void configureTapGesture() {
        GestureDetector tapDetector = new GestureDetector(
                this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onSingleTapUp(@NonNull MotionEvent e) {
                        arRenderer.queueTap(e.getX(), e.getY());
                        return true;
                    }

                    @Override
                    public boolean onDown(@NonNull MotionEvent e) {
                        return true;
                    }
                }
        );

        surfaceView.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                view.performClick();
            }
            return tapDetector.onTouchEvent(event);
        });
    }

    /** Wires Start, Pause, Resume, Water Plant, and Restart button actions. */
    private void configureButtons() {
        startButton.setOnClickListener(view -> arRenderer.startGermination());
        pauseButton.setOnClickListener(view -> arRenderer.pauseGermination());
        resumeButton.setOnClickListener(view -> arRenderer.resumeGermination());
        waterButton.setOnClickListener(view -> arRenderer.waterPlant());
        restartButton.setOnClickListener(view -> arRenderer.restartGermination());
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (!ArSessionHelper.hasCameraPermission(this)) {
            statusText.setText(R.string.status_camera_required);
            ArSessionHelper.requestCameraPermission(this);
            return;
        }

        try {
            if (session == null) {
                session = sessionHelper.createSession();
                if (session == null) {
                    return;
                }
                arRenderer.setSession(session);
            }
            session.resume();
        } catch (CameraNotAvailableException e) {
            statusText.setText(R.string.status_camera_required);
            Toast.makeText(this, R.string.status_camera_required, Toast.LENGTH_LONG).show();
            session = null;
            arRenderer.setSession(null);
            return;
        } catch (Exception e) {
            statusText.setText(R.string.status_arcore_unavailable);
            Toast.makeText(
                    this,
                    getString(R.string.status_arcore_unavailable) + ": " + e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
            session = null;
            arRenderer.setSession(null);
            return;
        }

        surfaceView.onResume();
        sessionHelper.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        arRenderer.pauseIfRunning();
        sessionHelper.onPause();
        // Pause GLSurfaceView before ARCore Session so the GL thread stops calling session.update().
        if (session != null) {
            surfaceView.onPause();
            session.pause();
        }
    }

    @Override
    protected void onDestroy() {
        if (session != null) {
            arRenderer.clearAnchor();
            arRenderer.setSession(null);
            session.close();
            session = null;
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == ArSessionHelper.CAMERA_PERMISSION_CODE
                && !ArSessionHelper.hasCameraPermission(this)) {
            statusText.setText(R.string.status_camera_required);
            Toast.makeText(this, R.string.status_camera_required, Toast.LENGTH_LONG).show();
        }
    }
}
