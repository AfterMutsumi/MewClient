package me.eldodebug.soar.utils.render.blur;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import me.eldodebug.soar.utils.buffer.ScreenAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

/**
 * 背景模糊的两个用途。
 *
 * <p><b>HUD（2D）</b>：记录上一帧各 HUD 背景矩形，下一帧绘制 HUD 前统一批量模糊并合成回主帧缓冲。
 * 这条路径只用于屏幕空间的 HUD 面板，合成时不写深度、不参与世界遮挡。</p>
 *
 * <p><b>世界空间面板（3D 目标信息、名称标签）</b>：每帧世界渲染开头把当前画面跑一遍 Kawase，
 * 得到一张半分辨率的模糊纹理。面板绘制时把这张纹理<b>贴在自己的四边形上</b>
 * （UV 取顶点在屏幕上的位置），所以：
 * <ul>
 *   <li>模糊范围严格等于面板本身，不会在面板外糊出一大片；</li>
 *   <li>走正常深度测试，挡在面板前面的实体能正确遮住它，不会糊到玩家身上；</li>
 *   <li>不再往主帧缓冲写任何东西，也就不会留重影。</li>
 * </ul>
 * </p>
 */
public final class HudBackdropBlur {

	private static final List<float[]> pending = new ArrayList<float[]>();
	/** 世界面板的模糊半径：面板比 HUD 小，半径太大就糊成一片。 */
	private static final float WORLD_RADIUS = 11.0F;
	/** 玻璃四边形的网格细分数：固定管线没有 shader，圆角只能靠顶点色插值软化。14 足够看不出台阶。 */
	private static final int GRID = 14;

	private static final FloatBuffer PROJ_BUF = BufferUtils.createFloatBuffer(16);
	private static final FloatBuffer MV_BUF = BufferUtils.createFloatBuffer(16);
	private static float[] proj, mv;
	/** 一次绘制内复用的矩阵快照：逐顶点调 glGetFloat 太慢，进去前取一次。 */
	private static float[] cachedProj, cachedMv;
	/** -Dsoar.blurdebug=true 时在日志里打印世界面板模糊状态，排查不显示用。 */
	private static final boolean DEBUG = Boolean.getBoolean("soar.blurdebug");
	private static long lastDebugNanos;

	/** 这一帧是否有世界面板需要磨砂（由 requestWorldPanel 置位，beginWorldFrame 消费）。 */
	private static boolean worldNeeded;
	/** 这一帧算好的世界模糊纹理 id；0 表示这一帧没有可用结果。 */
	private static int worldBlurTexture;

	private static float[][] queued = new float[0][];
	private static final float RADIUS = 14.0F;
	private static final float[][] NO_REGIONS = new float[0][];
	private static int cachedDispW = -1, cachedDispH = -1, cachedGuiScale = -1;
	private static float cachedScaleFactor = 1F;

	private HudBackdropBlur() {}

	// ==================== HUD（2D）背景模糊 ====================

	/** 在 NanoVG 逻辑坐标系下记录一个 HUD 圆角背景（由 HUDMod.drawBackground 调用）。 */
	public static void request(float gx, float gy, float gw, float gh, float gRadius) {
		if (gw <= 0.5F || gh <= 0.5F) return;
		// 离屏动画（TargetInfo 跟随面板等）里的 drawBackground 只是绘制到离屏缓冲，
		// 不能把固定 HUD 坐标登记成下一帧的主屏模糊矩形，否则会凭空多出一块矩形模糊。
		if (ScreenAnimation.isOffscreenRendering()) return;
		float sf = getScaleFactor();
		float x = gx * sf, y = gy * sf, w = gw * sf, h = gh * sf;
		float corner = Math.max(0F, Math.min(gRadius * sf, Math.min(w, h) * 0.5F));
		// 轻微羽化边缘，避免头像/图标背景出现硬切；压暗很轻，主要靠模糊提升对比。
		pending.add(new float[] { x, y, w, h, corner, 3.0F, 0.10F });
	}

