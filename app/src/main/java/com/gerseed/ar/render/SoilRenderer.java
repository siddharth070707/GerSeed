package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Procedurally builds and renders rich, uneven dark-brown potting soil inside the pot
 * with organic crumbs/particles, surface depth, and natural moisture darkening.
 */
public class SoilRenderer {

    private static final String VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "uniform mat4 u_ModelMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "attribute vec3 a_Normal;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec3 v_LocalPos;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "    v_WorldNormal = normalize((u_ModelMatrix * vec4(a_Normal, 0.0)).xyz);\n" +
            "    v_LocalPos = a_Position;\n" +
            "}";

    private static final String FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "uniform float u_Moisture;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec3 v_LocalPos;\n" +
            "void main() {\n" +
            "    vec3 n = normalize(v_WorldNormal);\n" +
            "    float r = length(v_LocalPos.xz);\n" +
            "    float rNorm = clamp(r / 0.083, 0.0, 1.0);\n" +
            "\n" +
            "    // Multi-scale procedural potting soil: warm brown loam, dark peat, mineral flecks.\n" +
            "    float clump = 0.5 + 0.5 * sin(v_LocalPos.x * 160.0 + sin(v_LocalPos.z * 185.0) * 2.1)\n" +
            "                * cos(v_LocalPos.z * 155.0 - v_LocalPos.x * 95.0);\n" +
            "    float fineGrain = 0.5 + 0.5 * sin(v_LocalPos.x * 480.0 + v_LocalPos.z * 430.0)\n" +
            "                    * sin(v_LocalPos.z * 520.0 - v_LocalPos.x * 390.0);\n" +
            "    float perlite = smoothstep(0.88, 0.99, sin(v_LocalPos.x * 340.0) * cos(v_LocalPos.z * 370.0));\n" +
            "\n" +
            "    vec3 warmBrown = vec3(0.32, 0.21, 0.14);\n" +
            "    vec3 darkPeat  = vec3(0.19, 0.12, 0.08);\n" +
            "    vec3 sandSpeck = vec3(0.45, 0.34, 0.24);\n" +
            "    vec3 perliteFleck = vec3(0.68, 0.62, 0.54);\n" +
            "\n" +
            "    vec3 dryColor = mix(warmBrown, darkPeat, 0.52 * clump);\n" +
            "    dryColor = mix(dryColor, sandSpeck, 0.28 * smoothstep(0.66, 0.96, fineGrain));\n" +
            "    dryColor = mix(dryColor, perliteFleck, 0.22 * perlite);\n" +
            "\n" +
            "    // Natural wet-soil darkening (rich damp espresso brown, never pitch black).\n" +
            "    float wetSpread = smoothstep(1.0, 0.12, rNorm * (1.12 - 0.55 * u_Moisture));\n" +
            "    float wetness = clamp(u_Moisture * (0.68 + 0.32 * wetSpread), 0.0, 1.0);\n" +
            "    vec3 soilColor = mix(dryColor, dryColor * vec3(0.54, 0.50, 0.46), wetness);\n" +
            "\n" +
            "    // Soft depth occlusion around inner pot rim.\n" +
            "    float wallAo = mix(1.0, 0.72, smoothstep(0.70, 1.0, rNorm));\n" +
            "\n" +
            "    float hemi = 0.5 + 0.5 * n.y;\n" +
            "    vec3 ambient = mix(vec3(0.24, 0.19, 0.16), vec3(0.38, 0.34, 0.30), hemi);\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    float diff = max(0.0, (dot(n, keyDir) + 0.22) / 1.22);\n" +
            "\n" +
            "    // Subtle moist-soil sheen after watering.\n" +
            "    vec3 halfVec = normalize(keyDir + vec3(0.0, 0.40, 0.92));\n" +
            "    float ndh = max(0.0, dot(n, halfVec));\n" +
            "    float s2 = ndh * ndh;\n" +
            "    float s4 = s2 * s2;\n" +
            "    float wetSpec = (s4 * s4) * (0.14 * wetness);\n" +
            "\n" +
            "    vec3 lit = soilColor * (ambient + vec3(0.84, 0.80, 0.75) * diff) * wallAo\n" +
            "             + vec3(0.84, 0.90, 0.94) * wetSpec;\n" +
            "    gl_FragColor = vec4(lit, 1.0);\n" +
            "}";

