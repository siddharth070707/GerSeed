package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Procedurally builds and renders a realistic 3D watering can (tapered rounded vessel,
 * curved handle, long curved spout, brass sprinkler rose nozzle, and floor shadow).
 */
public class WateringCanRenderer {

    /** Exact local position of the sprinkler rose face center (in meters). */
    public static final float[] NOZZLE_LOCAL_POS = {-0.125f, 0.105f, 0.0f, 1.0f};

    private static final String CAN_VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "uniform mat4 u_ModelMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "attribute vec3 a_Normal;\n" +
            "attribute vec2 a_Uv;\n" +
            "attribute float a_Part;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec2 v_Uv;\n" +
            "varying float v_Part;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "    v_WorldNormal = normalize((u_ModelMatrix * vec4(a_Normal, 0.0)).xyz);\n" +
            "    v_Uv = a_Uv;\n" +
            "    v_Part = a_Part;\n" +
            "}";

    private static final String CAN_FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "uniform float u_Alpha;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec2 v_Uv;\n" +
            "varying float v_Part;\n" +
            "void main() {\n" +
            "    vec3 n = normalize(v_WorldNormal);\n" +
            "    vec3 albedo;\n" +
            "    float specPower = 0.18;\n" +
            "\n" +
            "    if (v_Part > 1.5) {\n" +
            "        // Dark recessed interior of the watering can.\n" +
            "        albedo = vec3(0.08, 0.14, 0.12);\n" +
            "        specPower = 0.04;\n" +
            "    } else if (v_Part > 0.5) {\n" +
            "        // Brushed warm brass sprinkler rose nozzle with subtle sprinkler holes on face.\n" +
            "        vec3 brass = vec3(0.76, 0.62, 0.34);\n" +
            "        float holePattern = sin(v_Uv.x * 38.0) * cos(v_Uv.y * 38.0);\n" +
            "        float holeMask = step(0.45, v_Uv.y) * smoothstep(0.55, 0.85, holePattern);\n" +
            "        albedo = mix(brass, vec3(0.18, 0.14, 0.09), 0.72 * holeMask);\n" +
            "        specPower = 0.32;\n" +
            "    } else {\n" +
            "        // Powder-coated garden sage-teal body, handle, and spout.\n" +
            "        vec3 sageMain = vec3(0.20, 0.46, 0.34);\n" +
            "        vec3 sageLight = vec3(0.28, 0.56, 0.42);\n" +
            "        albedo = mix(sageMain, sageLight, 0.30 * clamp(v_Uv.y, 0.0, 1.0));\n" +
            "        specPower = 0.16;\n" +
            "    }\n" +
            "\n" +
            "    float hemi = 0.5 + 0.5 * n.y;\n" +
            "    vec3 ambient = mix(vec3(0.20, 0.22, 0.20), vec3(0.40, 0.42, 0.40), hemi);\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    float diff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);\n" +
            "    vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));\n" +
            "    float fillDiff = max(0.0, dot(n, fillDir)) * 0.22;\n" +
            "\n" +
            "    vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));\n" +
            "    float ndh = max(0.0, dot(n, halfVec));\n" +
            "    float s2 = ndh * ndh;\n" +
            "    float spec = (s2 * s2 * s2) * specPower;\n" +
            "\n" +
            "    vec3 lit = albedo * (ambient + vec3(0.86, 0.84, 0.80) * diff + fillDiff)\n" +
            "             + vec3(0.96, 0.96, 0.92) * spec;\n" +
            "    gl_FragColor = vec4(lit, u_Alpha);\n" +
            "}";

    private static final String SHADOW_VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "attribute float a_Radial;\n" +
            "varying float v_Radial;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "    v_Radial = a_Radial;\n" +
            "}";

    private static final String SHADOW_FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "uniform float u_Alpha;\n" +
            "varying float v_Radial;\n" +
            "void main() {\n" +
            "    float d = clamp(v_Radial, 0.0, 1.0);\n" +
            "    float falloff = 1.0 - d;\n" +
            "    float alpha = u_Alpha * 0.36 * falloff * falloff;\n" +
            "    gl_FragColor = vec4(0.02, 0.02, 0.01, alpha);\n" +
            "}";