	/**
	 * 在 EventRender2D 触发前调用，消费上一帧记录的矩形。
	 * HUD 专用模糊已经改成半分辨率 Kawase 链，开销足够低，所以每帧都刷新：背景内容跟随世界逐帧变化，
	 * 圆角遮罩也总是用最新的矩形。
	 */
	public static void prepare() {
		float[][] next;
		if (pending.isEmpty()) {
			next = NO_REGIONS;
		} else {
			next = pending.toArray(new float[pending.size()][]);
			pending.clear();
		}
		if (next.length == 0) {
			queued = NO_REGIONS;
			KawaseBlur.invalidateHudRegions();
			return;
		}
		queued = next;
		KawaseBlur.renderRegionsBatch(RADIUS, queued);
	}

	// ==================== 世界空间面板（3D）背景模糊 ====================

	/**
	 * 声明「这一帧有世界面板需要磨砂」。
	 * <p>旧实现要登记世界坐标+尺寸再投影成屏幕矩形，导致模糊范围是包围盒、且合成时没有深度。
	 * 现在只需要一个标记：模糊结果由面板自己贴在自己的四边形上，位置天然精确。</p>
	 */
	public static void requestWorldPanel(double wx, double wy, double wz, float halfWidth, float halfHeight, float corner) {
		if (halfWidth <= 0.0F || halfHeight <= 0.0F) return;
		if (ScreenAnimation.isOffscreenRendering()) return;
		worldNeeded = true;
	}

	/**
	 * 世界渲染阶段一开始调用（EventRender3D 触发前）。
	 * <p>把当前画面跑一遍 Kawase，结果留在半分辨率纹理里；面板随后把这张纹理贴在自己的四边形上。</p>
	 */
	public static void beginWorldFrame() {

		boolean needed = worldNeeded;
		worldNeeded = false;
		worldBlurTexture = 0;

		if (!needed) {
			return;
		}

		try {
			worldBlurTexture = KawaseBlur.renderWorldBlurTexture(WORLD_RADIUS);
			if (DEBUG && System.nanoTime() - lastDebugNanos > 500000000L) {
				lastDebugNanos = System.nanoTime();
				System.out.println("[soar] world blur texture=" + worldBlurTexture);
			}
		} catch (Throwable t) {
			// 模糊只是装饰，失败了这一帧不画，绝不能把整个客户端崩溃。
			worldBlurTexture = 0;
			System.err.println("[soar] world blur skipped: " + t);
		} finally {
			proj = null;
			mv = null;
		}
	}

	/** 这一帧的世界模糊纹理 id；0 表示没有。 */
	public static int getWorldBlurTexture() {
		return worldBlurTexture;
	}

