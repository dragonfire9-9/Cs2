#version 150
// Volumetric light shafts (screen-space radial scattering). Only open sky and bright light sources emit, so
// clouds, funnels, ash columns and terrain cut dark shafts through the light.
uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform vec2 LightPos;      // light source in screen uv
uniform float RayStrength;
uniform float RayDecay;
in vec2 texCoord;
in vec2 oneTexel;
out vec4 fragColor;
const int SAMPLES = 40;
float emit(vec2 uv) {
    float d = texture(DepthSampler, uv).r;
    vec3 c = texture(DiffuseSampler, uv).rgb;
    float sky = step(0.99995, d);
    float lum = dot(c, vec3(0.299, 0.587, 0.114));
    return sky * smoothstep(0.35, 1.0, lum) + smoothstep(0.92, 1.0, lum) * 0.6;
}
void main() {
    if (RayStrength <= 0.001) { fragColor = vec4(0.0, 0.0, 0.0, 1.0); return; }
    vec2 delta = (texCoord - LightPos) / float(SAMPLES) * 0.9;
    vec2 uv = texCoord;
    float illum = 1.0, acc = 0.0;
    // dither the start to hide banding
    float jitter = fract(sin(dot(texCoord, vec2(12.9898, 78.233))) * 43758.5453);
    uv -= delta * jitter;
    for (int i = 0; i < SAMPLES; i++) {
        uv -= delta;
        acc += emit(clamp(uv, 0.0, 1.0)) * illum;
        illum *= RayDecay;
    }
    acc /= float(SAMPLES);
    fragColor = vec4(vec3(acc * RayStrength), 1.0);
}
