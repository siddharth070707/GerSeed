import * as THREE from 'three';

/**
 * Three.js 3D Scene & Shader Builder (`scene-builder.js`)
 * ---------------------------------------------------------------------------
 * Why JavaScript is required here:
 * Three.js (`THREE.BufferGeometry`, `THREE.ShaderMaterial`, `THREE.Group`)
 * interfaces directly with the browser's WebGL2/WebGL context.
 *
 * All 3D geometry vertex buffers, normals, UV coordinates, botanical curve math
 * (roots, stem spine, leaf arch, pot lathe, soil crumbs, watering can tubes),
 * and droplet/splash particle physics are computed by the compiled Java core
 * (`WebProceduralMeshes` and `WebWateringSimulation`) and uploaded here.
 *
 * Shaders faithfully reproduce GerSeed's Android OpenGL ES 2.0 shaders from:
 * - `PotRenderer.java`
 * - `SoilRenderer.java`
 * - `SeedMeshRenderer.java`
 * - `RootRenderer.java`
 * - `StemRenderer.java`
 * - `LeafRenderer.java`
 * - `WateringCanRenderer.java`
 * - `WaterRenderer.java`
 * - `PlaneRenderer.java`
 */

function toBufferGeometry(jsMesh, extraAttrName = null) {
  const geom = new THREE.BufferGeometry();
  if (!jsMesh || jsMesh.empty || !jsMesh.positions || jsMesh.positions.length === 0) {
    return geom;
  }
  geom.setAttribute('position', new THREE.BufferAttribute(jsMesh.positions, 3));
  geom.setAttribute('normal', new THREE.BufferAttribute(jsMesh.normals, 3));
  if (jsMesh.uvs) {
    geom.setAttribute('uv', new THREE.BufferAttribute(jsMesh.uvs, 2));
  }
  if (extraAttrName && jsMesh.extra) {
    geom.setAttribute(extraAttrName, new THREE.BufferAttribute(jsMesh.extra, 1));
  }
  if (jsMesh.indices) {
    geom.setIndex(new THREE.BufferAttribute(jsMesh.indices, 1));
  }
  geom.computeBoundingSphere();
  return geom;
}

function createShadowDiscGeometry(radiusX, radiusZ, yOffset = 0.001) {
  const slices = 36;
  const positions = new Float32Array((slices + 2) * 3);
  const radials = new Float32Array(slices + 2);
  const indices = [];

  positions[0] = 0;
  positions[1] = yOffset;
  positions[2] = 0;
  radials[0] = 0;

  for (let i = 0; i <= slices; i++) {
    const angle = (2 * Math.PI * i) / slices;
    const o = (i + 1) * 3;
    positions[o] = radiusX * Math.cos(angle);
    positions[o + 1] = yOffset;
    positions[o + 2] = radiusZ * Math.sin(angle);
    radials[i + 1] = 1.0;
    if (i < slices) {
      indices.push(0, i + 1, i + 2);
    }
  }

  const geom = new THREE.BufferGeometry();
  geom.setAttribute('position', new THREE.BufferAttribute(positions, 3));
  geom.setAttribute('aRadial', new THREE.BufferAttribute(radials, 1));
  geom.setIndex(indices);
  return geom;
}