	/**
	 * 把这一帧的世界模糊纹理贴到一块「正对相机的矩形」上。
	 *
	 * <p>必须在 pushMatrix / translate / rotate <b>之后</b>调用：这里用当时的 GL 矩阵把四个局部角点
	 * 投影成屏幕坐标，再拿它当 UV 采样模糊纹理 —— 每个像素采到的都是它自己屏幕位置上的模糊结果。</p>
	 *
	 * <p>因为走的是正常深度测试，挡在面板前面的实体会正确遮住它；而且不会往主帧缓冲写任何东西，
	 * 所以不会出现「一大片糊」和「糊到人身上 + 重影」。</p>
	 *
	 * <p>调用方需已开启混合与深度测试，并设好合适的混合函数。</p>
	 */
	public static void drawGlassQuad(float left, float top, float right, float bottom, float radius, float z, int texture, float alpha) {

		if (texture == 0 || alpha <= 0.01F) return;

		float w = right - left;
		float h = top - bottom;

		if (w <= 0.0001F || h <= 0.0001F) return;


		// 下面每个网格顶点都要投影，逐顶点调 glGetFloat 会把帧率拖死，进去前只取一次矩阵。
		captureMatrices();

		// 任一角落在相机背后就整块跳过，避免出现镜像的糊块。
		if (projectCached(left, top) == null || projectCached(right, top) == null
				|| projectCached(right, bottom) == null || projectCached(left, bottom) == null) {
			return;
		}

		// 圆角半径不能超过短边的一半，否则圆弧会自交。
		float r = Math.max(0.0F, Math.min(radius, Math.min(w, h) * 0.5F));
		float halfW = w * 0.5F, halfH = h * 0.5F;
		float centerX = left + halfW, centerY = bottom + halfH;
		// 羽化宽度取短边的 4%：足够把圆弧的台阶抹平，又不会把圆角糊成一团。
		float feather = Math.max(0.0005F, Math.min(w, h) * 0.04F);

		if (DEBUG && System.nanoTime() - lastDebugNanos > 300000000L) {
			lastDebugNanos = System.nanoTime();
			System.out.println("[soar] glass quad w=" + w + " h=" + h + " r=" + r + " alpha=" + alpha);
		}

		// 调用方用的是「预乘 alpha」混合（ONE / ONE_MINUS_SRC_ALPHA）—— 那是给已经把 alpha 烘进纹理的面板准备的。
		// 玻璃层采样的是整帧模糊图，像素本身没有预乘；套预乘混合等于把源颜色按 1.0 倍加上去，
		// 淡入淡出（alpha 小于 1）时整块会被抬亮成一团白 —— 就是「带入带出闪白」。
		// 所以这里单独走标准 alpha 混合，画完把混合与颜色状态原样还回去。
		GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
		try {
			GL11.glEnable(GL11.GL_BLEND);
			// glBlendFuncSeparate 在 GL14，不在 GL11；走 GlStateManager 的封装最稳。
			GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
			GL11.glDisable(GL11.GL_ALPHA_TEST);
			GL11.glEnable(GL11.GL_TEXTURE_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);

			// 用网格细分 + 逐顶点 alpha：固定管线下没有 shader，靠顶点色把圆角处的透明度软下来。
			int n = GRID;
			GL11.glBegin(GL11.GL_QUADS);
			for (int i = 0; i < n; i++) {
				float x0 = left + w * i / n;
				float x1 = left + w * (i + 1) / n;
				for (int j = 0; j < n; j++) {
					float y0 = bottom + h * j / n;
					float y1 = bottom + h * (j + 1) / n;
					glassVertex(x0, y0, z, alpha, centerX, centerY, halfW, halfH, r, feather);
					glassVertex(x1, y0, z, alpha, centerX, centerY, halfW, halfH, r, feather);
					glassVertex(x1, y1, z, alpha, centerX, centerY, halfW, halfH, r, feather);
					glassVertex(x0, y1, z, alpha, centerX, centerY, halfW, halfH, r, feather);
				}
			}
			GL11.glEnd();
		} finally {
			GL11.glPopAttrib();
		}
	}

	/** 一个玻璃顶点：UV 取它在屏幕上的位置，alpha 按圆角矩形的距离场软化。 */
	private static void glassVertex(float x, float y, float z, float alpha,
			float centerX, float centerY, float halfW, float halfH, float r, float feather) {

		float[] s = projectCached(x, y);

		if (s == null) return;

		// 圆角矩形距离场：先缩到圆心，再算到内缩矩形的距离，最后减半径。
		float qx = Math.abs(x - centerX) - (halfW - r);
		float qy = Math.abs(y - centerY) - (halfH - r);
		float ox = Math.max(qx, 0.0F), oy = Math.max(qy, 0.0F);
		float dist = (float) Math.sqrt(ox * ox + oy * oy) + Math.min(Math.max(qx, qy), 0.0F) - r;
		float a = alpha * Math.max(0.0F, Math.min(1.0F, 0.5F - dist / feather));

		GL11.glColor4f(1.0F, 1.0F, 1.0F, a);
		GL11.glTexCoord2f(u(s[0]), v(s[1]));
		GL11.glVertex3d(x, y, z);
	}

