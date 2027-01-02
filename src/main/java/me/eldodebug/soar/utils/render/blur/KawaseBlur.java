package me.eldodebug.soar.utils.render.blur;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import org.lwjgl.BufferUtils;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import me.eldodebug.soar.logger.SoarLogger;
import net.minecraft.client.Minecraft;

/**
 * v8.0 手写 Kawase 模糊 × 旧版菜单模糊 磨砂遮罩。
 *
 * <p>手写部分：不用 Minecraft ShaderGroup / OptiFine 后处理；自建 GLSL 120 +
 * FBO 链，逐级降采样再升采样，强度表来自 v8.0 KawaseBlur。</p>
 *
 * <p>融合旧版菜单模糊的优点：在最终合成 pass 同时采样模糊图和原图，按屏幕纵向
 * smoothstep 遮罩逐像素混合（上段磨砂、下段清晰，支持强度/反相）；半径做连续插值，
 * 旧模组的半径滑块、深度、强度、淡入动画全部生效。</p>
 */
public final class KawaseBlur {

	private static final int[] ITER = { 1, 1, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 4, 4, 5, 5, 5, 5, 5 };
	private static final float[] OFFSET = { 1.25F, 2.25F, 2.0F, 3.0F, 4.25F, 2.5F, 3.25F, 4.25F, 5.5F,
			3.25F, 4.0F, 5.0F, 6.0F, 7.25F, 8.25F, 4.5F, 5.25F, 6.25F, 7.25F, 8.5F };

	private static final int[] FBOS = new int[6];
	private static final int[] TEXS = new int[6];
	private static final int[] WIDTHS = new int[6];
	private static final int[] HEIGHTS = new int[6];
	private static int sharpFbo, sharpTex, sharpW, sharpH;
	/** 半分辨率备用模糊结果，用来在迭代次数切换点附近做平滑混合。 */
	private static int altBlurFbo, altBlurTex, altBlurW, altBlurH;
	/** 0 = 只用当前链结果；>0 时把低迭代结果按该权重混合到高迭代结果上。 */
	private static float hudSmoothLowWeight;

	private static int progDown, progUp, progPass, progRisk;
	private static int locDownTex, locDownHalf, locDownOff, locUpTex, locUpHalf, locUpOff;
	private static int locPassBlur, locPassSharp, locPassSize, locPassMaskY, locPassMaskStr, locPassMaskInv;
	private static int locPassAltBlur, locPassAltMix;
	private static int locPassRegion, locPassCorner, locPassFeather, locPassRegionMode, locPassDim, locPassStoreAlpha;
	private static int hudCacheFbo, hudCacheTex, hudCacheW, hudCacheH;
	private static boolean hudCacheValid;
	private static boolean hudFullScreenComposite;
	private static float hudScreenShiftX, hudScreenShiftY;
	/** 全屏模糊结果 TEXS[0] 是否可用；移动 HUD 时只重画遮罩，不再每帧重跑整条 Kawase 链。 */
	private static boolean hudBlurReady;
	private static int hudBlurW = -1, hudBlurH = -1;
	private static float hudBlurRadius = -1F;
	/** HUD 专用模糊结果所在的纹理槽：从半分辨率开始跑 Kawase，结果在 TEXS[1]。 */
	private static int hudBlurTarget = 0;
	private static int hudScissorX, hudScissorY, hudScissorW, hudScissorH;
	private static int locPassLocalDimMode, locPassDimRange, locPassRowRect, locPassRowFade, locPassMaskAlpha, locPassRiskTex, locPassSmoothK, locPassBlurMin, locPassBlurRange, locPassBlurMild;
	private static int locRiskBg, locRiskPrev, locRiskRegion, locRiskScreenSize, locRiskAlpha;
	private static int riskFboA, riskFboB, riskTexA, riskTexB;
	private static boolean riskWriteB, riskPrimed;
	private static final FloatBuffer ROW_RECT_BUF = BufferUtils.createFloatBuffer(32);
	private static final FloatBuffer ROW_FADE_BUF = BufferUtils.createFloatBuffer(16);
	private static float[] pendingRowRects, pendingRowFades;
	private static float pendingSmoothK = 8.0F, pendingDimRange = 0.42F, pendingBlurMin = 0.25F, pendingBlurRange = 0.75F, pendingAlpha = 0.12F;
	private static int builtW = -1, builtH = -1;
	private static boolean failed, logged;

	private static final String VERT = "#version 120\n" +
			"void main() {\n" +
			"    gl_TexCoord[0] = gl_MultiTexCoord0;\n" +
			"    gl_Position = gl_Vertex;\n" +
			"}\n";

	private static final String FRAG_DOWN = "#version 120\n" +
			"uniform sampler2D uTexture;\n" +
			"uniform vec2 uHalfTexelSize;\n" +
			"uniform float uOffset;\n" +
			"void main() {\n" +
			"    vec2 uv = gl_TexCoord[0].xy;\n" +
			"    vec4 c = texture2D(uTexture, uv) * 4.0;\n" +
			"    c += texture2D(uTexture, uv - uHalfTexelSize.xy * uOffset);\n" +
			"    c += texture2D(uTexture, uv + uHalfTexelSize.xy * uOffset);\n" +
			"    c += texture2D(uTexture, uv + vec2(uHalfTexelSize.x, -uHalfTexelSize.y) * uOffset);\n" +
			"    c += texture2D(uTexture, uv - vec2(uHalfTexelSize.x, -uHalfTexelSize.y) * uOffset);\n" +
			"    gl_FragColor = c / 8.0;\n" +
			"    gl_FragColor.a = 1.0;\n" +
			"}\n";

	private static final String FRAG_UP = "#version 120\n" +
			"uniform sampler2D uTexture;\n" +
			"uniform vec2 uHalfTexelSize;\n" +
			"uniform float uOffset;\n" +
			"void main() {\n" +
			"    vec2 uv = gl_TexCoord[0].xy;\n" +
			"    vec4 c = texture2D(uTexture, uv + vec2(-uHalfTexelSize.x * 2.0, 0.0) * uOffset);\n" +
			"    c += texture2D(uTexture, uv + vec2(-uHalfTexelSize.x, uHalfTexelSize.y) * uOffset) * 2.0;\n" +
			"    c += texture2D(uTexture, uv + vec2(0.0, uHalfTexelSize.y * 2.0) * uOffset);\n" +
			"    c += texture2D(uTexture, uv + uHalfTexelSize.xy * uOffset) * 2.0;\n" +
			"    c += texture2D(uTexture, uv + vec2(uHalfTexelSize.x * 2.0, 0.0) * uOffset);\n" +
			"    c += texture2D(uTexture, uv + vec2(uHalfTexelSize.x, -uHalfTexelSize.y) * uOffset) * 2.0;\n" +
			"    c += texture2D(uTexture, uv + vec2(0.0, -uHalfTexelSize.y * 2.0) * uOffset);\n" +
			"    c += texture2D(uTexture, uv - uHalfTexelSize.xy * uOffset) * 2.0;\n" +
			"    gl_FragColor = c / 12.0;\n" +
			"    gl_FragColor.a = 1.0;\n" +
			"}\n";

