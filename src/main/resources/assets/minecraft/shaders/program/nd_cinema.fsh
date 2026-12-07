#version 150
// Natural Disasters cinematic grade: aerial perspective, heat shimmer, chromatic aberration, bloom and light
// shafts, filmic tone curve, split-tone colour grade, vignette, film grain and optional letterbox.
uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D BloomSampler;
uniform sampler2D RaysSampler;

uniform vec2 OutSize;
uniform float Time;
uniform float Near;
uniform float Far;
uniform float HazeDensity;
uniform vec3 HazeColor;
uniform float HeatHaze;
uniform float Aberration;
uniform float BloomStrength;
uniform vec3 RayColor;
uniform float Exposure;
uniform float Contrast;
uniform float Saturation;
uniform vec3 GradeColor;
uniform float GradeAmount;
uniform float SplitTone;
uniform float Vignette;
uniform float Grain;
uniform float Letterbox;
uniform float Flash;

in vec2 texCoord;
in vec2 oneTexel;
out vec4 fragColor;

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123); }
float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}
float linearDepth(float d) {
    float z = d * 2.0 - 1.0;
    return (2.0 * Near * Far) / (Far + Near - z * (Far - Near));
}
vec3 filmic(vec3 x) {
    // gentle filmic shoulder/toe on display-referred input: keeps highlights from clipping harshly
    x *= Exposure;
    vec3 a = x * (x * 2.51 + 0.03);
    vec3 b = x * (x * 2.43 + 0.59) + 0.14;
    vec3 aces = clamp(a / b, 0.0, 1.0);
    return mix(x, aces, 0.55);
}
void main() {
    vec2 uv = texCoord;
    float depth = texture(DepthSampler, uv).r;
    bool sky = depth >= 0.99995;
    float dist = sky ? Far : linearDepth(depth);

    // heat shimmer: rising, wobbling distortion over hot ground (stronger lower in the frame and further away)
    if (HeatHaze > 0.001 && !sky) {
        float w = HeatHaze * smoothstep(4.0, 40.0, dist) * (0.6 + 0.4 * (1.0 - uv.y));
        vec2 n = vec2(noise(uv * vec2(18.0, 9.0) + vec2(0.0, Time * 1.7)), noise(uv * vec2(14.0, 11.0) - vec2(Time * 1.3, Time * 0.4))) - 0.5;
        uv += n * w * 0.012;
    }

    // chromatic aberration, radial from the centre
    vec2 dir = uv - 0.5;
    float ca = Aberration * 0.006 * dot(dir, dir) * 4.0;
    vec3 col;
    col.r = texture(DiffuseSampler, uv + dir * ca).r;
    col.g = texture(DiffuseSampler, uv).g;
    col.b = texture(DiffuseSampler, uv - dir * ca).b;

    // aerial perspective: light scattered by the air between the camera and the surface
    if (!sky) {
        float fogAmt = 1.0 - exp(-dist * HazeDensity);
        col = mix(col, HazeColor, clamp(fogAmt, 0.0, 0.92));
    }

    // bloom and light shafts
    vec3 bloom = texture(BloomSampler, texCoord).rgb;
    // halation: film's red-orange glow bleeding around bright sources
    col += bloom * BloomStrength * vec3(1.12, 0.96, 0.82);
    vec3 rays = texture(RaysSampler, texCoord).rgb;
    col += rays * RayColor;
    col += vec3(Flash);

    // tone curve
    col = filmic(col);
    col = (col - 0.5) * Contrast + 0.5;
    // print-film S-curve: denser mids, soft shoulder
    col = clamp(col, 0.0, 1.0);
    col = mix(col, col * col * (3.0 - 2.0 * col), 0.35);

    // colour grade: per-disaster tint and a subtle cinematic split tone (cool shadows, warm highlights)
    float lum = dot(col, vec3(0.2126, 0.7152, 0.0722));
    col = mix(vec3(lum), col, Saturation);
    vec3 shadowTone = vec3(0.86, 0.99, 1.1), highTone = vec3(1.11, 1.0, 0.85);
    col *= mix(vec3(1.0), mix(shadowTone, highTone, smoothstep(0.15, 0.85, lum)), SplitTone);
    col = mix(col, col * GradeColor * 1.15, GradeAmount);

    // vignette
    vec2 v = texCoord - 0.5;
    float vig = smoothstep(0.85, 0.2, length(v * vec2(OutSize.x / OutSize.y, 1.0)) * 0.9);
    col *= mix(1.0, vig, Vignette);

    // film grain (luminance-weighted so it lives in the mid-tones)
    float g = hash(texCoord * OutSize + fract(Time * 13.17) * 100.0) - 0.5;
    col += g * Grain * 0.07 * (1.0 - abs(lum - 0.5) * 1.2);

    // film base: blacks never crush to pure digital zero
    col = col * 0.965 + vec3(0.018, 0.02, 0.026);

    // letterbox
    if (Letterbox > 0.001) {
        float bar = Letterbox * 0.12;
        if (texCoord.y < bar || texCoord.y > 1.0 - bar) col = vec3(0.0);
    }
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