    // Cross-section profile (radius, y, partId) for the rounded watering can body.
    private static final float[][] BODY_PROFILE = {
            {0.000f, 0.000f, 0.0f},
            {0.039f, 0.000f, 0.0f},
            {0.043f, 0.004f, 0.0f},
            {0.044f, 0.024f, 0.0f},
            {0.042f, 0.062f, 0.0f},
            {0.039f, 0.088f, 0.0f},
            {0.035f, 0.098f, 0.0f},
            {0.029f, 0.104f, 0.0f},
            {0.031f, 0.108f, 1.0f},
            {0.027f, 0.109f, 1.0f},
            {0.025f, 0.103f, 2.0f},
            {0.027f, 0.086f, 2.0f},
            {0.000f, 0.086f, 2.0f}
    };

    private static final int BODY_SLICES = 32;
    private static final int TUBE_SEGMENTS = 18;
    private static final int TUBE_SLICES = 10;
    private static final int ROSE_SLICES = 18;
    private static final int SHADOW_SLICES = 28;
    private static final int FLOAT_BYTES = 4;
    private static final int SHORT_BYTES = 2;

    private FloatBuffer posBuffer;
    private FloatBuffer normalBuffer;
    private FloatBuffer uvBuffer;
    private FloatBuffer partBuffer;
    private ShortBuffer indexBuffer;
    private int indexCount = 0;

    private FloatBuffer shadowPosBuffer;
    private FloatBuffer shadowRadialBuffer;
    private int shadowVertexCount = 0;

    private int canProgram = -1;
    private int canMvpUniform = -1;
    private int canModelUniform = -1;
    private int canAlphaUniform = -1;
    private int canPosAttrib = -1;
    private int canNormalAttrib = -1;
    private int canUvAttrib = -1;
    private int canPartAttrib = -1;

    private int shadowProgram = -1;
    private int shadowMvpUniform = -1;
    private int shadowAlphaUniform = -1;
    private int shadowPosAttrib = -1;
    private int shadowRadialAttrib = -1;

    private final float[] shadowModelMatrix = new float[16];
    private final float[] mvpMatrix = new float[16];

    public WateringCanRenderer() {
        buildWateringCanMesh();
        buildShadowDisc();
    }

    private void buildWateringCanMesh() {
        List<Float> posList = new ArrayList<>();
        List<Float> normList = new ArrayList<>();
        List<Float> uvList = new ArrayList<>();
        List<Float> partList = new ArrayList<>();
        List<Short> idxList = new ArrayList<>();

        appendBodyLathe(posList, normList, uvList, partList, idxList);
        appendHandleTube(posList, normList, uvList, partList, idxList);
        appendSpoutTube(posList, normList, uvList, partList, idxList);
        appendSprinklerRose(posList, normList, uvList, partList, idxList);

        float[] posArr = toFloatArray(posList);
        float[] normArr = toFloatArray(normList);
        float[] uvArr = toFloatArray(uvList);
        float[] partArr = toFloatArray(partList);
        short[] idxArr = new short[idxList.size()];
        for (int i = 0; i < idxList.size(); i++) {
            idxArr[i] = idxList.get(i);
        }
        indexCount = idxArr.length;

        posBuffer = toFloatBuffer(posArr);
        normalBuffer = toFloatBuffer(normArr);
        uvBuffer = toFloatBuffer(uvArr);
        partBuffer = toFloatBuffer(partArr);

        indexBuffer = ByteBuffer.allocateDirect(idxArr.length * SHORT_BYTES)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        indexBuffer.put(idxArr).position(0);
    }