	/**
	 * 用<b>当前</b> GL 矩阵把面板的局部坐标投影成屏幕像素坐标（左上原点）。
	 * <p>必须在 {@code pushMatrix / translate / rotate} 之后、画顶点之前调用：
	 * 此时局部坐标与接下来提交的顶点在同一坐标系里，算出来的屏幕位置就是那片像素。</p>
	 *
	 * @return {@code {x, y}}；顶点在相机背后时返回 null
	 */
	public static float[] projectLocal(float lx, float ly) {
		captureMatrices();
		return projectCached(lx, ly);
	}

	/** 取一次当前投影 / 模型视图矩阵，供本次绘制里的所有投影复用。 */
	private static void captureMatrices() {
		// LWJGL2 的 glGetFloat(pname, FloatBuffer) 写入数据但不推进 position，所以不能 flip()。
		PROJ_BUF.clear();
		MV_BUF.clear();
		GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJ_BUF);
		GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MV_BUF);
		cachedProj = new float[16];
		cachedMv = new float[16];
		PROJ_BUF.get(cachedProj);
		MV_BUF.get(cachedMv);
	}

	/** 用 {@link #captureMatrices()} 取到的矩阵做投影，不再访问 GL。 */
	private static float[] projectCached(float lx, float ly) {
		if (cachedProj == null || cachedMv == null) return null;
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.getFramebuffer() == null) return null;
		int dw = mc.displayWidth, dh = mc.displayHeight;
		if (dw <= 0 || dh <= 0) return null;
		float[] p = cachedProj, m = cachedMv;
		float ex = m[0] * lx + m[4] * ly + m[12];
		float ey = m[1] * lx + m[5] * ly + m[13];
		float ez = m[2] * lx + m[6] * ly + m[14];
		float ew = m[3] * lx + m[7] * ly + m[15];
		float cx = p[0] * ex + p[4] * ey + p[8] * ez + p[12] * ew;
		float cy = p[1] * ex + p[5] * ey + p[9] * ez + p[13] * ew;
		float cw = p[3] * ex + p[7] * ey + p[11] * ez + p[15] * ew;
		if (cw <= 0.001F) return null;
		return new float[] { (cx / cw * 0.5F + 0.5F) * dw, (0.5F - cy / cw * 0.5F) * dh };
	}

	/** 屏幕像素坐标 → 世界模糊纹理的 UV（v 轴翻转，因为 GL 纹理原点在左下）。 */
	public static float u(float screenX) {
		Minecraft mc = Minecraft.getMinecraft();
		int dw = mc.displayWidth < 1 ? 1 : mc.displayWidth;
		return screenX / (float) dw;
	}

	public static float v(float screenY) {
		Minecraft mc = Minecraft.getMinecraft();
		int dh = mc.displayHeight < 1 ? 1 : mc.displayHeight;
		return 1F - screenY / (float) dh;
	}

	/** -Dsoar.blurdebug=true 时打印当前 GL 投影/模型视图矩阵（在指定绘制阶段调用）。 */
	public static void debugSnapshot(String tag) {
		if (!DEBUG) return;
		PROJ_BUF.clear();
		MV_BUF.clear();
		GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJ_BUF);
		GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MV_BUF);
		float[] p = new float[16];
		float[] m = new float[16];
		PROJ_BUF.get(p);
		MV_BUF.get(m);
		System.out.println("[soar] blur mat " + tag + " proj=" + p[0] + "," + p[5] + "," + p[10] + "," + p[14]
				+ " mv=" + m[0] + "," + m[5] + "," + m[10] + "," + m[12] + "," + m[13] + "," + m[14] + "," + m[15]);
	}

	private static float getScaleFactor() {
		Minecraft mc = Minecraft.getMinecraft();
		int w = mc.displayWidth, h = mc.displayHeight, gs = mc.gameSettings.guiScale;
		if (cachedDispW != w || cachedDispH != h || cachedGuiScale != gs) {
			cachedScaleFactor = new ScaledResolution(mc).getScaleFactor();
			cachedDispW = w; cachedDispH = h; cachedGuiScale = gs;
		}
		return cachedScaleFactor;
	}

}