function createPotMaterial() {
  return new THREE.ShaderMaterial({
    uniforms: {
      uOpacity: { value: 1.0 }
    },
    transparent: false,
    depthWrite: true,
    side: THREE.DoubleSide,
    vertexShader: /* glsl */ `
      varying vec3 vWorldNormal;
      varying vec3 vLocalPos;
      varying vec2 vUv;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
        vLocalPos = position;
        vUv = uv;
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      uniform float uOpacity;
      varying vec3 vWorldNormal;
      varying vec3 vLocalPos;
      varying vec2 vUv;
      void main() {
        vec3 n = normalize(gl_FrontFacing ? vWorldNormal : -vWorldNormal);
        float u = vUv.x;
        float h = clamp(vLocalPos.y / 0.138, 0.0, 1.0);
        float radial = length(vLocalPos.xz);

        vec3 clayBase = vec3(0.65, 0.34, 0.21);
        vec3 clayWarm = vec3(0.74, 0.42, 0.27);
        vec3 clayDeep = vec3(0.45, 0.21, 0.13);
        vec3 mineralDust = vec3(0.76, 0.63, 0.54);

        float angle = u * 6.2831853;
        float coarseNoise = 0.5 + 0.5 * sin(vLocalPos.x * 130.0 + cos(vLocalPos.z * 145.0) * 1.9)
                          * cos(vLocalPos.y * 120.0 + sin(angle * 7.0));
        float finePores = 0.5 + 0.5 * sin(vLocalPos.x * 360.0 + vLocalPos.z * 340.0)
                        * cos(vLocalPos.y * 390.0 - angle * 18.0);
        float wheelBand = 0.5 + 0.5 * sin(vLocalPos.y * 210.0 + 0.4 * sin(angle * 3.0));

        float rimZone = smoothstep(0.76, 0.94, h);
        float footZone = 1.0 - smoothstep(0.0, 0.22, h);

        vec3 albedo = mix(clayBase, clayWarm, 0.22 * wheelBand + 0.24 * rimZone);
        albedo = mix(albedo, clayDeep, 0.20 * coarseNoise + 0.26 * footZone);
        albedo = mix(albedo, clayDeep * 0.82, 0.14 * smoothstep(0.70, 0.96, finePores));
        albedo = mix(albedo, mineralDust, 0.12 * rimZone * coarseNoise);

        float drainMask = (1.0 - smoothstep(0.011, 0.022, radial))
                        * (1.0 - smoothstep(0.010, 0.026, vLocalPos.y));
        albedo = mix(albedo, vec3(0.08, 0.05, 0.04), drainMask);

        float hemi = 0.5 + 0.5 * n.y;
        vec3 ambient = mix(vec3(0.24, 0.18, 0.15), vec3(0.42, 0.38, 0.34), hemi);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        float keyDiff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);
        vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));
        float fillDiff = max(0.0, dot(n, fillDir)) * 0.22;

        vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));
        float ndh = max(0.0, dot(n, halfVec));
        float s2 = ndh * ndh;
        float spec = (s2 * s2) * 0.045;

        float footAo = mix(0.68, 1.0, smoothstep(0.0, 0.018, vLocalPos.y));
        float underRimAo = 1.0 - 0.22 * exp(-((h - 0.78) * (h - 0.78)) / 0.0012);

        vec3 lit = albedo * (ambient + vec3(0.84, 0.80, 0.75) * keyDiff + fillDiff)
                 * footAo * underRimAo + vec3(0.95, 0.86, 0.78) * spec;
        gl_FragColor = vec4(lit, uOpacity);
      }
    `
  });
}

function createSoilMaterial() {
  return new THREE.ShaderMaterial({
    uniforms: {
      uMoisture: { value: 0.0 },
      uOpacity: { value: 1.0 }
    },
    transparent: false,
    depthWrite: true,
    vertexShader: /* glsl */ `
      varying vec3 vWorldNormal;
      varying vec3 vLocalPos;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
        vLocalPos = position;
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      uniform float uMoisture;
      uniform float uOpacity;
      varying vec3 vWorldNormal;
      varying vec3 vLocalPos;
      void main() {
        vec3 n = normalize(vWorldNormal);
        float r = length(vLocalPos.xz);
        float rNorm = clamp(r / 0.083, 0.0, 1.0);

        float clump = 0.5 + 0.5 * sin(vLocalPos.x * 160.0 + sin(vLocalPos.z * 185.0) * 2.1)
                    * cos(vLocalPos.z * 155.0 - vLocalPos.x * 95.0);
        float fineGrain = 0.5 + 0.5 * sin(vLocalPos.x * 480.0 + vLocalPos.z * 430.0)
                        * sin(vLocalPos.z * 520.0 - vLocalPos.x * 390.0);
        float perlite = smoothstep(0.88, 0.99, sin(vLocalPos.x * 340.0) * cos(vLocalPos.z * 370.0));

        vec3 warmBrown = vec3(0.32, 0.21, 0.14);
        vec3 darkPeat  = vec3(0.19, 0.12, 0.08);
        vec3 sandSpeck = vec3(0.45, 0.34, 0.24);
        vec3 perliteFleck = vec3(0.68, 0.62, 0.54);

        vec3 dryColor = mix(warmBrown, darkPeat, 0.52 * clump);
        dryColor = mix(dryColor, sandSpeck, 0.28 * smoothstep(0.66, 0.96, fineGrain));
        dryColor = mix(dryColor, perliteFleck, 0.22 * perlite);

        float wetSpread = smoothstep(1.0, 0.12, rNorm * (1.12 - 0.55 * uMoisture));
        float wetness = clamp(uMoisture * (0.68 + 0.32 * wetSpread), 0.0, 1.0);
        vec3 soilColor = mix(dryColor, dryColor * vec3(0.54, 0.50, 0.46), wetness);

        float wallAo = mix(1.0, 0.72, smoothstep(0.70, 1.0, rNorm));
        float hemi = 0.5 + 0.5 * n.y;
        vec3 ambient = mix(vec3(0.24, 0.19, 0.16), vec3(0.38, 0.34, 0.30), hemi);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        float diff = max(0.0, (dot(n, keyDir) + 0.22) / 1.22);

        vec3 halfVec = normalize(keyDir + vec3(0.0, 0.40, 0.92));
        float ndh = max(0.0, dot(n, halfVec));
        float s2 = ndh * ndh;
        float s4 = s2 * s2;
        float wetSpec = (s4 * s4) * (0.14 * wetness);

        vec3 lit = soilColor * (ambient + vec3(0.84, 0.80, 0.75) * diff) * wallAo
                 + vec3(0.84, 0.90, 0.94) * wetSpec;
        gl_FragColor = vec4(lit, uOpacity);
      }
    `
  });
}

