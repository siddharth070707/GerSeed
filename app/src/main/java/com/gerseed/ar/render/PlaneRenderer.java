package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import com.google.ar.core.Plane;
import com.google.ar.core.TrackingState;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Collection;

/**
 * Visualizes detected upward-facing horizontal ARCore planes with a subtle,
 * non-distracting sage overlay that fades smoothly once the pot is anchored.
 */
public class PlaneRenderer {

    private static final String VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "}";

    private static final String FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "uniform vec4 u_Color;\n" +
            "void main() {\n" +
            "    gl_FragColor = u_Color;\n" +
            "}";

    private static final int FLOAT_BYTES = 4;
    private static final int INITIAL_VERTEX_CAPACITY = 64;

    private int program = -1;
    private int mvpUniform = -1;
    private int colorUniform = -1;
    private int positionAttrib = -1;

    private FloatBuffer vertexBuffer;
    private int vertexCapacity = INITIAL_VERTEX_CAPACITY;

    private final float[] modelMatrix = new float[16];
    private final float[] mvpMatrix = new float[16];

    public PlaneRenderer() {
        allocateBuffer(INITIAL_VERTEX_CAPACITY);
    }

    /** Returns true when a Plane is actively tracked, unmerged, and upward-facing. */
    public static boolean isTrackableHorizontalPlane(Plane plane) {
        return plane.getTrackingState() == TrackingState.TRACKING
                && plane.getSubsumedBy() == null
                && plane.getType() == Plane.Type.HORIZONTAL_UPWARD_FACING;
    }

    private void allocateBuffer(int capacity) {
        vertexCapacity = capacity;
        vertexBuffer = ByteBuffer.allocateDirect(capacity * 3 * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
    }

    /** Compiles the plane overlay shader program on the GL thread. */
    public void createOnGlThread() {
        program = ShaderUtil.createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        mvpUniform = GLES20.glGetUniformLocation(program, "u_MvpMatrix");
        colorUniform = GLES20.glGetUniformLocation(program, "u_Color");
        positionAttrib = GLES20.glGetAttribLocation(program, "a_Position");
    }

    /** Draws tracked horizontal planes at full subtle visibility. */
    public void drawPlanes(Collection<Plane> planes, float[] viewProjectionMatrix) {
        drawPlanes(planes, viewProjectionMatrix, 1.0f);
    }

    /** Draws tracked horizontal planes scaled by alphaScale (0..1) for smooth fading. */
    public void drawPlanes(
            Collection<Plane> planes, float[] viewProjectionMatrix, float alphaScale) {
        if (planes.isEmpty() || alphaScale <= 0.01f) {
            return;
        }

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        GLES20.glUseProgram(program);
        GLES20.glEnableVertexAttribArray(positionAttrib);
        GLES20.glLineWidth(1.5f);

        float fillAlpha = 0.09f * alphaScale;
        float borderAlpha = 0.36f * alphaScale;

        for (Plane plane : planes) {
            if (!isTrackableHorizontalPlane(plane)) {
                continue;
            }
            FloatBuffer polygon = plane.getPolygon();
            int boundaryCount = polygon.limit() / 2;
            if (boundaryCount < 3) {
                continue;
            }

            int totalVertices = boundaryCount + 2;
            if (totalVertices > vertexCapacity) {
                allocateBuffer(totalVertices * 2);
            }

            vertexBuffer.clear();
            vertexBuffer.put(0.0f);
            vertexBuffer.put(0.0f);
            vertexBuffer.put(0.0f);

            for (int i = 0; i < boundaryCount; i++) {
                vertexBuffer.put(polygon.get(i * 2));
                vertexBuffer.put(0.0f);
                vertexBuffer.put(polygon.get(i * 2 + 1));
            }
            vertexBuffer.put(polygon.get(0));
            vertexBuffer.put(0.0f);
            vertexBuffer.put(polygon.get(1));
            vertexBuffer.position(0);

            plane.getCenterPose().toMatrix(modelMatrix, 0);
            Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, modelMatrix, 0);
            GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvpMatrix, 0);
            GLES20.glVertexAttribPointer(positionAttrib, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer);

            // Subtle translucent sage fill so real floor/desk remains natural.
            GLES20.glUniform4f(colorUniform, 0.56f, 0.78f, 0.60f, fillAlpha);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, totalVertices);

            // Thin subtle perimeter outline.
            GLES20.glUniform4f(colorUniform, 0.74f, 0.90f, 0.76f, borderAlpha);
            GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 1, boundaryCount);
        }

        GLES20.glDisableVertexAttribArray(positionAttrib);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }
}
