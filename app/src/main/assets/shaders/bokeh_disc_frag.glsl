precision highp float;

uniform sampler2D uColorTex;
uniform sampler2D uDepthTex;
uniform sampler2D uMaskTex;

uniform vec2 uTexelSize;
uniform float uFocusDepth;
uniform float uApertureScale;
uniform float uMaxRadiusPx;
uniform float uHasMask;
uniform float uHasDepth;
uniform float uCatEyeStrength;
uniform float uRimStrength;
uniform float uSwirlStrength;

varying vec2 vTexCoord;

const float GOLDEN_ANGLE = 2.39996323;
const int SAMPLE_COUNT = 64;

vec3 toLinear(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 toSrgb(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
}

float lumaOf(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

float computeCoC(vec2 uv) {
    float fg = uHasMask > 0.5 ? texture2D(uMaskTex, uv).r : 0.0;
    float coc = 0.0;

    if (uHasDepth > 0.5) {
        float d = texture2D(uDepthTex, uv).r;
        float deadZone = 0.09;
        float delta = abs(d - uFocusDepth);
        coc = clamp((delta - deadZone) / (0.68 - deadZone), 0.0, 1.0);
        coc = clamp(coc * uApertureScale, 0.0, 1.0);
    } else if (uHasMask > 0.5) {
        coc = clamp((0.78 - fg) / 0.50, 0.0, 1.0);
    }

    // Guarantee foreground subject remains tack sharp with smooth hair-edge feather
    if (uHasMask > 0.5) {
        if (fg > 0.78) {
            coc = 0.0;
        } else if (fg > 0.25) {
            float lin = (fg - 0.25) / 0.53;
            float protect = lin * lin * (3.0 - 2.0 * lin);
            coc *= (1.0 - protect);
        }
    }
    return coc;
}

void main() {
    vec4 centerSample = texture2D(uColorTex, vTexCoord);
    vec3 centerSrgb = centerSample.rgb;
    float coc = computeCoC(vTexCoord);

    // Fast path: keep tack-sharp in-focus pixels untouched
    if (coc < 0.02) {
        gl_FragColor = vec4(centerSrgb, 1.0);
        return;
    }

    vec2 centered = vTexCoord - vec2(0.5);
    float edgeDist = length(centered) * 1.41421356; // 0 center .. ~1 corner
    vec2 radialDir = length(centered) > 0.0001 ? normalize(centered) : vec2(1.0, 0.0);

    float radiusPx = coc * uMaxRadiusPx;
    float catEyeSquash = 1.0 - clamp(edgeDist * edgeDist * uCatEyeStrength, 0.0, 0.45);
    float swirlAngle = edgeDist * edgeDist * uSwirlStrength * coc;
    float cs = cos(swirlAngle);
    float sn = sin(swirlAngle);

    vec3 accColor = vec3(0.0);
    float accWeight = 0.0;
    float centerFg = uHasMask > 0.5 ? texture2D(uMaskTex, vTexCoord).r : 0.0;

    for (int i = 0; i < SAMPLE_COUNT; i++) {
        float fi = float(i) + 0.5;
        float rNorm = sqrt(fi / float(SAMPLE_COUNT));
        float theta = fi * GOLDEN_ANGLE;

        vec2 offset = vec2(cos(theta), sin(theta)) * rNorm;

        // Subtle Petzval tangential swirl in out-of-focus background corners
        if (uSwirlStrength > 0.001) {
            offset = vec2(offset.x * cs - offset.y * sn, offset.x * sn + offset.y * cs);
        }

        // Authentic cat's-eye compression near frame corners
        if (uCatEyeStrength > 0.001) {
            float radProj = dot(offset, radialDir);
            offset -= radialDir * radProj * (1.0 - catEyeSquash);
        }

        vec2 sampleUv = clamp(vTexCoord + offset * radiusPx * uTexelSize, 0.0, 1.0);
        vec3 sSrgb = texture2D(uColorTex, sampleUv).rgb;
        float sFg = uHasMask > 0.5 ? texture2D(uMaskTex, sampleUv).r : 0.0;

        // Anti-bleed occlusion weight: prevent sharp foreground colors leaking into blurred BG
        float bgKeep = (centerFg < 0.45) ? (1.0 - smoothstep(0.35, 0.85, sFg)) : 1.0;

        // HDR-like highlight energy expansion so lamps & neon turn into bright round bokeh balls
        float sLuma = lumaOf(sSrgb);
        float hlExcess = max(0.0, (sLuma - 0.62) / 0.38);
        float hlBoost = 1.0 + hlExcess * hlExcess * 5.2;

        // Subtle optical spherical-aberration rim ring
        float rim = (rNorm > 0.78 && rNorm < 0.99) ? (1.0 + uRimStrength) : 0.96;

        float w = max(bgKeep, 0.03) * hlBoost * rim;
        accColor += toLinear(sSrgb) * w;
        accWeight += w;
    }

    vec3 blurredLin = accColor / max(accWeight, 0.0001);
    // Gentle filmic highlight roll-off for smooth bokeh discs
    blurredLin = blurredLin / (vec3(1.0) + blurredLin * 0.14);
    vec3 blurredSrgb = toSrgb(blurredLin);

    // Smooth blend into in-focus pixels so transition edges have zero stair-stepping
    float blend = smoothstep(0.02, 0.22, coc);
    vec3 finalColor = mix(centerSrgb, blurredSrgb, blend);
    gl_FragColor = vec4(clamp(finalColor, 0.0, 1.0), 1.0);
}