function createSeedMaterial() {
  return new THREE.ShaderMaterial({
    vertexShader: /* glsl */ `
      varying vec3 vWorldNormal;
      varying vec3 vLocalPos;
      varying vec2 vUv;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
        vLocalPos = position;
        vUv = uv;
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      varying vec3 vWorldNormal;
      varying vec3 vLocalPos;
      varying vec2 vUv;
      void main() {
        vec3 n = normalize(vWorldNormal);
        float u = vUv.x;
        float v = vUv.y;

        vec3 darkUmber = vec3(0.23, 0.12, 0.05);
        vec3 chestnut  = vec3(0.47, 0.27, 0.12);
        vec3 warmTan   = vec3(0.67, 0.45, 0.23);

        float angle = u * 6.2831853;
        float striation = 0.5 + 0.5 * sin(angle * 18.0 + sin(v * 16.0) * 1.4);
        float mottle = 0.5 + 0.5 * sin(vLocalPos.x * 160.0 + sin(vLocalPos.z * 190.0) * 2.1)
                     * cos(vLocalPos.y * 140.0 + vLocalPos.x * 95.0);

        float c = max(0.0, cos(angle));
        float c2 = c * c;
        float seamMask = c2 * c2 * c2 * sin(v * 3.1415926);
        float tipBlend = smoothstep(0.62, 0.98, v);

        vec3 baseColor = mix(chestnut, warmTan, 0.25 * striation + 0.45 * tipBlend);
        baseColor = mix(baseColor, darkUmber, 0.24 * mottle + 0.55 * seamMask);

        float hemi = 0.5 + 0.5 * n.y;
        vec3 ambient = mix(vec3(0.20, 0.14, 0.10), vec3(0.38, 0.33, 0.28), hemi);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        float keyDiff = max(0.0, (dot(n, keyDir) + 0.20) / 1.20);
        vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));
        float fillDiff = max(0.0, dot(n, fillDir)) * 0.25;

        vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));
        float ndh = max(0.0, dot(n, halfVec));
        float s2 = ndh * ndh;
        float s4 = s2 * s2;
        float s8 = s4 * s4;
        float spec = (s8 * s8 * s8) * (0.08 - 0.05 * seamMask);

        float contactAo = mix(0.65, 1.0, smoothstep(0.0, 0.018, vLocalPos.y));
        vec3 lit = baseColor * (ambient + vec3(0.85, 0.82, 0.76) * keyDiff + fillDiff) * contactAo
                 + vec3(1.0, 0.93, 0.84) * spec;
        gl_FragColor = vec4(lit, 1.0);
      }
    `
  });
}

function createRootMaterial() {
  return new THREE.ShaderMaterial({
    vertexShader: /* glsl */ `
      attribute float aAlong;
      varying vec3 vWorldNormal;
      varying float vAlong;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
        vAlong = aAlong;
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      varying vec3 vWorldNormal;
      varying float vAlong;
      void main() {
        vec3 n = normalize(vWorldNormal);
        vec3 baseTan = vec3(0.70, 0.60, 0.44);
        vec3 tipCream = vec3(0.86, 0.81, 0.66);
        vec3 baseColor = mix(baseTan, tipCream, smoothstep(0.15, 0.95, vAlong));

        float hemi = 0.5 + 0.5 * n.y;
        vec3 ambient = mix(vec3(0.22, 0.18, 0.14), vec3(0.38, 0.34, 0.28), hemi);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        float diff = max(0.0, (dot(n, keyDir) + 0.25) / 1.25);
        vec3 lit = baseColor * (ambient + vec3(0.82, 0.78, 0.72) * diff);
        gl_FragColor = vec4(lit, 1.0);
      }
    `
  });
}

