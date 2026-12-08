package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Procedurally builds and renders a realistic 3D seed mesh and soft grounding shadow
 * resting at local y = 0 on the anchored ARCore surface.
 */
public class SeedMeshRenderer {

    private static final String LIT_VERTEX_SHADER =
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

    private static final String LIT_FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec3 v_LocalPos;\n" +
            "varying vec2 v_Uv;\n" +
            "void main() {\n" +
            "    vec3 n = normalize(v_WorldNormal);\n" +
            "    float u = v_Uv.x;\n" +
            "    float v = v_Uv.y;\n" +
            "\n" +
            "    // Natural seed-coat color palette (deep umber crease, warm chestnut body, tan tip).\n" +
            "    vec3 darkUmber = vec3(0.23, 0.12, 0.05);\n" +
            "    vec3 chestnut  = vec3(0.47, 0.27, 0.12);\n" +
            "    vec3 warmTan   = vec3(0.67, 0.45, 0.23);\n" +
            "\n" +
            "    // Longitudinal fibrous striations and subtle organic mottling.\n" +
            "    float angle = u * 6.2831853;\n" +
            "    float striation = 0.5 + 0.5 * sin(angle * 18.0 + sin(v * 16.0) * 1.4);\n" +
            "    float mottle = 0.5 + 0.5 * sin(v_LocalPos.x * 160.0 + sin(v_LocalPos.z * 190.0) * 2.1)\n" +
            "                 * cos(v_LocalPos.y * 140.0 + v_LocalPos.x * 95.0);\n" +
            "\n" +
            "    // Darken along the inner hilum seam (angle near 0 / 2*PI).\n" +
            "    float c = max(0.0, cos(angle));\n" +
            "    float c2 = c * c;\n" +
            "    float seamMask = c2 * c2 * c2 * sin(v * 3.1415926);\n" +
            "    float tipBlend = smoothstep(0.62, 0.98, v);\n" +
            "\n" +
            "    vec3 baseColor = mix(chestnut, warmTan, 0.25 * striation + 0.45 * tipBlend);\n" +
            "    baseColor = mix(baseColor, darkUmber, 0.24 * mottle + 0.55 * seamMask);\n" +
            "\n" +
            "    // Hemisphere ambient + wrapped key light + fill light + subtle waxy coat specular.\n" +
            "    float hemi = 0.5 + 0.5 * n.y;\n" +
            "    vec3 ambient = mix(vec3(0.20, 0.14, 0.10), vec3(0.38, 0.33, 0.28), hemi);\n" +
            "\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    float keyDiff = max(0.0, (dot(n, keyDir) + 0.20) / 1.20);\n" +
            "\n" +
            "    vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));\n" +
            "    float fillDiff = max(0.0, dot(n, fillDir)) * 0.25;\n" +
            "\n" +
            "    vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));\n" +
            "    float ndh = max(0.0, dot(n, halfVec));\n" +
            "    float s2 = ndh * ndh;\n" +
            "    float s4 = s2 * s2;\n" +
            "    float s8 = s4 * s4;\n" +
            "    float spec = (s8 * s8 * s8) * (0.08 - 0.05 * seamMask);\n" +
            "\n" +
            "    // Subtle contact darkening where the seed meets the surface (y near 0).\n" +
            "    float contactAo = mix(0.65, 1.0, smoothstep(0.0, 0.018, v_LocalPos.y));\n" +
            "\n" +
            "    vec3 lit = baseColor * (ambient + vec3(0.85, 0.82, 0.76) * keyDiff + fillDiff) * contactAo\n" +
            "             + vec3(1.0, 0.93, 0.84) * spec;\n" +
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
            "    float falloff = 1.0 - clamp(v_Radial, 0.0, 1.0);\n" +
            "    float alpha = 0.44 * falloff * falloff;\n" +
            "    gl_FragColor = vec4(0.02, 0.02, 0.01, alpha);\n" +
            "}";

    private static final int STACKS = 36;
    private static final int SLICES = 48;
    private static final int SHADOW_SLICES = 32;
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

    private int litProgram = -1;
    private int litMvpUniform = -1;
    private int litModelUniform = -1;
    private int litPosAttrib = -1;
    private int litNormalAttrib = -1;
    private int litUvAttrib = -1;

    private int shadowProgram = -1;
    private int shadowMvpUniform = -1;
    private int shadowPosAttrib = -1;
    private int shadowRadialAttrib = -1;

    private final float[] mvpMatrix = new float[16];

