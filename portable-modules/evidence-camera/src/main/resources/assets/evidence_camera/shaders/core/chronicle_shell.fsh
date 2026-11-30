#version 150
uniform sampler2D SceneColor;
uniform sampler2D PressAtlas;
in vec4 shellColor;
out vec4 fragColor;

const vec3 warm[4] = vec3[4](vec3(25,24,21), vec3(148,56,35), vec3(238,101,60), vec3(244,237,218));
const vec3 cold[4] = vec3[4](vec3(19,28,41), vec3(52,101,130), vec3(139,195,216), vec3(239,249,250));

const vec3 forkGreen[4] = vec3[4](vec3(15,39,25),vec3(34,97,50),vec3(91,200,78),vec3(216,250,180));

const vec3 forkFloor[4] = vec3[4](vec3(19,57,39),vec3(58,141,108),vec3(128,228,183),vec3(227,255,219));

void main() {
    ivec2 extent = textureSize(SceneColor, 0);
    ivec2 pixel = clamp(ivec2(gl_FragCoord.xy), ivec2(0), extent - ivec2(1));
    vec3 scene = texelFetch(SceneColor, pixel, 0).rgb;
    float luma = dot(scene, vec3(0.2126, 0.7152, 0.0722));
    bool frozen = shellColor.a >= 0.5;

    // The second channel carries the transient impact light and the frozen specular contour.
    float tone = 3.0 * clamp(luma + shellColor.g * (frozen ? 0.45 : 0.24), 0.0, 1.0);
    int lower = int(floor(tone));
    int density = int(floor(fract(tone) * 8.0 + 0.5));
    int pattern = clamp(int(floor(shellColor.r * 5.0 + 0.5)), 0, 5);
    ivec2 topLeft = ivec2(pixel.x, extent.y - 1 - pixel.y);
    ivec2 cell = (topLeft / 2) & ivec2(7);
    int mark = texelFetch(PressAtlas, ivec2(density * 8 + cell.x, pattern * 8 + cell.y), 0).r > 0.5 ? 1 : 0;
    int index = clamp(lower + mark, 0, 3);
    vec3 shade = frozen ? cold[index] : warm[index];
    if (shellColor.b > .5) {
        shade = shellColor.b > .9 ? forkGreen[index] : forkFloor[index];
    }
    fragColor = vec4(shade / 255.0, 1.0);
}
