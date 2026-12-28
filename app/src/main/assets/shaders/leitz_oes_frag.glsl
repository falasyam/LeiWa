#extension GL_OES_EGL_image_external : require
precision mediump float;

uniform samplerExternalOES sTexture;
uniform float uContrast;
uniform float uSaturation;
uniform float uEnableVignette;
uniform float uEnableGrain;
uniform float uEnableToneCurve;
uniform float uEnableFocusPeaking;
uniform float uEnableZebra;
uniform float uEnableHalation;
uniform float uEnableSwirlyBokeh;
uniform float uTime;

varying vec2 vTexCoord;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

vec3 applyLeicaToneCurve(vec3 c) {
    vec3 curved = c * c * (3.0 - 2.0 * c);
    return mix(c, curved, 0.45);
}

float lumaOf(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec2 centered = vTexCoord - vec2(0.5);
    float dist = length(centered);

    // Optional Vintage Swirly Bokeh / Optical Edge Distortion
    vec2 sampleCoord = vTexCoord;
    if (uEnableSwirlyBokeh > 0.5 && dist > 0.22) {
        float angle = (dist - 0.22) * 0.16;
        float s = sin(angle);
        float c = cos(angle);
        vec2 rot = vec2(centered.x * c - centered.y * s, centered.x * s + centered.y * c);
        sampleCoord = clamp(rot + vec2(0.5), 0.0, 1.0);
    }

    vec4 color = texture2D(sTexture, sampleCoord);
    vec3 rgb = color.rgb;

    // Contrast & Saturation
    rgb = (rgb - 0.5) * uContrast + 0.5;
    float luma = lumaOf(rgb);
    rgb = mix(vec3(luma), rgb, uSaturation);

    // Optional Vintage Halation Glow (warm red-amber bloom around bright highlights)
    if (uEnableHalation > 0.5) {
        vec2 off = vec2(0.004, 0.004);
        vec3 b1 = texture2D(sTexture, clamp(sampleCoord + vec2(off.x, 0.0), 0.0, 1.0)).rgb;
        vec3 b2 = texture2D(sTexture, clamp(sampleCoord - vec2(off.x, 0.0), 0.0, 1.0)).rgb;
        vec3 b3 = texture2D(sTexture, clamp(sampleCoord + vec2(0.0, off.y), 0.0, 1.0)).rgb;
        vec3 b4 = texture2D(sTexture, clamp(sampleCoord - vec2(0.0, off.y), 0.0, 1.0)).rgb;
        vec3 avg = (b1 + b2 + b3 + b4) * 0.25;
        float hl = smoothstep(0.78, 1.0, lumaOf(avg));
        rgb += vec3(0.95, 0.35, 0.12) * hl * 0.38;
    }

    // Optional Leica Tone Curve
    if (uEnableToneCurve > 0.5) {
        rgb = applyLeicaToneCurve(clamp(rgb, 0.0, 1.0));
    }

    // Optional Classic Vignette
    if (uEnableVignette > 0.5) {
        float vig = smoothstep(0.78, 0.34, dist);
        rgb *= mix(0.45, 1.0, vig);
    }

    // Optional Real-time Film Grain
    if (uEnableGrain > 0.5) {
        float n = hash(vTexCoord * 512.0 + vec2(uTime, uTime * 0.7)) - 0.5;
        rgb += n * 0.065;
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
    if (uEnableZebra > 0.5 && luma > 0.92) {
        float stripe = mod(gl_FragCoord.x + gl_FragCoord.y + uTime * 20.0, 14.0);
        if (stripe < 5.0) {
            rgb = mix(rgb, vec3(1.0, 0.72, 0.0), 0.75);
        }
    }

    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), color.a);
}