	// 最终合成：既是 passthrough 拷贝（uMaskStrength = 0），也是磨砂遮罩混合。
	private static final String FRAG_PASS = "#version 120\n" +
			"uniform sampler2D uBlur;\n" +
			"uniform sampler2D uBlurMild;\n" +
			"uniform sampler2D uAltBlur;\n" +
			"uniform float uAltMix;\n" +
			"uniform sampler2D uSharp;\n" +
			"uniform sampler2D uRiskTex;\n" +
			"uniform vec2 uSize;\n" +
			"uniform vec2 uMaskY;\n" +
			"uniform float uMaskStrength;\n" +
			"uniform float uMaskInvert;\n" +
			"uniform vec4 uRegion;\n" +
			"uniform float uCorner;\n" +
			"uniform float uFeather;\n" +
			"uniform float uRegionMode;\n" +
			"uniform float uRegionStoreAlpha;\n" +
			"uniform float uDim;\n" +
			"uniform float uDimRange;\n" +
			"uniform float uBlurMin;\n" +
			"uniform float uBlurRange;\n" +
			"uniform float uLocalDimMode;\n" +
			"uniform float uMaskAlpha;\n" +
			"uniform vec4 uRowRect[8];\n" +
			"uniform vec2 uRowFade[8];\n" +
			"uniform float uSmoothK;\n" +
			"float sdRoundBox(vec2 p, vec4 rect) {\n" +
			"    vec2 halfSize = rect.zw * 0.5;\n" +
			"    vec2 center = rect.xy + halfSize;\n" +
			"    float crMax = min(halfSize.x, halfSize.y);\n" +
			"    float crLeft = min(uCorner * 0.22, crMax);\n" +
			"    float crRight = min(uCorner, crMax);\n" +
			"    float cr = p.x < center.x ? crLeft : crRight;\n" +
			"    vec2 d = abs(p - center) - (halfSize - vec2(cr));\n" +
			"    return length(max(d, vec2(0.0))) + min(max(d.x, d.y), 0.0) - cr;\n" +
			"}\n" +
			"float smin(float a, float b, float k) {\n" +
			"    float kk = max(k, 0.001);\n" +
			"    float h = clamp(0.5 + 0.5 * (b - a) / kk, 0.0, 1.0);\n" +
			"    return mix(b, a, h) - kk * h * (1.0 - h);\n" +
			"}\n" +
			"float fadeMix(float y, float c0, float c1, float a0, float a1) {\n" +
			"    float t = clamp((y - c0) / max(0.001, c1 - c0), 0.0, 1.0);\n" +
			"    t = t * t * (3.0 - 2.0 * t);\n" +
			"    return mix(a0, a1, t);\n" +
			"}\n" +
			"float fadeAt(float y) {\n" +
			"    if (y <= uRowFade[0].x) return uRowFade[0].y;\n" +
			"    if (y >= uRowFade[7].x) return uRowFade[7].y;\n" +
			"    if (y < uRowFade[1].x) return fadeMix(y, uRowFade[0].x, uRowFade[1].x, uRowFade[0].y, uRowFade[1].y);\n" +
			"    if (y < uRowFade[2].x) return fadeMix(y, uRowFade[1].x, uRowFade[2].x, uRowFade[1].y, uRowFade[2].y);\n" +
			"    if (y < uRowFade[3].x) return fadeMix(y, uRowFade[2].x, uRowFade[3].x, uRowFade[2].y, uRowFade[3].y);\n" +
			"    if (y < uRowFade[4].x) return fadeMix(y, uRowFade[3].x, uRowFade[4].x, uRowFade[3].y, uRowFade[4].y);\n" +
			"    if (y < uRowFade[5].x) return fadeMix(y, uRowFade[4].x, uRowFade[5].x, uRowFade[4].y, uRowFade[5].y);\n" +
			"    if (y < uRowFade[6].x) return fadeMix(y, uRowFade[5].x, uRowFade[6].x, uRowFade[5].y, uRowFade[6].y);\n" +
			"    return fadeMix(y, uRowFade[6].x, uRowFade[7].x, uRowFade[6].y, uRowFade[7].y);\n" +
			"}\n" +
			"void main() {\n" +
			"    vec2 uv = gl_TexCoord[0].xy;\n" +
			"    vec4 blurred = texture2D(uBlur, uv);\n" +
			"    if (uAltMix > 0.0001) blurred = mix(blurred, texture2D(uAltBlur, uv), clamp(uAltMix, 0.0, 1.0));\n" +
			"    if (uRegionMode > 0.5) {\n" +
			"        vec4 sharp = vec4(1.0);\n" +
			"        if (uRegionStoreAlpha <= 0.5) sharp = texture2D(uSharp, uv);\n" +
			"        vec2 p = vec2(gl_FragCoord.x, uSize.y - gl_FragCoord.y);\n" +
			"        if (uLocalDimMode > 0.5) {\n" +
			"            float sdf = 100000.0;\n" +
			"            if (uRowRect[0].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[0]), uSmoothK);\n" +
			"            if (uRowRect[1].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[1]), uSmoothK);\n" +
			"            if (uRowRect[2].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[2]), uSmoothK);\n" +
			"            if (uRowRect[3].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[3]), uSmoothK);\n" +
			"            if (uRowRect[4].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[4]), uSmoothK);\n" +
			"            if (uRowRect[5].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[5]), uSmoothK);\n" +
			"            if (uRowRect[6].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[6]), uSmoothK);\n" +
			"            if (uRowRect[7].z > 0.5) sdf = smin(sdf, sdRoundBox(p, uRowRect[7]), uSmoothK);\n" +
			"            float rowFade = clamp(fadeAt(p.y), 0.0, 1.0);\n" +
			"            float cov = (1.0 - smoothstep(-uFeather, uFeather, sdf)) * uMaskAlpha * rowFade;\n" +
			"            if (cov <= 0.001) discard;\n" +
			"            vec2 ruv = clamp((p - uRegion.xy) / vec2(max(uRegion.z, 1.0), max(uRegion.w, 1.0)), vec2(0.0), vec2(1.0));\n" +
			"            float risk = clamp(texture2D(uRiskTex, ruv).r, 0.0, 1.0);\n" +
			"            // Independent curves: dim peaks on bright areas; blur blends mild to full.\n" +
			"            float dimT = smoothstep(0.35, 0.85, risk);\n" +
			"            float localDim = uDim + uDimRange * dimT;\n" +
			"            float blurT = smoothstep(0.08, 0.58, risk);\n" +
			"            float localBlur = clamp(uBlurMin + uBlurRange * blurT, 0.0, 1.0);\n" +
			"            vec3 mildBlur = texture2D(uBlurMild, uv).rgb;\n" +
			"            vec3 base = mix(mildBlur, blurred.rgb, localBlur);\n" +
			"            // Acrylic film overlay: blend a translucent cool film over the clean blur, then restore chroma.\n" +
			"            vec3 filmColor = vec3(0.10, 0.135, 0.19);\n" +
			"            vec3 filmMixed = mix(base, filmColor, clamp(localDim, 0.0, 1.0));\n" +
			"            float filmLum = dot(filmMixed, vec3(0.2126, 0.7152, 0.0722));\n" +
			"            float filmChroma = 1.0 + clamp(localDim, 0.0, 1.0) * 0.75;\n" +
			"            vec3 frosted = clamp(mix(vec3(filmLum), filmMixed, filmChroma), 0.0, 1.0);\n" +
			"            gl_FragColor = uRegionStoreAlpha > 0.5 ? vec4(frosted, cov) : vec4(mix(sharp.rgb, frosted, cov), 1.0);\n" +
			"            return;\n" +
			"        }\n" +
			"        vec2 halfSize = uRegion.zw * 0.5;\n" +
			"        vec2 d = abs(p - (uRegion.xy + halfSize)) - (halfSize - vec2(uCorner));\n" +
			"        float dist = length(max(d, vec2(0.0))) + min(max(d.x, d.y), 0.0) - uCorner;\n" +
			"        float alpha = 1.0 - smoothstep(-uFeather, uFeather, dist);\n" +
			"        if (alpha <= 0.001) discard;\n" +
			"        vec3 frosted = mix(blurred.rgb, vec3(0.035, 0.04, 0.05), uDim);\n" +
			"        gl_FragColor = uRegionStoreAlpha > 0.5 ? vec4(frosted, alpha) : vec4(mix(sharp.rgb, frosted, alpha), 1.0);\n" +
			"        return;\n" +
			"    }\n" +
			"    if (uMaskStrength <= 0.0001) { gl_FragColor = vec4(blurred.rgb, 1.0); return; }\n" +
			"    vec4 sharp = texture2D(uSharp, uv);\n" +
			"    float topFrac = 1.0 - gl_FragCoord.y / uSize.y;\n" +
			"    float fromTop = uMaskInvert > 0.5 ? 1.0 - topFrac : topFrac;\n" +
			"    float t = smoothstep(uMaskY.x, uMaskY.y, fromTop);\n" +
			"    gl_FragColor = vec4(mix(blurred.rgb, sharp.rgb, clamp(t * uMaskStrength, 0.0, 1.0)), 1.0);\n" +
			"}\n";

