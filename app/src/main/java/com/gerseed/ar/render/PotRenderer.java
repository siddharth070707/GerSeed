package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Procedurally builds and renders a realistic miniature terracotta flower pot
 * with a thick rounded upper rim, tapered ceramic walls, visible inner collar,
 * bottom drainage hole, natural clay variations, and a soft contact shadow.
 */
public class PotRenderer {

    /** World-space height (in meters) of the soil surface inside the pot. */
    public static final float SOIL_SURFACE_Y = 0.108f;
    /** Maximum radius (in meters) of the pot's inner wall at SOIL_SURFACE_Y. */
    public static final float SOIL_RADIUS = 0.083f;

    private static final String POT_VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "uniform mat4 u_ModelMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "attribute vec3 a_Normal;\n" +
            "attribute vec2 a_Uv;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec3 v_LocalPos;\n" +
            "varying vec2 v_Uv;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "    v_WorldNormal = normalize((u_ModelMatrix * vec4(a_Normal, 0.0)).xyz);\n" +
            "    v_LocalPos = a_Position;\n" +
            "    v_Uv = a_Uv;\n" +
            "}";

    private static final String POT_FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec3 v_LocalPos;\n" +
            "varying vec2 v_Uv;\n" +
            "void main() {\n" +
            "    vec3 n = normalize(v_WorldNormal);\n" +
            "    float u = v_Uv.x;\n" +
            "    float h = clamp(v_LocalPos.y / 0.138, 0.0, 1.0);\n" +
            "    float radial = length(v_LocalPos.xz);\n" +
            "\n" +
            "    // Earthy kiln-fired terracotta palette with subtle mineral & weathering tones.\n" +
            "    vec3 clayBase = vec3(0.65, 0.34, 0.21);\n" +
            "    vec3 clayWarm = vec3(0.74, 0.42, 0.27);\n" +
            "    vec3 clayDeep = vec3(0.45, 0.21, 0.13);\n" +
            "    vec3 mineralDust = vec3(0.76, 0.63, 0.54);\n" +
            "\n" +
            "    float angle = u * 6.2831853;\n" +
            "    float coarseNoise = 0.5 + 0.5 * sin(v_LocalPos.x * 130.0 + cos(v_LocalPos.z * 145.0) * 1.9)\n" +
            "                      * cos(v_LocalPos.y * 120.0 + sin(angle * 7.0));\n" +
            "    float finePores = 0.5 + 0.5 * sin(v_LocalPos.x * 360.0 + v_LocalPos.z * 340.0)\n" +
            "                    * cos(v_LocalPos.y * 390.0 - angle * 18.0);\n" +
            "    float wheelBand = 0.5 + 0.5 * sin(v_LocalPos.y * 210.0 + 0.4 * sin(angle * 3.0));\n" +
            "\n" +
            "    float rimZone = smoothstep(0.76, 0.94, h);\n" +
            "    float footZone = 1.0 - smoothstep(0.0, 0.22, h);\n" +
            "\n" +
            "    vec3 albedo = mix(clayBase, clayWarm, 0.22 * wheelBand + 0.24 * rimZone);\n" +
            "    albedo = mix(albedo, clayDeep, 0.20 * coarseNoise + 0.26 * footZone);\n" +
            "    albedo = mix(albedo, clayDeep * 0.82, 0.14 * smoothstep(0.70, 0.96, finePores));\n" +
            "    // Subtle natural mineral efflorescence near the collar.\n" +
            "    albedo = mix(albedo, mineralDust, 0.12 * rimZone * coarseNoise);\n" +
            "\n" +
            "    // Darken inner bottom drainage well.\n" +
            "    float drainMask = (1.0 - smoothstep(0.011, 0.022, radial))\n" +
            "                    * (1.0 - smoothstep(0.010, 0.026, v_LocalPos.y));\n" +
            "    albedo = mix(albedo, vec3(0.08, 0.05, 0.04), drainMask);\n" +
            "\n" +
            "    // Consistent soft hemisphere + key + fill lighting (matte clay, no plastic glow).\n" +
            "    float hemi = 0.5 + 0.5 * n.y;\n" +
            "    vec3 ambient = mix(vec3(0.24, 0.18, 0.15), vec3(0.42, 0.38, 0.34), hemi);\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    float keyDiff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);\n" +
            "    vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));\n" +
            "    float fillDiff = max(0.0, dot(n, fillDir)) * 0.22;\n" +
            "\n" +
            "    vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));\n" +
            "    float ndh = max(0.0, dot(n, halfVec));\n" +
            "    float s2 = ndh * ndh;\n" +
            "    float spec = (s2 * s2) * 0.045;\n" +
            "\n" +
            "    // Contact occlusion near the table and inside the rim undercut.\n" +
            "    float footAo = mix(0.68, 1.0, smoothstep(0.0, 0.018, v_LocalPos.y));\n" +
            "    float underRimAo = 1.0 - 0.22 * exp(-((h - 0.78) * (h - 0.78)) / 0.0012);\n" +
            "\n" +
            "    vec3 lit = albedo * (ambient + vec3(0.84, 0.80, 0.75) * keyDiff + fillDiff)\n" +
            "             * footAo * underRimAo + vec3(0.95, 0.86, 0.78) * spec;\n" +
            "    gl_FragColor = vec4(lit, 1.0);\n" +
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
            "varying float v_Radial;\n" +
            "void main() {\n" +
            "    float d = clamp(v_Radial, 0.0, 1.0);\n" +
            "    float falloff = 1.0 - d;\n" +
            "    // Dense inner contact shadow under foot + soft wide ambient penumbra.\n" +
            "    float contact = 0.32 * (1.0 - smoothstep(0.42, 0.72, d));\n" +
            "    float penumbra = 0.22 * falloff * falloff;\n" +
            "    gl_FragColor = vec4(0.02, 0.02, 0.01, contact + penumbra);\n" +
            "}";

