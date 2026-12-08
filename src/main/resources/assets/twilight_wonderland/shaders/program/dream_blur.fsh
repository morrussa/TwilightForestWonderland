#version 150

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

uniform vec2 InSize;
uniform vec2 BlurDir;
uniform float Radius;

out vec4 fragColor;

void main() {
    if (Radius <= 0.15) {
        fragColor = vec4(texture(DiffuseSampler, texCoord).rgb, 1.0);
        return;
    }

    // Subtle optical lens tilt-shift: center stays slightly softer while edges bloom heavily out of focus
    vec2 centered = (texCoord - 0.5) * 2.0;
    float radial = dot(centered, centered);
    float effRadius = clamp(Radius * (0.62 + 0.58 * radial), 0.5, 16.0);
    float sigma = max(0.35, effRadius * 0.44);
    float invTwoSigmaSq = 1.0 / (2.0 * sigma * sigma);

    int steps = int(ceil(effRadius));
    vec3 accum = vec3(0.0);
    float weightSum = 0.0;

    for (int i = -16; i <= 16; i++) {
        if (i < -steps || i > steps) continue;
        float fi = float(i);
        float w = exp(-(fi * fi) * invTwoSigmaSq);
        vec2 uv = clamp(texCoord + oneTexel * fi * BlurDir, vec2(0.001), vec2(0.999));
        accum += texture(DiffuseSampler, uv).rgb * w;
        weightSum += w;
    }

    fragColor = vec4(accum / max(weightSum, 0.0001), 1.0);
}
