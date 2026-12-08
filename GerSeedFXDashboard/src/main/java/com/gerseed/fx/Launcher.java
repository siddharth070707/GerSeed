package com.gerseed.fx;

/**
 * Standard Java entry point for Eclipse ("Run As -> Java Application") and Gradle.
 * Delegating to {@link GerSeedFXApp#main(String[])} allows JavaFX to run cleanly
 * on the classpath using Java 17 without requiring extra VM module-path flags.
 */
public class Launcher {
    public static void main(String[] args) {
        GerSeedFXApp.main(args);
    }
}

