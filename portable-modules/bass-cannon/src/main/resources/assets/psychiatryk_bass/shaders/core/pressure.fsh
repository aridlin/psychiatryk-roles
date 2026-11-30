#version 150
uniform sampler2D SceneColor;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec2 size = vec2(textureSize(SceneColor, 0));
    vec2 uv = gl_FragCoord.xy / size;
    vec2 normal = (vertexColor.rg - 0.5) * 2.125;
    float across = vertexColor.b * 2.0 - 1.0;
    float profile = exp(-3.6 * across * across);
    float power = vertexColor.a;
    vec2 offset = normal * (13.5 * power * profile) * sin(3.12 * across) / size;
    vec3 image = texture(SceneColor, clamp(uv + offset, vec2(0.001), vec2(0.999))).rgb;
    float rim = exp(-82.0 * (across - .24) * (across - .24)) * power * .25;
    fragColor = vec4(mix(image, vec3(.53,.96,.82), rim), 1.0);
}
