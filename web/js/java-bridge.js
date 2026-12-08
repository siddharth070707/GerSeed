/**
 * Java-to-JavaScript Bridge Wrapper (`java-bridge.js`)
 * ---------------------------------------------------------------------------
 * Why JavaScript is required here:
 * Browsers only execute JavaScript / WebAssembly on the main UI thread.
 * GerSeed's pure-Java domain logic (`PlantGrowthService`, `GrowthStageManager`,
 * `GrowthStage`, `PlantState`, `SoilMoistureManager`), watering kinematics
 * (`WebWateringSimulation`), and 3D procedural geometry builders
 * (`WebProceduralMeshes`) are compiled from Java 17 source code into
 * `./gerseed-java-core.js` via TeaVM 0.17.1 (`web-java/`).
 *
 * This thin wrapper invokes TeaVM's `main([])` entrypoint to mount
 * `window.GerSeedJava` and provides typed validation and BufferGeometry helpers
 * for Three.js.
 */

let initialized = false;

/**
 * Initializes the TeaVM-compiled Java core runtime and returns `window.GerSeedJava`.
 * @returns {object} The registered Java bridge API.
 */
export function initJavaCore() {
  if (!initialized) {
    if (typeof window.main !== 'function') {
      throw new Error(
        'TeaVM Java core bundle (./js/gerseed-java-core.js) did not expose main().'
      );
    }
    window.main([]);
    initialized = true;
  }
  if (!window.GerSeedJava) {
    throw new Error('window.GerSeedJava failed to register from compiled Java core.');
  }
  return window.GerSeedJava;
}