    private void appendBodyLathe(
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Short> idxList) {
        int baseVertex = posList.size() / 3;
        int rings = BODY_PROFILE.length;
        int stride = BODY_SLICES + 1;

        for (int i = 0; i < rings; i++) {
            float r = BODY_PROFILE[i][0];
            float y = BODY_PROFILE[i][1];
            float part = BODY_PROFILE[i][2];
            float v = (float) i / (rings - 1);

            for (int j = 0; j <= BODY_SLICES; j++) {
                float u = (float) j / BODY_SLICES;
                double theta = 2.0 * Math.PI * u;
                float cosT = (float) Math.cos(theta);
                float sinT = (float) Math.sin(theta);

                posList.add(r * cosT);
                posList.add(y);
                posList.add(r * sinT);

                normList.add(0.0f);
                normList.add(0.0f);
                normList.add(0.0f);

                uvList.add(u);
                uvList.add(v);
                partList.add(part);
            }
        }

        int startIdx = idxList.size();
        for (int i = 0; i < rings - 1; i++) {
            for (int j = 0; j < BODY_SLICES; j++) {
                short a = (short) (baseVertex + i * stride + j);
                short b = (short) (a + stride);
                short c = (short) (a + 1);
                short d = (short) (b + 1);

                idxList.add(a);
                idxList.add(b);
                idxList.add(c);

                idxList.add(c);
                idxList.add(b);
                idxList.add(d);
            }
        }

        computeSmoothNormalsForRange(posList, normList, idxList, startIdx, baseVertex, rings * stride);
    }

    private void appendHandleTube(
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Short> idxList) {
        float[] p0 = {0.034f, 0.095f, 0.0f};
        float[] p1 = {0.075f, 0.100f, 0.0f};
        float[] p2 = {0.076f, 0.044f, 0.0f};
        float[] p3 = {0.041f, 0.022f, 0.0f};
        appendBezierTube(
                p0, p1, p2, p3, 0.0044f, 0.0044f, 0.0f,
                posList, normList, uvList, partList, idxList);
    }

    private void appendSpoutTube(
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Short> idxList) {
        float[] p0 = {-0.039f, 0.025f, 0.0f};
        float[] p1 = {-0.072f, 0.042f, 0.0f};
        float[] p2 = {-0.095f, 0.094f, 0.0f};
        float[] p3 = {-0.114f, 0.101f, 0.0f};
        appendBezierTube(
                p0, p1, p2, p3, 0.0095f, 0.0048f, 0.0f,
                posList, normList, uvList, partList, idxList);
    }

    private void appendBezierTube(
            float[] p0, float[] p1, float[] p2, float[] p3,
            float startRadius, float endRadius, float partId,
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Short> idxList) {
        int baseVertex = posList.size() / 3;
        int stride = TUBE_SLICES + 1;

        float[] pos = new float[3];
        float[] prevPos = new float[3];
        float[] nextPos = new float[3];
        float[] tangent = new float[3];
        float[] sideA = new float[3];
        float[] sideB = new float[3];

        for (int i = 0; i <= TUBE_SEGMENTS; i++) {
            float t = (float) i / TUBE_SEGMENTS;
            evalBezier(p0, p1, p2, p3, t, pos);
            evalBezier(p0, p1, p2, p3, Math.max(0.0f, t - 0.02f), prevPos);
            evalBezier(p0, p1, p2, p3, Math.min(1.0f, t + 0.02f), nextPos);

            tangent[0] = nextPos[0] - prevPos[0];
            tangent[1] = nextPos[1] - prevPos[1];
            tangent[2] = nextPos[2] - prevPos[2];
            normalize(tangent);

            cross(tangent[0], tangent[1], tangent[2], 0.0f, 0.0f, 1.0f, sideA);
            normalize(sideA);
            cross(sideA[0], sideA[1], sideA[2], tangent[0], tangent[1], tangent[2], sideB);
            normalize(sideB);

            float radius = startRadius + (endRadius - startRadius) * t;
            for (int j = 0; j <= TUBE_SLICES; j++) {
                float u = (float) j / TUBE_SLICES;
                double angle = 2.0 * Math.PI * u;
                float cosA = (float) Math.cos(angle);
                float sinA = (float) Math.sin(angle);

                float nx = sideA[0] * cosA + sideB[0] * sinA;
                float ny = sideA[1] * cosA + sideB[1] * sinA;
                float nz = sideA[2] * cosA + sideB[2] * sinA;

                posList.add(pos[0] + radius * nx);
                posList.add(pos[1] + radius * ny);
                posList.add(pos[2] + radius * nz);

                normList.add(nx);
                normList.add(ny);
                normList.add(nz);

                uvList.add(u);
                uvList.add(t);
                partList.add(partId);
            }
        }

        for (int i = 0; i < TUBE_SEGMENTS; i++) {
            for (int j = 0; j < TUBE_SLICES; j++) {
                short a = (short) (baseVertex + i * stride + j);
                short b = (short) (a + stride);
                short c = (short) (a + 1);
                short d = (short) (b + 1);

                idxList.add(a);
                idxList.add(b);
                idxList.add(c);

                idxList.add(c);
                idxList.add(b);
                idxList.add(d);
            }
        }
    }