    // Smooth 30-point ceramic cross-section (radius, y) in meters.
    private static final float[][] PROFILE = {
            {0.000f, 0.006f},
            {0.013f, 0.006f},
            {0.014f, 0.000f},
            {0.062f, 0.000f},
            {0.066f, 0.002f},
            {0.068f, 0.006f},
            {0.072f, 0.022f},
            {0.077f, 0.046f},
            {0.083f, 0.072f},
            {0.089f, 0.096f},
            {0.092f, 0.105f},
            {0.098f, 0.107f},
            {0.102f, 0.110f},
            {0.104f, 0.116f},
            {0.105f, 0.123f},
            {0.104f, 0.130f},
            {0.101f, 0.135f},
            {0.096f, 0.138f},
            {0.091f, 0.136f},
            {0.088f, 0.131f},
            {0.086f, 0.122f},
            {0.085f, 0.110f},
            {0.083f, 0.098f},
            {0.076f, 0.066f},
            {0.067f, 0.024f},
            {0.062f, 0.014f},
            {0.016f, 0.014f},
            {0.013f, 0.006f}
    };

    private static final int SLICES = 56;
    private static final int SHADOW_SLICES = 40;
    private static final int FLOAT_BYTES = 4;
    private static final int SHORT_BYTES = 2;

    private FloatBuffer vertexBuffer;
    private FloatBuffer normalBuffer;
    private FloatBuffer uvBuffer;
    private ShortBuffer indexBuffer;
    private int indexCount = 0;

    private FloatBuffer shadowPosBuffer;
    private FloatBuffer shadowRadialBuffer;
    private int shadowVertexCount = 0;

    private int potProgram = -1;
    private int potMvpUniform = -1;
    private int potModelUniform = -1;
    private int potPosAttrib = -1;
    private int potNormalAttrib = -1;
    private int potUvAttrib = -1;

    private int shadowProgram = -1;
    private int shadowMvpUniform = -1;
    private int shadowPosAttrib = -1;
    private int shadowRadialAttrib = -1;

    private final float[] mvpMatrix = new float[16];

    public PotRenderer() {
        buildPotMesh();
        buildShadowDisc();
    }

