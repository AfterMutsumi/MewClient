package me.eldodebug.soar.utils.render.blur;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/** HUD 原版主题的背景模糊：记录上一帧各 HUD 背景矩形，下一帧绘制 HUD 前统一批量模糊。 */
public final class HudBackdropBlur {

	private static final List<float[]> pending = new ArrayList<float[]>();
	private static float[][] queued = new float[0][];
	private static final float RADIUS = 14.0F;
	// HUD 磨砂背景不需要跟着 1000 FPS 每帧重算：约 30 Hz 刷新缓存纹理，其余帧只贴图
	private static final long REFRESH_INTERVAL_NANOS = 33000000L;
	private static final float[][] NO_REGIONS = new float[0][];
	private static long lastRefreshNanos;
	private static int cachedDispW = -1, cachedDispH = -1, cachedGuiScale = -1;
	private static float cachedScaleFactor = 1F;

	private HudBackdropBlur() {}

	/** 在 NanoVG 逻辑坐标系下记录一个 HUD 圆角背景（由 HUDMod.drawBackground 调用）。 */
	public static void request(float gx, float gy, float gw, float gh, float gRadius) {
		if (gw <= 0.5F || gh <= 0.5F) return;
		// 离屏动画（TargetInfo 跟随面板等）里的 drawBackground 只是绘制到离屏缓冲，
		// 不能把固定 HUD 坐标登记成下一帧的主屏模糊矩形，否则会凭空多出一块矩形模糊。
		if (me.eldodebug.soar.utils.buffer.ScreenAnimation.isOffscreenRendering()) return;
		float sf = getScaleFactor();
		float x = gx * sf, y = gy * sf, w = gw * sf, h = gh * sf;
		float corner = Math.max(0F, Math.min(gRadius * sf, Math.min(w, h) * 0.5F));
		// 轻微羽化边缘，避免头像/图标背景出现硬切；压暗很轻，主要靠模糊提升对比。
		pending.add(new float[] { x, y, w, h, corner, 3.0F, 0.10F });
	}

	/** 在 EventRender2D 触发前调用：消费上一帧记录的矩形；区域没变且未到刷新时间时只贴缓存的磨砂纹理。 */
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
			lastRefreshNanos = 0L;
			KawaseBlur.invalidateHudRegions();
			return;
		}
		long now = System.nanoTime();
		boolean refresh = queued.length != next.length || now - lastRefreshNanos >= REFRESH_INTERVAL_NANOS || lastRefreshNanos == 0L;
		if (!refresh) {
			refresh = regionsMoved(queued, next);
		}
		if (refresh) {
			queued = next;
			lastRefreshNanos = now;
			// 刷新缓存并立刻合成当前帧
			KawaseBlur.renderRegionsBatch(RADIUS, queued);
		} else {
			KawaseBlur.compositeHudRegions();
		}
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

	private static boolean regionsMoved(float[][] oldRegions, float[][] newRegions) {
		for (int i = 0; i < oldRegions.length; i++) {
			float[] a = oldRegions[i];
			float[] b = newRegions[i];
			if (a == null || b == null || a.length < 4 || b.length < 4) continue;
			// 只有位置/大小明显变化（切换布局、拖动 HUD）才立刻刷新，微小动画等下一个 30Hz 刷新点
			if (Math.abs(a[0] - b[0]) > 8F || Math.abs(a[1] - b[1]) > 8F || Math.abs(a[2] - b[2]) > 8F || Math.abs(a[3] - b[3]) > 8F) {
				return true;
			}
		}
		return false;
	}
}
