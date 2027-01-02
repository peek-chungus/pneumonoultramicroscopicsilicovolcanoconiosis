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

layout(std140) uniform Direction {
    vec2 Way;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// A real Gaussian blur, first across and then down. Each look at the picture is between two dots, so it gets both.
void main() {
    float sigma = Blur.x;
    vec4 sum = texture(InSampler, texCoord);
    if (sigma < 0.3) {
        fragColor = sum;
        return;
    }
    vec2 dot1 = Way / InSize;
    float count = min(ceil(sigma * 1.5), 32.0), stride = sigma * 3.0 / count;
    float weights = 0.0;
    sum = vec4(0.0);
    for (float i = 0.0; i < count; i += 1.0) {
        float off = i * stride + 0.5;
        float weight = exp(-off * off / (2.0 * sigma * sigma));
        sum += (texture(InSampler, texCoord + dot1 * off) + texture(InSampler, texCoord - dot1 * off)) * weight;
        weights += 2.0 * weight;
    }
    fragColor = sum / weights;
}
