#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

// The same in both glass shaders. GlassPane.java fills it, in dots of the monitor.
layout(std140) uniform Glass {
    vec4 Panel;  // left, top, width, height
    vec4 Shape;  // corner, how wide the edge is that bends, how far it bends, dots for each unit
    vec4 Tint;   // color of the panel, and how much of it there is
    vec4 Light;  // shine, shadow, how dark it is around, how far the panel is there
    vec4 Around; // how far the shadow reaches and falls, how white the veil gets, color of the edge
    vec4 Blur;   // width of the blur, and how much calmer the glass makes what is behind it, and whether the picture starts with its top
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// How far a place is from the edge of the panel, less than 0 inside, and then in which direction that edge is.
// GlassPicture.java does the same as all of this for the small pictures of the looks.
vec3 edge(vec2 at) {
    vec2 q = abs(at) - Panel.zw * 0.5 + Shape.x;
    vec2 way = vec2(at.x < 0.0 ? -1.0 : 1.0, at.y < 0.0 ? -1.0 : 1.0);
    if (q.x > 0.0 && q.y > 0.0) {
        float far = length(q);
        return vec3(far - Shape.x, q / far * way);
    }
    return vec3(max(q.x, q.y) - Shape.x, (q.x > q.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0)) * way);
}

void main() {
    vec3 behind = texture(InSampler, texCoord).rgb;
    vec3 around = behind * (1.0 - Light.z);
    if (Panel.z < 1.0) {
        fragColor = vec4(around, 1.0);
        return;
    }
    // The panel is counted from the top, the picture mostly from the bottom.
    float up = Blur.z > 0.5 ? -1.0 : 1.0;
    vec2 at = vec2(texCoord.x, 0.5 - up * (texCoord.y - 0.5)) * OutSize - Panel.xy - Panel.zw * 0.5;
    vec3 near = edge(at);
    float far = 1.0 - clamp(edge(at - vec2(0.0, Around.y)).x / Around.x, 0.0, 1.0);
    around *= 1.0 - Light.y * Light.w * far * far;

    float inside = clamp(0.5 - near.x, 0.0, 1.0);
    if (inside <= 0.0) {
        fragColor = vec4(around, 1.0);
        return;
    }
    float side = clamp(1.0 + near.x / Shape.y, 0.0, 1.0);
    vec3 glass = behind;
    if (Shape.z > 0.0 && side > 0.0) {
        // Like a drop of water: the closer to the edge, the further from the inside comes what is seen. Blue bends a little more than red.
        vec2 pull = near.yz * vec2(-1.0, up) * Shape.z * (1.0 - sqrt(max(0.0, 1.0 - side * side))) / OutSize;
        glass = vec3(texture(InSampler, texCoord + pull * 0.92).r, texture(InSampler, texCoord + pull).g, texture(InSampler, texCoord + pull * 1.08).b);
    }
    // What is bright behind dark glass gets calmer, and what is dark behind light glass. Texts could not be read otherwise.
    float bright = dot(glass, vec3(0.2126, 0.7152, 0.0722));
    glass = mix(glass, vec3(1.0 - Around.w), Blur.y * (Around.w > 0.5 ? bright : 1.0 - bright));
    glass = mix(glass, Tint.rgb, Tint.a);
    glass = mix(glass, vec3(1.0), Around.z * Light.x);
    float rim = clamp(1.0 + near.x / max(1.0, 0.6 * Shape.w), 0.0, 1.0);
    glass = mix(glass, vec3(Around.w), rim * (0.1 + 0.75 * Light.x * abs(near.y * 0.45 + near.z * 0.9)));
    fragColor = vec4(mix(around, glass, inside * Light.w), 1.0);
}