function createStemMaterial() {
  return new THREE.ShaderMaterial({
    vertexShader: /* glsl */ `
      attribute float aAlong;
      varying vec3 vWorldNormal;
      varying float vAlong;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
        vAlong = aAlong;
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      varying vec3 vWorldNormal;
      varying float vAlong;
      void main() {
        vec3 n = normalize(vWorldNormal);
        vec3 lowerGreen = vec3(0.20, 0.44, 0.16);
        vec3 upperShoot = vec3(0.38, 0.64, 0.23);
        vec3 baseColor = mix(lowerGreen, upperShoot, smoothstep(0.10, 0.95, vAlong));

        float hemi = 0.5 + 0.5 * n.y;
        vec3 ambient = mix(vec3(0.18, 0.22, 0.15), vec3(0.34, 0.38, 0.29), hemi);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        float diff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);
        vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));
        float fillDiff = max(0.0, dot(n, fillDir)) * 0.20;

        vec3 lit = baseColor * (ambient + vec3(0.84, 0.84, 0.78) * diff + fillDiff);
        gl_FragColor = vec4(lit, 1.0);
      }
    `
  });
}

function createLeafMaterial(toneShift) {
  return new THREE.ShaderMaterial({
    uniforms: {
      uToneShift: { value: toneShift }
    },
    side: THREE.DoubleSide,
    vertexShader: /* glsl */ `
      varying vec3 vWorldNormal;
      varying vec2 vUv;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
        vUv = uv;
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      uniform float uToneShift;
      varying vec3 vWorldNormal;
      varying vec2 vUv;
      void main() {
        vec3 n = normalize(gl_FrontFacing ? vWorldNormal : -vWorldNormal);
        float along = vUv.x;
        float across = vUv.y;

        vec3 deepLeaf   = vec3(0.14, 0.42, 0.13);
        vec3 freshLeaf  = vec3(0.32, 0.58, 0.20) + vec3(0.03, 0.04, 0.01) * uToneShift;
        vec3 midribTint = vec3(0.48, 0.68, 0.27);

        float bladeMask = smoothstep(0.12, 0.25, along) * (1.0 - smoothstep(0.75, 0.98, abs(across)));
        float pv = 0.5 + 0.5 * sin(along * 38.0 - abs(across) * 18.0);
        float primaryVein = pv * pv * pv;
        float fineVein = 0.5 + 0.5 * sin(along * 76.0 - abs(across) * 34.0);
        float midribMask = 1.0 - smoothstep(0.0, 0.13, abs(across));

        vec3 baseColor = mix(deepLeaf, freshLeaf, 0.30 * along + 0.22 * fineVein);
        baseColor = mix(baseColor, midribTint, 0.34 * primaryVein * bladeMask);
        baseColor = mix(baseColor, midribTint, 0.62 * midribMask * (1.0 - 0.45 * along));

        float hemi = 0.5 + 0.5 * n.y;
        vec3 ambient = mix(vec3(0.18, 0.24, 0.16), vec3(0.34, 0.40, 0.30), hemi);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        float diff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);
        vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));
        float fillDiff = max(0.0, dot(n, fillDir)) * 0.22;

        vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));
        float ndh = max(0.0, dot(n, halfVec));
        float s2 = ndh * ndh;
        float spec = (s2 * s2 * s2) * 0.06;

        vec3 lit = baseColor * (ambient + vec3(0.84, 0.84, 0.78) * diff + fillDiff)
                 + vec3(0.88, 0.95, 0.82) * spec;
        gl_FragColor = vec4(lit, 1.0);
      }
    `
  });
}

function createWateringCanMaterial() {
  return new THREE.ShaderMaterial({
    uniforms: {
      uAlpha: { value: 0.0 }
    },
    transparent: true,
    side: THREE.DoubleSide,
    vertexShader: /* glsl */ `
      attribute float aPart;
      varying vec3 vWorldNormal;
      varying vec2 vUv;
      varying float vPart;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
        vUv = uv;
        vPart = aPart;
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      uniform float uAlpha;
      varying vec3 vWorldNormal;
      varying vec2 vUv;
      varying float vPart;
      void main() {
        vec3 n = normalize(vWorldNormal);
        vec3 albedo;
        float specPower = 0.18;

        if (vPart > 1.5) {
          albedo = vec3(0.08, 0.14, 0.12);
          specPower = 0.04;
        } else if (vPart > 0.5) {
          vec3 brass = vec3(0.76, 0.62, 0.34);
          float holePattern = sin(vUv.x * 38.0) * cos(vUv.y * 38.0);
          float holeMask = step(0.45, vUv.y) * smoothstep(0.55, 0.85, holePattern);
          albedo = mix(brass, vec3(0.18, 0.14, 0.09), 0.72 * holeMask);
          specPower = 0.32;
        } else {
          vec3 sageMain = vec3(0.20, 0.46, 0.34);
          vec3 sageLight = vec3(0.28, 0.56, 0.42);
          albedo = mix(sageMain, sageLight, 0.30 * clamp(vUv.y, 0.0, 1.0));
          specPower = 0.16;
        }

        float hemi = 0.5 + 0.5 * n.y;
        vec3 ambient = mix(vec3(0.20, 0.22, 0.20), vec3(0.40, 0.42, 0.40), hemi);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        float diff = max(0.0, (dot(n, keyDir) + 0.24) / 1.24);
        vec3 fillDir = normalize(vec3(-0.55, 0.35, -0.45));
        float fillDiff = max(0.0, dot(n, fillDir)) * 0.22;

        vec3 halfVec = normalize(keyDir + vec3(0.0, 0.35, 0.94));
        float ndh = max(0.0, dot(n, halfVec));
        float s2 = ndh * ndh;
        float spec = (s2 * s2 * s2) * specPower;

        vec3 lit = albedo * (ambient + vec3(0.86, 0.84, 0.80) * diff + fillDiff)
                 + vec3(0.96, 0.96, 0.92) * spec;
        gl_FragColor = vec4(lit, uAlpha);
      }
    `
  });
}

