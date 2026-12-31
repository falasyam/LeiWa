#extension GL_OES_EGL_image_external : require
precision mediump float;

uniform samplerExternalOES sTexture;
uniform sampler2D uLutTex;
uniform float uHasLut;
uniform float uLutSize;

uniform float uContrast;
uniform float uSaturation;
uniform float uLookIntensity;
uniform mat3 uColorMatrix;
uniform vec3 uColorOffset;
uniform vec3 uMonochromToning;
uniform float uIsMonochrom;

uniform float uEnableVignette;
uniform float uVignetteStrength;
uniform float uEnableGrain;
uniform float uEnableToneCurve;
uniform float uEnableFocusPeaking;
uniform float uEnableZebra;
uniform float uEnableHalation;
uniform float uEnableSwirlyBokeh;
uniform float uEnableCinematic;
uniform float uStarPoints;
uniform float uTakumarFlare;
uniform float uBlackMist;
uniform float uLensGlow;
uniform float uTime;

varying vec2 vTexCoord;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

vec3 applyLeicaToneCurve(vec3 c) {
    vec3 curved = c * c * (3.0 - 2.0 * c);
    // Gentle Leica highlight shoulder roll-off
    vec3 shoulder = c / (vec3(1.0) + max(c - vec3(0.75), vec3(0.0)) * 0.45);
    return mix(c, mix(curved, shoulder, 0.25), 0.48);
}