    private static final int RINGS = 20;
    private static final int SLICES = 44;
    private static final int CLOD_COUNT = 34;
    private static final int CLOD_STACKS = 5;
    private static final int CLOD_SLICES = 8;
    private static final int FLOAT_BYTES = 4;
    private static final int SHORT_BYTES = 2;

    private FloatBuffer vertexBuffer;
    private FloatBuffer normalBuffer;
    private ShortBuffer indexBuffer;
    private int indexCount = 0;

    private int program = -1;
    private int mvpUniform = -1;
    private int modelUniform = -1;
    private int moistureUniform = -1;
    private int posAttrib = -1;
    private int normalAttrib = -1;

    private final float[] mvpMatrix = new float[16];

    public SoilRenderer() {
        buildSoilMesh();
    }

    private void buildSoilMesh() {
        int discVerts = (RINGS + 1) * (SLICES + 1);
        int discIndices = RINGS * SLICES * 6;
        int clodStride = CLOD_SLICES + 1;
        int clodVerts = (CLOD_STACKS + 1) * clodStride;
        int clodIndices = CLOD_STACKS * CLOD_SLICES * 6;

        int totalVerts = discVerts + CLOD_COUNT * clodVerts;
        int totalIndices = discIndices + CLOD_COUNT * clodIndices;

        float[] vertices = new float[totalVerts * 3];
        float[] normals = new float[totalVerts * 3];
        short[] indices = new short[totalIndices];

        int vIdx = 0;
        int discStride = SLICES + 1;
        for (int i = 0; i <= RINGS; i++) {
            float rNorm = (float) i / RINGS;
            float r = PotRenderer.SOIL_RADIUS * rNorm;

            for (int j = 0; j <= SLICES; j++) {
                double theta = 2.0 * Math.PI * j / SLICES;
                float x = r * (float) Math.cos(theta);
                float z = r * (float) Math.sin(theta);

                vertices[vIdx] = x;
                vertices[vIdx + 1] = evaluateSoilHeight(x, z, rNorm);
                vertices[vIdx + 2] = z;
                vIdx += 3;
            }
        }

        int idx = 0;
        for (int i = 0; i < RINGS; i++) {
            for (int j = 0; j < SLICES; j++) {
                short a = (short) (i * discStride + j);
                short b = (short) (a + discStride);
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

        // Natural soil crumbs and small organic particles scattered across the mound.
        int baseVertex = discVerts;
        for (int cIdx = 0; cIdx < CLOD_COUNT; cIdx++) {
            double angle = (cIdx * 2.399963) % (2.0 * Math.PI);
            float dist = PotRenderer.SOIL_RADIUS * (0.14f + 0.72f * ((cIdx % 9) / 8.0f));
            float cx = dist * (float) Math.cos(angle);
            float cz = dist * (float) Math.sin(angle);
            float cy = evaluateSoilHeight(cx, cz, dist / PotRenderer.SOIL_RADIUS);
            float clodR = 0.0022f + 0.0025f * ((cIdx * 5) % 4) / 3.0f;

            for (int i = 0; i <= CLOD_STACKS; i++) {
                double phi = Math.PI * i / CLOD_STACKS;
                float sinPhi = (float) Math.sin(phi);
                float cosPhi = (float) Math.cos(phi);

                for (int j = 0; j <= CLOD_SLICES; j++) {
                    double theta = 2.0 * Math.PI * j / CLOD_SLICES;
                    float x = cx + clodR * sinPhi * (float) Math.cos(theta);
                    float y = cy + clodR * 0.58f * (-cosPhi);
                    float z = cz + clodR * 0.86f * sinPhi * (float) Math.sin(theta);

                    vertices[vIdx] = x;
                    vertices[vIdx + 1] = y;
                    vertices[vIdx + 2] = z;
                    vIdx += 3;
                }
            }

            for (int i = 0; i < CLOD_STACKS; i++) {
                for (int j = 0; j < CLOD_SLICES; j++) {
                    short a = (short) (baseVertex + i * clodStride + j);
                    short b = (short) (a + clodStride);
                    short a1 = (short) (a + 1);
                    short b1 = (short) (b + 1);

                    indices[idx++] = a;
                    indices[idx++] = b;
                    indices[idx++] = a1;

                    indices[idx++] = a1;
                    indices[idx++] = b;
                    indices[idx++] = b1;
                }
            }
            baseVertex += clodVerts;
        }

        indexCount = indices.length;
        computeNormals(vertices, indices, normals);

        vertexBuffer = ByteBuffer.allocateDirect(vertices.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertexBuffer.put(vertices).position(0);

        normalBuffer = ByteBuffer.allocateDirect(normals.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        normalBuffer.put(normals).position(0);

        indexBuffer = ByteBuffer.allocateDirect(indices.length * SHORT_BYTES)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        indexBuffer.put(indices).position(0);
    }

    /** Evaluates the naturally mounded, uneven soil surface height at (x, z). */
    public static float evaluateSoilHeight(float x, float z, float rNorm) {
        float mound = 0.0052f * (1.0f - rNorm * rNorm);
        float edgeDrop = -0.0018f * rNorm * rNorm * rNorm;
        float bump = 0.0026f * (float) Math.sin(x * 82.0 + 0.5) * (float) Math.cos(z * 88.0)
                + 0.0014f * (float) Math.sin(x * 165.0 - z * 145.0);
        return PotRenderer.SOIL_SURFACE_Y + mound + edgeDrop + bump * (1.0f - 0.50f * rNorm);
    }

    private void computeNormals(float[] vertices, short[] indices, float[] normals) {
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

    /** Compiles the OpenGL ES 2.0 soil shader program on the GL thread. */
    public void createOnGlThread() {
        program = ShaderUtil.createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        mvpUniform = GLES20.glGetUniformLocation(program, "u_MvpMatrix");
        modelUniform = GLES20.glGetUniformLocation(program, "u_ModelMatrix");
        moistureUniform = GLES20.glGetUniformLocation(program, "u_Moisture");
        posAttrib = GLES20.glGetAttribLocation(program, "a_Position");
        normalAttrib = GLES20.glGetAttribLocation(program, "a_Normal");
    }

    /** Renders the uneven potting soil inside the pot with dynamic moisture shading. */
    public void drawSoil(float[] modelMatrix, float[] viewProjectionMatrix, float moisture) {
        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, modelMatrix, 0);

        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvpMatrix, 0);
        GLES20.glUniformMatrix4fv(modelUniform, 1, false, modelMatrix, 0);
        GLES20.glUniform1f(moistureUniform, Math.max(0.0f, Math.min(1.0f, moisture)));

        vertexBuffer.position(0);
        GLES20.glVertexAttribPointer(posAttrib, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer);
        GLES20.glEnableVertexAttribArray(posAttrib);

        normalBuffer.position(0);
        GLES20.glVertexAttribPointer(normalAttrib, 3, GLES20.GL_FLOAT, false, 0, normalBuffer);
        GLES20.glEnableVertexAttribArray(normalAttrib);

        indexBuffer.position(0);
        GLES20.glDrawElements(
                GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer);

        GLES20.glDisableVertexAttribArray(posAttrib);
        GLES20.glDisableVertexAttribArray(normalAttrib);
    }
}
