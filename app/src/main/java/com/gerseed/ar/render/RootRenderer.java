package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Procedurally builds and animates a 3D taproot and two lateral rootlets
 * growing downward from the base of the anchored seed.
 */
public class RootRenderer {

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
            "    vec3 baseTan = vec3(0.70, 0.60, 0.44);\n" +
            "    vec3 tipCream = vec3(0.86, 0.81, 0.66);\n" +
            "    vec3 baseColor = mix(baseTan, tipCream, smoothstep(0.15, 0.95, v_Along));\n" +
            "\n" +
            "    float hemi = 0.5 + 0.5 * n.y;\n" +
            "    vec3 ambient = mix(vec3(0.22, 0.18, 0.14), vec3(0.38, 0.34, 0.28), hemi);\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    float diff = max(0.0, (dot(n, keyDir) + 0.25) / 1.25);\n" +
            "    vec3 lit = baseColor * (ambient + vec3(0.82, 0.78, 0.72) * diff);\n" +
            "    gl_FragColor = vec4(lit, 1.0);\n" +
            "}";

    private static final int SEGMENTS = 20;
    private static final int SLICES = 10;
    private static final int MAX_BRANCHES = 4;
    private static final int FLOAT_BYTES = 4;
    private static final int SHORT_BYTES = 2;

    private final int maxVertices = (SEGMENTS + 1) * (SLICES + 1) * MAX_BRANCHES;
    private final int maxIndices = SEGMENTS * SLICES * 6 * MAX_BRANCHES;

    private final float[] vertices = new float[maxVertices * 3];
    private final float[] normals = new float[maxVertices * 3];
    private final float[] alongCoords = new float[maxVertices];
    private final short[] indices = new short[maxIndices];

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

    private int activeIndexCount = 0;
    private float lastBuiltProgress = -1.0f;

