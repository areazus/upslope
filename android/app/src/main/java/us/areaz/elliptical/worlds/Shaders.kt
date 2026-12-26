package us.areaz.elliptical.worlds

/** What runs on the graphics side, for every world. */
internal object Shaders {
    /** Lifts what's ahead by the slope, and works out how much haze is in front of it. */
    const val HAZE = """
        uniform mat4 camera; uniform float tilt; uniform vec2 ahead; uniform vec2 fog; varying float haze;
        vec4 seen(vec3 p) {
            haze = clamp((length(p.xz) - fog.x) / fog.y, 0.0, 1.0); haze *= haze;
            p.y += tilt * dot(p.xz, ahead);
            return camera * vec4(p, 1.0);
        }"""
    const val AIR = "uniform vec3 air;"
    /** Real places have quieter greens. */
    const val CALM = "uniform float calm; vec3 calmer(vec3 c) { return mix(c, mix(vec3(dot(c, vec3(0.3, 0.6, 0.1))), c, 0.72) * vec3(0.98, 0.93, 0.90), calm); }"
    /** An even scatter over the screen, from 0 to just below 1, for blending without real see-through. */
    const val GRAIN = "float grain() { highp float g = fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715))); return fract(52.9829189 * g); }"
    const val SOLID_V = """precision highp float; attribute vec3 a; attribute vec4 b; uniform vec3 at; varying vec4 colour; varying highp vec2 grain; $HAZE
        void main() { colour = b; grain = a.xz * 0.2; gl_Position = seen(a + at); }"""
    const val SOLID_F = """precision mediump float; varying vec4 colour; varying highp vec2 grain; varying float haze; uniform sampler2D noise; $AIR
        void main() { vec4 n = texture2D(noise, grain); float k = 1.0 + colour.a * ((n.r - 0.5) * 0.5 + (n.g - 0.5) * 0.16);
            gl_FragColor = vec4(mix(colour.rgb * k, air, haze), 1.0); }"""
    const val MESH_V = """precision highp float; attribute vec3 a; attribute vec4 b; attribute vec2 c; uniform mat4 place; uniform vec3 sun; varying vec2 uv; varying float lit; varying float up; $HAZE
        void main() { uv = c; vec3 n = normalize((place * vec4(b.xyz, 0.0)).xyz);
            up = n.y;
            lit = 0.72 + 0.20 * n.y + 0.26 * max(dot(n, sun), 0.0);
            gl_Position = seen((place * vec4(a, 1.0)).xyz); }"""
    const val MESH_F = """precision mediump float; varying vec2 uv; varying float lit; varying float up; uniform float cut; uniform float snow; varying float haze; uniform sampler2D picture; uniform vec4 tint; uniform float plain; uniform float show; $AIR $GRAIN $CALM
        void main() { if (grain() >= show) discard; vec4 p = texture2D(picture, uv); if (tint.a > 0.5 && p.a < cut) discard;
            // Light shines through leaves, so their undersides aren't dark.
            float k = tint.a > 0.5 ? max(lit, 0.95) * 1.2 : lit * 1.12;
            gl_FragColor = vec4(mix(mix(calmer(p.rgb * tint.rgb * k), vec3(0.95, 0.97, 1.0), snow * smoothstep(0.25, 0.6, up) * (tint.a > 0.5 ? smoothstep(0.24, 0.50, p.g) * 0.9 : 1.0)), air, haze * (1.0 - plain)), 1.0); }"""
    /** Somebody: every corner moves with its own bone. */
    const val BODY_V = """precision highp float; attribute vec3 a; attribute vec4 b; attribute vec4 c; uniform mat4 place; uniform mat4 bones[${Rig.MOST}]; varying vec3 colour; $HAZE
        void main() { mat4 m = place * bones[int(b.w * 127.0 + 0.5)]; vec3 n = normalize((m * vec4(b.xyz, 0.0)).xyz);
            colour = c.rgb * (0.74 + 0.16 * n.y + 0.30 * max(dot(n, vec3(0.48, 0.70, 0.53)), 0.0)); gl_Position = seen((m * vec4(a, 1.0)).xyz); }"""
    const val BODY_F = """precision mediump float; varying vec3 colour; varying float haze; $AIR
        void main() { gl_FragColor = vec4(mix(colour, air, haze), 1.0); }"""
    const val BLOT_V = """precision highp float; attribute vec2 a; uniform vec3 at; uniform float wide; varying vec2 q; $HAZE
        void main() { q = a; gl_Position = seen(at + vec3(a.x, 0.0, a.y) * wide); }"""
    const val BLOT_F = """precision mediump float; varying vec2 q; varying float haze;
        void main() { gl_FragColor = vec4(0.10, 0.12, 0.18, 0.5 * (1.0 - smoothstep(0.2, 1.0, length(q))) * (1.0 - haze)); }"""
    const val CARD_V = """precision highp float; attribute vec3 a; attribute vec2 b; attribute vec2 c; attribute float d; uniform vec3 at; uniform vec3 right; varying vec2 uv; varying float show; $HAZE
        void main() { uv = c; vec3 p = a + at;
            show = (1.0 - length(p.xz) / d) / 0.15;
            if (show >= 1.0) { haze = 0.0; gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
            float lift = tilt * dot(p.xz, ahead); vec3 q = p + right * b.x; q.y += b.y;
            gl_Position = seen(q); gl_Position += camera * vec4(0.0, lift - tilt * dot(q.xz, ahead), 0.0, 0.0); }"""
    const val CARD_F = """precision mediump float; varying vec2 uv; varying float show; varying float haze; uniform sampler2D picture; $AIR $GRAIN $CALM
        void main() { if (grain() < show) discard; vec4 p = texture2D(picture, uv); if (p.a < 0.4) discard;
            // Takes out the green the sheet was cleared to, which shrinking mixes in.
            vec3 c = clamp((p.rgb - vec3(0.36, 0.5, 0.24) * (1.0 - p.a)) / p.a, 0.0, 1.0); gl_FragColor = vec4(mix(calmer(c), air, haze), 1.0); }"""
    const val SKY_V = """precision highp float; attribute vec2 a; uniform vec2 lens; uniform mat4 view; varying highp vec3 ray;
        void main() { vec3 r = vec3(a * lens, -1.0);
            ray = vec3(dot(view[0].xyz, r), dot(view[1].xyz, r), dot(view[2].xyz, r)); gl_Position = vec4(a, 1.0, 1.0); }"""
    const val SKY_F = """precision highp float; varying highp vec3 ray; uniform sampler2D noise; uniform float drift; uniform vec3 top; uniform vec3 farHill; uniform vec3 closeHill; uniform vec3 kind; uniform float bare; $AIR
        float point(float x) { return abs(fract(x) - 0.5) * 2.0; }
        void main() { vec3 r = normalize(ray); float up = r.y;
            vec3 c = mix(air, top, smoothstep(0.0, 0.5, up));
            vec2 q = r.xz / (max(up, 0.0) + 0.16) * 0.11 + vec2(drift, 0.0);
            float n = texture2D(noise, q).r * 0.65 + texture2D(noise, q * 2.7).r * 0.35;
            c = mix(c, vec3(1.0), smoothstep(0.50, 0.68, n) * smoothstep(0.02, 0.16, up) * 0.9 * kind.x);
            float w = r.x / max(-r.z, 0.2);
            float far = 0.055 + 0.030 * sin(w * 5.0 + 1.0) + 0.018 * sin(w * 13.0) ;
            float close = 0.022 + 0.018 * sin(w * 7.0 + 4.0) + 0.008 * sin(w * 19.0);
            far = mix(far, 0.05 + 0.10 * point(w * 0.9 + 0.2) + 0.045 * point(w * 2.7) + 0.012 * point(w * 9.0), kind.y);
            // Open water to the right has no hills behind it.
            float land = 1.0 - kind.z * smoothstep(-0.05, 0.3, w); land *= 1.0 - bare; far = mix(-0.05, far, land); close = mix(-0.05, close, land);
            vec3 hill = mix(farHill, vec3(1.0), smoothstep(0.75, 0.95, kind.y) * smoothstep(-0.012, 0.004, up - far * 0.62 - 0.03 * (texture2D(noise, vec2(w * 0.7, up * 3.0)).r - 0.5) * 2.0) * 0.95);
            c = mix(c, hill, 1.0 - smoothstep(far - 0.003, far + 0.003, up));
            c = mix(c, closeHill, 1.0 - smoothstep(close - 0.003, close + 0.003, up));
            gl_FragColor = vec4(mix(c, air, 1.0 - smoothstep(-0.03, 0.03, up)), 1.0); }"""
}