function createDropletMaterial() {
  return new THREE.ShaderMaterial({
    uniforms: {
      uAlpha: { value: 1.0 }
    },
    transparent: true,
    depthWrite: false,
    vertexShader: /* glsl */ `
      varying vec3 vWorldNormal;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vWorldNormal = normalize((modelMatrix * vec4(normal, 0.0)).xyz);
      }
    `,
    fragmentShader: /* glsl */ `
      precision mediump float;
      uniform float uAlpha;
      varying vec3 vWorldNormal;
      void main() {
        vec3 n = normalize(vWorldNormal);
        vec3 keyDir = normalize(vec3(0.45, 0.88, 0.42));
        vec3 viewDir = normalize(vec3(0.0, 0.25, 0.96));
        float rim = 1.0 - max(0.0, abs(dot(n, viewDir)));
        float spec = max(0.0, dot(n, normalize(keyDir + viewDir)));
        float s2 = spec * spec;
        float s8 = s2 * s2 * s2 * s2;
        vec3 col = mix(vec3(0.80, 0.92, 0.99), vec3(0.98, 1.0, 1.0), 0.50 * rim + 0.50 * s8);
        float alpha = uAlpha * (0.14 + 0.42 * rim * rim + 0.34 * s8);
        gl_FragColor = vec4(col, alpha);
      }
    `
  });
}

function createShadowMaterial(isPotShadow = false) {
  return new THREE.ShaderMaterial({
    uniforms: {
      uAlpha: { value: 1.0 }
    },
    transparent: true,
    depthWrite: false,
    vertexShader: /* glsl */ `
      attribute float aRadial;
      varying float vRadial;
      void main() {
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        vRadial = aRadial;
      }
    `,
    fragmentShader: isPotShadow
      ? /* glsl */ `
        precision mediump float;
        uniform float uAlpha;
        varying float vRadial;
        void main() {
          float d = clamp(vRadial, 0.0, 1.0);
          float falloff = 1.0 - d;
          float contact = 0.32 * (1.0 - smoothstep(0.42, 0.72, d));
          float penumbra = 0.22 * falloff * falloff;
          gl_FragColor = vec4(0.02, 0.02, 0.01, (contact + penumbra) * uAlpha);
        }
      `
      : /* glsl */ `
        precision mediump float;
        uniform float uAlpha;
        varying float vRadial;
        void main() {
          float falloff = 1.0 - clamp(vRadial, 0.0, 1.0);
          float alpha = uAlpha * 0.40 * falloff * falloff;
          gl_FragColor = vec4(0.02, 0.02, 0.01, alpha);
        }
      `
  });
}

/**
 * Builds the entire GerSeed 3D scene graph driven by the Java core.
 * @param {object} javaCore Registered `window.GerSeedJava` API.
 * @returns {object} Scene rig + `syncFromJavaSnapshot(snapshot, timeSec)` updater.
 */