    public RootRenderer() {
        vertexBuffer = ByteBuffer.allocateDirect(vertices.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        normalBuffer = ByteBuffer.allocateDirect(normals.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        alongBuffer = ByteBuffer.allocateDirect(alongCoords.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        indexBuffer = ByteBuffer.allocateDirect(indices.length * SHORT_BYTES)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
    }

    /** Compiles the OpenGL ES 2.0 root shader program on the GL thread. */
    public void createOnGlThread() {
        program = ShaderUtil.createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        mvpUniform = GLES20.glGetUniformLocation(program, "u_MvpMatrix");
        modelUniform = GLES20.glGetUniformLocation(program, "u_ModelMatrix");
        posAttrib = GLES20.glGetAttribLocation(program, "a_Position");
        normalAttrib = GLES20.glGetAttribLocation(program, "a_Normal");
        alongAttrib = GLES20.glGetAttribLocation(program, "a_Along");
    }

    /** Draws the downward-growing 3D root and lateral rootlets at the anchor's pose. */
    public void drawRoot(float[] modelMatrix, float[] viewProjectionMatrix, float progress) {
        if (progress <= 0.01f) {
            return;
        }
        if (Math.abs(progress - lastBuiltProgress) > 0.002f) {
            rebuildGeometry(progress);
            lastBuiltProgress = progress;
        }
        if (activeIndexCount <= 0) {
            return;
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
                GLES20.GL_TRIANGLES, activeIndexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer);

        GLES20.glDisableVertexAttribArray(posAttrib);
        GLES20.glDisableVertexAttribArray(normalAttrib);
        GLES20.glDisableVertexAttribArray(alongAttrib);
    }

    private void rebuildGeometry(float progress) {
        int[] counts = new int[]{0, 0}; // [vertexOffset, indexOffset]

        // Primary radicle emerging from the seed and plunging downward into the soil.
        appendRootBranch(0, progress, 0.0042f, counts);

        // Three lateral crown roots spreading across the soil mound and diving beneath it.
        if (progress > 0.30f) {
            float branch1Progress = Math.min(1.0f, (progress - 0.30f) / 0.55f);
            appendRootBranch(1, branch1Progress, 0.0024f, counts);
        }
        if (progress > 0.45f) {
            float branch2Progress = Math.min(1.0f, (progress - 0.45f) / 0.50f);
            appendRootBranch(2, branch2Progress, 0.0021f, counts);
        }
        if (progress > 0.58f) {
            float branch3Progress = Math.min(1.0f, (progress - 0.58f) / 0.42f);
            appendRootBranch(3, branch3Progress, 0.0018f, counts);
        }

        int vertexCount = counts[0];
        activeIndexCount = counts[1];

        vertexBuffer.clear();
        vertexBuffer.put(vertices, 0, vertexCount * 3).position(0);

        normalBuffer.clear();
        normalBuffer.put(normals, 0, vertexCount * 3).position(0);

        alongBuffer.clear();
        alongBuffer.put(alongCoords, 0, vertexCount).position(0);

        indexBuffer.clear();
        indexBuffer.put(indices, 0, activeIndexCount).position(0);
    }

    private void appendRootBranch(
            int branchId, float progress, float baseRadius, int[] counts) {
        int baseVertex = counts[0];
        int indexOffset = counts[1];
        int stride = SLICES + 1;

        float[] pos = new float[3];
        float[] nextPos = new float[3];
        float[] prevPos = new float[3];
        float[] tangent = new float[3];
        float[] sideA = new float[3];
        float[] sideB = new float[3];

        for (int i = 0; i <= SEGMENTS; i++) {
            float s = (float) i / SEGMENTS;
            float u = s * progress;

            evaluateBranchPoint(branchId, u, pos);
            evaluateBranchPoint(branchId, Math.min(progress, u + 0.01f), nextPos);
            evaluateBranchPoint(branchId, Math.max(0.0f, u - 0.01f), prevPos);

            tangent[0] = nextPos[0] - prevPos[0];
            tangent[1] = nextPos[1] - prevPos[1];
            tangent[2] = nextPos[2] - prevPos[2];
            normalize(tangent);

            // Build orthonormal basis (sideA, sideB) perpendicular to tangent.
            float refX = Math.abs(tangent[0]) < 0.8f ? 1.0f : 0.0f;
            float refZ = Math.abs(tangent[0]) < 0.8f ? 0.0f : 1.0f;
            cross(tangent[0], tangent[1], tangent[2], refX, 0.0f, refZ, sideA);
            normalize(sideA);
            cross(sideA[0], sideA[1], sideA[2], tangent[0], tangent[1], tangent[2], sideB);
            normalize(sideB);

            // Taper smoothly to a sharp tip at the end of the growing root.
            float radius = baseRadius * (1.0f - s) * (0.45f + 0.55f * progress);
            if (i == SEGMENTS) {
                radius = 0.0f;
            }

            for (int j = 0; j <= SLICES; j++) {
                double angle = 2.0 * Math.PI * j / SLICES;
                float cosA = (float) Math.cos(angle);
                float sinA = (float) Math.sin(angle);

                float nx = sideA[0] * cosA + sideB[0] * sinA;
                float ny = sideA[1] * cosA + sideB[1] * sinA;
                float nz = sideA[2] * cosA + sideB[2] * sinA;

                int vIndex = baseVertex + i * stride + j;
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

        for (int i = 0; i < SEGMENTS; i++) {
            for (int j = 0; j < SLICES; j++) {
                short a = (short) (baseVertex + i * stride + j);
                short b = (short) (a + stride);
                short c = (short) (a + 1);
                short d = (short) (b + 1);

                indices[indexOffset++] = a;
                indices[indexOffset++] = b;
                indices[indexOffset++] = c;

                indices[indexOffset++] = c;
                indices[indexOffset++] = b;
                indices[indexOffset++] = d;
            }
        }

        counts[0] = baseVertex + (SEGMENTS + 1) * stride;
        counts[1] = indexOffset;
    }

    private void evaluateBranchPoint(int branchId, float u, float[] out) {
        if (branchId == 0) {
            // Primary radicle emerging directly under the seed and plunging into the soil.
            out[0] = -0.003f - 0.006f * (float) Math.sin(u * Math.PI * 0.8);
            out[1] = 0.001f - 0.052f * u;
            out[2] = 0.003f * (float) Math.sin(u * 3.0);
        } else if (branchId == 1) {
            // Left lateral root branching from beneath the soil surface downward.
            out[0] = -0.003f - 0.022f * u;
            out[1] = -0.002f - 0.038f * u;
            out[2] = 0.002f + 0.016f * u;
        } else if (branchId == 2) {
            // Right lateral root angling downward inside the soil.
            out[0] = 0.003f + 0.021f * u;
            out[1] = -0.002f - 0.036f * u;
            out[2] = -0.002f - 0.015f * u;
        } else {
            // Back secondary rootlet staying cleanly submerged below soil level.
            out[0] = 0.001f - 0.016f * u;
            out[1] = -0.003f - 0.034f * u;
            out[2] = -0.003f - 0.018f * u;
        }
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
            v[1] = -1.0f;
            v[2] = 0.0f;
        }
    }
}

