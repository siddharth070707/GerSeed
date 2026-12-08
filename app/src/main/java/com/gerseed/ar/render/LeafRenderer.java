package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Procedurally builds a curved 3D leaf mesh with central midrib and lateral veins,
 * and animates two leaves unfolding gradually from the top of the growing stem.
 */
public class LeafRenderer {

    private static final String VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "uniform mat4 u_ModelMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "attribute vec3 a_Normal;\n" +
            "attribute vec2 a_Uv;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec2 v_Uv;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "    v_WorldNormal = normalize((u_ModelMatrix * vec4(a_Normal, 0.0)).xyz);\n" +
            "    v_Uv = a_Uv;\n" +
            "}";

    private static final String FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "uniform float u_ToneShift;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "varying vec2 v_Uv;\n" +
            "void main() {\n" +
            "    vec3 n = normalize(gl_FrontFacing ? v_WorldNormal : -v_WorldNormal);\n" +
            "    float along = v_Uv.x;\n" +
            "    float across = v_Uv.y;\n" +
            "\n" +
            "    // Natural botanical greens: deeper blade, lighter fresh tip, central midrib & feather veins.\n" +
            "    vec3 deepLeaf   = vec3(0.14, 0.42, 0.13);\n" +
            "    vec3 freshLeaf  = vec3(0.32, 0.58, 0.20) + vec3(0.03, 0.04, 0.01) * u_ToneShift;\n" +
            "    vec3 midribTint = vec3(0.48, 0.68, 0.27);\n" +
            "\n" +
            "    float bladeMask = smoothstep(0.12, 0.25, along) * (1.0 - smoothstep(0.75, 0.98, abs(across)));\n" +
            "    float pv = 0.5 + 0.5 * sin(along * 38.0 - abs(across) * 18.0);\n" +
            "    float primaryVein = pv * pv * pv;\n" +
            "    float fineVein = 0.5 + 0.5 * sin(along * 76.0 - abs(across) * 34.0);\n" +
            "    float midribMask = 1.0 - smoothstep(0.0, 0.13, abs(across));\n" +
            "\n" +
            "    vec3 baseColor = mix(deepLeaf, freshLeaf, 0.30 * along + 0.22 * fineVein);\n" +
            "    baseColor = mix(baseColor, midribTint, 0.34 * primaryVein * bladeMask);\n" +
            "    baseColor = mix(baseColor, midribTint, 0.62 * midribMask * (1.0 - 0.45 * along));\n" +
            "\n" +
            "    float hemi = 0.5 + 0.5 * n.y;\n" +
            "    vec3 ambient = mix(vec3(0.18, 0.24, 0.16), vec3(0.34, 0.40, 0.30), hemi);\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    float diff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);\n" +
            "    vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));\n" +
            "    float fillDiff = max(0.0, dot(n, fillDir)) * 0.22;\n" +
            "\n" +
            "    // Soft natural leaf-cuticle sheen (not glossy/glowing).\n" +
            "    vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));\n" +
            "    float ndh = max(0.0, dot(n, halfVec));\n" +
            "    float s2 = ndh * ndh;\n" +
            "    float spec = (s2 * s2 * s2) * 0.06;\n" +
            "\n" +
            "    vec3 lit = baseColor * (ambient + vec3(0.84, 0.84, 0.78) * diff + fillDiff)\n" +
            "             + vec3(0.88, 0.95, 0.82) * spec;\n" +
            "    gl_FragColor = vec4(lit, 1.0);\n" +
            "}";

    private static final int LENGTH_SEGMENTS = 22;
    private static final int WIDTH_SEGMENTS = 12;
    private static final int FLOAT_BYTES = 4;
    private static final int SHORT_BYTES = 2;

    private FloatBuffer vertexBuffer;
    private FloatBuffer normalBuffer;
    private FloatBuffer uvBuffer;
    private ShortBuffer indexBuffer;
    private int indexCount = 0;

    private int program = -1;
    private int mvpUniform = -1;
    private int modelUniform = -1;
    private int toneUniform = -1;
    private int posAttrib = -1;
    private int normalAttrib = -1;
    private int uvAttrib = -1;

    private final float[] leafModelMatrix = new float[16];
    private final float[] mvpMatrix = new float[16];

    public LeafRenderer() {
        buildLeafMesh();
    }

