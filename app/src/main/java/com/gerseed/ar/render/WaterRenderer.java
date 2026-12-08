package com.gerseed.ar.render;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Lightweight OpenGL ES 2.0 renderer for natural transparent water effects:
 * varying-size motion-stretched falling droplets, short-lived splash spray, and soil ripples.
 */
public class WaterRenderer {

    private static final String DROP_VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "uniform mat4 u_ModelMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "attribute vec3 a_Normal;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "    v_WorldNormal = normalize((u_ModelMatrix * vec4(a_Normal, 0.0)).xyz);\n" +
            "}";

    private static final String DROP_FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "uniform float u_Alpha;\n" +
            "varying vec3 v_WorldNormal;\n" +
            "void main() {\n" +
            "    vec3 n = normalize(v_WorldNormal);\n" +
            "    vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));\n" +
            "    vec3 viewDir = normalize(vec3(0.0, 0.25, 0.96));\n" +
            "    float rim = 1.0 - max(0.0, abs(dot(n, viewDir)));\n" +
            "    float spec = max(0.0, dot(n, normalize(keyDir + viewDir)));\n" +
            "    float s2 = spec * spec;\n" +
            "    float s8 = s2 * s2 * s2 * s2;\n" +
            "\n" +
            "    // Clear water: mostly transparent interior with bright Fresnel rim and specular glint.\n" +
            "    vec3 col = mix(vec3(0.80, 0.92, 0.99), vec3(0.98, 1.0, 1.0), 0.50 * rim + 0.50 * s8);\n" +
            "    float alpha = u_Alpha * (0.14 + 0.42 * rim * rim + 0.34 * s8);\n" +
            "    gl_FragColor = vec4(col, alpha);\n" +
            "}";

    private static final String SPLASH_VERTEX_SHADER =
            "uniform mat4 u_MvpMatrix;\n" +
            "attribute vec3 a_Position;\n" +
            "void main() {\n" +
            "    gl_Position = u_MvpMatrix * vec4(a_Position, 1.0);\n" +
            "}";

    private static final String SPLASH_FRAGMENT_SHADER =
            "precision mediump float;\n" +
            "uniform float u_Alpha;\n" +
            "void main() {\n" +
            "    gl_FragColor = vec4(0.88, 0.96, 1.0, u_Alpha);\n" +
            "}";

    private static final int DROP_STACKS = 7;
    private static final int DROP_SLICES = 10;
    private static final int SPLASH_SLICES = 20;
    private static final int FLOAT_BYTES = 4;
    private static final int SHORT_BYTES = 2;

    private FloatBuffer dropPosBuffer;
    private FloatBuffer dropNormalBuffer;
    private ShortBuffer dropIndexBuffer;
    private int dropIndexCount = 0;

    private FloatBuffer splashPosBuffer;
    private ShortBuffer splashIndexBuffer;
    private int splashIndexCount = 0;

    private int dropProgram = -1;
    private int dropMvpUniform = -1;
    private int dropModelUniform = -1;
    private int dropAlphaUniform = -1;
    private int dropPosAttrib = -1;
    private int dropNormalAttrib = -1;

    private int splashProgram = -1;
    private int splashMvpUniform = -1;
    private int splashAlphaUniform = -1;
    private int splashPosAttrib = -1;

    private final float[] itemModelMatrix = new float[16];
    private final float[] mvpMatrix = new float[16];

    public WaterRenderer() {
        buildDropletMesh();
        buildSplashRingMesh();
    }

    private void buildDropletMesh() {
        int stride = DROP_SLICES + 1;
        int vertexCount = (DROP_STACKS + 1) * stride;
        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];

        float radius = 0.0028f;
        int vIdx = 0;
        for (int i = 0; i <= DROP_STACKS; i++) {
            double phi = Math.PI * i / DROP_STACKS;
            float sinPhi = (float) Math.sin(phi);
            float cosPhi = (float) Math.cos(phi);
            float t = 0.5f * (1.0f - cosPhi);
            float taper = 1.0f - 0.52f * t;

            for (int j = 0; j <= DROP_SLICES; j++) {
                double theta = 2.0 * Math.PI * j / DROP_SLICES;
                float cosT = (float) Math.cos(theta);
                float sinT = (float) Math.sin(theta);

                vertices[vIdx] = radius * sinPhi * taper * cosT;
                vertices[vIdx + 1] = radius * (-cosPhi);
                vertices[vIdx + 2] = radius * sinPhi * taper * sinT;

                normals[vIdx] = sinPhi * cosT;
                normals[vIdx + 1] = -cosPhi;
                normals[vIdx + 2] = sinPhi * sinT;
                vIdx += 3;
            }
        }

