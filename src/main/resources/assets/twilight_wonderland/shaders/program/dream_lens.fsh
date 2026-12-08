#version 150

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

uniform vec2 InSize;
uniform float ChromaStrength;
uniform float DoubleVision;
uniform float Desaturation;
uniform float VignetteStrength;
uniform float SceneTime;

out vec4 fragColor;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

void main() {
    vec2 centered = texCoord - 0.5;
    float dist = length(centered * vec2(1.15, 1.0));

    // 1. Radial RGB chromatic aberration (dreamy unfocused lens fringe)
    vec2 chromaOffset = centered * ChromaStrength * (0.45 + 1.15 * dist) * oneTexel * 28.0;
    vec2 uvR = clamp(texCoord + chromaOffset, vec2(0.001), vec2(0.999));
    vec2 uvG = clamp(texCoord,                vec2(0.001), vec2(0.999));
    vec2 uvB = clamp(texCoord - chromaOffset, vec2(0.001), vec2(0.999));

    vec3 col = vec3(
        texture(DiffuseSampler, uvR).r,
        texture(DiffuseSampler, uvG).g,
        texture(DiffuseSampler, uvB).b
    );

    // 2. Drowsy double-vision ghosting (drifting unfocused twin image)
    if (DoubleVision > 0.005) {
        vec2 drift = vec2(
            sin(SceneTime * 1.45) * 11.0 + cos(SceneTime * 0.65) * 5.0,
            cos(SceneTime * 1.15) * 5.0
        ) * DoubleVision * oneTexel;
        vec3 ghostA = texture(DiffuseSampler, clamp(texCoord + drift, vec2(0.001), vec2(0.999))).rgb;
        vec3 ghostB = texture(DiffuseSampler, clamp(texCoord - drift * 0.65, vec2(0.001), vec2(0.999))).rgb;
        float blendA = clamp(DoubleVision * 0.34, 0.0, 0.38);
        float blendB = clamp(DoubleVision * 0.18, 0.0, 0.22);
        col = col * (1.0 - blendA - blendB) + ghostA * blendA + ghostB * blendB;
    }

    // 3. Soft dark-fairytale desaturation & cool dream tint
    if (Desaturation > 0.005) {
        float luma = dot(col, vec3(0.299, 0.587, 0.114));
        vec3 coolTone = vec3(luma * 0.94, luma * 0.95, luma * 1.05);
        col = mix(col, coolTone, clamp(Desaturation, 0.0, 0.65));
    }

    // 4. Smooth radial optical lens vignette (zero rectangular banding)
    if (VignetteStrength > 0.005) {
        float vig = smoothstep(0.28, 0.92, dist);
        col *= 1.0 - vig * clamp(VignetteStrength * 0.72, 0.0, 0.78);
    }

    // 5. Whisper-subtle analog film grain
    float grain = (hash12(gl_FragCoord.xy + fract(SceneTime) * 137.0) - 0.5) * 0.022 * max(VignetteStrength, ChromaStrength);
    col = clamp(col + grain, 0.0, 1.0);

    fragColor = vec4(col, 1.0);
}
