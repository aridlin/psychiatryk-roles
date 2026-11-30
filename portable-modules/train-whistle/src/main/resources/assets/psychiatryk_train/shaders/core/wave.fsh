#version 150
uniform sampler2D SceneColor;
in vec4 shellColor;
out vec4 fragColor;

void main() {
    float nearEdge = 1.0 - clamp(shellColor.b, 0.0, 1.0);
    float rim = smoothstep(0.55, 0.82, nearEdge) * (1.0 - smoothstep(0.89, 1.0, nearEdge));
    if (rim < 0.035) discard;

    vec2 extent = vec2(textureSize(SceneColor, 0));
    vec2 normal = shellColor.rg * 2.0 - 1.0;
    vec2 direction = normal / max(0.0001, length(normal));
    float bend = rim * (0.85 - 0.26 * sin(11.0 * nearEdge));
    float pixels = min(58.0, extent.y * 0.071) * bend * shellColor.a;
    vec2 uv = clamp((gl_FragCoord.xy + direction * pixels) / extent, vec2(0.0005), vec2(0.9995));
    fragColor = vec4(texture(SceneColor, uv).rgb, 1.0);
}