    /** Appends the flared brass sprinkler rose at the end of the spout (-0.114, 0.101, 0). */
    private void appendSprinklerRose(
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Short> idxList) {
        int baseVertex = posList.size() / 3;
        int stride = ROSE_SLICES + 1;

        // Axis aligned with the spout tip direction (~20 deg above -X).
        float axX = -0.938f;
        float axY = 0.346f;
        float perpX = -axY;
        float perpY = axX;

        // [distance along axis, radius, vUv]
        float[][] roseSteps = {
                {0.000f, 0.0050f, 0.00f},
                {0.008f, 0.0110f, 0.30f},
                {0.013f, 0.0135f, 0.50f},
                {0.014f, 0.0115f, 0.72f},
                {0.014f, 0.0000f, 1.00f}
        };

        float originX = -0.113f;
        float originY = 0.1005f;
        int rings = roseSteps.length;

        for (int i = 0; i < rings; i++) {
            float dist = roseSteps[i][0];
            float r = roseSteps[i][1];
            float v = roseSteps[i][2];

            float cx = originX + axX * dist;
            float cy = originY + axY * dist;

            for (int j = 0; j <= ROSE_SLICES; j++) {
                float u = (float) j / ROSE_SLICES;
                double theta = 2.0 * Math.PI * u;
                float cosT = (float) Math.cos(theta);
                float sinT = (float) Math.sin(theta);

                float rx = perpX * cosT;
                float ry = perpY * cosT;
                float rz = sinT;

                posList.add(cx + r * rx);
                posList.add(cy + r * ry);
                posList.add(r * rz);

                normList.add(0.0f);
                normList.add(0.0f);
                normList.add(0.0f);

                uvList.add(0.5f + 0.5f * cosT);
                uvList.add(v);
                partList.add(1.0f);
            }
        }

        int startIdx = idxList.size();
        for (int i = 0; i < rings - 1; i++) {
            for (int j = 0; j < ROSE_SLICES; j++) {
                short a = (short) (baseVertex + i * stride + j);
                short b = (short) (a + stride);
                short c = (short) (a + 1);
                short d = (short) (b + 1);

                idxList.add(a);
                idxList.add(b);
                idxList.add(c);

                idxList.add(c);
                idxList.add(b);
                idxList.add(d);
            }
        }

        computeSmoothNormalsForRange(posList, normList, idxList, startIdx, baseVertex, rings * stride);
    }