        short[] indices = new short[DROP_STACKS * DROP_SLICES * 6];
        int idx = 0;
        for (int i = 0; i < DROP_STACKS; i++) {
            for (int j = 0; j < DROP_SLICES; j++) {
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
        dropIndexCount = indices.length;

        dropPosBuffer = toFloatBuffer(vertices);
        dropNormalBuffer = toFloatBuffer(normals);
        dropIndexBuffer = toShortBuffer(indices);
    }

    private void buildSplashRingMesh() {
        int vertexCount = (SPLASH_SLICES + 1) * 2;
        float[] vertices = new float[vertexCount * 3];
        float innerR = 0.76f;
        float outerR = 1.00f;

        int vIdx = 0;
        for (int j = 0; j <= SPLASH_SLICES; j++) {
            double theta = 2.0 * Math.PI * j / SPLASH_SLICES;
            float cosT = (float) Math.cos(theta);
            float sinT = (float) Math.sin(theta);

            vertices[vIdx++] = innerR * cosT;
            vertices[vIdx++] = 0.0f;
            vertices[vIdx++] = innerR * sinT;

            vertices[vIdx++] = outerR * cosT;
            vertices[vIdx++] = 0.0f;
            vertices[vIdx++] = outerR * sinT;
        }

        short[] indices = new short[SPLASH_SLICES * 6];
        int idx = 0;
        for (int j = 0; j < SPLASH_SLICES; j++) {
            short a = (short) (j * 2);
            short b = (short) (a + 1);
            short c = (short) (a + 2);
            short d = (short) (a + 3);
            indices[idx++] = a;
            indices[idx++] = b;
            indices[idx++] = c;
            indices[idx++] = c;
            indices[idx++] = b;
            indices[idx++] = d;
        }
        splashIndexCount = indices.length;

        splashPosBuffer = toFloatBuffer(vertices);
        splashIndexBuffer = toShortBuffer(indices);
    }

    /** Compiles OpenGL ES 2.0 water droplet and splash ripple shaders. */
    public void createOnGlThread() {
        dropProgram = ShaderUtil.createProgram(DROP_VERTEX_SHADER, DROP_FRAGMENT_SHADER);
        dropMvpUniform = GLES20.glGetUniformLocation(dropProgram, "u_MvpMatrix");
        dropModelUniform = GLES20.glGetUniformLocation(dropProgram, "u_ModelMatrix");
        dropAlphaUniform = GLES20.glGetUniformLocation(dropProgram, "u_Alpha");
        dropPosAttrib = GLES20.glGetAttribLocation(dropProgram, "a_Position");
        dropNormalAttrib = GLES20.glGetAttribLocation(dropProgram, "a_Normal");

        splashProgram = ShaderUtil.createProgram(SPLASH_VERTEX_SHADER, SPLASH_FRAGMENT_SHADER);
        splashMvpUniform = GLES20.glGetUniformLocation(splashProgram, "u_MvpMatrix");
        splashAlphaUniform = GLES20.glGetUniformLocation(splashProgram, "u_Alpha");
        splashPosAttrib = GLES20.glGetAttribLocation(splashProgram, "a_Position");
    }

    /** Renders transparent falling droplets, short-lived splash spray, and soil ripples. */
    public void drawWater(
            float[] anchorModelMatrix,
            float[] viewProjectionMatrix,
            WateringAnimator animator) {
        if (!hasAnyActiveParticle(animator)) {
            return;
        }

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);

        drawDropletsAndSpray(anchorModelMatrix, viewProjectionMatrix, animator);
        drawSplashes(anchorModelMatrix, viewProjectionMatrix, animator);

        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private boolean hasAnyActiveParticle(WateringAnimator animator) {
        for (int i = 0; i < WateringAnimator.DROPLET_COUNT; i++) {
            if (animator.isDropletActive(i)) {
                return true;
            }
        }
        for (int s = 0; s < WateringAnimator.SPRAY_COUNT; s++) {
            if (animator.isSprayActive(s)) {
                return true;
            }
        }
        for (int k = 0; k < WateringAnimator.SPLASH_COUNT; k++) {
            if (animator.isSplashActive(k)) {
                return true;
            }
        }
        return false;
    }

    private void drawDropletsAndSpray(
            float[] anchorModelMatrix, float[] viewProjectionMatrix, WateringAnimator animator) {
        GLES20.glUseProgram(dropProgram);

        dropPosBuffer.position(0);
        GLES20.glVertexAttribPointer(dropPosAttrib, 3, GLES20.GL_FLOAT, false, 0, dropPosBuffer);
        GLES20.glEnableVertexAttribArray(dropPosAttrib);

        dropNormalBuffer.position(0);
        GLES20.glVertexAttribPointer(
                dropNormalAttrib, 3, GLES20.GL_FLOAT, false, 0, dropNormalBuffer);
        GLES20.glEnableVertexAttribArray(dropNormalAttrib);

        dropIndexBuffer.position(0);
        GLES20.glUniform1f(dropAlphaUniform, 1.0f);
        for (int i = 0; i < WateringAnimator.DROPLET_COUNT; i++) {
            if (!animator.isDropletActive(i)) {
                continue;
            }
            float s = animator.getDropletScale(i);
            float stretchY = s * animator.getDropletVerticalStretch(i);

            System.arraycopy(anchorModelMatrix, 0, itemModelMatrix, 0, 16);
            Matrix.translateM(
                    itemModelMatrix, 0,
                    animator.getDropletX(i), animator.getDropletY(i), animator.getDropletZ(i));
            Matrix.scaleM(itemModelMatrix, 0, s, stretchY, s);
            Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, itemModelMatrix, 0);

            GLES20.glUniformMatrix4fv(dropMvpUniform, 1, false, mvpMatrix, 0);
            GLES20.glUniformMatrix4fv(dropModelUniform, 1, false, itemModelMatrix, 0);
            GLES20.glDrawElements(
                    GLES20.GL_TRIANGLES, dropIndexCount, GLES20.GL_UNSIGNED_SHORT, dropIndexBuffer);
        }

        for (int s = 0; s < WateringAnimator.SPRAY_COUNT; s++) {
            if (!animator.isSprayActive(s)) {
                continue;
            }
            System.arraycopy(anchorModelMatrix, 0, itemModelMatrix, 0, 16);
            Matrix.translateM(
                    itemModelMatrix, 0,
                    animator.getSprayX(s), animator.getSprayY(s), animator.getSprayZ(s));
            Matrix.scaleM(itemModelMatrix, 0, 0.36f, 0.36f, 0.36f);
            Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, itemModelMatrix, 0);

            GLES20.glUniform1f(dropAlphaUniform, animator.getSprayAlpha(s));
            GLES20.glUniformMatrix4fv(dropMvpUniform, 1, false, mvpMatrix, 0);
            GLES20.glUniformMatrix4fv(dropModelUniform, 1, false, itemModelMatrix, 0);
            GLES20.glDrawElements(
                    GLES20.GL_TRIANGLES, dropIndexCount, GLES20.GL_UNSIGNED_SHORT, dropIndexBuffer);
        }