export function buildGerSeedRig(javaCore) {
  const staticMeshes = javaCore.buildStaticMeshes();
  const soilOffsetY = staticMeshes.soilSurfaceY + 0.002;

  const anchorGroup = new THREE.Group();
  anchorGroup.visible = false;

  // Pot + Contact Shadow
  const potMat = createPotMaterial();
  const potMesh = new THREE.Mesh(toBufferGeometry(staticMeshes.pot), potMat);
  potMesh.renderOrder = 2;
  anchorGroup.add(potMesh);

  const potShadowMesh = new THREE.Mesh(
    createShadowDiscGeometry(0.118, 0.118, 0.001),
    createShadowMaterial(true)
  );
  potShadowMesh.renderOrder = 1;
  anchorGroup.add(potShadowMesh);

  // Soil
  const soilMat = createSoilMaterial();
  const soilMesh = new THREE.Mesh(toBufferGeometry(staticMeshes.soil), soilMat);
  soilMesh.renderOrder = 1;
  anchorGroup.add(soilMesh);

  // Plant group anchored at soil center (SOIL_SURFACE_Y + 0.002)
  const plantGroup = new THREE.Group();
  plantGroup.position.set(0, soilOffsetY, 0);
  anchorGroup.add(plantGroup);

  // Roots (dynamic geometry from Java)
  const rootMat = createRootMaterial();
  const rootMesh = new THREE.Mesh(new THREE.BufferGeometry(), rootMat);
  rootMesh.visible = false;
  plantGroup.add(rootMesh);

  // Seed + Seed Shadow
  const seedMesh = new THREE.Mesh(toBufferGeometry(staticMeshes.seed), createSeedMaterial());
  plantGroup.add(seedMesh);

  const seedShadowMesh = new THREE.Mesh(
    createShadowDiscGeometry(0.032, 0.022, 0.001),
    createShadowMaterial(false)
  );
  plantGroup.add(seedShadowMesh);

  // Stem (dynamic geometry from Java)
  const stemMat = createStemMaterial();
  const stemMesh = new THREE.Mesh(new THREE.BufferGeometry(), stemMat);
  stemMesh.visible = false;
  plantGroup.add(stemMesh);

  // Two Leaves
  const leafGeometry = toBufferGeometry(staticMeshes.leaf);
  const leafA = new THREE.Mesh(leafGeometry, createLeafMaterial(0.0));
  const leafB = new THREE.Mesh(leafGeometry, createLeafMaterial(1.0));
  leafA.visible = false;
  leafB.visible = false;
  plantGroup.add(leafA);
  plantGroup.add(leafB);

  // Watering Can + Can Shadow
  const canMat = createWateringCanMaterial();
  const canMesh = new THREE.Mesh(
    toBufferGeometry(staticMeshes.wateringCan, 'aPart'),
    canMat
  );
  canMesh.visible = false;
  canMesh.renderOrder = 3;
  anchorGroup.add(canMesh);

  const canShadowMat = createShadowMaterial(false);
  const canShadowMesh = new THREE.Mesh(
    createShadowDiscGeometry(1.0, 1.0, 0.001),
    canShadowMat
  );
  canShadowMesh.visible = false;
  anchorGroup.add(canShadowMesh);

  // Particle pools for droplets, spray, and splash rings (driven by Java WebWateringSimulation)
  const dropletGeom = toBufferGeometry(staticMeshes.droplet);
  const dropletPool = [];
  for (let i = 0; i < 38; i++) {
    const m = new THREE.Mesh(dropletGeom, createDropletMaterial());
    m.visible = false;
    m.renderOrder = 4;
    anchorGroup.add(m);
    dropletPool.push(m);
  }

  const sprayPool = [];
  for (let i = 0; i < 24; i++) {
    const m = new THREE.Mesh(dropletGeom, createDropletMaterial());
    m.visible = false;
    m.renderOrder = 4;
    anchorGroup.add(m);
    sprayPool.push(m);
  }

  const splashRingGeom = toBufferGeometry(staticMeshes.splashRing);
  const splashPool = [];
  for (let i = 0; i < 12; i++) {
    const mat = new THREE.MeshBasicMaterial({
      color: 0xe0f5ff,
      transparent: true,
      opacity: 0.4,
      depthWrite: false,
      side: THREE.DoubleSide
    });
    const m = new THREE.Mesh(splashRingGeom, mat);
    m.visible = false;
    m.renderOrder = 4;
    anchorGroup.add(m);
    splashPool.push(m);
  }

  // Sage Surface Placement Reticle (matches PlaneRenderer.java aesthetic)
  const reticleGroup = createSageReticle();

  let cutawayMode = false;

  function setCutawayMode(enabled) {
    cutawayMode = Boolean(enabled);
    if (cutawayMode) {
      potMat.uniforms.uOpacity.value = 0.24;
      potMat.transparent = true;
      potMat.depthWrite = false;
      soilMat.uniforms.uOpacity.value = 0.34;
      soilMat.transparent = true;
      soilMat.depthWrite = false;
    } else {
      potMat.uniforms.uOpacity.value = 1.0;
      potMat.transparent = false;
      potMat.depthWrite = true;
      soilMat.uniforms.uOpacity.value = 1.0;
      soilMat.transparent = false;
      soilMat.depthWrite = true;
    }
    potMat.needsUpdate = true;
    soilMat.needsUpdate = true;
  }

  function syncFromJavaSnapshot(snapshot) {
    anchorGroup.visible = snapshot.seedPlaced;
    if (!snapshot.seedPlaced) {
      return;
    }

    soilMat.uniforms.uMoisture.value = snapshot.soilMoisture;

    // 1. Roots from Java WebProceduralMeshes
    const rootP = snapshot.rootProgress;
    if (rootP <= 0.01) {
      rootMesh.visible = false;
    } else {
      const nextRoot = javaCore.computeRootMeshIfNeeded(rootP);
      if (nextRoot) {
        if (nextRoot.empty) {
          rootMesh.visible = false;
        } else {
          rootMesh.geometry.dispose();
          rootMesh.geometry = toBufferGeometry(nextRoot, 'aAlong');
          rootMesh.visible = true;
        }
      } else {
        rootMesh.visible = rootMesh.geometry.attributes.position !== undefined;
      }
    }

    // 2. Stem from Java WebProceduralMeshes
    const stemP = snapshot.stemProgress;
    if (stemP <= 0.01) {
      stemMesh.visible = false;
    } else {
      const nextStem = javaCore.computeStemMeshIfNeeded(stemP);
      if (nextStem) {
        if (nextStem.empty) {
          stemMesh.visible = false;
        } else {
          stemMesh.geometry.dispose();
          stemMesh.geometry = toBufferGeometry(nextStem, 'aAlong');
          stemMesh.visible = true;
        }
      } else {
        stemMesh.visible = stemMesh.geometry.attributes.position !== undefined;
      }
    }

    // 3. Leaves attached to stem tip (exact match with LeafRenderer.java)
    const leafP = snapshot.leafProgress;
    if (leafP <= 0.01) {
      leafA.visible = false;
      leafB.visible = false;
    } else {
      const tip = javaCore.getStemTip(stemP);
      const scale = 0.15 + 0.85 * leafP;
      const unfoldA = THREE.MathUtils.degToRad(78.0 - 56.0 * leafP);
      const unfoldB = THREE.MathUtils.degToRad(78.0 - 50.0 * leafP);

      configureLeaf(leafA, tip, 20.0, unfoldA, 8.0, scale);
      configureLeaf(leafB, tip, 205.0, unfoldB, -10.0, scale * 0.94);
    }

    // 4. Watering can + floor shadow
    const canAlpha = snapshot.canAlpha;
    if (canAlpha > 0.01) {
      canMesh.visible = true;
      canMesh.position.set(snapshot.canX, snapshot.canY, snapshot.canZ);
      canMesh.rotation.set(0, 0, THREE.MathUtils.degToRad(snapshot.canTiltDeg));
      canMat.uniforms.uAlpha.value = canAlpha;

      const heightAtten = 1.0 / (1.0 + Math.max(0.0, snapshot.canY) * 5.0);
      const shadowRadius = 0.064 + 0.020 * (1.0 - heightAtten);
      canShadowMesh.visible = true;
      canShadowMesh.position.set(snapshot.canX, 0.0, snapshot.canZ);
      canShadowMesh.scale.set(shadowRadius, 1.0, shadowRadius * 0.85);
      canShadowMat.uniforms.uAlpha.value = canAlpha * heightAtten;
    } else {
      canMesh.visible = false;
      canShadowMesh.visible = false;
    }

    // 5. Falling droplets (packed [x, y, z, scale, stretchY])
    const drops = snapshot.dropletData;
    const dropCount = drops ? drops.length / 5 : 0;
    for (let i = 0; i < dropletPool.length; i++) {
      const m = dropletPool[i];
      if (i < dropCount) {
        const o = i * 5;
        const s = drops[o + 3];
        m.visible = true;
        m.position.set(drops[o], drops[o + 1], drops[o + 2]);
        m.scale.set(s, s * drops[o + 4], s);
        m.material.uniforms.uAlpha.value = 1.0;
      } else {
        m.visible = false;
      }
    }

    // 6. Spray particles (packed [x, y, z, alpha])
    const sprays = snapshot.sprayData;
    const sprayCount = sprays ? sprays.length / 4 : 0;
    for (let i = 0; i < sprayPool.length; i++) {
      const m = sprayPool[i];
      if (i < sprayCount) {
        const o = i * 4;
        m.visible = true;
        m.position.set(sprays[o], sprays[o + 1], sprays[o + 2]);
        m.scale.set(0.36, 0.36, 0.36);
        m.material.uniforms.uAlpha.value = sprays[o + 3];
      } else {
        m.visible = false;
      }
    }

    // 7. Splash ripple rings (packed [x, y, z, normalizedAge])
    const splashes = snapshot.splashData;
    const splashCount = splashes ? splashes.length / 4 : 0;
    for (let i = 0; i < splashPool.length; i++) {
      const m = splashPool[i];
      if (i < splashCount) {
        const o = i * 4;
        const age = splashes[o + 3];
        const s = 0.004 + 0.016 * age;
        m.visible = true;
        m.position.set(splashes[o], splashes[o + 1], splashes[o + 2]);
        m.scale.set(s, 1.0, s);
        m.material.opacity = 0.42 * (1.0 - age);
      } else {
        m.visible = false;
      }
    }
  }

  return {
    anchorGroup,
    reticleGroup,
    setCutawayMode,
    isCutawayMode: () => cutawayMode,
    syncFromJavaSnapshot
  };
}

