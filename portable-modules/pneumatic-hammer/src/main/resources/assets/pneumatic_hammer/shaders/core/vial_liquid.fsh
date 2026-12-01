#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec2 texCoord;
in vec3 liquidData;
in vec3 illumination;
in float vertexDistance;
out vec4 fragColor;

void main() {
    const float zero = 128.0 / 255.0;
    if (liquidData.x < zero || liquidData.y < zero) discard;

    vec3 charge = texture(Sampler0, texCoord).rgb;
    float surface = liquidData.z;
    vec3 liquid = mix(charge, vec3(0.80, 0.21, 0.095), surface);
    float meniscus = (1.0 - smoothstep(zero, zero + 0.025, liquidData.x)) * (1.0 - surface);
    liquid = mix(liquid, vec3(1.0, 0.67, 0.38), meniscus * 0.45);
    liquid *= illumination * ColorModulator.rgb;
    float fog = FogEnd > FogStart ? smoothstep(FogStart, FogEnd, vertexDistance) : 0.0;
    fragColor = vec4(mix(liquid, FogColor.rgb, fog * FogColor.a), ColorModulator.a);
}
