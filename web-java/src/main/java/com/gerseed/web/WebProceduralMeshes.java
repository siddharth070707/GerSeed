package com.gerseed.web;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java procedural 3D geometry generator matching GerSeed's Android OpenGL ES 2.0
 * renderers (PotRenderer, SoilRenderer, SeedMeshRenderer, RootRenderer, StemRenderer,
 * LeafRenderer, WateringCanRenderer, and WaterRenderer).
 */
public final class WebProceduralMeshes {

    public static final float SOIL_SURFACE_Y = 0.108f;
    public static final float SOIL_RADIUS = 0.083f;

    /** Simple immutable mesh container holding interleaved buffers ready for GPU upload. */
    public static final class MeshData {
        public final float[] positions;
        public final float[] normals;
        public final float[] uvs;
        public final float[] extra; // along or partId depending on mesh
        public final int[] indices;

        public MeshData(float[] positions, float[] normals, float[] uvs, float[] extra, int[] indices) {
            this.positions = positions;
            this.normals = normals;
            this.uvs = uvs;
            this.extra = extra;
            this.indices = indices;
        }
    }

    // PotRenderer PROFILE (radius, y) in meters
    private static final float[][] POT_PROFILE = {
            {0.000f, 0.006f}, {0.013f, 0.006f}, {0.014f, 0.000f}, {0.062f, 0.000f},
            {0.066f, 0.002f}, {0.068f, 0.006f}, {0.072f, 0.022f}, {0.077f, 0.046f},
            {0.083f, 0.072f}, {0.089f, 0.096f}, {0.092f, 0.105f}, {0.098f, 0.107f},
            {0.102f, 0.110f}, {0.104f, 0.116f}, {0.105f, 0.123f}, {0.104f, 0.130f},
            {0.101f, 0.135f}, {0.096f, 0.138f}, {0.091f, 0.136f}, {0.088f, 0.131f},
            {0.086f, 0.122f}, {0.085f, 0.110f}, {0.083f, 0.098f}, {0.076f, 0.066f},
            {0.067f, 0.024f}, {0.062f, 0.014f}, {0.016f, 0.014f}, {0.013f, 0.006f}
    };

    // WateringCanRenderer BODY_PROFILE (radius, y, partId)
    private static final float[][] CAN_BODY_PROFILE = {
            {0.000f, 0.000f, 0.0f}, {0.039f, 0.000f, 0.0f}, {0.043f, 0.004f, 0.0f},
            {0.044f, 0.024f, 0.0f}, {0.042f, 0.062f, 0.0f}, {0.039f, 0.088f, 0.0f},
            {0.035f, 0.098f, 0.0f}, {0.029f, 0.104f, 0.0f}, {0.031f, 0.108f, 1.0f},
            {0.027f, 0.109f, 1.0f}, {0.025f, 0.103f, 2.0f}, {0.027f, 0.086f, 2.0f},
            {0.000f, 0.086f, 2.0f}
    };

    private WebProceduralMeshes() {
    }

    /** Builds the terracotta flower pot mesh matching PotRenderer. */
    public static MeshData buildPotMesh() {
        int slices = 56;
        int rings = POT_PROFILE.length;
        int stride = slices + 1;
        int vertexCount = rings * stride;

        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float[] uvs = new float[vertexCount * 2];

        int vIdx = 0;
        int uvIdx = 0;
        for (int i = 0; i < rings; i++) {
            float r = POT_PROFILE[i][0];
            float y = POT_PROFILE[i][1];
            float v = (float) i / (rings - 1);
            for (int j = 0; j <= slices; j++) {
                float u = (float) j / slices;
                double theta = 2.0 * Math.PI * u;
                vertices[vIdx] = r * (float) Math.cos(theta);
                vertices[vIdx + 1] = y;
                vertices[vIdx + 2] = r * (float) Math.sin(theta);
                uvs[uvIdx] = u;
                uvs[uvIdx + 1] = v;
                vIdx += 3;
                uvIdx += 2;
            }
        }

        int[] indices = buildGridIndices(rings - 1, slices, 0);
        computeSmoothNormalsWithSeam(vertices, indices, normals, rings, stride, slices, false);
        return new MeshData(vertices, normals, uvs, null, indices);
    }

