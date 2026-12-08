package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Procedurally builds and animates a curved 3D green stem emerging upward
 * from the seed and provides its tip position for leaf attachment.
 */
public class StemRenderer {

    private static final String VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "uniform mat4 u_ModelMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "attribute vec3 a_Normal;\n" +
            "attribute float a_Along;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying float v_Along;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "    v_WorldNormal = normalize((u_ModelMatrix * vec4(a_Normal, 0.0)).xyz);\n" +
            "    v_Along = a_Along;\n" +
            "}";

    private static final String FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying float v_Along;\n" +
            "void main() {\n" +
            "    vec3 n = normalize(v_WorldNormal);\n" +
            "    vec3 lowerGreen = vec3(0.20, 0.44, 0.16);\n" +
            "    vec3 upperShoot = vec3(0.38, 0.64, 0.23);\n" +
            "    vec3 baseColor = mix(lowerGreen, upperShoot, smoothstep(0.10, 0.95, v_Along));\n" +
            "\n" +
            "    float hemi = 0.5 + 0.5 * n.y;\n" +
            "    vec3 ambient = mix(vec3(0.18, 0.22, 0.15), vec3(0.34, 0.38, 0.29), hemi);\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    float diff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);\n" +
            "    vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));\n" +
            "    float fillDiff = max(0.0, dot(n, fillDir)) * 0.20;\n" +
            "\n" +
            "    vec3 lit = baseColor * (ambient + vec3(0.84, 0.84, 0.78) * diff + fillDiff);\n" +
            "    gl_FragColor = vec4(lit, 1.0);\n" +
            "}";

    private static final int SEGMENTS = 28;
    private static final int SLICES = 14;
    private static final int FLOAT_BYTES = 4;
    private static final int SHORT_BYTES = 2;

    private final int vertexCount = (SEGMENTS + 1) * (SLICES + 1);
    private final int indexCount = SEGMENTS * SLICES * 6;

    private final float[] vertices = new float[vertexCount * 3];
    private final float[] normals = new float[vertexCount * 3];
    private final float[] alongCoords = new float[vertexCount];

    private final FloatBuffer vertexBuffer;
    private final FloatBuffer normalBuffer;
    private final FloatBuffer alongBuffer;
    private final ShortBuffer indexBuffer;

    private final float[] mvpMatrix = new float[16];

    private int program = -1;
    private int mvpUniform = -1;
    private int modelUniform = -1;
    private int posAttrib = -1;
    private int normalAttrib = -1;
    private int alongAttrib = -1;

    private float lastBuiltProgress = -1.0f;