        GLES20.glDisableVertexAttribArray(dropPosAttrib);
        GLES20.glDisableVertexAttribArray(dropNormalAttrib);
    }

    private void drawSplashes(
            float[] anchorModelMatrix, float[] viewProjectionMatrix, WateringAnimator animator) {
        GLES20.glUseProgram(splashProgram);

        splashPosBuffer.position(0);
        GLES20.glVertexAttribPointer(splashPosAttrib, 3, GLES20.GL_FLOAT, false, 0, splashPosBuffer);
        GLES20.glEnableVertexAttribArray(splashPosAttrib);

        splashIndexBuffer.position(0);
        for (int k = 0; k < WateringAnimator.SPLASH_COUNT; k++) {
            if (!animator.isSplashActive(k)) {
                continue;
            }
            float age = animator.getSplashNormalizedAge(k);
            float scale = 0.004f + 0.016f * age;
            float alpha = 0.42f * (1.0f - age);

            System.arraycopy(anchorModelMatrix, 0, itemModelMatrix, 0, 16);
            Matrix.translateM(
                    itemModelMatrix, 0,
                    animator.getSplashX(k), animator.getSplashY(k), animator.getSplashZ(k));
            Matrix.scaleM(itemModelMatrix, 0, scale, 1.0f, scale);
            Matrix.multiplyMM(mvpMatrix, 0, viewProjectionMatrix, 0, itemModelMatrix, 0);

            GLES20.glUniformMatrix4fv(splashMvpUniform, 1, false, mvpMatrix, 0);
            GLES20.glUniform1f(splashAlphaUniform, alpha);
            GLES20.glDrawElements(
                    GLES20.GL_TRIANGLES, splashIndexCount, GLES20.GL_UNSIGNED_SHORT, splashIndexBuffer);
        }

        GLES20.glDisableVertexAttribArray(splashPosAttrib);
    }

    private static FloatBuffer toFloatBuffer(float[] data) {
        FloatBuffer buf = ByteBuffer.allocateDirect(data.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        buf.put(data).position(0);
        return buf;
    }

    private static ShortBuffer toShortBuffer(short[] data) {
        ShortBuffer buf = ByteBuffer.allocateDirect(data.length * SHORT_BYTES)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        buf.put(data).position(0);
        return buf;
    }
}