    public SeedMeshRenderer() {
        buildSeedMesh();
        buildShadowDisc();
    }

    /**
     * Generates a smooth, organically curved 3D seed mesh with a longitudinal crease,
     * natural tilt resting flush at y = 0, UV coordinates, and seamless averaged normals.
     */
    private void buildSeedMesh() {
        int stride = SLICES + 1;
        int vertexCount = (STACKS + 1) * stride;
        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float[] uvs = new float[vertexCount * 2];

        float baseRadius = 0.016f;
        float seedLength = 0.050f;
        float zFlatten = 0.74f;
        double tiltRad = Math.toRadians(52.0);
        float cosTilt = (float) Math.cos(tiltRad);
        float sinTilt = (float) Math.sin(tiltRad);

        float minY = Float.MAX_VALUE;
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;

        int vIdx = 0;
        int uvIdx = 0;
        for (int i = 0; i <= STACKS; i++) {
            double phi = Math.PI * i / STACKS;
            float t = 0.5f * (1.0f - (float) Math.cos(phi));
            float sinPhi = (float) Math.sin(phi);

            // Plump belly near t = 0.35 tapering into a curved organic seed tip at t = 1.
            float profile = sinPhi * (1.12f - 0.52f * t + 0.18f * (float) Math.sin(Math.PI * t));
            float spineX = 0.011f * (float) Math.sin(Math.PI * t) - 0.005f * t;

            for (int j = 0; j <= SLICES; j++) {
                float u = (float) j / SLICES;
                double theta = 2.0 * Math.PI * u;
                float cosTheta = (float) Math.cos(theta);
                float sinTheta = (float) Math.sin(theta);

                // Subtle hilum seam indentation near theta = 0 and light organic ribbing.
                double wrappedAngle = Math.atan2(sinTheta, cosTheta);
                float crease = (float) (0.16 * Math.exp(-(wrappedAngle * wrappedAngle) / 0.22) * sinPhi);
                float ridges = 1.0f + 0.025f * (float) Math.cos(5.0 * theta) * sinPhi;

                float rx = baseRadius * profile * (1.0f - crease) * ridges;
                float rz = baseRadius * profile * zFlatten * (1.0f - 0.5f * crease) * ridges;

                float sx = spineX + rx * cosTheta;
                float sy = seedLength * t;
                float sz = rz * sinTheta;

                // Tilt the seed naturally so its belly rests on the ground plane.
                float x = sx * cosTilt + sy * sinTilt;
                float y = -sx * sinTilt + sy * cosTilt;
                float z = sz;

                vertices[vIdx] = x;
                vertices[vIdx + 1] = y;
                vertices[vIdx + 2] = z;

                uvs[uvIdx] = u;
                uvs[uvIdx + 1] = t;

                minY = Math.min(minY, y);
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);

                vIdx += 3;
                uvIdx += 2;
            }
        }

        // Center horizontally over the tap anchor and place the lowest point flush at y = 0.
        float centerX = 0.5f * (minX + maxX);
        float centerZ = 0.5f * (minZ + maxZ);
        for (int k = 0; k < vertexCount; k++) {
            int offset = k * 3;
            vertices[offset] -= centerX;
            vertices[offset + 1] -= minY;
            vertices[offset + 2] -= centerZ;
        }