    private void buildPotMesh() {
        int rings = PROFILE.length;
        int stride = SLICES + 1;
        int vertexCount = rings * stride;

        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float[] uvs = new float[vertexCount * 2];

        int vIdx = 0;
        int uvIdx = 0;
        for (int i = 0; i < rings; i++) {
            float r = PROFILE[i][0];
            float y = PROFILE[i][1];
            float v = (float) i / (rings - 1);

            for (int j = 0; j <= SLICES; j++) {
                float u = (float) j / SLICES;
                double theta = 2.0 * Math.PI * u;
                float cosT = (float) Math.cos(theta);
                float sinT = (float) Math.sin(theta);

                vertices[vIdx] = r * cosT;
                vertices[vIdx + 1] = y;
                vertices[vIdx + 2] = r * sinT;

                uvs[uvIdx] = u;
                uvs[uvIdx + 1] = v;

                vIdx += 3;
                uvIdx += 2;
            }
        }

        short[] indices = new short[(rings - 1) * SLICES * 6];
        int idx = 0;
        for (int i = 0; i < rings - 1; i++) {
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
        indexCount = indices.length;

        computeSmoothNormals(vertices, indices, normals, rings, stride);

        vertexBuffer = ByteBuffer.allocateDirect(vertices.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertexBuffer.put(vertices).position(0);

        normalBuffer = ByteBuffer.allocateDirect(normals.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        normalBuffer.put(normals).position(0);

        uvBuffer = ByteBuffer.allocateDirect(uvs.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        uvBuffer.put(uvs).position(0);

        indexBuffer = ByteBuffer.allocateDirect(indices.length * SHORT_BYTES)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        indexBuffer.put(indices).position(0);
    }

    private void computeSmoothNormals(
            float[] vertices, short[] indices, float[] normals, int rings, int stride) {
        for (int i = 0; i < indices.length; i += 3) {
            int ia = (indices[i] & 0xFFFF) * 3;
            int ib = (indices[i + 1] & 0xFFFF) * 3;
            int ic = (indices[i + 2] & 0xFFFF) * 3;

            float abX = vertices[ib] - vertices[ia];
            float abY = vertices[ib + 1] - vertices[ia + 1];
            float abZ = vertices[ib + 2] - vertices[ia + 2];

            float acX = vertices[ic] - vertices[ia];
            float acY = vertices[ic + 1] - vertices[ia + 1];
            float acZ = vertices[ic + 2] - vertices[ia + 2];

            float nx = abY * acZ - abZ * acY;
            float ny = abZ * acX - abX * acZ;
            float nz = abX * acY - abY * acX;

            normals[ia] += nx;
            normals[ia + 1] += ny;
            normals[ia + 2] += nz;

            normals[ib] += nx;
            normals[ib + 1] += ny;
            normals[ib + 2] += nz;

            normals[ic] += nx;
            normals[ic + 1] += ny;
            normals[ic + 2] += nz;
        }

        // Merge seam normals at theta = 0 and theta = 2*PI.
        for (int i = 0; i < rings; i++) {
            int first = (i * stride) * 3;
            int last = (i * stride + SLICES) * 3;
            float sx = normals[first] + normals[last];
            float sy = normals[first + 1] + normals[last + 1];
            float sz = normals[first + 2] + normals[last + 2];
            normals[first] = sx;
            normals[first + 1] = sy;
            normals[first + 2] = sz;
            normals[last] = sx;
            normals[last + 1] = sy;
            normals[last + 2] = sz;
        }

        for (int k = 0; k < normals.length; k += 3) {
            float nx = normals[k];
            float ny = normals[k + 1];
            float nz = normals[k + 2];
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len > 1e-6f) {
                normals[k] = nx / len;
                normals[k + 1] = ny / len;
                normals[k + 2] = nz / len;
            } else {
                normals[k] = 0.0f;
                normals[k + 1] = 1.0f;
                normals[k + 2] = 0.0f;
            }
        }
    }

    private void buildShadowDisc() {
        shadowVertexCount = SHADOW_SLICES + 2;
        float[] verts = new float[shadowVertexCount * 3];
        float[] radials = new float[shadowVertexCount];

        verts[0] = 0.0f;
        verts[1] = 0.001f;
        verts[2] = 0.0f;
        radials[0] = 0.0f;

        float radius = 0.118f;
        for (int i = 0; i <= SHADOW_SLICES; i++) {
            double angle = 2.0 * Math.PI * i / SHADOW_SLICES;
            int offset = (i + 1) * 3;
            verts[offset] = (float) (radius * Math.cos(angle));
            verts[offset + 1] = 0.001f;
            verts[offset + 2] = (float) (radius * Math.sin(angle));
            radials[i + 1] = 1.0f;
        }

        shadowPosBuffer = ByteBuffer.allocateDirect(verts.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        shadowPosBuffer.put(verts).position(0);

        shadowRadialBuffer = ByteBuffer.allocateDirect(radials.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        shadowRadialBuffer.put(radials).position(0);
    }

    /** Compiles the terracotta pot and grounding shadow OpenGL ES 2.0 programs. */
    public void createOnGlThread() {
        potProgram = ShaderUtil.createProgram(POT_VERTEX_SHADER, POT_FRAGMENT_SHADER);
        potMvpUniform = GLES20.glGetUniformLocation(potProgram, "u_MvpMatrix");
        potModelUniform = GLES20.glGetUniformLocation(potProgram, "u_ModelMatrix");
        potPosAttrib = GLES20.glGetAttribLocation(potProgram, "a_Position");
        potNormalAttrib = GLES20.glGetAttribLocation(potProgram, "a_Normal");
        potUvAttrib = GLES20.glGetAttribLocation(potProgram, "a_Uv");

        shadowProgram = ShaderUtil.createProgram(SHADOW_VERTEX_SHADER, SHADOW_FRAGMENT_SHADER);
        shadowMvpUniform = GLES20.glGetUniformLocation(shadowProgram, "u_MvpMatrix");
        shadowPosAttrib = GLES20.glGetAttribLocation(shadowProgram, "a_Position");
        shadowRadialAttrib = GLES20.glGetAttribLocation(shadowProgram, "a_Radial");
    }

    /** Renders the 3D terracotta pot at the ARCore anchor pose. */
    public void drawPot(float[] modelMatrix, float[] viewProjectionMatrix) {
        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, modelMatrix, 0);

        GLES20.glUseProgram(potProgram);
        GLES20.glUniformMatrix4fv(potMvpUniform, 1, false, mvpMatrix, 0);
        GLES20.glUniformMatrix4fv(potModelUniform, 1, false, modelMatrix, 0);

        vertexBuffer.position(0);
        GLES20.glVertexAttribPointer(potPosAttrib, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer);
        GLES20.glEnableVertexAttribArray(potPosAttrib);

        normalBuffer.position(0);
        GLES20.glVertexAttribPointer(potNormalAttrib, 3, GLES20.GL_FLOAT, false, 0, normalBuffer);
        GLES20.glEnableVertexAttribArray(potNormalAttrib);

        uvBuffer.position(0);
        GLES20.glVertexAttribPointer(potUvAttrib, 2, GLES20.GL_FLOAT, false, 0, uvBuffer);
        GLES20.glEnableVertexAttribArray(potUvAttrib);

        indexBuffer.position(0);
        GLES20.glDrawElements(
                GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer);

        GLES20.glDisableVertexAttribArray(potPosAttrib);
        GLES20.glDisableVertexAttribArray(potNormalAttrib);
        GLES20.glDisableVertexAttribArray(potUvAttrib);
    }

    /** Renders the soft contact shadow beneath the pot on the real-world surface. */
    public void drawShadow(float[] modelMatrix, float[] viewProjectionMatrix) {
        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, modelMatrix, 0);

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        GLES20.glUseProgram(shadowProgram);
        GLES20.glUniformMatrix4fv(shadowMvpUniform, 1, false, mvpMatrix, 0);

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
}