float lumaOf(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

vec3 applyLut3D(vec3 c, float size) {
    float maxSlice = size - 1.0;
    float blue = clamp(c.b, 0.0, 1.0) * maxSlice;
    float slice0 = floor(blue);
    float slice1 = min(slice0 + 1.0, maxSlice);
    float frac = blue - slice0;

    float invW = 1.0 / (size * size);
    float halfU = 0.5 * invW;
    float halfV = 0.5 / size;

    float uBase = clamp(c.r, 0.0, 1.0) * (size - 1.0) * invW + halfU;
    float v = clamp(c.g, 0.0, 1.0) * (size - 1.0) / size + halfV;

    vec3 col0 = texture2D(uLutTex, vec2(slice0 / size + uBase, v)).rgb;
    vec3 col1 = texture2D(uLutTex, vec2(slice1 / size + uBase, v)).rgb;
    return mix(col0, col1, frac);
}

void main() {
    vec2 centered = vTexCoord - vec2(0.5);
    float dist = length(centered);

    // Optional Vintage Swirly Bokeh / subtle outer optical twist (smooth falloff, zero center seam)
    vec2 sampleCoord = vTexCoord;
    if (uEnableSwirlyBokeh > 0.5) {
        float swirlMask = smoothstep(0.36, 0.72, dist);
        if (swirlMask > 0.001) {
            float angle = swirlMask * 0.06;
            float s = sin(angle);
            float c = cos(angle);
            vec2 rot = vec2(centered.x * c - centered.y * s, centered.x * s + centered.y * c);
            sampleCoord = clamp(rot + vec2(0.5), 0.0, 1.0);
        }
    }

    vec4 color = texture2D(sTexture, sampleCoord);
    vec3 baseRgb = color.rgb;

    // Optional real-time 3D .cube LUT via 2D atlas
    if (uHasLut > 0.5 && uLutSize > 1.0) {
        baseRgb = mix(baseRgb, applyLut3D(baseRgb, uLutSize), clamp(uLookIntensity, 0.0, 1.0));
    }

    // Full Leica 3x3 Color Matrix + Offset synced with ColorGrading.kt
    vec3 graded = clamp(uColorMatrix * baseRgb + uColorOffset, 0.0, 1.0);

    // Optional Monochrom toning (Warm Silver / Selenium)
    if (uIsMonochrom > 0.5) {
        float mLuma = lumaOf(graded);
        float midMask = 4.0 * mLuma * (1.0 - mLuma);
        graded = mix(graded, clamp(graded * uMonochromToning, 0.0, 1.0), 0.72 * midMask + 0.18);
    }

    // Blend by lookIntensity
    vec3 rgb = mix(baseRgb, graded, clamp(uLookIntensity, 0.0, 1.0));

    // Optical Highlight Bloom: Noctilux veiling glow / Black Mist 1/4 & 1/2
    if (uBlackMist > 0.01 || uLensGlow > 0.01) {
        float r1 = 0.008;
        float r2 = 0.022;
        vec3 acc = vec3(0.0);
        acc += texture2D(sTexture, clamp(sampleCoord + vec2( r1, 0.0), 0.0, 1.0)).rgb;
        acc += texture2D(sTexture, clamp(sampleCoord + vec2(-r1, 0.0), 0.0, 1.0)).rgb;
        acc += texture2D(sTexture, clamp(sampleCoord + vec2(0.0,  r1), 0.0, 1.0)).rgb;
        acc += texture2D(sTexture, clamp(sampleCoord + vec2(0.0, -r1), 0.0, 1.0)).rgb;
        acc += texture2D(sTexture, clamp(sampleCoord + vec2( r2,  r2), 0.0, 1.0)).rgb;
        acc += texture2D(sTexture, clamp(sampleCoord + vec2(-r2,  r2), 0.0, 1.0)).rgb;
        acc += texture2D(sTexture, clamp(sampleCoord + vec2( r2, -r2), 0.0, 1.0)).rgb;
        acc += texture2D(sTexture, clamp(sampleCoord + vec2(-r2, -r2), 0.0, 1.0)).rgb;
        vec3 avg = acc * 0.125;
        float hl = max(0.0, (lumaOf(avg) - 0.56) / 0.44);
        float knee = hl * hl;
        if (uBlackMist > 0.01) {
            vec3 mistTint = vec3(1.0, 0.96, 0.90);
            vec3 bloom = avg * mistTint * knee * (uBlackMist * 0.85);
            rgb = vec3(1.0) - (vec3(1.0) - rgb) * (vec3(1.0) - clamp(bloom, 0.0, 0.65));
            // Subtle shadow contrast softening from mist particles
            rgb = mix(rgb, rgb * 0.94 + vec3(0.03), uBlackMist * 0.25);
        }
        if (uLensGlow > 0.01) {
            vec3 glow = avg * vec3(1.0, 0.98, 0.94) * knee * uLensGlow;
            rgb = vec3(1.0) - (vec3(1.0) - rgb) * (vec3(1.0) - clamp(glow, 0.0, 0.45));
        }
    }

    // Optional Vintage Halation Glow (warm red-amber bloom around bright highlights)
    if (uEnableHalation > 0.5) {
        vec2 off = vec2(0.005, 0.005);
        vec3 b1 = texture2D(sTexture, clamp(sampleCoord + vec2(off.x, 0.0), 0.0, 1.0)).rgb;
        vec3 b2 = texture2D(sTexture, clamp(sampleCoord - vec2(off.x, 0.0), 0.0, 1.0)).rgb;
        vec3 b3 = texture2D(sTexture, clamp(sampleCoord + vec2(0.0, off.y), 0.0, 1.0)).rgb;
        vec3 b4 = texture2D(sTexture, clamp(sampleCoord - vec2(0.0, off.y), 0.0, 1.0)).rgb;
        vec3 avg = (b1 + b2 + b3 + b4) * 0.25;
        float hl = smoothstep(0.76, 1.0, lumaOf(avg));
        rgb += vec3(0.95, 0.34, 0.12) * hl * 0.40;
    }

    // Optional Cross-Screen Star Filter (4 / 6 / 8-point diffraction spikes)
    if (uStarPoints > 1.0) {
        int axes = uStarPoints > 7.0 ? 4 : (uStarPoints > 5.0 ? 3 : 2);
        float baseAngle = 0.78539816;
        float stepAngle = 3.14159265 / float(axes);
        float stScale = 0.0052;
        vec3 starAcc = vec3(0.0);
        for (int a = 0; a < 4; a++) {
            if (a >= axes) break;
            float ang = baseAngle + float(a) * stepAngle;
            vec2 dir = vec2(cos(ang), sin(ang)) * stScale;
            for (int s = 1; s <= 10; s++) {
                float fs = float(s);
                float w = exp(-fs * 0.27);
                vec3 c1 = texture2D(sTexture, clamp(sampleCoord + dir * fs, 0.0, 1.0)).rgb;
                vec3 c2 = texture2D(sTexture, clamp(sampleCoord - dir * fs, 0.0, 1.0)).rgb;
                float b1 = smoothstep(0.80, 0.99, lumaOf(c1));
                float b2 = smoothstep(0.80, 0.99, lumaOf(c2));
                vec3 disp = mix(vec3(1.05, 0.96, 0.86), vec3(0.76, 0.92, 1.15), fs / 10.0);
                starAcc += (c1 * b1 * b1 + c2 * b2 * b2) * disp * w * 0.14;
            }
        }
        rgb = vec3(1.0) - (vec3(1.0) - clamp(rgb, 0.0, 1.0)) * (vec3(1.0) - clamp(starAcc, 0.0, 1.0));
    }

    // Optional Super Takumar Vintage Flare (mirrored ghost orbs + warm thorium wash)
    if (uTakumarFlare > 0.01) {
        vec2 toCenter = vec2(0.5) - sampleCoord;
        vec3 flareAcc = vec3(0.0);
        for (int i = 0; i < 3; i++) {
            float sc = (i == 0) ? 0.62 : ((i == 1) ? 1.28 : 1.92);
            vec2 gUv = vec2(0.5) + toCenter * sc;
            if (gUv.x >= 0.0 && gUv.x <= 1.0 && gUv.y >= 0.0 && gUv.y <= 1.0) {
                vec3 gs = texture2D(sTexture, gUv).rgb;
                float gl = smoothstep(0.74, 0.99, lumaOf(gs));
                vec3 tint = (i == 0) ? vec3(1.0, 0.72, 0.30) :
                            (i == 1) ? vec3(0.95, 0.42, 0.68) :
                                       vec3(0.45, 0.85, 1.0);
                flareAcc += gs * tint * (gl * gl) * 0.34;
            }
        }
        vec2 wUv = mix(sampleCoord, vec2(0.5), 0.35);
        float wLuma = smoothstep(0.62, 0.98, lumaOf(texture2D(sTexture, clamp(wUv, 0.0, 1.0)).rgb));
        flareAcc += vec3(1.0, 0.74, 0.34) * (wLuma * wLuma) * 0.22;
        rgb = vec3(1.0) - (vec3(1.0) - clamp(rgb, 0.0, 1.0)) * (vec3(1.0) - clamp(flareAcc * uTakumarFlare, 0.0, 1.0));
        rgb = mix(rgb, rgb * 0.95 + vec3(0.025, 0.016, 0.004), uTakumarFlare * 0.25);
    }

    // Optional Leica Tone Curve
    if (uEnableToneCurve > 0.5) {
        rgb = applyLeicaToneCurve(clamp(rgb, 0.0, 1.0));
    }

    // Optional Cinematic Mode: shallow-DoF edge blur + subtle teal/warm filmic split-toning
    if (uEnableCinematic > 0.5) {
        float cineBlurMask = smoothstep(0.24, 0.68, length(centered * vec2(0.88, 1.18)));
        if (cineBlurMask > 0.02) {
            float rad = 0.0085 * cineBlurMask;
            vec3 acc = vec3(0.0);
            for (int k = 0; k < 8; k++) {
                float a = float(k) * 0.78539816;
                vec2 uvOff = vec2(cos(a), sin(a)) * rad;
                acc += texture2D(sTexture, clamp(sampleCoord + uvOff, 0.0, 1.0)).rgb;
            }
            vec3 blurred = clamp(uColorMatrix * (acc * 0.125) + uColorOffset, 0.0, 1.0);
            rgb = mix(rgb, blurred, cineBlurMask * 0.85);
        }
        // Subtle cinema shadow-teal / highlight-amber split tone
        float cLuma = lumaOf(rgb);
        rgb += mix(vec3(-0.022, 0.008, 0.032), vec3(0.032, 0.012, -0.020), smoothstep(0.25, 0.78, cLuma));
    }

    // Optional Classic Optical Vignette (scaled by active lens aperture)
    if (uEnableVignette > 0.5) {
        float vig = smoothstep(0.80, 0.32, dist);
        float edgeDark = mix(0.42, 0.72, 1.0 - clamp(uVignetteStrength, 0.0, 1.0));
        rgb *= mix(edgeDark, 1.0, vig);
    }

    // Optional Luminance-Aware Film Grain (peaks in midtones, clean in deep shadows/highlights)
    if (uEnableGrain > 0.5) {
        float l = lumaOf(rgb);
        float grainWeight = clamp(4.0 * l * (1.0 - l), 0.12, 1.0);
        float n = hash(vTexCoord * 512.0 + vec2(uTime, uTime * 0.73)) - 0.5;
        rgb += n * 0.075 * grainWeight;
    }

    // GPU Focus Peaking
    if (uEnableFocusPeaking > 0.5) {
        vec2 texel = vec2(1.0 / 1080.0, 1.0 / 1920.0);
        float cL = lumaOf(texture2D(sTexture, sampleCoord + vec2(-texel.x, 0.0)).rgb);
        float cR = lumaOf(texture2D(sTexture, sampleCoord + vec2(texel.x, 0.0)).rgb);
        float cT = lumaOf(texture2D(sTexture, sampleCoord + vec2(0.0, -texel.y)).rgb);
        float cB = lumaOf(texture2D(sTexture, sampleCoord + vec2(0.0, texel.y)).rgb);
        float edge = abs(cR - cL) + abs(cB - cT);
        if (edge > 0.18) {
            rgb = mix(rgb, vec3(1.0, 0.15, 0.15), 0.85);
        }
    }

    // GPU Zebra Pattern
    float outLuma = lumaOf(rgb);
    if (uEnableZebra > 0.5 && outLuma > 0.92) {
        float stripe = mod(gl_FragCoord.x + gl_FragCoord.y + uTime * 20.0, 14.0);
        if (stripe < 5.0) {
            rgb = mix(rgb, vec3(1.0, 0.72, 0.0), 0.75);
        }
    }

    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), color.a);
}