	private static final String FRAG_RISK = "#version 120\n" +
			"uniform sampler2D uBgTex;\n" +
			"uniform sampler2D uPrevRisk;\n" +
			"uniform vec4 uRiskRegion;\n" +
			"uniform vec2 uScreenSize;\n" +
			"uniform float uTemporalAlpha;\n" +
			"float riskAt(vec2 uv) {\n" +
			"    vec3 c = texture2D(uBgTex, clamp(uv, vec2(0.0), vec2(1.0))).rgb;\n" +
			"    float y = dot(c, vec3(0.2126, 0.7152, 0.0722));\n" +
			"    float mx = max(c.r, max(c.g, c.b));\n" +
			"    float mn = min(c.r, min(c.g, c.b));\n" +
			"    float chroma = mx - mn;\n" +
			"    float sat = mx > 0.001 ? chroma / mx : 0.0;\n" +
			"    return clamp(y * (1.0 - 0.55 * sat) + 0.10 * chroma * y, 0.0, 1.0);\n" +
			"}\n" +
			"void main() {\n" +
			"    vec2 cell = gl_FragCoord.xy / 64.0;\n" +
			"    vec2 px = uRiskRegion.xy + cell * uRiskRegion.zw;\n" +
			"    vec2 stepPx = uRiskRegion.zw / 64.0 * 0.30;\n" +
			"    vec2 uv0 = vec2(px.x / uScreenSize.x, 1.0 - px.y / uScreenSize.y);\n" +
			"    vec2 ux = vec2(stepPx.x / uScreenSize.x, 0.0);\n" +
			"    vec2 uy = vec2(0.0, -stepPx.y / uScreenSize.y);\n" +
			"    float r0 = riskAt(uv0);\n" +
			"    float r1 = riskAt(uv0 + ux);\n" +
			"    float r2 = riskAt(uv0 - ux);\n" +
			"    float r3 = riskAt(uv0 + uy);\n" +
			"    float r4 = riskAt(uv0 - uy);\n" +
			"    float r5 = riskAt(uv0 + ux + uy);\n" +
			"    float r6 = riskAt(uv0 - ux + uy);\n" +
			"    float r7 = riskAt(uv0 + ux - uy);\n" +
			"    float r8 = riskAt(uv0 - ux - uy);\n" +
			"    float avg = (r0 * 4.0 + r1 + r2 + r3 + r4 + r5 + r6 + r7 + r8) / 12.0;\n" +
			"    float mx = max(max(max(r0, max(r1, r2)), max(r3, r4)), max(max(r5, r6), max(r7, r8)));\n" +
			"    float mn = min(min(min(r0, min(r1, r2)), min(r3, r4)), min(min(r5, r6), min(r7, r8)));\n" +
			"    float target = clamp(avg + 0.10 * (mx - mn), 0.0, 1.0);\n" +
			"    float prev = texture2D(uPrevRisk, cell).r;\n" +
			"    float smoothed = mix(prev, target, clamp(uTemporalAlpha, 0.0, 1.0));\n" +			"    gl_FragColor = vec4(smoothed, smoothed, smoothed, 1.0);\n" +
			"}\n";

	private KawaseBlur() {}

