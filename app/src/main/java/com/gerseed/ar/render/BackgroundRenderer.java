package com.gerseed.ar.render;

import android.opengl.GLES11Ext;
import android.opengl.GLES20;

import com.google.ar.core.Coordinates2d;
import com.google.ar.core.Frame;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Renders the live camera feed onto a full-screen quad using an Android external OES texture.
 */
public class BackgroundRenderer {

    private static final String VERTEX_SHADER =
            "attribute vec2 a_Position;\n" +
            "attribute vec2 a_TexCoord;\n" +
            "varying vec2 v_TexCoord;\n" +
            "void main() {\n" +
            "    gl_Position = vec4(a_Position, 0.0, 1.0);\n" +
            "    v_TexCoord = a_TexCoord;\n" +
            "}";

    private static final String FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 v_TexCoord;\n" +
            "uniform samplerExternalOES s_Texture;\n" +
            "void main() {\n" +
            "    gl_FragColor = texture2D(s_Texture, v_TexCoord);\n" +
            "}";

    // Fullscreen quad in Normalized Device Coordinates (NDC).
    private static final float[] QUAD_COORDS = {
            -1.0f, -1.0f,
            -1.0f,  1.0f,
             1.0f, -1.0f,
             1.0f,  1.0f
    };

    private static final int FLOAT_BYTES = 4;

    private final FloatBuffer quadCoords;
    private final FloatBuffer quadTexCoordsTransformed;

    private int textureId = -1;
    private int program = -1;
    private int positionAttrib = -1;
    private int texCoordAttrib = -1;
    private int textureUniform = -1;
    private boolean texCoordsInitialized = false;

    public BackgroundRenderer() {
        quadCoords = ByteBuffer.allocateDirect(QUAD_COORDS.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
        quadCoords.put(QUAD_COORDS);
        quadCoords.position(0);

        quadTexCoordsTransformed = ByteBuffer.allocateDirect(QUAD_COORDS.length * FLOAT_BYTES)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
    }

    /** Returns the GL_TEXTURE_EXTERNAL_OES texture ID bound to ARCore's camera stream. */
    public int getTextureId() {
        return textureId;
    }

    /** Allocates the external camera texture and compiles the background shader on the GL thread. */
    public void createOnGlThread() {
        int[] textures = new int[1];
        GLES20.glGenTextures(1, textures, 0);
        textureId = textures[0];

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);

        program = ShaderUtil.createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        positionAttrib = GLES20.glGetAttribLocation(program, "a_Position");
        texCoordAttrib = GLES20.glGetAttribLocation(program, "a_TexCoord");
        textureUniform = GLES20.glGetUniformLocation(program, "s_Texture");
        texCoordsInitialized = false;
    }

    /** Draws the current camera frame behind all 3D AR objects (depth writing disabled). */
    public void draw(Frame frame) {
        // Wait until ARCore supplies the first real camera timestamp before transforming UVs.
        if (frame.getTimestamp() == 0) {
            return;
        }

        if (frame.hasDisplayGeometryChanged() || !texCoordsInitialized) {
            quadCoords.position(0);
            quadTexCoordsTransformed.position(0);
            frame.transformCoordinates2d(
                    Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
                    quadCoords,
                    Coordinates2d.TEXTURE_NORMALIZED,
                    quadTexCoordsTransformed
            );
            texCoordsInitialized = true;
        }

        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);

        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        GLES20.glUniform1i(textureUniform, 0);

        quadCoords.position(0);
        GLES20.glVertexAttribPointer(positionAttrib, 2, GLES20.GL_FLOAT, false, 0, quadCoords);
        GLES20.glEnableVertexAttribArray(positionAttrib);

        quadTexCoordsTransformed.position(0);
        GLES20.glVertexAttribPointer(
                texCoordAttrib, 2, GLES20.GL_FLOAT, false, 0, quadTexCoordsTransformed);
        GLES20.glEnableVertexAttribArray(texCoordAttrib);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

        GLES20.glDisableVertexAttribArray(positionAttrib);
        GLES20.glDisableVertexAttribArray(texCoordAttrib);

        // Restore depth testing so 3D geometry renders properly on top of the camera image.
        GLES20.glDepthMask(true);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }
}