    /** Builds a curved 3D leaf blade along +X with petiole, midrib fold, and smooth normals. */
    private void buildLeafMesh() {
        int cols = WIDTH_SEGMENTS + 1;
        int vertexCount = (LENGTH_SEGMENTS + 1) * cols;
        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float[] uvs = new float[vertexCount * 2];

        float leafLength = 0.108f;
        float maxHalfWidth = 0.038f;

        int vIdx = 0;
        int uvIdx = 0;
        for (int i = 0; i <= LENGTH_SEGMENTS; i++) {
            float along = (float) i / LENGTH_SEGMENTS;

            float halfWidth;
            if (along < 0.14f) {
                // Slender petiole stalk joining the stem tip.
                halfWidth = 0.0018f + 0.002f * (along / 0.14f);
            } else {
                float bladeT = (along - 0.14f) / 0.86f;
                halfWidth = maxHalfWidth
                        * (float) Math.pow(Math.sin(Math.PI * bladeT), 0.72)
                        * (1.0f - 0.22f * bladeT);
            }

            // Natural longitudinal arch with gentle tip droop and V-folded midrib cupping.
            float archY = 0.013f * (float) Math.sin(Math.PI * along) - 0.008f * along * along;
            float x = leafLength * along;

            for (int j = 0; j <= WIDTH_SEGMENTS; j++) {
                float across = 2.0f * ((float) j / WIDTH_SEGMENTS) - 1.0f;
                float z = halfWidth * across;
                float cupY = 0.0048f * Math.abs(across) * (1.0f - 0.35f * along);

                vertices[vIdx] = x;
                vertices[vIdx + 1] = archY + cupY;
                vertices[vIdx + 2] = z;

                uvs[uvIdx] = along;
                uvs[uvIdx + 1] = across;

                vIdx += 3;
                uvIdx += 2;
            }
        }

        short[] indices = new short[LENGTH_SEGMENTS * WIDTH_SEGMENTS * 6];
        int idx = 0;
        for (int i = 0; i < LENGTH_SEGMENTS; i++) {
            for (int j = 0; j < WIDTH_SEGMENTS; j++) {
                short a = (short) (i * cols + j);
                short b = (short) (a + cols);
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

        computeNormals(vertices, indices, normals);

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

    /** Compiles the OpenGL ES 2.0 leaf shader program on the GL thread. */
    public void createOnGlThread() {
        program = ShaderUtil.createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        mvpUniform = GLES20.glGetUniformLocation(program, "u_MvpMatrix");
        modelUniform = GLES20.glGetUniformLocation(program, "u_ModelMatrix");
        toneUniform = GLES20.glGetUniformLocation(program, "u_ToneShift");
        posAttrib = GLES20.glGetAttribLocation(program, "a_Position");
        normalAttrib = GLES20.glGetAttribLocation(program, "a_Normal");
        uvAttrib = GLES20.glGetAttribLocation(program, "a_Uv");
    }

    /** Draws two leaves attached to stemTipPos, scaling and unfolding outward with progress. */
    public void drawLeaves(
            float[] anchorModelMatrix,
            float[] viewProjectionMatrix,
            float[] stemTipPos,
            float progress) {
        if (progress <= 0.01f) {
            return;
        }

        float scale = 0.15f + 0.85f * progress;
        // Folded nearly vertical (78 deg) initially, opening outward to ~22 deg as leaves mature.
        float unfoldAngleA = 78.0f - 56.0f * progress;
        float unfoldAngleB = 78.0f - 50.0f * progress;

        GLES20.glUseProgram(program);

        vertexBuffer.position(0);
        GLES20.glVertexAttribPointer(posAttrib, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer);
        GLES20.glEnableVertexAttribArray(posAttrib);

        normalBuffer.position(0);
        GLES20.glVertexAttribPointer(normalAttrib, 3, GLES20.GL_FLOAT, false, 0, normalBuffer);
        GLES20.glEnableVertexAttribArray(normalAttrib);

        uvBuffer.position(0);
        GLES20.glVertexAttribPointer(uvAttrib, 2, GLES20.GL_FLOAT, false, 0, uvBuffer);
        GLES20.glEnableVertexAttribArray(uvAttrib);

        drawSingleLeaf(anchorModelMatrix, viewProjectionMatrix, stemTipPos, 20.0f, unfoldAngleA, 8.0f, scale, 0.0f);
        drawSingleLeaf(anchorModelMatrix, viewProjectionMatrix, stemTipPos, 205.0f, unfoldAngleB, -10.0f, scale * 0.94f, 1.0f);

        GLES20.glDisableVertexAttribArray(posAttrib);
        GLES20.glDisableVertexAttribArray(normalAttrib);
        GLES20.glDisableVertexAttribArray(uvAttrib);
    }

    private void drawSingleLeaf(
            float[] anchorModelMatrix,
            float[] viewProjectionMatrix,
            float[] stemTipPos,
            float yawDeg,
            float unfoldDeg,
            float rollDeg,
            float scale,
            float toneShift) {
        System.arraycopy(anchorModelMatrix, 0, leafModelMatrix, 0, 16);
        Matrix.translateM(leafModelMatrix, 0, stemTipPos[0], stemTipPos[1] - 0.002f, stemTipPos[2]);
        Matrix.rotateM(leafModelMatrix, 0, yawDeg, 0.0f, 1.0f, 0.0f);
        Matrix.rotateM(leafModelMatrix, 0, unfoldDeg, 0.0f, 0.0f, 1.0f);
        Matrix.rotateM(leafModelMatrix, 0, rollDeg, 1.0f, 0.0f, 0.0f);
        Matrix.scaleM(leafModelMatrix, 0, scale, scale, scale);

        Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, leafModelMatrix, 0);

        GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvpMatrix, 0);
        GLES20.glUniformMatrix4fv(modelUniform, 1, false, leafModelMatrix, 0);
        GLES20.glUniform1f(toneUniform, toneShift);

        indexBuffer.position(0);
        GLES20.glDrawElements(
                GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, indexBuffer);
    }
}