function configureLeaf(mesh, tip, yawDeg, unfoldRad, rollDeg, scale) {
  mesh.visible = true;
  mesh.position.set(tip[0], tip[1] - 0.002, tip[2]);
  mesh.rotation.order = 'YXZ';
  mesh.rotation.set(0, 0, 0);
  // Match Android Matrix.rotateM order: Y(yaw) -> Z(unfold) -> X(roll)
  const qYaw = new THREE.Quaternion().setFromAxisAngle(
    new THREE.Vector3(0, 1, 0),
    THREE.MathUtils.degToRad(yawDeg)
  );
  const qUnfold = new THREE.Quaternion().setFromAxisAngle(
    new THREE.Vector3(0, 0, 1),
    unfoldRad
  );
  const qRoll = new THREE.Quaternion().setFromAxisAngle(
    new THREE.Vector3(1, 0, 0),
    THREE.MathUtils.degToRad(rollDeg)
  );
  mesh.quaternion.copy(qYaw).multiply(qUnfold).multiply(qRoll);
  mesh.scale.set(scale, scale, scale);
}

function createSageReticle() {
  const group = new THREE.Group();
  const fillGeom = new THREE.CircleGeometry(0.115, 48);
  fillGeom.rotateX(-Math.PI / 2);
  const fillMat = new THREE.MeshBasicMaterial({
    color: 0x8fc799,
    transparent: true,
    opacity: 0.18,
    depthWrite: false
  });
  const fillMesh = new THREE.Mesh(fillGeom, fillMat);
  fillMesh.position.y = 0.001;
  group.add(fillMesh);

  const ringGeom = new THREE.RingGeometry(0.108, 0.118, 48);
  ringGeom.rotateX(-Math.PI / 2);
  const ringMat = new THREE.MeshBasicMaterial({
    color: 0xbde6c2,
    transparent: true,
    opacity: 0.72,
    side: THREE.DoubleSide,
    depthWrite: false
  });
  const ringMesh = new THREE.Mesh(ringGeom, ringMat);
  ringMesh.position.y = 0.0015;
  group.add(ringMesh);

  const dotGeom = new THREE.CircleGeometry(0.012, 24);
  dotGeom.rotateX(-Math.PI / 2);
  const dotMat = new THREE.MeshBasicMaterial({
    color: 0xdff5e2,
    transparent: true,
    opacity: 0.85,
    depthWrite: false
  });
  const dotMesh = new THREE.Mesh(dotGeom, dotMat);
  dotMesh.position.y = 0.002;
  group.add(dotMesh);

  group.userData = { fillMat, ringMat, dotMat };
  return group;
}

