#version 150

uniform sampler2D DiffuseSampler;

uniform float Intensity;
uniform vec2 TexelSize;

in vec2 texCoord;

out vec4 fragColor;

float calcLuma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec4 src = texture(DiffuseSampler, texCoord);
    vec3 col = src.rgb;

    // When render flicker switches OFF (Intensity <= 0.004), output 100% untouched original world!
    if (Intensity <= 0.004) {
        fragColor = src;
        return;
    }

    float luma = calcLuma(col);

    // Resolution-adaptive Sobel step so anime silhouette contour lines stay equally crisp at 720p..4K!
    float pxScale = clamp((1.0 / max(TexelSize.y, 1e-5)) / 560.0, 1.0, 2.5);
    vec2 stepUv = TexelSize * pxScale;

    vec3 cTL = texture(DiffuseSampler, texCoord + vec2(-stepUv.x,  stepUv.y)).rgb;
    vec3 cT  = texture(DiffuseSampler, texCoord + vec2(      0.0,  stepUv.y)).rgb;
    vec3 cTR = texture(DiffuseSampler, texCoord + vec2( stepUv.x,  stepUv.y)).rgb;
    vec3 cL  = texture(DiffuseSampler, texCoord + vec2(-stepUv.x,       0.0)).rgb;
    vec3 cR  = texture(DiffuseSampler, texCoord + vec2( stepUv.x,       0.0)).rgb;
    vec3 cBL = texture(DiffuseSampler, texCoord + vec2(-stepUv.x, -stepUv.y)).rgb;
    vec3 cB  = texture(DiffuseSampler, texCoord + vec2(      0.0, -stepUv.y)).rgb;
    vec3 cBR = texture(DiffuseSampler, texCoord + vec2( stepUv.x, -stepUv.y)).rgb;

    float lTL = calcLuma(cTL), lT = calcLuma(cT), lTR = calcLuma(cTR);
    float lL  = calcLuma(cL),                     lR  = calcLuma(cR);
    float lBL = calcLuma(cBL), lB = calcLuma(cB), lBR = calcLuma(cBR);

    float blurLuma = (lTL + lT + lTR + lL + luma + lR + lBL + lB + lBR) * (1.0 / 9.0);
    float detail = luma - blurLuma;

    // 3x3 Sobel luminance + RGB boundary detection for stark anime contour outlines on clouds, hills, trees & blocks!
    float gx = -lTL + lTR - 2.0 * lL + 2.0 * lR - lBL + lBR;
    float gy = -lTL - 2.0 * lT - lTR + lBL + 2.0 * lB + lBR;
    float edgeLuma = length(vec2(gx, gy));

    float cgx = length(cR - cL);
    float cgy = length(cT - cB);
    float edgeMag = max(edgeLuma * 0.68, length(vec2(cgx, cgy)) * 0.88);
    float edge = smoothstep(0.095, 0.275, edgeMag);

    // Strip natural colors & crank contrast to max across 100% of the 3D world (ONLY 4 stark anime impact colors!):
    // Depress BOTH warm/green terrain AND bright daytime blue sky so the entire sky & ground under hex conduits
    // crush cleanly into abyssal ink-black / deep midnight navy with razor-sharp electric-blue/white contours!
    float warmOrGreen = max(max(col.r, col.g) - col.b * 0.85, 0.0);
    float skyBlue = max(col.b - max(col.r, col.g) * 0.88, 0.0);
    float boostedLuma = luma + detail * 1.45 - 0.18 * warmOrGreen - 0.22 * skyBlue;
    float tone = clamp((boostedLuma - 0.61) * 2.25 + 0.39, 0.0, 1.0);

    vec3 colBlack  = vec3(0.008, 0.012, 0.032);
    vec3 colNavy   = vec3(0.035, 0.075, 0.210);
    vec3 colCobalt = vec3(0.160, 0.440, 0.880);
    vec3 colWhite  = vec3(0.945, 0.982, 1.000);

    float s01 = smoothstep(0.35, 0.41, tone);
    float s12 = smoothstep(0.72, 0.78, tone);
    float s23 = smoothstep(0.91, 0.96, tone);

    vec3 poster = mix(colBlack, colNavy, s01);
    poster = mix(poster, colCobalt, s12);
    poster = mix(poster, colWhite, s23);

    // Luminous sky-blue / ice-white contour lines tracing dark clouds, hills, trees & blocks;
    // crisp ink outline tracing stark-white highlights!
    vec3 outlineGlow = mix(vec3(0.36, 0.78, 1.00), vec3(0.96, 0.99, 1.00), edge * 0.52);
    float darkRegion = 1.0 - s23;
    vec3 collapsed = mix(poster, outlineGlow, edge * darkRegion * 0.88);
    collapsed = mix(collapsed, colBlack, edge * s23 * 0.80);

    // Apply cleanly to 100% of the 3D scene (ZERO cutout hole!). Full-color hex conduits & colossal 6-shell
    // hyper-beam composite directly on top in RenderGuiEvent.Pre right after this pass!
    float weight = clamp(Intensity, 0.0, 1.0);
    fragColor = vec4(mix(col, collapsed, weight), src.a);
}
