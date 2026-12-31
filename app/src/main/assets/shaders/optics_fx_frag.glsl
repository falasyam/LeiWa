precision highp float;

uniform sampler2D uTexture;
uniform vec2 uTexelSize;
uniform float uStarPoints;     // 0.0, 4.0, 6.0, 8.0
uniform float uTakumarFlare;   // 0.0, 0.5, 1.0

varying vec2 vTexCoord;

float lumaOf(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

vec3 screenBlend(vec3 base, vec3 blend) {
    return vec3(1.0) - (vec3(1.0) - clamp(base, 0.0, 1.0)) * (vec3(1.0) - clamp(blend, 0.0, 1.0));
}

/**
 * Optical Cross-Screen Star Filter (4 / 6 / 8 diffraction spikes)
 * Computed entirely on GPU with bright-pass knee and subtle chromatic tip dispersion.
 */
vec3 computeStarSpikes(vec2 uv, float points) {
    int axes = points > 7.0 ? 4 : (points > 5.0 ? 3 : 2);
    float baseAngle = 0.78539816; // 45 deg for classic aesthetic diagonal cross
    float stepAngle = 3.14159265 / float(axes);
    float scale = max(uTexelSize.x, uTexelSize.y) * 5.2;

    vec3 acc = vec3(0.0);
    for (int a = 0; a < 4; a++) {
        if (a >= axes) break;
        float ang = baseAngle + float(a) * stepAngle;
        vec2 dir = vec2(cos(ang), sin(ang)) * scale;

        for (int s = 1; s <= 12; s++) {
            float fs = float(s);
            float w = exp(-fs * 0.24);
            vec2 off = dir * fs;

            vec3 c1 = texture2D(uTexture, clamp(uv + off, 0.0, 1.0)).rgb;
            vec3 c2 = texture2D(uTexture, clamp(uv - off, 0.0, 1.0)).rgb;

            float b1 = smoothstep(0.80, 0.99, lumaOf(c1));
            float b2 = smoothstep(0.80, 0.99, lumaOf(c2));
            b1 = b1 * b1;
            b2 = b2 * b2;

            // Subtle chromatic diffraction tint along outer tips (warm inner -> cool cyan-violet outer)
            vec3 disp = mix(vec3(1.05, 0.96, 0.86), vec3(0.76, 0.92, 1.15), fs / 12.0);
            acc += (c1 * b1 + c2 * b2) * disp * w * 0.145;
        }
    }
    return acc;
}

/**
 * Vintage Asahi Super Takumar 50mm f/1.4 Lens Flare
 * Generates mirrored chromatic ghost orbs opposite bright sources + warm thorium veiling glare.
 */
vec3 computeTakumarFlare(vec2 uv, float strength) {
    vec2 center = vec2(0.5);
    vec2 toCenter = center - uv;
    float edgeDist = length(uv - center);

    vec3 flare = vec3(0.0);

    // 1. Symmetric ghost orbs along the optical axis (classic multi-element lens reflections)
    float scales[3];
    scales[0] = 0.62;
    scales[1] = 1.28;
    scales[2] = 1.92;

    for (int i = 0; i < 3; i++) {
        vec2 ghostUv = center + toCenter * scales[i];
        if (ghostUv.x >= 0.0 && ghostUv.x <= 1.0 && ghostUv.y >= 0.0 && ghostUv.y <= 1.0) {
            // Sample soft cluster at mirrored source coordinate
            vec2 rOff = uTexelSize * 8.0;
            vec3 gs = texture2D(uTexture, ghostUv).rgb * 0.4;
            gs += texture2D(uTexture, clamp(ghostUv + vec2(rOff.x, 0.0), 0.0, 1.0)).rgb * 0.15;
            gs += texture2D(uTexture, clamp(ghostUv - vec2(rOff.x, 0.0), 0.0, 1.0)).rgb * 0.15;
            gs += texture2D(uTexture, clamp(ghostUv + vec2(0.0, rOff.y), 0.0, 1.0)).rgb * 0.15;
            gs += texture2D(uTexture, clamp(ghostUv - vec2(0.0, rOff.y), 0.0, 1.0)).rgb * 0.15;

            float gLuma = smoothstep(0.74, 0.99, lumaOf(gs));
            gLuma = gLuma * gLuma;

            vec3 tint = (i == 0) ? vec3(1.0, 0.72, 0.30) :
                        (i == 1) ? vec3(0.95, 0.42, 0.68) :
                                   vec3(0.45, 0.85, 1.0);
            float haloFalloff = 1.0 - smoothstep(0.0, 0.65, abs(edgeDist - 0.25 * float(i + 1)));
            flare += gs * tint * gLuma * (0.28 + 0.20 * haloFalloff);
        }
    }

    // 2. Warm amber/thorium veiling glare wash from bright perimeter light sources
    vec2 washUv = mix(uv, center, 0.35);
    vec3 w1 = texture2D(uTexture, clamp(washUv + vec2( 0.06,  0.04), 0.0, 1.0)).rgb;
    vec3 w2 = texture2D(uTexture, clamp(washUv + vec2(-0.06,  0.04), 0.0, 1.0)).rgb;
    vec3 w3 = texture2D(uTexture, clamp(washUv + vec2( 0.06, -0.04), 0.0, 1.0)).rgb;
    vec3 w4 = texture2D(uTexture, clamp(washUv + vec2(-0.06, -0.04), 0.0, 1.0)).rgb;
    float washLuma = smoothstep(0.62, 0.98, lumaOf((w1 + w2 + w3 + w4) * 0.25));
    vec3 thoriumAmber = vec3(1.0, 0.74, 0.34);
    flare += thoriumAmber * washLuma * washLuma * 0.22;

    return flare * strength;
}

void main() {
    vec3 rgb = texture2D(uTexture, vTexCoord).rgb;

    if (uStarPoints > 1.0) {
        vec3 stars = computeStarSpikes(vTexCoord, uStarPoints);
        rgb = screenBlend(rgb, stars);
    }

    if (uTakumarFlare > 0.01) {
        vec3 flare = computeTakumarFlare(vTexCoord, uTakumarFlare);
        rgb = screenBlend(rgb, flare);
        // Subtle warm contrast lift characteristic of vintage single-coated glass
        rgb = mix(rgb, rgb * 0.95 + vec3(0.025, 0.016, 0.004), uTakumarFlare * 0.28);
    }

    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), 1.0);
}
