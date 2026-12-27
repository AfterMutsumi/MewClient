#version 120
uniform sampler2D mask;
uniform sampler2D d0;
uniform sampler2D d1;
uniform sampler2D halo;
uniform sampler2D sharp;
uniform sampler2D soft;
uniform vec2 screen;
uniform vec2 t0;
uniform vec2 t1;
uniform float opacity;
uniform float refraction;
uniform float emission;
uniform float haloAmt;
uniform float frost;
uniform float solid;
uniform float tintText;
uniform float brightness;
float rand(vec2 co) { return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453); }
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
void main() {
    vec2 uv = gl_FragCoord.xy / screen;
    vec4 m = texture2D(mask, uv);
    float cov = m.a;
    vec3 backdrop = texture2D(soft, uv).rgb;
    float bgLum = luma(backdrop);
    float bgMax = max(backdrop.r, max(backdrop.g, backdrop.b));
    float bgMin = min(backdrop.r, min(backdrop.g, backdrop.b));
    float bgChroma = bgMax - bgMin;
    // Per-pixel typography: every sentence samples its own local backdrop.
    float ink = 1.0 - smoothstep(0.40, 0.70, bgLum);
    float glow = ink * (1.0 - 0.72 * smoothstep(0.18, 0.58, bgChroma));
    vec3 energy = texture2D(halo, uv).rgb * haloAmt * (0.12 + 0.88 * glow);
    vec3 g = vec3(1.0) - exp(-energy);
    g = floor(g * 255.0 + rand(gl_FragCoord.xy)) / 255.0;
    vec2 px = vec2(1.25, 1.25) / screen;
    float edge = max(max(texture2D(mask, uv + vec2(px.x, 0.0)).a, texture2D(mask, uv - vec2(px.x, 0.0)).a),
                     max(texture2D(mask, uv + vec2(0.0, px.y)).a, texture2D(mask, uv - vec2(0.0, px.y)).a));
    edge = max(edge, max(max(texture2D(mask, uv + px).a, texture2D(mask, uv - px).a),
                         max(texture2D(mask, uv + vec2(px.x, -px.y)).a, texture2D(mask, uv + vec2(-px.x, px.y)).a)));
    float outline = clamp(edge - cov, 0.0, 1.0) * smoothstep(0.70, 0.20, ink);
    if (cov < 0.003 && outline < 0.01 && g.r + g.g + g.b < 0.003) discard;
    if (cov < 0.003 && outline < 0.01) { gl_FragColor = vec4(g, 0.0); return; }
    if (cov < 0.003) { float oa = outline * 0.80; gl_FragColor = vec4(vec3(0.035, 0.045, 0.065) * oa, oa); return; }
    float hx = (texture2D(d0, uv + vec2(t0.x, 0.0)).a - texture2D(d0, uv - vec2(t0.x, 0.0)).a) * 0.6
             + (texture2D(d1, uv + vec2(t1.x, 0.0)).a - texture2D(d1, uv - vec2(t1.x, 0.0)).a) * 0.4;
    float hy = (texture2D(d0, uv + vec2(0.0, t0.y)).a - texture2D(d0, uv - vec2(0.0, t0.y)).a) * 0.6
             + (texture2D(d1, uv + vec2(0.0, t1.y)).a - texture2D(d1, uv - vec2(0.0, t1.y)).a) * 0.4;
    vec3 n = normalize(vec3(-hx * 2.4, -hy * 2.4, 1.0));
    vec3 c = clamp(m.rgb / max(cov, 0.02), 0.0, 1.0);
    float lit = max(c.r, max(c.g, c.b));
    vec3 hue = c / max(lit, 0.001);
    vec2 off = -n.xy * refraction / screen;
    vec3 sharpC = vec3(texture2D(sharp, uv + off * 1.25).r, texture2D(sharp, uv + off).g, texture2D(sharp, uv + off * 0.75).b);
    vec3 bg = mix(sharpC, texture2D(soft, uv + off).rgb, frost);
    float fres = pow(1.0 - n.z, 1.3);
    float spec = pow(max(dot(n, normalize(vec3(-0.5, 0.55, 0.68))), 0.0), 22.0);
    vec3 rim = mix(vec3(1.0), hue, 0.35) * (fres * 1.1 + spec * 0.7) * (0.45 + 0.55 * lit) * glow;
    vec3 inner = hue * emission * (0.2 + 0.8 * lit) * (0.20 + 0.80 * glow);
    vec3 lightC = (inner + rim) * brightness;
    vec3 glassC = bg * 0.78 * mix(vec3(1.0), hue, tintText) + max(lightC, vec3(0.0));
    // Karaoke progress is encoded in the mask colour brightness: sung glyphs are bright, upcoming ones dim.
    float karaoke = clamp((lit - 0.18) / 0.55, 0.0, 1.0);
    vec3 unsungInk = vec3(0.13, 0.15, 0.19);
    vec3 sungInk = mix(vec3(1.0), hue, max(tintText, 0.25)) * 0.95;
    vec3 adaptiveSolid = mix(unsungInk, sungInk, karaoke);
    vec3 classicSolid = mix(vec3(1.0), hue, tintText) * (0.35 + 0.65 * lit);
    float brightMix = 1.0 - ink;
    vec3 solidC = mix(classicSolid * 0.95, adaptiveSolid, brightMix) + inner * 0.25;
    // Dango glass text uses opacity 0.85 while solid text uses 1.0; solid uniform is forced off in Mixin so backdrop is captured for both.
    float isSolid = step(0.94, opacity);
    float solidAmount = clamp(mix(isSolid, 1.0, smoothstep(0.25, 0.65, 1.0 - glow)), 0.0, 1.0);
    vec3 body = mix(glassC, solidC, solidAmount);
    float a = cov * opacity;
    float oa = outline * 0.80;
    vec3 rgb = body * a + vec3(0.035, 0.045, 0.065) * oa * (1.0 - a) + g * (1.0 - a) * (1.0 - oa);
    gl_FragColor = vec4(rgb, max(a, oa));
}