    /** Builds the mounded potting soil mesh with 34 organic crumbs matching SoilRenderer. */
    public static MeshData buildSoilMesh() {
        int rings = 20;
        int slices = 44;
        int clodCount = 34;
        int clodStacks = 5;
        int clodSlices = 8;

        int discVerts = (rings + 1) * (slices + 1);
        int discIndices = rings * slices * 6;
        int clodStride = clodSlices + 1;
        int clodVerts = (clodStacks + 1) * clodStride;
        int clodIndices = clodStacks * clodSlices * 6;

        float[] vertices = new float[(discVerts + clodCount * clodVerts) * 3];
        float[] normals = new float[vertices.length];
        int[] indices = new int[discIndices + clodCount * clodIndices];

        int vIdx = 0;
        int discStride = slices + 1;
        for (int i = 0; i <= rings; i++) {
            float rNorm = (float) i / rings;
            float r = SOIL_RADIUS * rNorm;
            for (int j = 0; j <= slices; j++) {
                double theta = 2.0 * Math.PI * j / slices;
                float x = r * (float) Math.cos(theta);
                float z = r * (float) Math.sin(theta);
                vertices[vIdx] = x;
                vertices[vIdx + 1] = WebWateringSimulation.evaluateSoilHeight(x, z, rNorm);
                vertices[vIdx + 2] = z;
                vIdx += 3;
            }
        }

        int idx = 0;
        for (int i = 0; i < rings; i++) {
            for (int j = 0; j < slices; j++) {
                int a = i * discStride + j;
                int b = a + discStride;
                int c = a + 1;
                int d = b + 1;
                indices[idx++] = a;
                indices[idx++] = b;
                indices[idx++] = c;
                indices[idx++] = c;
                indices[idx++] = b;
                indices[idx++] = d;
            }
        }

        int baseVertex = discVerts;
        for (int cIdx = 0; cIdx < clodCount; cIdx++) {
            double angle = (cIdx * 2.399963) % (2.0 * Math.PI);
            float dist = SOIL_RADIUS * (0.14f + 0.72f * ((cIdx % 9) / 8.0f));
            float cx = dist * (float) Math.cos(angle);
            float cz = dist * (float) Math.sin(angle);
            float cy = WebWateringSimulation.evaluateSoilHeight(cx, cz, dist / SOIL_RADIUS);
            float clodR = 0.0022f + 0.0025f * ((cIdx * 5) % 4) / 3.0f;

            for (int i = 0; i <= clodStacks; i++) {
                double phi = Math.PI * i / clodStacks;
                float sinPhi = (float) Math.sin(phi);
                float cosPhi = (float) Math.cos(phi);
                for (int j = 0; j <= clodSlices; j++) {
                    double theta = 2.0 * Math.PI * j / clodSlices;
                    vertices[vIdx] = cx + clodR * sinPhi * (float) Math.cos(theta);
                    vertices[vIdx + 1] = cy + clodR * 0.58f * (-cosPhi);
                    vertices[vIdx + 2] = cz + clodR * 0.86f * sinPhi * (float) Math.sin(theta);
                    vIdx += 3;
                }
            }

            for (int i = 0; i < clodStacks; i++) {
                for (int j = 0; j < clodSlices; j++) {
                    int a = baseVertex + i * clodStride + j;
                    int b = a + clodStride;
                    int a1 = a + 1;
                    int b1 = b + 1;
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

        computeTriangleNormals(vertices, indices, normals);
        return new MeshData(vertices, normals, null, null, indices);
    }

    /** Builds the organically curved seed mesh resting flush at y = 0 matching SeedMeshRenderer. */
    public static MeshData buildSeedMesh() {
        int stacks = 36;
        int slices = 48;
        int stride = slices + 1;
        int vertexCount = (stacks + 1) * stride;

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
        for (int i = 0; i <= stacks; i++) {
            double phi = Math.PI * i / stacks;
            float t = 0.5f * (1.0f - (float) Math.cos(phi));
            float sinPhi = (float) Math.sin(phi);
            float profile = sinPhi * (1.12f - 0.52f * t + 0.18f * (float) Math.sin(Math.PI * t));
            float spineX = 0.011f * (float) Math.sin(Math.PI * t) - 0.005f * t;

            for (int j = 0; j <= slices; j++) {
                float u = (float) j / slices;
                double theta = 2.0 * Math.PI * u;
                float cosTheta = (float) Math.cos(theta);
                float sinTheta = (float) Math.sin(theta);

                double wrappedAngle = Math.atan2(sinTheta, cosTheta);
                float crease = (float) (0.16 * Math.exp(-(wrappedAngle * wrappedAngle) / 0.22) * sinPhi);
                float ridges = 1.0f + 0.025f * (float) Math.cos(5.0 * theta) * sinPhi;

                float rx = baseRadius * profile * (1.0f - crease) * ridges;
                float rz = baseRadius * profile * zFlatten * (1.0f - 0.5f * crease) * ridges;

                float sx = spineX + rx * cosTheta;
                float sy = seedLength * t;
                float sz = rz * sinTheta;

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

        float centerX = 0.5f * (minX + maxX);
        float centerZ = 0.5f * (minZ + maxZ);
        for (int k = 0; k < vertexCount; k++) {
            int offset = k * 3;
            vertices[offset] -= centerX;
            vertices[offset + 1] -= minY;
            vertices[offset + 2] -= centerZ;
        }

        int[] indices = buildGridIndices(stacks, slices, 0);
        computeSmoothNormalsWithSeam(vertices, indices, normals, stacks + 1, stride, slices, true);
        return new MeshData(vertices, normals, uvs, null, indices);
    }

    /** Builds the curved leaf blade mesh matching LeafRenderer. */
    public static MeshData buildLeafMesh() {
        int lengthSegments = 22;
        int widthSegments = 12;
        int cols = widthSegments + 1;
        int vertexCount = (lengthSegments + 1) * cols;

        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float[] uvs = new float[vertexCount * 2];

        float leafLength = 0.108f;
        float maxHalfWidth = 0.038f;

        int vIdx = 0;
        int uvIdx = 0;
        for (int i = 0; i <= lengthSegments; i++) {
            float along = (float) i / lengthSegments;
            float halfWidth;
            if (along < 0.14f) {
                halfWidth = 0.0018f + 0.002f * (along / 0.14f);
            } else {
                float bladeT = (along - 0.14f) / 0.86f;
                halfWidth = maxHalfWidth
                        * (float) Math.pow(Math.sin(Math.PI * bladeT), 0.72)
                        * (1.0f - 0.22f * bladeT);
            }

            float archY = 0.013f * (float) Math.sin(Math.PI * along) - 0.008f * along * along;
            float x = leafLength * along;

            for (int j = 0; j <= widthSegments; j++) {
                float across = 2.0f * ((float) j / widthSegments) - 1.0f;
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

        int[] indices = buildGridIndices(lengthSegments, widthSegments, 0);
        computeTriangleNormals(vertices, indices, normals);
        return new MeshData(vertices, normals, uvs, null, indices);
    }

    /** Builds the watering can mesh (body, handle, spout, brass rose) matching WateringCanRenderer. */
    public static MeshData buildWateringCanMesh() {
        List<Float> posList = new ArrayList<>();
        List<Float> normList = new ArrayList<>();
        List<Float> uvList = new ArrayList<>();
        List<Float> partList = new ArrayList<>();
        List<Integer> idxList = new ArrayList<>();

        appendCanBodyLathe(posList, normList, uvList, partList, idxList);
        appendBezierTube(
                new float[]{0.034f, 0.095f, 0.0f}, new float[]{0.075f, 0.100f, 0.0f},
                new float[]{0.076f, 0.044f, 0.0f}, new float[]{0.041f, 0.022f, 0.0f},
                0.0044f, 0.0044f, 0.0f, posList, normList, uvList, partList, idxList);
        appendBezierTube(
                new float[]{-0.039f, 0.025f, 0.0f}, new float[]{-0.072f, 0.042f, 0.0f},
                new float[]{-0.095f, 0.094f, 0.0f}, new float[]{-0.114f, 0.101f, 0.0f},
                0.0095f, 0.0048f, 0.0f, posList, normList, uvList, partList, idxList);
        appendSprinklerRose(posList, normList, uvList, partList, idxList);

        int[] indices = new int[idxList.size()];
        for (int i = 0; i < idxList.size(); i++) {
            indices[i] = idxList.get(i);
        }
        return new MeshData(
                toFloatArray(posList),
                toFloatArray(normList),
                toFloatArray(uvList),
                toFloatArray(partList),
                indices
        );
    }

    /** Builds the teardrop water droplet mesh matching WaterRenderer. */
    public static MeshData buildDropletMesh() {
        int stacks = 7;
        int slices = 10;
        int stride = slices + 1;
        int vertexCount = (stacks + 1) * stride;
        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];

        float radius = 0.0028f;
        int vIdx = 0;
        for (int i = 0; i <= stacks; i++) {
            double phi = Math.PI * i / stacks;
            float sinPhi = (float) Math.sin(phi);
            float cosPhi = (float) Math.cos(phi);
            float t = 0.5f * (1.0f - cosPhi);
            float taper = 1.0f - 0.52f * t;

            for (int j = 0; j <= slices; j++) {
                double theta = 2.0 * Math.PI * j / slices;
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
        int[] indices = buildGridIndices(stacks, slices, 0);
        return new MeshData(vertices, normals, null, null, indices);
    }

    /** Builds the expanding splash ripple ring matching WaterRenderer. */
    public static MeshData buildSplashRingMesh() {
        int slices = 20;
        int vertexCount = (slices + 1) * 2;
        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float innerR = 0.76f;
        float outerR = 1.00f;

        int vIdx = 0;
        for (int j = 0; j <= slices; j++) {
            double theta = 2.0 * Math.PI * j / slices;
            float cosT = (float) Math.cos(theta);
            float sinT = (float) Math.sin(theta);

            vertices[vIdx] = innerR * cosT;
            vertices[vIdx + 1] = 0.0f;
            vertices[vIdx + 2] = innerR * sinT;
            normals[vIdx + 1] = 1.0f;
            vIdx += 3;

            vertices[vIdx] = outerR * cosT;
            vertices[vIdx + 1] = 0.0f;
            vertices[vIdx + 2] = outerR * sinT;
            normals[vIdx + 1] = 1.0f;
            vIdx += 3;
        }

        int[] indices = new int[slices * 6];
        int idx = 0;
        for (int j = 0; j < slices; j++) {
            int a = j * 2;
            int b = a + 1;
            int c = a + 2;
            int d = a + 3;
            indices[idx++] = a;
            indices[idx++] = b;
            indices[idx++] = c;
            indices[idx++] = c;
            indices[idx++] = b;
            indices[idx++] = d;
        }
        return new MeshData(vertices, normals, null, null, indices);
    }

    /**
     * Dynamically generates the downward-growing taproot and lateral rootlets for a given
     * normalized rootProgress [0..1], matching RootRenderer.
     */
    public static MeshData computeRootGeometry(float progress) {
        if (progress <= 0.01f) {
            return new MeshData(new float[0], new float[0], null, new float[0], new int[0]);
        }
        int segments = 20;
        int slices = 10;
        int stride = slices + 1;

        List<Float> posList = new ArrayList<>();
        List<Float> normList = new ArrayList<>();
        List<Float> alongList = new ArrayList<>();
        List<Integer> idxList = new ArrayList<>();

        appendRootBranch(0, progress, 0.0042f, segments, slices, stride, posList, normList, alongList, idxList);
        if (progress > 0.30f) {
            appendRootBranch(1, Math.min(1.0f, (progress - 0.30f) / 0.55f), 0.0024f,
                    segments, slices, stride, posList, normList, alongList, idxList);
        }
        if (progress > 0.45f) {
            appendRootBranch(2, Math.min(1.0f, (progress - 0.45f) / 0.50f), 0.0021f,
                    segments, slices, stride, posList, normList, alongList, idxList);
        }
        if (progress > 0.58f) {
            appendRootBranch(3, Math.min(1.0f, (progress - 0.58f) / 0.42f), 0.0018f,
                    segments, slices, stride, posList, normList, alongList, idxList);
        }

        int[] indices = new int[idxList.size()];
        for (int i = 0; i < idxList.size(); i++) {
            indices[i] = idxList.get(i);
        }
        return new MeshData(
                toFloatArray(posList), toFloatArray(normList), null, toFloatArray(alongList), indices);
    }

    /**
     * Dynamically generates the curved green stem mesh for a given stemProgress [0..1],
     * matching StemRenderer.
     */
    public static MeshData computeStemGeometry(float progress) {
        if (progress <= 0.01f) {
            return new MeshData(new float[0], new float[0], null, new float[0], new int[0]);
        }
        int segments = 28;
        int slices = 14;
        int stride = slices + 1;
        int vertexCount = (segments + 1) * stride;

        float[] vertices = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float[] along = new float[vertexCount];

        float[] pos = new float[3];
        float[] nextPos = new float[3];
        float[] prevPos = new float[3];
        float[] tangent = new float[3];
        float[] sideA = new float[3];
        float[] sideB = new float[3];

        for (int i = 0; i <= segments; i++) {
            float s = (float) i / segments;
            evaluateStemSpine(s, progress, pos);
            evaluateStemSpine(Math.min(1.0f, s + 0.02f), progress, nextPos);
            evaluateStemSpine(Math.max(0.0f, s - 0.02f), progress, prevPos);

            tangent[0] = nextPos[0] - prevPos[0];
            tangent[1] = nextPos[1] - prevPos[1];
            tangent[2] = nextPos[2] - prevPos[2];
            normalize(tangent, 0.0f, 1.0f, 0.0f);

            cross(tangent[0], tangent[1], tangent[2], 0.0f, 0.0f, 1.0f, sideA);
            normalize(sideA, 1.0f, 0.0f, 0.0f);
            cross(sideA[0], sideA[1], sideA[2], tangent[0], tangent[1], tangent[2], sideB);
            normalize(sideB, 0.0f, 0.0f, 1.0f);

            float thicknessScale = 0.55f + 0.45f * progress;
            float radius = (0.0066f - 0.0030f * s) * thicknessScale;
            if (i == segments) {
                radius *= 0.80f;
            }

            for (int j = 0; j <= slices; j++) {
                double angle = 2.0 * Math.PI * j / slices;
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
                along[vIndex] = s;
            }
        }

        int[] indices = buildGridIndices(segments, slices, 0);
        return new MeshData(vertices, normals, null, along, indices);
    }

    /** Returns the stem tip position [x, y, z] in plant-local coordinates matching StemRenderer. */
    public static float[] getStemTipPosition(float progress) {
        float[] out = new float[3];
        evaluateStemSpine(1.0f, Math.max(0.0f, Math.min(1.0f, progress)), out);
        return out;
    }

    private static void evaluateStemSpine(float s, float progress, float[] out) {
        float height = 0.220f * progress;
        float u = s * progress;
        float archOffset = (1.0f - 0.55f * progress) * 0.024f * (float) Math.sin(Math.PI * u);
        out[0] = 0.004f * (1.0f - s) + archOffset;
        out[1] = 0.014f + height * s;
        out[2] = 0.005f * (float) Math.sin(Math.PI * 1.4 * u);
    }

    private static void appendRootBranch(
            int branchId, float progress, float baseRadius,
            int segments, int slices, int stride,
            List<Float> posList, List<Float> normList, List<Float> alongList, List<Integer> idxList) {
        int baseVertex = posList.size() / 3;
        float[] pos = new float[3];
        float[] nextPos = new float[3];
        float[] prevPos = new float[3];
        float[] tangent = new float[3];
        float[] sideA = new float[3];
        float[] sideB = new float[3];

        for (int i = 0; i <= segments; i++) {
            float s = (float) i / segments;
            float u = s * progress;
            evaluateRootBranchPoint(branchId, u, pos);
            evaluateRootBranchPoint(branchId, Math.min(progress, u + 0.01f), nextPos);
            evaluateRootBranchPoint(branchId, Math.max(0.0f, u - 0.01f), prevPos);

            tangent[0] = nextPos[0] - prevPos[0];
            tangent[1] = nextPos[1] - prevPos[1];
            tangent[2] = nextPos[2] - prevPos[2];
            normalize(tangent, 0.0f, -1.0f, 0.0f);

            float refX = Math.abs(tangent[0]) < 0.8f ? 1.0f : 0.0f;
            float refZ = Math.abs(tangent[0]) < 0.8f ? 0.0f : 1.0f;
            cross(tangent[0], tangent[1], tangent[2], refX, 0.0f, refZ, sideA);
            normalize(sideA, 1.0f, 0.0f, 0.0f);
            cross(sideA[0], sideA[1], sideA[2], tangent[0], tangent[1], tangent[2], sideB);
            normalize(sideB, 0.0f, 0.0f, 1.0f);

            float radius = (i == segments) ? 0.0f : baseRadius * (1.0f - s) * (0.45f + 0.55f * progress);
            for (int j = 0; j <= slices; j++) {
                double angle = 2.0 * Math.PI * j / slices;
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
                alongList.add(s);
            }
        }

        for (int i = 0; i < segments; i++) {
            for (int j = 0; j < slices; j++) {
                int a = baseVertex + i * stride + j;
                int b = a + stride;
                int c = a + 1;
                int d = b + 1;
                idxList.add(a);
                idxList.add(b);
                idxList.add(c);
                idxList.add(c);
                idxList.add(b);
                idxList.add(d);
            }
        }
    }

    private static void evaluateRootBranchPoint(int branchId, float u, float[] out) {
        if (branchId == 0) {
            out[0] = -0.003f - 0.006f * (float) Math.sin(u * Math.PI * 0.8);
            out[1] = 0.001f - 0.052f * u;
            out[2] = 0.003f * (float) Math.sin(u * 3.0);
        } else if (branchId == 1) {
            out[0] = -0.003f - 0.022f * u;
            out[1] = -0.002f - 0.038f * u;
            out[2] = 0.002f + 0.016f * u;
        } else if (branchId == 2) {
            out[0] = 0.003f + 0.021f * u;
            out[1] = -0.002f - 0.036f * u;
            out[2] = -0.002f - 0.015f * u;
        } else {
            out[0] = 0.001f - 0.016f * u;
            out[1] = -0.003f - 0.034f * u;
            out[2] = -0.003f - 0.018f * u;
        }
    }

    private static void appendCanBodyLathe(
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Integer> idxList) {
        int slices = 32;
        int baseVertex = posList.size() / 3;
        int rings = CAN_BODY_PROFILE.length;
        int stride = slices + 1;

        for (int i = 0; i < rings; i++) {
            float r = CAN_BODY_PROFILE[i][0];
            float y = CAN_BODY_PROFILE[i][1];
            float part = CAN_BODY_PROFILE[i][2];
            float v = (float) i / (rings - 1);
            for (int j = 0; j <= slices; j++) {
                float u = (float) j / slices;
                double theta = 2.0 * Math.PI * u;
                posList.add(r * (float) Math.cos(theta));
                posList.add(y);
                posList.add(r * (float) Math.sin(theta));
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
            for (int j = 0; j < slices; j++) {
                int a = baseVertex + i * stride + j;
                int b = a + stride;
                int c = a + 1;
                int d = b + 1;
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

    private static void appendBezierTube(
            float[] p0, float[] p1, float[] p2, float[] p3,
            float startRadius, float endRadius, float partId,
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Integer> idxList) {
        int segments = 18;
        int slices = 10;
        int baseVertex = posList.size() / 3;
        int stride = slices + 1;

        float[] pos = new float[3];
        float[] prevPos = new float[3];
        float[] nextPos = new float[3];
        float[] tangent = new float[3];
        float[] sideA = new float[3];
        float[] sideB = new float[3];

        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments;
            evalBezier(p0, p1, p2, p3, t, pos);
            evalBezier(p0, p1, p2, p3, Math.max(0.0f, t - 0.02f), prevPos);
            evalBezier(p0, p1, p2, p3, Math.min(1.0f, t + 0.02f), nextPos);

            tangent[0] = nextPos[0] - prevPos[0];
            tangent[1] = nextPos[1] - prevPos[1];
            tangent[2] = nextPos[2] - prevPos[2];
            normalize(tangent, 0.0f, 1.0f, 0.0f);

            cross(tangent[0], tangent[1], tangent[2], 0.0f, 0.0f, 1.0f, sideA);
            normalize(sideA, 1.0f, 0.0f, 0.0f);
            cross(sideA[0], sideA[1], sideA[2], tangent[0], tangent[1], tangent[2], sideB);
            normalize(sideB, 0.0f, 0.0f, 1.0f);

            float radius = startRadius + (endRadius - startRadius) * t;
            for (int j = 0; j <= slices; j++) {
                float u = (float) j / slices;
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

        for (int i = 0; i < segments; i++) {
            for (int j = 0; j < slices; j++) {
                int a = baseVertex + i * stride + j;
                int b = a + stride;
                int c = a + 1;
                int d = b + 1;
                idxList.add(a);
                idxList.add(b);
                idxList.add(c);
                idxList.add(c);
                idxList.add(b);
                idxList.add(d);
            }
        }
    }

    private static void appendSprinklerRose(
            List<Float> posList, List<Float> normList, List<Float> uvList,
            List<Float> partList, List<Integer> idxList) {
        int roseSlices = 18;
        int baseVertex = posList.size() / 3;
        int stride = roseSlices + 1;

        float axX = -0.938f;
        float axY = 0.346f;
        float perpX = -axY;
        float perpY = axX;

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

            for (int j = 0; j <= roseSlices; j++) {
                float u = (float) j / roseSlices;
                double theta = 2.0 * Math.PI * u;
                float cosT = (float) Math.cos(theta);
                float sinT = (float) Math.sin(theta);

                posList.add(cx + r * perpX * cosT);
                posList.add(cy + r * perpY * cosT);
                posList.add(r * sinT);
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
            for (int j = 0; j < roseSlices; j++) {
                int a = baseVertex + i * stride + j;
                int b = a + stride;
                int c = a + 1;
                int d = b + 1;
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

    private static int[] buildGridIndices(int rows, int cols, int baseVertex) {
        int[] indices = new int[rows * cols * 6];
        int stride = cols + 1;
        int idx = 0;
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                int a = baseVertex + i * stride + j;
                int b = a + stride;
                int c = a + 1;
                int d = b + 1;
                indices[idx++] = a;
                indices[idx++] = b;
                indices[idx++] = c;
                indices[idx++] = c;
                indices[idx++] = b;
                indices[idx++] = d;
            }
        }
        return indices;
    }

    private static void computeTriangleNormals(float[] vertices, int[] indices, float[] normals) {
        for (int i = 0; i < indices.length; i += 3) {
            int ia = indices[i] * 3;
            int ib = indices[i + 1] * 3;
            int ic = indices[i + 2] * 3;
            accumulateFaceNormal(vertices, normals, ia, ib, ic);
        }
        normalizeNormalsArray(normals);
    }

    private static void computeSmoothNormalsWithSeam(
            float[] vertices, int[] indices, float[] normals,
            int rings, int stride, int slices, boolean averagePoles) {
        for (int i = 0; i < indices.length; i += 3) {
            int ia = indices[i] * 3;
            int ib = indices[i + 1] * 3;
            int ic = indices[i + 2] * 3;
            accumulateFaceNormal(vertices, normals, ia, ib, ic);
        }

        for (int i = 0; i < rings; i++) {
            int first = (i * stride) * 3;
            int last = (i * stride + slices) * 3;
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

        if (averagePoles) {
            int[] poleRows = {0, rings - 1};
            for (int row : poleRows) {
                float px = 0.0f;
                float py = 0.0f;
                float pz = 0.0f;
                for (int j = 0; j < slices; j++) {
                    int offset = (row * stride + j) * 3;
                    px += normals[offset];
                    py += normals[offset + 1];
                    pz += normals[offset + 2];
                }
                for (int j = 0; j <= slices; j++) {
                    int offset = (row * stride + j) * 3;
                    normals[offset] = px;
                    normals[offset + 1] = py;
                    normals[offset + 2] = pz;
                }
            }
        }
        normalizeNormalsArray(normals);
    }

    private static void accumulateFaceNormal(float[] vertices, float[] normals, int ia, int ib, int ic) {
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

    private static void normalizeNormalsArray(float[] normals) {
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

    private static void computeSmoothNormalsForRange(
            List<Float> posList, List<Float> normList, List<Integer> idxList,
            int startIdx, int baseVertex, int vertexCount) {
        for (int i = startIdx; i < idxList.size(); i += 3) {
            int ia = idxList.get(i);
            int ib = idxList.get(i + 1);
            int ic = idxList.get(i + 2);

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

    private static void evalBezier(float[] p0, float[] p1, float[] p2, float[] p3, float t, float[] out) {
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

    private static void cross(float ax, float ay, float az, float bx, float by, float bz, float[] out) {
        out[0] = ay * bz - az * by;
        out[1] = az * bx - ax * bz;
        out[2] = ax * by - ay * bx;
    }

    private static void normalize(float[] v, float fx, float fy, float fz) {
        float len = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len > 1e-6f) {
            v[0] /= len;
            v[1] /= len;
            v[2] /= len;
        } else {
            v[0] = fx;
            v[1] = fy;
            v[2] = fz;
        }
    }
}
