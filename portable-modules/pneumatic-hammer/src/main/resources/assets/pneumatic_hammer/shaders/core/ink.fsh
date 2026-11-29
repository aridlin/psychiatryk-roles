#version 150
uniform sampler2D SceneColor;
uniform vec3 HitFocus;
in vec2 uv;
in float phase;
out vec4 fragColor;

vec3 scene(vec2 p) { return texture(SceneColor, clamp(p, vec2(0.0), vec2(1.0))).rgb; }
float light(vec2 p) { return dot(scene(p), vec3(.2126, .7152, .0722)); }
float hash(float x) { return fract(sin(x * 128.16) * 43758.5453); }
void main() {
    vec2 extent = vec2(textureSize(SceneColor, 0));
    vec2 ray = (uv - HitFocus.xy) * vec2(extent.x / extent.y, 1.0);
    float r = length(ray);
    float sector = (atan(ray.y, ray.x) + 3.141593) * 9.23099;
    float lane = floor(sector);
    float seed = hash(lane);
    float lineWidth = mix(.025, .16, hash(lane + 72.0)) / max(.75, r * 2.2);
    float lines = (1.0 - smoothstep(lineWidth, lineWidth + .027, abs(fract(sector) - .50)))
        * smoothstep(.105 + seed * .40, .14 + seed * .40, r);
    if (phase < .1) {
        fragColor = vec4(vec3(0.0), 1.0);
        return;
    }

    vec2 px = vec2(1.6) / extent;
    float tl = light(uv + vec2(-px.x, px.y)), tm = light(uv + vec2(0, px.y));
    float tr = light(uv + px), ml = light(uv + vec2(-px.x, 0)), mr = light(uv + vec2(px.x, 0));
    float bl = light(uv - px), bm = light(uv - vec2(0, px.y)), br = light(uv + vec2(px.x, -px.y));
    vec2 sobel = vec2(tr + 2.0 * mr + br - tl - 2.0 * ml - bl, tl + 2.0 * tm + tr - bl - 2.0 * bm - br);
    vec3 chroma = abs(scene(uv + vec2(px.x, 0)) - scene(uv - vec2(px.x, 0)))
        + abs(scene(uv + vec2(0, px.y)) - scene(uv - vec2(0, px.y)));
    float contour = smoothstep(.11, .55, length(sobel) + length(chroma) * .48);
    float burst = (1.0 - smoothstep(.02, .2, r)) * .65;
    vec3 ink = mix(vec3(.006, .009, .014), vec3(.98, .94, .853), max(contour * .96, max(lines, burst) * HitFocus.z));
    if (phase < .75) ink = mix(scene(uv), ink, .68);
    fragColor = vec4(ink, 1.0);
}
