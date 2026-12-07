#version 150
// Bloom source: soft-knee bright pass. Emissive things (lava, lightning, embers, the sun, glowing vents)
// carry over; ordinary daylit terrain mostly does not.
uniform sampler2D DiffuseSampler;
uniform float Threshold;
uniform float Knee;
in vec2 texCoord;
in vec2 oneTexel;
out vec4 fragColor;
void main() {
    // 4-tap box pre-filter avoids sparkling single pixels
    vec3 c = texture(DiffuseSampler, texCoord + oneTexel * vec2(-0.5, -0.5)).rgb;
    c += texture(DiffuseSampler, texCoord + oneTexel * vec2(0.5, -0.5)).rgb;
    c += texture(DiffuseSampler, texCoord + oneTexel * vec2(-0.5, 0.5)).rgb;
    c += texture(DiffuseSampler, texCoord + oneTexel * vec2(0.5, 0.5)).rgb;
    c *= 0.25;
    float lum = max(c.r, max(c.g, c.b));
    float soft = clamp(lum - Threshold + Knee, 0.0, 2.0 * Knee);
    soft = soft * soft / (4.0 * Knee + 1e-4);
    float contrib = max(soft, lum - Threshold) / max(lum, 1e-4);
    fragColor = vec4(c * contrib, 1.0);
}
