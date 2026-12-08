package com.gerseed.ar.ar;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.view.Display;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.ar.core.ArCoreApk;
import com.google.ar.core.Config;
import com.google.ar.core.Session;
import com.google.ar.core.exceptions.UnavailableApkTooOldException;
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException;
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException;
import com.google.ar.core.exceptions.UnavailableSdkTooOldException;
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException;

/**
 * Manages runtime camera permissions, ARCore session creation/configuration,
 * and display geometry synchronization with Android's DisplayManager.
 */
public class ArSessionHelper implements DisplayManager.DisplayListener {

    public static final int CAMERA_PERMISSION_CODE = 1001;

    private final Activity activity;
    private final DisplayManager displayManager;
    private final Display defaultDisplay;

    private boolean installRequested = false;
    private boolean viewportChanged = false;
    private int viewportWidth = 1;
    private int viewportHeight = 1;

    public ArSessionHelper(Activity activity) {
        this.activity = activity;
        this.displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
        this.defaultDisplay = (displayManager != null)
                ? displayManager.getDisplay(Display.DEFAULT_DISPLAY)
                : null;
    }

    /** Checks whether the user has already granted CAMERA permission. */
    public static boolean hasCameraPermission(Activity activity) {
        return ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Prompts the user for CAMERA permission at runtime. */
    public static void requestCameraPermission(Activity activity) {
        ActivityCompat.requestPermissions(
                activity,
                new String[]{Manifest.permission.CAMERA},
                CAMERA_PERMISSION_CODE
        );
    }

    /** Registers the display listener so screen rotation changes trigger a viewport update. */
    public void onResume() {
        if (displayManager != null) {
            displayManager.registerDisplayListener(this, null);
        }
    }

    /** Unregisters the display listener when the activity leaves the foreground. */
    public void onPause() {
        if (displayManager != null) {
            displayManager.unregisterDisplayListener(this);
        }
    }

    /**
     * Verifies Google Play Services for AR is installed and creates a configured ARCore Session.
     * Returns null if ARCore installation/update was requested and MainActivity must wait for resume.
     */
    public Session createSession()
            throws UnavailableArcoreNotInstalledException,
            UnavailableUserDeclinedInstallationException,
            UnavailableApkTooOldException,
            UnavailableSdkTooOldException,
            UnavailableDeviceNotCompatibleException {
        ArCoreApk.InstallStatus installStatus =
                ArCoreApk.getInstance().requestInstall(activity, !installRequested);
        if (installStatus == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
            installRequested = true;
            return null;
        }

        Session session = new Session(activity);
        Config config = new Config(session);
        // Detect flat horizontal surfaces (tables, floors, desks).
        config.setPlaneFindingMode(Config.PlaneFindingMode.HORIZONTAL);
        // BLOCKING waits for a new camera frame so the camera image and tracking pose stay synced.
        config.setUpdateMode(Config.UpdateMode.BLOCKING);
        session.configure(config);
        return session;
    }

    /** Records the OpenGL viewport dimensions whenever the surface size changes. */
    public void onSurfaceChanged(int width, int height) {
        viewportWidth = Math.max(1, width);
        viewportHeight = Math.max(1, height);
        viewportChanged = true;
    }

    /** Marks the viewport dirty so display geometry is re-applied to a new or resumed Session. */
    public void markViewportChanged() {
        viewportChanged = true;
    }

    /** Updates ARCore's display rotation and viewport size on the GL thread before frame update. */
    public void updateSessionDisplayGeometryIfNeeded(Session session) {
        if (!viewportChanged || session == null) {
            return;
        }
        if (defaultDisplay != null) {
            session.setDisplayGeometry(defaultDisplay.getRotation(), viewportWidth, viewportHeight);
        }
        viewportChanged = false;
    }

    @Override
    public void onDisplayAdded(int displayId) {
    }

    @Override
    public void onDisplayRemoved(int displayId) {
    }

    @Override
    public void onDisplayChanged(int displayId) {
        viewportChanged = true;
    }
}