        short[] indices = new short[STACKS * SLICES * 6];
        int idx = 0;
        for (int i = 0; i < STACKS; i++) {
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

        computeSmoothNormals(vertices, indices, normals, stride);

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

    /**
     * Computes area-weighted smooth vertex normals from triangle faces and merges
     * seam normals at j = 0 and j = SLICES so lighting wraps seamlessly around the seed.
     */
    private void computeSmoothNormals(
            float[] vertices, short[] indices, float[] normals, int stride) {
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

        // Merge seam vertices (theta = 0 and theta = 2*PI) before normalizing.
        for (int i = 0; i <= STACKS; i++) {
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

        // Average all normals at the base and tip poles so closed ends shade smoothly.
        int[] poleRows = {0, STACKS};
        for (int row : poleRows) {
            float px = 0.0f;
            float py = 0.0f;
            float pz = 0.0f;
            for (int j = 0; j < SLICES; j++) {
                int offset = (row * stride + j) * 3;
                px += normals[offset];
                py += normals[offset + 1];
                pz += normals[offset + 2];
            }
            for (int j = 0; j <= SLICES; j++) {
                int offset = (row * stride + j) * 3;
                normals[offset] = px;
                normals[offset + 1] = py;
                normals[offset + 2] = pz;
            }
        }

        for (int k = 0; k < normals.length; k += 3) {
            float nx = normals[k];
            float ny = normals[k + 1];
            float nz = normals[k + 2];
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f) {
                normals[k] = 0.0f;
                normals[k + 1] = 1.0f;
                normals[k + 2] = 0.0f;
            } else {
                normals[k] = nx / len;
                normals[k + 1] = ny / len;
                normals[k + 2] = nz / len;
            }
        }
    }

    /** Generates an elliptical soft-falloff grounding shadow slightly above y = 0. */
    private void buildShadowDisc() {
        shadowVertexCount = SHADOW_SLICES + 2;
        float[] verts = new float[shadowVertexCount * 3];
        float[] radials = new float[shadowVertexCount];

        verts[0] = 0.0f;
        verts[1] = 0.001f;
        verts[2] = 0.0f;
        radials[0] = 0.0f;

        float radiusX = 0.032f;
        float radiusZ = 0.022f;
        for (int i = 0; i <= SHADOW_SLICES; i++) {
            double angle = 2.0 * Math.PI * i / SHADOW_SLICES;
            int offset = (i + 1) * 3;
            verts[offset] = (float) (radiusX * Math.cos(angle));
            verts[offset + 1] = 0.001f;
            verts[offset + 2] = (float) (radiusZ * Math.sin(angle));
            radials[i + 1] = 1.0f;
        }

        shadowPosBuffer = ByteBuffer.allocateDirect(verts.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        shadowPosBuffer.put(verts).position(0);

        shadowRadialBuffer = ByteBuffer.allocateDirect(radials.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        shadowRadialBuffer.put(radials).position(0);
    }

    /** Compiles the procedural seed-coat shader and soft shadow shader on the GL thread. */
    public void createOnGlThread() {
        litProgram = ShaderUtil.createProgram(LIT_VERTEX_SHADER, LIT_FRAGMENT_SHADER);
        litMvpUniform = GLES20.glGetUniformLocation(litProgram, "u_MvpMatrix");
        litModelUniform = GLES20.glGetUniformLocation(litProgram, "u_ModelMatrix");
        litPosAttrib = GLES20.glGetAttribLocation(litProgram, "a_Position");
        litNormalAttrib = GLES20.glGetAttribLocation(litProgram, "a_Normal");
        litUvAttrib = GLES20.glGetAttribLocation(litProgram, "a_Uv");

        shadowProgram = ShaderUtil.createProgram(SHADOW_VERTEX_SHADER, SHADOW_FRAGMENT_SHADER);
        shadowMvpUniform = GLES20.glGetUniformLocation(shadowProgram, "u_MvpMatrix");
        shadowPosAttrib = GLES20.glGetAttribLocation(shadowProgram, "a_Position");
        shadowRadialAttrib = GLES20.glGetAttribLocation(shadowProgram, "a_Radial");
    }

    /** Renders the realistic 3D seed mesh at the given modelMatrix (e.g. soil surface). */
    public void drawSeed(float[] modelMatrix, float[] viewProjectionMatrix) {
        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, modelMatrix, 0);

        GLES20.glUseProgram(litProgram);
        GLES20.glUniformMatrix4fv(litMvpUniform, 1, false, mvpMatrix, 0);
        GLES20.glUniformMatrix4fv(litModelUniform, 1, false, modelMatrix, 0);

        vertexBuffer.position(0);
        GLES20.glVertexAttribPointer(litPosAttrib, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer);
        GLES20.glEnableVertexAttribArray(litPosAttrib);

        normalBuffer.position(0);
        GLES20.glVertexAttribPointer(litNormalAttrib, 3, GLES20.GL_FLOAT, false, 0, normalBuffer);
        GLES20.glEnableVertexAttribArray(litNormalAttrib);

        uvBuffer.position(0);
        GLES20.glVertexAttribPointer(litUvAttrib, 2, GLES20.GL_FLOAT, false, 0, uvBuffer);
        GLES20.glEnableVertexAttribArray(litUvAttrib);

        indexBuffer.position(0);
        GLES20.glDrawElements(
                GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer);

        GLES20.glDisableVertexAttribArray(litPosAttrib);
        GLES20.glDisableVertexAttribArray(litNormalAttrib);
        GLES20.glDisableVertexAttribArray(litUvAttrib);
    }

    /** Renders the soft elliptical grounding shadow of the seed on the soil surface. */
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