	private static int compile(String vert, String frag) {
		int v = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
		GL20.glShaderSource(v, vert);
		GL20.glCompileShader(v);
		if (GL20.glGetShaderi(v, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
			throw new RuntimeException("kawase vertex compile: " + GL20.glGetShaderInfoLog(v, 1024));
		}
		int f = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
		GL20.glShaderSource(f, frag);
		GL20.glCompileShader(f);
		if (GL20.glGetShaderi(f, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
			throw new RuntimeException("kawase fragment compile: " + GL20.glGetShaderInfoLog(f, 2048));
		}
		int prog = GL20.glCreateProgram();
		GL20.glAttachShader(prog, v);
		GL20.glAttachShader(prog, f);
		GL20.glLinkProgram(prog);
		if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
			throw new RuntimeException("kawase link: " + GL20.glGetProgramInfoLog(prog, 1024));
		}
		GL20.glDeleteShader(v);
		GL20.glDeleteShader(f);
		return prog;
	}

	private static void initPrograms() {
		progDown = compile(VERT, FRAG_DOWN);
		progUp = compile(VERT, FRAG_UP);
		progPass = compile(VERT, FRAG_PASS);
		progRisk = compile(VERT, FRAG_RISK);
		locDownTex = GL20.glGetUniformLocation(progDown, "uTexture");
		locDownHalf = GL20.glGetUniformLocation(progDown, "uHalfTexelSize");
		locDownOff = GL20.glGetUniformLocation(progDown, "uOffset");
		locUpTex = GL20.glGetUniformLocation(progUp, "uTexture");
		locUpHalf = GL20.glGetUniformLocation(progUp, "uHalfTexelSize");
		locUpOff = GL20.glGetUniformLocation(progUp, "uOffset");
		locPassBlur = GL20.glGetUniformLocation(progPass, "uBlur");
		locPassSharp = GL20.glGetUniformLocation(progPass, "uSharp");
		locPassAltBlur = GL20.glGetUniformLocation(progPass, "uAltBlur");
		locPassAltMix = GL20.glGetUniformLocation(progPass, "uAltMix");
		locPassSize = GL20.glGetUniformLocation(progPass, "uSize");
		locPassMaskY = GL20.glGetUniformLocation(progPass, "uMaskY");
		locPassMaskStr = GL20.glGetUniformLocation(progPass, "uMaskStrength");
		locPassMaskInv = GL20.glGetUniformLocation(progPass, "uMaskInvert");
		locPassRegion = GL20.glGetUniformLocation(progPass, "uRegion");
		locPassCorner = GL20.glGetUniformLocation(progPass, "uCorner");
		locPassFeather = GL20.glGetUniformLocation(progPass, "uFeather");
		locPassRegionMode = GL20.glGetUniformLocation(progPass, "uRegionMode");
		locPassStoreAlpha = GL20.glGetUniformLocation(progPass, "uRegionStoreAlpha");
		locPassDim = GL20.glGetUniformLocation(progPass, "uDim");
		locPassLocalDimMode = GL20.glGetUniformLocation(progPass, "uLocalDimMode");
		locPassDimRange = GL20.glGetUniformLocation(progPass, "uDimRange");
		locPassRowRect = GL20.glGetUniformLocation(progPass, "uRowRect[0]");
		locPassMaskAlpha = GL20.glGetUniformLocation(progPass, "uMaskAlpha");
		locPassRiskTex = GL20.glGetUniformLocation(progPass, "uRiskTex");
		locPassSmoothK = GL20.glGetUniformLocation(progPass, "uSmoothK");
		locPassBlurMin = GL20.glGetUniformLocation(progPass, "uBlurMin");
		locPassBlurRange = GL20.glGetUniformLocation(progPass, "uBlurRange");
		locPassBlurMild = GL20.glGetUniformLocation(progPass, "uBlurMild");
		locPassRowFade = GL20.glGetUniformLocation(progPass, "uRowFade[0]");
		locRiskBg = GL20.glGetUniformLocation(progRisk, "uBgTex");
		locRiskPrev = GL20.glGetUniformLocation(progRisk, "uPrevRisk");
		locRiskRegion = GL20.glGetUniformLocation(progRisk, "uRiskRegion");
		locRiskScreenSize = GL20.glGetUniformLocation(progRisk, "uScreenSize");
		locRiskAlpha = GL20.glGetUniformLocation(progRisk, "uTemporalAlpha");
	}

	private static void deleteFbos() {
		hudBlurReady = false;
		hudBlurW = hudBlurH = -1;
		hudBlurRadius = -1F;
		hudBlurTarget = 0;
		for (int i = 0; i < 6; i++) {
			if (TEXS[i] != 0) { GL11.glDeleteTextures(TEXS[i]); TEXS[i] = 0; }
			if (FBOS[i] != 0) { GL30.glDeleteFramebuffers(FBOS[i]); FBOS[i] = 0; }
		}
		if (sharpTex != 0) { GL11.glDeleteTextures(sharpTex); sharpTex = 0; }
		if (sharpFbo != 0) { GL30.glDeleteFramebuffers(sharpFbo); sharpFbo = 0; }
		if (altBlurTex != 0) { GL11.glDeleteTextures(altBlurTex); altBlurTex = 0; }
		if (altBlurFbo != 0) { GL30.glDeleteFramebuffers(altBlurFbo); altBlurFbo = 0; }
		altBlurW = altBlurH = 0;
		sharpW = sharpH = 0;
	}

	private static void createFbos(int dw, int dh) {
		deleteFbos();
		for (int i = 0; i < 6; i++) {
			int w = Math.max(1, (int) (dw / Math.pow(2.0D, i)));
			int h = Math.max(1, (int) (dh / Math.pow(2.0D, i)));
			int tex = GL11.glGenTextures();
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, 0x8058, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
			int fbo = GL30.glGenFramebuffers();
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
			GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
			if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
				throw new RuntimeException("kawase fbo incomplete");
			}
			TEXS[i] = tex; FBOS[i] = fbo; WIDTHS[i] = w; HEIGHTS[i] = h;
		}
		// 原图副本：给磨砂遮罩合成时采样，避免边写主帧缓冲边读它。
		int sTex = GL11.glGenTextures();
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, sTex);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
		GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, 0x8058, dw, dh, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
		int sFbo = GL30.glGenFramebuffers();
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, sFbo);
		GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, sTex, 0);
		if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
			throw new RuntimeException("kawase sharp fbo incomplete");
		}
		sharpTex = sTex; sharpFbo = sFbo; sharpW = dw; sharpH = dh;
		// 半分辨率备用纹理：与 TEXS[1] 同尺寸，保存低迭代档的模糊结果。
		int aW = WIDTHS[1], aH = HEIGHTS[1];
		int aTex = GL11.glGenTextures();
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, aTex);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
		GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, 0x8058, aW, aH, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
		int aFbo = GL30.glGenFramebuffers();
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, aFbo);
		GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, aTex, 0);
		if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
			throw new RuntimeException("kawase alt blur fbo incomplete");
		}
		altBlurTex = aTex; altBlurFbo = aFbo; altBlurW = aW; altBlurH = aH;
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
		builtW = dw; builtH = dh;
	}

	private static void ensure(int dw, int dh) {
		if (progDown == 0) initPrograms();
		if (builtW != dw || builtH != dh || FBOS[0] == 0 || sharpFbo == 0) createFbos(dw, dh);
	}

	private static void drawQuad() {
		GL11.glBegin(GL11.GL_QUADS);
		GL11.glTexCoord2f(0F, 0F); GL11.glVertex2f(-1F, -1F);
		GL11.glTexCoord2f(1F, 0F); GL11.glVertex2f(1F, -1F);
		GL11.glTexCoord2f(1F, 1F); GL11.glVertex2f(1F, 1F);
		GL11.glTexCoord2f(0F, 1F); GL11.glVertex2f(-1F, 1F);
		GL11.glEnd();
	}

	/** 只覆盖屏幕某个矩形（左上原点、物理像素）的四边形，替代 GL scissor，避免 scissor 状态在某些驱动/着色器组合下触发 GL_INVALID_OPERATION。 */
	private static void drawRectQuad(float x, float y, float w, float h, int dw, int dh) {
		float x0 = 2F * x / dw - 1F, x1 = 2F * (x + w) / dw - 1F;
		float y0 = 1F - 2F * (y + h) / dh, y1 = 1F - 2F * y / dh;
		float u0 = x / (float) dw, u1 = (x + w) / (float) dw;
		float v0 = 1F - (y + h) / (float) dh, v1 = 1F - y / (float) dh;
		GL11.glBegin(GL11.GL_QUADS);
		GL11.glTexCoord2f(u0, v0); GL11.glVertex2f(x0, y0);
		GL11.glTexCoord2f(u1, v0); GL11.glVertex2f(x1, y0);
		GL11.glTexCoord2f(u1, v1); GL11.glVertex2f(x1, y1);
		GL11.glTexCoord2f(u0, v1); GL11.glVertex2f(x0, y1);
		GL11.glEnd();
	}

	private static void renderToFbo(int target, int sourceTex, boolean up, float offset) {
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, FBOS[target]);
		GL11.glViewport(0, 0, WIDTHS[target], HEIGHTS[target]);
		int prog = up ? progUp : progDown;
		GL20.glUseProgram(prog);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, sourceTex);
		GL20.glUniform1i(up ? locUpTex : locDownTex, 0);
		GL20.glUniform2f(up ? locUpHalf : locDownHalf, 0.5F / WIDTHS[target], 0.5F / HEIGHTS[target]);
		GL20.glUniform1f(up ? locUpOff : locDownOff, offset);
		drawQuad();
	}

/** 旧版半径滑条 0~40 连续映射到 v8.0 强度表，淡入时数值连续变化不卡档。 */
	private static float mapPos(float radius) {
		return Math.max(0F, Math.min(19F, radius * 0.5F - 0.5F));
	}

	/** Continuous iteration amount; the old Math.round() of this caused visible blur snaps at radius 4 and 10. */
	private static float iterationAmount(float radius) {
		float pos = mapPos(radius);
		int lo = (int) Math.floor(pos);
		int hi = Math.min(19, lo + 1);
		float frac = pos - lo;
		return ITER[lo] + (ITER[hi] - ITER[lo]) * frac;
	}

	/** Weight of the lower-iteration blur while blending across an iteration-count change. */
	private static float smoothLowWeightFor(float radius) {
		float it = iterationAmount(radius);
		float base = (float) Math.floor(it);
		float frac = it - base;
		if (frac <= 0.2F || frac >= 0.8F) return 0F;
		int low = (int) Math.floor(it + 0.0001F);
		int high = low + 1;
		if (low < 1 || high > 4) return 0F;
		float t = (frac - 0.2F) / 0.6F;
		t = t * t * (3F - 2F * t);
		return 1F - t;
	}

	private static float unitClamp(float v) {
		return v < 0F ? 0F : (v > 1F ? 1F : v);
	}