/**
 * Builds the botanical studio backdrop table used exclusively in the
 * Interactive 3D Fallback mode (hidden during WebXR AR sessions).
 */
export function buildStudioEnvironment() {
  const group = new THREE.Group();

  // Subtle matte studio surface disc
  const tableGeom = new THREE.CircleGeometry(0.85, 64);
  tableGeom.rotateX(-Math.PI / 2);
  const tableMat = new THREE.MeshStandardMaterial({
    color: 0x16241d,
    roughness: 0.92,
    metalness: 0.02
  });
  const tableMesh = new THREE.Mesh(tableGeom, tableMat);
  tableMesh.position.y = -0.0005;
  group.add(tableMesh);

  // Outer sage ring boundary indicating interactive placement zone
  const zoneRingGeom = new THREE.RingGeometry(0.32, 0.324, 64);
  zoneRingGeom.rotateX(-Math.PI / 2);
  const zoneRingMat = new THREE.MeshBasicMaterial({
    color: 0x5c8a6b,
    transparent: true,
    opacity: 0.35,
    side: THREE.DoubleSide
  });
  const zoneRing = new THREE.Mesh(zoneRingGeom, zoneRingMat);
  zoneRing.position.y = 0.0005;
  group.add(zoneRing);

  return { group, hitTarget: tableMesh };
}