    private void computeSmoothNormalsForRange(
            List<Float> posList, List<Float> normList, List<Short> idxList,
            int startIdx, int baseVertex, int vertexCount) {
        for (int i = startIdx; i < idxList.size(); i += 3) {
            int ia = idxList.get(i) & 0xFFFF;
            int ib = idxList.get(i + 1) & 0xFFFF;
            int ic = idxList.get(i + 2) & 0xFFFF;

            float ax = posList.get(ia * 3);
            float ay = posList.get(ia * 3 + 1);
            float az = posList.get(ia * 3 + 2);

            float abX = posList.get(ib * 3) - ax;
            float abY = posList.get(ib * 3 + 1) - ay;
            float abZ = posList.get(ib * 3 + 2) - az;

            float acX = posList.get(ic * 3) - ax;
            float acY = posList.get(ic * 3 + 1) - ay;
            float acZ = posList.get(ic * 3 + 2) - az;

            float nx = abY * acZ - abZ * acY;
            float ny = abZ * acX - abX * acZ;
            float nz = abX * acY - abY * acX;

            addNormal(normList, ia, nx, ny, nz);
            addNormal(normList, ib, nx, ny, nz);
            addNormal(normList, ic, nx, ny, nz);
        }

        for (int v = baseVertex; v < baseVertex + vertexCount; v++) {
            int o = v * 3;
            float nx = normList.get(o);
            float ny = normList.get(o + 1);
            float nz = normList.get(o + 2);
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len > 1e-6f) {
                normList.set(o, nx / len);
                normList.set(o + 1, ny / len);
                normList.set(o + 2, nz / len);
            } else {
                normList.set(o, 0.0f);
                normList.set(o + 1, 1.0f);
                normList.set(o + 2, 0.0f);
            }
        }
    }

    private static void addNormal(List<Float> normList, int vIndex, float nx, float ny, float nz) {
        int o = vIndex * 3;
        normList.set(o, normList.get(o) + nx);
        normList.set(o + 1, normList.get(o + 1) + ny);
        normList.set(o + 2, normList.get(o + 2) + nz);
    }

    private void buildShadowDisc() {
        shadowVertexCount = SHADOW_SLICES + 2;
        float[] verts = new float[shadowVertexCount * 3];
        float[] radials = new float[shadowVertexCount];

        verts[0] = 0.0f;
        verts[1] = 0.001f;
        verts[2] = 0.0f;
        radials[0] = 0.0f;

        for (int i = 0; i <= SHADOW_SLICES; i++) {
            double angle = 2.0 * Math.PI * i / SHADOW_SLICES;
            int offset = (i + 1) * 3;
            verts[offset] = (float) Math.cos(angle);
            verts[offset + 1] = 0.001f;
            verts[offset + 2] = (float) Math.sin(angle);
            radials[i + 1] = 1.0f;
        }

        shadowPosBuffer = toFloatBuffer(verts);
        shadowRadialBuffer = toFloatBuffer(radials);
    }

    /** Compiles the OpenGL ES 2.0 watering can and shadow programs on the GL thread. */
    public void createOnGlThread() {
        canProgram = ShaderUtil.createProgram(CAN_VERTEX_SHADER, CAN_FRAGMENT_SHADER);
        canMvpUniform = GLES20.glGetUniformLocation(canProgram, "u_MvpMatrix");
        canModelUniform = GLES20.glGetUniformLocation(canProgram, "u_ModelMatrix");
        canAlphaUniform = GLES20.glGetUniformLocation(canProgram, "u_Alpha");
        canPosAttrib = GLES20.glGetAttribLocation(canProgram, "a_Position");
        canNormalAttrib = GLES20.glGetAttribLocation(canProgram, "a_Normal");
        canUvAttrib = GLES20.glGetAttribLocation(canProgram, "a_Uv");
        canPartAttrib = GLES20.glGetAttribLocation(canProgram, "a_Part");

        shadowProgram = ShaderUtil.createProgram(SHADOW_VERTEX_SHADER, SHADOW_FRAGMENT_SHADER);
        shadowMvpUniform = GLES20.glGetUniformLocation(shadowProgram, "u_MvpMatrix");
        shadowAlphaUniform = GLES20.glGetUniformLocation(shadowProgram, "u_Alpha");
        shadowPosAttrib = GLES20.glGetAttribLocation(shadowProgram, "a_Position");
        shadowRadialAttrib = GLES20.glGetAttribLocation(shadowProgram, "a_Radial");
    }

    /** Renders the 3D watering can using canModelMatrix and fade alpha. */
    public void drawCan(float[] canModelMatrix, float[] viewProjectionMatrix, float alpha) {
        if (alpha <= 0.01f) {
            return;
        }
        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, canModelMatrix, 0);

        boolean blended = alpha < 0.99f;
        if (blended) {
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        }

        GLES20.glUseProgram(canProgram);
        GLES20.glUniformMatrix4fv(canMvpUniform, 1, false, mvpMatrix, 0);
        GLES20.glUniformMatrix4fv(canModelUniform, 1, false, canModelMatrix, 0);
        GLES20.glUniform1f(canAlphaUniform, alpha);

        posBuffer.position(0);
        GLES20.glVertexAttribPointer(canPosAttrib, 3, GLES20.GL_FLOAT, false, 0, posBuffer);
        GLES20.glEnableVertexAttribArray(canPosAttrib);

        normalBuffer.position(0);
        GLES20.glVertexAttribPointer(canNormalAttrib, 3, GLES20.GL_FLOAT, false, 0, normalBuffer);
        GLES20.glEnableVertexAttribArray(canNormalAttrib);

        uvBuffer.position(0);
        GLES20.glVertexAttribPointer(canUvAttrib, 2, GLES20.GL_FLOAT, false, 0, uvBuffer);
        GLES20.glEnableVertexAttribArray(canUvAttrib);

        partBuffer.position(0);
        GLES20.glVertexAttribPointer(canPartAttrib, 1, GLES20.GL_FLOAT, false, 0, partBuffer);
        GLES20.glEnableVertexAttribArray(canPartAttrib);

        indexBuffer.position(0);
        GLES20.glDrawElements(
                GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer);

        GLES20.glDisableVertexAttribArray(canPosAttrib);
        GLES20.glDisableVertexAttribArray(canNormalAttrib);
        GLES20.glDisableVertexAttribArray(canUvAttrib);
        GLES20.glDisableVertexAttribArray(canPartAttrib);

        if (blended) {
            GLES20.glDisable(GLES20.GL_BLEND);
        }
    }

    /** Renders the soft floor shadow directly below the watering can's (x, z) position. */
    public void drawShadow(
            float[] anchorModelMatrix,
            float[] viewProjectionMatrix,
            float canX,
            float canY,
            float canZ,
            float canAlpha) {
        if (canAlpha <= 0.01f) {
            return;
        }
        float heightAtten = 1.0f / (1.0f + Math.max(0.0f, canY) * 5.0f);
        float shadowRadius = 0.064f + 0.020f * (1.0f - heightAtten);

        System.arraycopy(anchorModelMatrix, 0, shadowModelMatrix, 0, 16);
        Matrix.translateM(shadowModelMatrix, 0, canX, 0.0f, canZ);
        Matrix.scaleM(shadowModelMatrix, 0, shadowRadius, 1.0f, shadowRadius * 0.85f);
        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, shadowModelMatrix, 0);

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        GLES20.glUseProgram(shadowProgram);
        GLES20.glUniformMatrix4fv(shadowMvpUniform, 1, false, mvpMatrix, 0);
        GLES20.glUniform1f(shadowAlphaUniform, canAlpha * heightAtten);

        shadowPosBuffer.position(0);
        GLES20.glVertexAttribPointer(shadowPosAttrib, 3, GLES20.GL_FLOAT, false, 0, shadowPosBuffer);
        GLES20.glEnableVertexAttribArray(shadowPosAttrib);

        shadowRadialBuffer.position(0);
        GLES20.glVertexAttribPointer(
                shadowRadialAttrib, 1, GLES20.GL_FLOAT, false, 0, shadowRadialBuffer);
        GLES20.glEnableVertexAttribArray(shadowRadialAttrib);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, shadowVertexCount);

        GLES20.glDisableVertexAttribArray(shadowPosAttrib);
        GLES20.glDisableVertexAttribArray(shadowRadialAttrib);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private static void evalBezier(
            float[] p0, float[] p1, float[] p2, float[] p3, float t, float[] out) {
        float u = 1.0f - t;
        float tt = t * t;
        float uu = u * u;
        float uuu = uu * u;
        float ttt = tt * t;
        for (int k = 0; k < 3; k++) {
            out[k] = uuu * p0[k] + 3.0f * uu * t * p1[k] + 3.0f * u * tt * p2[k] + ttt * p3[k];
        }
    }

    private static float[] toFloatArray(List<Float> list) {
        float[] arr = new float[list.size()];
        for (int i = 0; i < list.size(); i++) {
            arr[i] = list.get(i);
        }
        return arr;
    }

    private static FloatBuffer toFloatBuffer(float[] data) {
        FloatBuffer buf = ByteBuffer.allocateDirect(data.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        buf.put(data).position(0);
        return buf;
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

