#version 150

// SSC-immersive blurry vision, second half: blurs up and down by the blur size (in pixels, divided
// by 64) that the first half stored in alpha.

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

const int MAX_TAPS = 32;

void main() {
    vec4 here = texture(DiffuseSampler, texCoord);
    float sigma = here.a * 64.0;
    if (sigma < 0.3) {
        fragColor = vec4(here.rgb, 1.0);
        return;
    }
    float reach = 3.0 * sigma;
    float stride = max(1.0, reach / float(MAX_TAPS));
    int taps = int(ceil(reach / stride));
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = -MAX_TAPS; i <= MAX_TAPS; i++) {
        if (i < -taps || i > taps) {
            continue;
        }
        float y = float(i) * stride;
        float k = exp(-y * y / (2.0 * sigma * sigma));
        sum += texture(DiffuseSampler, texCoord + vec2(0.0, y * oneTexel.y)).rgb * k;
        total += k;
    }
    fragColor = vec4(sum / total, 1.0);
}