    public StemRenderer() {
        vertexBuffer = ByteBuffer.allocateDirect(vertices.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        normalBuffer = ByteBuffer.allocateDirect(normals.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        alongBuffer = ByteBuffer.allocateDirect(alongCoords.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        indexBuffer = ByteBuffer.allocateDirect(indexCount * SHORT_BYTES)
                .order(ByteOrder.nativeOrder()).asShortBuffer();

        buildIndices();
    }

    private void buildIndices() {
        short[] indices = new short[indexCount];
        int idx = 0;
        int stride = SLICES + 1;
        for (int i = 0; i < SEGMENTS; i++) {
            for (int j = 0; j < SLICES; j++) {
                short a = (short) (i * stride + j);
                short b = (short) (a + stride);
                short c = (short) (a + 1);
                short d = (short) (b + 1);

                indices[idx++] = a;
                indices[idx++] = b;
                indices[idx++] = c;

                indices[idx++] = c;
                indices[idx++] = b;
                indices[idx++] = d;
            }
        }
        indexBuffer.put(indices).position(0);
    }

    /** Compiles the OpenGL ES 2.0 stem shader program on the GL thread. */
    public void createOnGlThread() {
        program = ShaderUtil.createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        mvpUniform = GLES20.glGetUniformLocation(program, "u_MvpMatrix");
        modelUniform = GLES20.glGetUniformLocation(program, "u_ModelMatrix");
        posAttrib = GLES20.glGetAttribLocation(program, "a_Position");
        normalAttrib = GLES20.glGetAttribLocation(program, "a_Normal");
        alongAttrib = GLES20.glGetAttribLocation(program, "a_Along");
    }

    /** Computes the 3D position of the top tip of the stem for leaf attachment. */
    public void getTipPosition(float progress, float[] outTipPos) {
        evaluateSpine(1.0f, Math.max(0.0f, Math.min(1.0f, progress)), outTipPos);
    }

    /** Draws the emerging green stem at the anchor's pose. */
    public void drawStem(float[] modelMatrix, float[] viewProjectionMatrix, float progress) {
        if (progress <= 0.01f) {
            return;
        }
        if (Math.abs(progress - lastBuiltProgress) > 0.002f) {
            rebuildGeometry(progress);
            lastBuiltProgress = progress;
        }

        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, modelMatrix, 0);

        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvpMatrix, 0);
        GLES20.glUniformMatrix4fv(modelUniform, 1, false, modelMatrix, 0);

        vertexBuffer.position(0);
        GLES20.glVertexAttribPointer(posAttrib, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer);
        GLES20.glEnableVertexAttribArray(posAttrib);

        normalBuffer.position(0);
        GLES20.glVertexAttribPointer(normalAttrib, 3, GLES20.GL_FLOAT, false, 0, normalBuffer);
        GLES20.glEnableVertexAttribArray(normalAttrib);

        alongBuffer.position(0);
        GLES20.glVertexAttribPointer(alongAttrib, 1, GLES20.GL_FLOAT, false, 0, alongBuffer);
        GLES20.glEnableVertexAttribArray(alongAttrib);

        indexBuffer.position(0);
        GLES20.glDrawElements(
                GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer);

        GLES20.glDisableVertexAttribArray(posAttrib);
        GLES20.glDisableVertexAttribArray(normalAttrib);
        GLES20.glDisableVertexAttribArray(alongAttrib);
    }

    private void rebuildGeometry(float progress) {
        int stride = SLICES + 1;
        float[] pos = new float[3];
        float[] nextPos = new float[3];
        float[] prevPos = new float[3];
        float[] tangent = new float[3];
        float[] sideA = new float[3];
        float[] sideB = new float[3];

        for (int i = 0; i <= SEGMENTS; i++) {
            float s = (float) i / SEGMENTS;
            evaluateSpine(s, progress, pos);
            evaluateSpine(Math.min(1.0f, s + 0.02f), progress, nextPos);
            evaluateSpine(Math.max(0.0f, s - 0.02f), progress, prevPos);

            tangent[0] = nextPos[0] - prevPos[0];
            tangent[1] = nextPos[1] - prevPos[1];
            tangent[2] = nextPos[2] - prevPos[2];
            normalize(tangent);

            cross(tangent[0], tangent[1], tangent[2], 0.0f, 0.0f, 1.0f, sideA);
            normalize(sideA);
            cross(sideA[0], sideA[1], sideA[2], tangent[0], tangent[1], tangent[2], sideB);
            normalize(sideB);

            float thicknessScale = 0.55f + 0.45f * progress;
            float radius = (0.0066f - 0.0030f * s) * thicknessScale;
            if (i == SEGMENTS) {
                // Keep tip collar slightly fuller so both leaf petioles attach seamlessly.
                radius *= 0.80f;
            }

            for (int j = 0; j <= SLICES; j++) {
                double angle = 2.0 * Math.PI * j / SLICES;
                float cosA = (float) Math.cos(angle);
                float sinA = (float) Math.sin(angle);

                float nx = sideA[0] * cosA + sideB[0] * sinA;
                float ny = sideA[1] * cosA + sideB[1] * sinA;
                float nz = sideA[2] * cosA + sideB[2] * sinA;

                int vIndex = i * stride + j;
                int vOffset = vIndex * 3;
                vertices[vOffset] = pos[0] + radius * nx;
                vertices[vOffset + 1] = pos[1] + radius * ny;
                vertices[vOffset + 2] = pos[2] + radius * nz;

                normals[vOffset] = nx;
                normals[vOffset + 1] = ny;
                normals[vOffset + 2] = nz;

                alongCoords[vIndex] = s;
            }
        }

        vertexBuffer.clear();
        vertexBuffer.put(vertices).position(0);

        normalBuffer.clear();
        normalBuffer.put(normals).position(0);

        alongBuffer.clear();
        alongBuffer.put(alongCoords).position(0);
    }

    private void evaluateSpine(float s, float progress, float[] out) {
        float height = 0.220f * progress;
        float u = s * progress;

        // Emerges from the seed's upper crease with a gentle botanical arch that straightens.
        float archOffset = (1.0f - 0.55f * progress) * 0.024f * (float) Math.sin(Math.PI * u);
        out[0] = 0.004f * (1.0f - s) + archOffset;
        out[1] = 0.014f + height * s;
        out[2] = 0.005f * (float) Math.sin(Math.PI * 1.4 * u);
    }

    private static void cross(
            float ax, float ay, float az, float bx, float by, float bz, float[] out) {
        out[0] = ay * bz - az * by;
        out[1] = az * bx - ax * bz;
        out[2] = ax * by - ay * bx;
    }

    private static void normalize(float[] v) {
        float len = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len > 1e-6f) {
            v[0] /= len;
            v[1] /= len;
            v[2] /= len;
        } else {
            v[0] = 0.0f;
            v[1] = 1.0f;
            v[2] = 0.0f;
        }
    }
}