/**
 * 执行一帧手写 Kawase 模糊。
 *
 * @param radius       旧版半径（0~40）
 * @param maskStart    磨砂遮罩起始（0 顶 / 1 底）
 * @param maskEnd      磨砂遮罩结束；maskStart..maskEnd 之间平滑过渡
 * @param maskStrength 0 = 整屏均匀模糊；>0 时按遮罩混合原图
 * @param maskInvert   true = 上下反相（底部磨砂、顶部清晰）
 */
	public static void render(float radius, float maskStart, float maskEnd, float maskStrength, boolean maskInvert) {
		renderInternal(radius, maskStart, maskEnd, maskStrength, maskInvert, false, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, false, null, null, null);
	}

	/**
	 * 主菜单全屏背景模糊：背景/遮罩/分辨率没变时复用半分辨率 Kawase 缓存，
	 * 只把缓存纹理贴回屏幕，避免每帧对 2560x1440 整屏重跑整条模糊链。
	 */
	public static void renderFullScreenCached(float radius, float shiftPxX, float shiftPxY) {
		if (failed) return;
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.getFramebuffer() == null) return;
		int dw = mc.displayWidth, dh = mc.displayHeight;
		if (dw <= 0 || dh <= 0) return;
		hudFullScreenComposite = true;
		hudScreenShiftX = shiftPxX;
		hudScreenShiftY = shiftPxY;
		// Set before any lazy FBO creation/invalidation so a band-crossing frame keeps its blend weight.
		hudSmoothLowWeight = smoothLowWeightFor(radius);
		float[][] whole = new float[][] { new float[] { -2F, -2F, dw + 4F, dh + 4F, 0F, 0.01F, 0F } };
		if (!hudBlurReady || hudBlurW != dw || hudBlurH != dh || hudBlurRadius != radius) {
			renderRegionsBatch(radius, whole);
			return;
		}
		refreshHudRegions(radius, whole);
	}

	/** 壁纸更换时丢弃整屏缓存，下一帧重新生成。 */
	public static void invalidateFullScreenCache() {
		hudBlurReady = false;
		hudCacheValid = false;
	}

	/**
	 * 主菜单每帧直接对当前帧缓冲做全屏模糊（不走缓存贴图平移）：
	 * 视差移动时不会在屏幕边缘 clamp 拉边，也不会因基准重置突跳；
	 * 迭代小数部分通过备用低迭代纹理混合，半径滑杆连续无台阶。
	 */
	public static void renderFullScreenFresh(float radius) {
		if (failed) return;
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.getFramebuffer() == null) return;
		int dw = mc.displayWidth, dh = mc.displayHeight;
		if (dw <= 0 || dh <= 0) return;
		hudFullScreenComposite = true;
		hudScreenShiftX = 0F;
		hudScreenShiftY = 0F;
		hudSmoothLowWeight = smoothLowWeightFor(radius);
		float[][] whole = new float[][] { new float[] { -2F, -2F, dw + 4F, dh + 4F, 0F, 0.01F, 0F } };
		renderRegionsBatch(radius, whole);
	}

	/** 在屏幕指定矩形区域叠加圆角羽化的模糊压暗遮罩（坐标为物理像素、左上原点）。 */
	public static void renderRegion(float radius, float rx, float ry, float rw, float rh, float corner, float feather, float dim) {
		renderInternal(radius, 0F, 1F, 1F, false, true, rx, ry, rw, rh, corner, feather, dim, 0F, 1F, false, null, null, null);
	}
	/** 多行独立圆角遮罩：每行自己的矩形/透明度；压暗按每像素后方背景局部自适应，模糊半径独立固定。 */
	public static void renderContourMask(float radius, float rx, float ry, float rw, float rh, float corner, float feather, float maskAlpha, float[] rowRects, float[] rowFades, float smoothK, float temporalAlpha) {
		pendingRowRects = rowRects;
		pendingRowFades = rowFades;
		pendingSmoothK = Math.max(0.5F, smoothK);
		pendingAlpha = Math.max(0.0F, Math.min(1.0F, temporalAlpha));
		renderInternal(radius, 0F, 1F, 1F, false, true, rx, ry, rw, rh, corner, feather, 0F, 0F, maskAlpha, false, null, null, null);
	}
	/** Runs the half-resolution Kawase down/up chain for one iteration count; result lands in TEXS[1]. */
	private static void runHudKawaseChain(int mainTex, int iters, float hudOffset) {
		int base = 1;
		renderToFbo(base, mainTex, false, hudOffset);
		for (int i = base; i < base + iters; i++) renderToFbo(i + 1, TEXS[i], false, hudOffset);
		for (int i = base + iters; i >= base + 1; i--) renderToFbo(i - 1, TEXS[i], true, hudOffset);
	}

	/** Copies the current half-res blur (TEXS[1]) into the alternate texture before computing the other iteration count. */
	private static void copyHalfBlurToAlt() {
		if (altBlurFbo == 0 || altBlurTex == 0) return;
		int w = WIDTHS[1], h = HEIGHTS[1];
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, altBlurFbo);
		GL11.glViewport(0, 0, w, h);
		GL20.glUseProgram(progPass);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, TEXS[1]);
		GL20.glUniform1i(locPassBlur, 0);
		GL20.glUniform2f(locPassSize, (float) w, (float) h);
		GL20.glUniform1f(locPassMaskStr, 0F);
		GL20.glUniform1f(locPassMaskInv, 0F);
		GL20.glUniform1f(locPassRegionMode, 0F);
		GL20.glUniform1f(locPassStoreAlpha, 0F);
		GL20.glUniform1f(locPassAltMix, 0F);
		drawQuad();
	}

	/** 批量区域遮罩：把磨砂结果刷新到 HUD 缓存纹理（含透明遮罩），并立即合成到主帧缓冲。每个元素为 {x,y,w,h,corner,feather,dim}（物理像素、左上原点）。 */
	public static void renderRegionsBatch(float radius, float[][] regions) {
		if (failed || regions == null || regions.length == 0) return;
		boolean fullScreenRequest = hudFullScreenComposite;
		hudFullScreenComposite = false;
		if (!fullScreenRequest) hudSmoothLowWeight = 0F;
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.getFramebuffer() == null) return;
		try {
			int dw = mc.displayWidth, dh = mc.displayHeight;
			if (dw <= 0 || dh <= 0) return;
			ensure(dw, dh);
			ensureHudCache(dw, dh);
			float pos = mapPos(radius);
			int lo = (int) Math.floor(pos);
			int hi = Math.min(19, lo + 1);
			float frac = pos - lo;
			float iterF = ITER[lo] + (ITER[hi] - ITER[lo]) * frac;
			int iterations = Math.round(iterF);
			int lowIters = Math.max(1, Math.min(4, (int) Math.floor(iterF + 0.0001F)));
			int highIters = Math.max(1, Math.min(4, (int) Math.ceil(iterF - 0.0001F)));
			boolean blendChain = fullScreenRequest && hudSmoothLowWeight > 0.0001F && hudSmoothLowWeight < 0.9999F && lowIters < highIters;
			float offset = OFFSET[lo] + (OFFSET[hi] - OFFSET[lo]) * frac;
			if (radius < 2F) offset *= Math.max(0.15F, radius / 2F);
			if (!logged) {
				logged = true;
				SoarLogger.info("handwritten kawase blur ready " + dw + "x" + dh + " (frost mask fused)");
			}
			GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
			GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
			GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
			try {
				GL11.glDisable(GL11.GL_DEPTH_TEST);
				GL11.glDisable(GL11.GL_CULL_FACE);
				GL11.glDisable(GL11.GL_BLEND);
				GL11.glDisable(GL11.GL_ALPHA_TEST);
				GL11.glDisable(GL11.GL_LIGHTING);
				GL11.glDisable(GL11.GL_SCISSOR_TEST);
				GL11.glColorMask(true, true, true, true);
				GL11.glColor4f(1F, 1F, 1F, 1F);
				GL11.glEnable(GL11.GL_TEXTURE_2D);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				int mainTex = mc.getFramebuffer().framebufferTexture;

				// HUD 背景模糊改为从半分辨率开始跑整条 Kawase 链（最终结果留在 TEXS[1]，由遮罩着色器双线性放大采样）：
				// 像素量约为原来的四分之一，可以安全地每帧刷新，背景内容不再停在 30Hz 卡顿。
				int base = 1;
				float hudOffset = offset * 0.92F;
				if (blendChain) {
					// Compute both sides of the iteration-count step and cross-fade them; removes the 4px/10px snaps.
					runHudKawaseChain(mainTex, lowIters, hudOffset);
					copyHalfBlurToAlt();
					runHudKawaseChain(mainTex, highIters, hudOffset);
				} else {
					int iters = Math.min(4, Math.max(1, iterations));
					runHudKawaseChain(mainTex, iters, hudOffset);
				}

				hudBlurTarget = base;
				hudBlurReady = true;
				hudBlurW = dw;
				hudBlurH = dh;
				hudBlurRadius = radius;
			} finally {
				GL20.glUseProgram(0);
				GL13.glActiveTexture(GL13.GL_TEXTURE3);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE2);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE1);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
				GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
				GL11.glPopAttrib();
			}
			applyHudMask(regions, dw, dh);
			compositeHudRegions();
		} catch (Throwable t) {
			failed = true;
			SoarLogger.error("handwritten kawase blur failed: " + t);
			try { GL20.glUseProgram(0); } catch (Throwable ignored) {}
		}
	}

	/** 全屏模糊纹理是否已经算好，可复用。 */
	public static boolean hasHudBlurTexture() { return hudBlurReady && hudBlurW > 0 && hudBlurH > 0; }

	/** 只更新圆角区域遮罩并重新合成：沿用缓存的全屏模糊纹理，逐帧跟随 HUD 位置且不重跑 Kawase。 */
	public static void refreshHudRegions(float radius, float[][] regions) {
		if (failed || regions == null || regions.length == 0) return;
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.getFramebuffer() == null) return;
		int dw = mc.displayWidth, dh = mc.displayHeight;
		if (dw <= 0 || dh <= 0) return;
		if (!hudBlurReady || hudBlurW != dw || hudBlurH != dh || hudBlurRadius != radius) {
			renderRegionsBatch(radius, regions);
			return;
		}
		try {
			ensureHudCache(dw, dh);
			applyHudMask(regions, dw, dh);
			compositeHudRegions();
		} catch (Throwable t) {
			failed = true;
			SoarLogger.error("handwritten kawase hud mask failed: " + t);
			try { GL20.glUseProgram(0); } catch (Throwable ignored) {}
		}
	}

	/**
	 * 只把当前画面跑一遍 Kawase，结果留在半分辨率纹理里并返回它的 id。
	 * <p>世界空间面板（目标信息、名称标签）用它当「磨砂贴图」贴在自己的 3D 四边形上：
	 * 这样模糊范围严格等于面板本身，而且走深度测试，会被挡在前面的实体正确遮住。</p>
	 * <p>刻意不做 applyHudMask / composite：不往主帧缓冲写任何东西。</p>
	 */
	public static int renderWorldBlurTexture(float radius) {

		if (failed) return 0;

		Minecraft mc = Minecraft.getMinecraft();

		if (mc == null || mc.getFramebuffer() == null) return 0;

		int dw = mc.displayWidth, dh = mc.displayHeight;

		if (dw <= 0 || dh <= 0) return 0;

		// 这一帧不是整屏合成，清掉可能残留的整屏标记，避免影响后续 HUD 模糊的混合权重。
		hudFullScreenComposite = false;
		hudSmoothLowWeight = 0F;

		try {
			ensure(dw, dh);
			float pos = mapPos(radius);
			int lo = (int) Math.floor(pos);
			int hi = Math.min(19, lo + 1);
			float frac = pos - lo;
			int iterations = Math.round(ITER[lo] + (ITER[hi] - ITER[lo]) * frac);
			float offset = OFFSET[lo] + (OFFSET[hi] - OFFSET[lo]) * frac;
			if (radius < 2F) offset *= Math.max(0.15F, radius / 2F);

			GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
			GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
			GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
			try {
				GL11.glDisable(GL11.GL_DEPTH_TEST);
				GL11.glDisable(GL11.GL_CULL_FACE);
				GL11.glDisable(GL11.GL_BLEND);
				GL11.glDisable(GL11.GL_ALPHA_TEST);
				GL11.glDisable(GL11.GL_LIGHTING);
				GL11.glDisable(GL11.GL_SCISSOR_TEST);
				GL11.glColorMask(true, true, true, true);
				GL11.glColor4f(1F, 1F, 1F, 1F);
				GL11.glEnable(GL11.GL_TEXTURE_2D);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				int mainTex = mc.getFramebuffer().framebufferTexture;
				int iters = Math.min(4, Math.max(1, iterations));
				runHudKawaseChain(mainTex, iters, offset * 0.92F);
				hudBlurTarget = 1;
				hudBlurReady = true;
				hudBlurW = dw;
				hudBlurH = dh;
				hudBlurRadius = radius;
			} finally {
				GL20.glUseProgram(0);
				GL13.glActiveTexture(GL13.GL_TEXTURE3);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE2);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE1);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
				GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
				GL11.glPopAttrib();
			}

			return TEXS[1];
		} catch (Throwable t) {
			failed = true;
			SoarLogger.error("world blur texture failed: " + t);
			try { GL20.glUseProgram(0); } catch (Throwable ignored) {}
			return 0;
		} finally {
			// 帧缓冲绑定不在 glPushAttrib 的覆盖范围内，必须显式交还给主缓冲；
			// 否则紧接着的 EventRender3D 会继续画到最后一个半分辨率 FBO 里，世界直接消失。
			try {
				mc.getFramebuffer().bindFramebuffer(true);
			} catch (Throwable ignored) {}
		}
	}

	/** 把区域圆角遮罩写进 hudCacheFbo：颜色来自已模糊好的 TEXS[0]。 */
	private static void applyHudMask(float[][] regions, int dw, int dh) {
		if (regions == null || regions.length == 0) return;
		ensureHudCache(dw, dh);
		GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
		GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
		GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
		try {
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glDisable(GL11.GL_CULL_FACE);
			GL11.glDisable(GL11.GL_BLEND);
			GL11.glDisable(GL11.GL_ALPHA_TEST);
			GL11.glDisable(GL11.GL_LIGHTING);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glColorMask(true, true, true, true);
			GL11.glColor4f(1F, 1F, 1F, 1F);
			GL11.glEnable(GL11.GL_TEXTURE_2D);
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, hudCacheFbo);
			GL11.glViewport(0, 0, dw, dh);
			// 只清空/绘制所有圆角区域的并集包围盒：遮罩写入不再覆盖整屏，避免每个区域一个全屏 pass 拖慢帧率。
			int minX = dw, minY = dh, maxX = 0, maxY = 0;
			for (float[] r : regions) {
				if (r == null || r.length < 7) continue;
				int rx0 = Math.max(0, (int) Math.floor(r[0]) - 2);
				int ry0 = Math.max(0, (int) Math.floor(r[1]) - 2);
				int rx1 = Math.min(dw, (int) Math.ceil(r[0] + r[2]) + 2);
				int ry1 = Math.min(dh, (int) Math.ceil(r[1] + r[3]) + 2);
				if (rx1 <= rx0 || ry1 <= ry0) continue;
				if (rx0 < minX) minX = rx0;
				if (ry0 < minY) minY = ry0;
				if (rx1 > maxX) maxX = rx1;
				if (ry1 > maxY) maxY = ry1;
			}
			if (maxX <= minX || maxY <= minY) return;
			// OpenGL 的 scissor 原点在左下角，输入的矩形是左上原点。
			hudScissorX = minX; hudScissorY = minY; hudScissorW = maxX - minX; hudScissorH = maxY - minY;
			GL11.glClearColor(0F, 0F, 0F, 0F);
			GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
			GL20.glUseProgram(progPass);
			GL20.glUniform1i(locPassBlur, 0);
			GL20.glUniform1i(locPassSharp, 1);
			GL20.glUniform2f(locPassSize, (float) dw, (float) dh);
			GL20.glUniform1f(locPassMaskStr, 1F);
			GL20.glUniform1f(locPassMaskInv, 0F);
			GL20.glUniform1f(locPassRegionMode, 1F);
			GL20.glUniform1f(locPassLocalDimMode, 0F);
			GL20.glUniform1f(locPassStoreAlpha, 1F);
			GL20.glUniform1i(locPassAltBlur, 2);
			boolean blendAlt = hudSmoothLowWeight > 0.0001F && hudSmoothLowWeight < 0.9999F && altBlurTex != 0;
			GL20.glUniform1f(locPassAltMix, blendAlt ? unitClamp(hudSmoothLowWeight) : 0F);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, TEXS[hudBlurTarget]);
			GL13.glActiveTexture(GL13.GL_TEXTURE1);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, sharpTex);
			GL13.glActiveTexture(GL13.GL_TEXTURE2);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, altBlurTex != 0 ? altBlurTex : TEXS[hudBlurTarget]);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			for (float[] r : regions) {
				if (r == null || r.length < 7) continue;
				int rx0 = Math.max(0, (int) Math.floor(r[0]) - 2);
				int ry0 = Math.max(0, (int) Math.floor(r[1]) - 2);
				int rx1 = Math.min(dw, (int) Math.ceil(r[0] + r[2]) + 2);
				int ry1 = Math.min(dh, (int) Math.ceil(r[1] + r[3]) + 2);
				if (rx1 <= rx0 || ry1 <= ry0) continue;
				// 只画每个区域自己的包围矩形（加 2px 余量），不启用 GL scissor，也不让 N 个区域各跑一次整屏片元。
				GL20.glUniform4f(locPassRegion, r[0], r[1], r[2], r[3]);
				GL20.glUniform1f(locPassCorner, r[4]);
				GL20.glUniform1f(locPassFeather, Math.max(0.01F, r[5]));
				GL20.glUniform1f(locPassDim, r[6]);
				drawRectQuad(rx0, ry0, rx1 - rx0, ry1 - ry0, dw, dh);
			}
			hudCacheValid = true;
		} finally {
			GL20.glUseProgram(0);
			GL13.glActiveTexture(GL13.GL_TEXTURE2);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
			GL13.glActiveTexture(GL13.GL_TEXTURE1);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
			GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
			GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
			GL11.glPopAttrib();
		}
	}

	private static void ensureHudCache(int dw, int dh) {
		if (hudCacheFbo != 0 && hudCacheW == dw && hudCacheH == dh) return;
		if (hudCacheFbo != 0) { try { GL30.glDeleteFramebuffers(hudCacheFbo); } catch (Throwable ignored) {} hudCacheFbo = 0; }
		if (hudCacheTex != 0) { try { GL11.glDeleteTextures(hudCacheTex); } catch (Throwable ignored) {} hudCacheTex = 0; }
		hudCacheTex = GL11.glGenTextures();
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, hudCacheTex);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
		GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, dw, dh, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
		hudCacheFbo = GL30.glGenFramebuffers();
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, hudCacheFbo);
		GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, hudCacheTex, 0);
		int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
		if (status != GL30.GL_FRAMEBUFFER_COMPLETE) throw new RuntimeException("hud blur cache FBO incomplete: " + status);
		hudCacheW = dw;
		hudCacheH = dh;
		hudCacheValid = false;
	}

	/** 用缓存纹理把磨砂 HUD 背景贴回当前主帧缓冲（不重跑 Kawase）。 */
	public static void compositeHudRegions() {
		if (!hudCacheValid || hudCacheFbo == 0 || hudCacheTex == 0) return;
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.getFramebuffer() == null) return;
		int dw = mc.displayWidth, dh = mc.displayHeight;
		if (dw <= 0 || dh <= 0 || hudCacheW != dw || hudCacheH != dh) return;
		try {
			GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
			GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
			GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
			try {
				// 布尔参数只表示「顺带把视口设成整个帧缓冲」，不清任何缓冲；
				// 这个函数现在也会在世界渲染中途被调用，深度缓冲必须原样保留给后面的 3D 面板做遮挡。
				mc.getFramebuffer().bindFramebuffer(true);
				GL11.glViewport(0, 0, dw, dh);
				GL11.glDisable(GL11.GL_DEPTH_TEST);
				// 世界渲染阶段深度掩码通常是开的：糊块只要写了一层深度，后面同位置的面板就会被深度测试挡掉。
				GL11.glDepthMask(false);
				GL11.glDisable(GL11.GL_CULL_FACE);
				GL11.glDisable(GL11.GL_ALPHA_TEST);
				GL11.glDisable(GL11.GL_LIGHTING);
				GL11.glDisable(GL11.GL_SCISSOR_TEST);
				GL11.glEnable(GL11.GL_TEXTURE_2D);
				GL11.glEnable(GL11.GL_BLEND);
				GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
				GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
				GL11.glColor4f(1F, 1F, 1F, 1F);
				GL20.glUseProgram(0);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, hudCacheTex);
				if (hudFullScreenComposite) {
					// Clamp the shifted sampling window to the cached texture instead of sampling outside it
					// (clamp-to-edge smeared columns at the screen edge). The tiny squeeze keeps the cached
					// blur covering every pixel while parallax moves, so the wallpaper can never expose an edge.
					float u0 = Math.max(0F, Math.min(1F, -hudScreenShiftX / (float) dw));
					float u1 = Math.max(0F, Math.min(1F, (dw - hudScreenShiftX) / (float) dw));
					float v0 = Math.max(0F, Math.min(1F, hudScreenShiftY / (float) dh));
					float v1 = Math.max(0F, Math.min(1F, (dh + hudScreenShiftY) / (float) dh));
					if (u1 - u0 < 0.0001F) { u0 = 0F; u1 = 1F; }
					if (v1 - v0 < 0.0001F) { v0 = 0F; v1 = 1F; }
					GL11.glBegin(GL11.GL_QUADS);
					GL11.glTexCoord2f(u0, v0); GL11.glVertex2f(-1F, -1F);
					GL11.glTexCoord2f(u1, v0); GL11.glVertex2f(1F, -1F);
					GL11.glTexCoord2f(u1, v1); GL11.glVertex2f(1F, 1F);
					GL11.glTexCoord2f(u0, v1); GL11.glVertex2f(-1F, 1F);
					GL11.glEnd();
				} else if (hudScissorW > 0 && hudScissorH > 0) {
					// 只合成上次遮罩写入的区域包围盒，其余屏幕像素不参与混合；用几何矩形代替 GL scissor。
					drawRectQuad(hudScissorX, hudScissorY, hudScissorW, hudScissorH, dw, dh);
				}else {
					drawQuad();
				}
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
			} finally {
				GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
				GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
				GL11.glPopAttrib();
			}
		} catch (Throwable t) {
			SoarLogger.error("hud blur composite failed: " + t);
		}
	}

	/** 没有 HUD 面板请求磨砂时调用，避免把上一帧的缓存图继续贴出来。 */
	public static void invalidateHudRegions() {
		hudCacheValid = false;
	}

	private static void renderInternal(float radius, float maskStart, float maskEnd, float maskStrength, boolean maskInvert, boolean regionMode, float rx, float ry, float rw, float rh, float corner, float feather, float dim, float dimRange, float maskAlpha, boolean alignRight, float[] rowWidths, float[] rowCenters, float[] riskGrid) {
		boolean localMode = pendingRowRects != null && pendingRowRects.length >= 32;
		if (failed) return;
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.getFramebuffer() == null) return;
		try {
			int dw = mc.displayWidth, dh = mc.displayHeight;
			if (dw <= 0 || dh <= 0) return;
			ensure(dw, dh);
			float pos = mapPos(radius);
			int lo = (int) Math.floor(pos);
			int hi = Math.min(19, lo + 1);
			float frac = pos - lo;
			int iterations = Math.round(ITER[lo] + (ITER[hi] - ITER[lo]) * frac);
			float offset = OFFSET[lo] + (OFFSET[hi] - OFFSET[lo]) * frac;
			if (radius < 2F) offset *= Math.max(0.15F, radius / 2F);
			boolean useMask = regionMode || (maskStrength > 0.0001F && maskEnd > maskStart + 0.00001F);
			if (!logged) {
				logged = true;
				SoarLogger.info("handwritten kawase blur ready " + dw + "x" + dh + " (frost mask fused)");
			}

			GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
			GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
			GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
			try {
				GL11.glDisable(GL11.GL_DEPTH_TEST);
				GL11.glDisable(GL11.GL_CULL_FACE);
				GL11.glDisable(GL11.GL_BLEND);
				GL11.glDisable(GL11.GL_ALPHA_TEST);
				GL11.glDisable(GL11.GL_LIGHTING);
				GL11.glDisable(GL11.GL_SCISSOR_TEST);
				GL11.glColorMask(true, true, true, true);
				GL11.glColor4f(1F, 1F, 1F, 1F);
				GL11.glEnable(GL11.GL_TEXTURE_2D);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				int mainTex = mc.getFramebuffer().framebufferTexture;

				// 1) 保留清晰原图（只在启用磨砂遮罩时需要）
				if (useMask) {
					GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, sharpFbo);
					GL11.glViewport(0, 0, dw, dh);
					GL20.glUseProgram(progPass);
					GL20.glUniform1f(locPassAltMix, 0F);
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainTex);
					GL20.glUniform1i(locPassBlur, 0);
					GL20.glUniform1i(locPassSharp, 0);
					GL20.glUniform2f(locPassSize, (float) dw, (float) dh);
					GL20.glUniform1f(locPassMaskStr, 0F);
					GL20.glUniform1f(locPassRegionMode, 0F);
						drawQuad();
				}

				// 2) Kawase 降采样 / 升采样链
				renderToFbo(0, mainTex, false, offset);
				for (int i = 0; i < iterations; i++) renderToFbo(i + 1, TEXS[i], false, offset);
				for (int i = iterations; i >= 1; i--) renderToFbo(i - 1, TEXS[i], true, offset);

				// 先渲染 GPU 32×32 风险图（绑定独立 FBO，随后必须切回主帧缓冲）
				if (localMode) renderRiskPass(dw, dh, rx, ry, rw, rh);

				// 3) 写回主帧缓冲：整屏模糊或按屏幕纵向遮罩与原图逐像素混合
				mc.getFramebuffer().bindFramebuffer(true);
				GL11.glViewport(0, 0, dw, dh);
				GL20.glUseProgram(progPass);
					GL20.glUniform1f(locPassAltMix, 0F);
				GL20.glUniform1i(locPassBlur, 0);
				GL20.glUniform1i(locPassSharp, 1);
				GL20.glUniform2f(locPassSize, (float) dw, (float) dh);
				GL20.glUniform2f(locPassMaskY, maskStart, maskEnd);
				GL20.glUniform1f(locPassMaskStr, useMask ? maskStrength : 0F);
				GL20.glUniform1f(locPassMaskInv, maskInvert ? 1F : 0F);
				GL20.glUniform1f(locPassRegionMode, regionMode ? 1F : 0F);
				GL20.glUniform1f(locPassStoreAlpha, 0F);
				GL20.glUniform4f(locPassRegion, rx, ry, rw, rh);
				GL20.glUniform1f(locPassCorner, corner);
				GL20.glUniform1f(locPassFeather, Math.max(0.01F, feather));
												GL20.glUniform1f(locPassDim, dim);
				GL20.glUniform1f(locPassDimRange, pendingDimRange);
				GL20.glUniform1f(locPassBlurMin, pendingBlurMin);
				GL20.glUniform1f(locPassBlurRange, pendingBlurRange);
				GL20.glUniform1f(locPassLocalDimMode, localMode ? 1F : 0F);
				if (localMode) {
					ROW_RECT_BUF.clear();
					for (int i = 0; i < 32; i++) ROW_RECT_BUF.put(pendingRowRects[i]);
					ROW_RECT_BUF.flip();
					GL20.glUniform4(locPassRowRect, ROW_RECT_BUF);
					GL20.glUniform1f(locPassMaskAlpha, maskAlpha);
					GL20.glUniform1f(locPassSmoothK, pendingSmoothK);
					if (pendingRowFades != null && pendingRowFades.length >= 16) {
						ROW_FADE_BUF.clear();
						for (int i = 0; i < 16; i++) ROW_FADE_BUF.put(pendingRowFades[i]);
						ROW_FADE_BUF.flip();
						GL20.glUniform2(locPassRowFade, ROW_FADE_BUF);
					}
					GL13.glActiveTexture(GL13.GL_TEXTURE2);
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, riskWriteB ? riskTexA : riskTexB);
					GL20.glUniform1i(locPassRiskTex, 2);
				}
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, TEXS[0]);
				if (useMask) {
					GL13.glActiveTexture(GL13.GL_TEXTURE1);
					GL11.glBindTexture(GL11.GL_TEXTURE_2D, sharpTex);
					if (localMode) {
						GL13.glActiveTexture(GL13.GL_TEXTURE2);
						GL11.glBindTexture(GL11.GL_TEXTURE_2D, riskWriteB ? riskTexA : riskTexB);
						GL20.glUniform1i(locPassRiskTex, 2);
						GL13.glActiveTexture(GL13.GL_TEXTURE3);
						GL11.glBindTexture(GL11.GL_TEXTURE_2D, TEXS[1]);
						GL20.glUniform1i(locPassBlurMild, 3);
					}
					GL13.glActiveTexture(GL13.GL_TEXTURE0);
				}
				drawQuad();
			} finally {
				GL20.glUseProgram(0);
				GL13.glActiveTexture(GL13.GL_TEXTURE2);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE1);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL13.glActiveTexture(GL13.GL_TEXTURE0);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
				GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
				GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
				GL11.glPopAttrib();
			}
		} catch (Throwable t) {
			failed = true;
			SoarLogger.error("handwritten kawase blur failed: " + t);
			try { GL20.glUseProgram(0); } catch (Throwable ignored) {}
		}
	}

	private static void ensureRiskResources() {
		if (riskFboA != 0) return;
		int[] texs = new int[2];
		int[] fbos = new int[2];
		for (int i = 0; i < 2; i++) {
			texs[i] = GL11.glGenTextures();
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, texs[i]);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 33071);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 33071);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, 64, 64, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
			fbos[i] = GL30.glGenFramebuffers();
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbos[i]);
			GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texs[i], 0);
			GL11.glViewport(0, 0, 64, 64);
			GL11.glClearColor(0.4F, 0.4F, 0.4F, 1F);
			GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
		}
		riskTexA = texs[0]; riskTexB = texs[1];
		riskFboA = fbos[0]; riskFboB = fbos[1];
		riskWriteB = false;
		riskPrimed = false;
	}

	private static void renderRiskPass(int dw, int dh, float rx, float ry, float rw, float rh) {
		ensureRiskResources();
		int targetFbo = riskWriteB ? riskFboB : riskFboA;
		int prevTex = riskWriteB ? riskTexA : riskTexB;
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, targetFbo);
		GL11.glViewport(0, 0, 64, 64);
		GL20.glUseProgram(progRisk);
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, sharpTex);
		GL20.glUniform1i(locRiskBg, 0);
		GL13.glActiveTexture(GL13.GL_TEXTURE1);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
		GL20.glUniform1i(locRiskPrev, 1);
		GL20.glUniform4f(locRiskRegion, rx, ry, rw, rh);
		GL20.glUniform2f(locRiskScreenSize, (float) dw, (float) dh);
		GL20.glUniform1f(locRiskAlpha, riskPrimed ? pendingAlpha : 1.0F);
		drawQuad();
		GL13.glActiveTexture(GL13.GL_TEXTURE0);
		riskWriteB = !riskWriteB;
		riskPrimed = true;
	}

	public static void dispose() {
		try {
			deleteFbos();
			if (progDown != 0) GL20.glDeleteProgram(progDown);
			if (progUp != 0) GL20.glDeleteProgram(progUp);
			if (progPass != 0) GL20.glDeleteProgram(progPass);
			if (progRisk != 0) GL20.glDeleteProgram(progRisk);
			if (riskTexA != 0) GL11.glDeleteTextures(riskTexA);
			if (riskTexB != 0) GL11.glDeleteTextures(riskTexB);
			if (riskFboA != 0) GL30.glDeleteFramebuffers(riskFboA);
			if (riskFboB != 0) GL30.glDeleteFramebuffers(riskFboB);
			if (hudCacheTex != 0) GL11.glDeleteTextures(hudCacheTex);
			if (hudCacheFbo != 0) GL30.glDeleteFramebuffers(hudCacheFbo);
		} catch (Throwable ignored) {}
		riskTexA = riskTexB = riskFboA = riskFboB = 0;
		hudCacheTex = hudCacheFbo = 0;
		hudCacheW = hudCacheH = -1;
		hudCacheValid = false;
		progDown = progUp = progPass = progRisk = 0;
		builtW = builtH = -1;
		logged = false;
		failed = false;
		riskPrimed = false;
	}
}