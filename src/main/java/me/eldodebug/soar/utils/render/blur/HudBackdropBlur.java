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

	private HudBackdropBlur() {}

	/** 在 NanoVG 逻辑坐标系下记录一个 HUD 圆角背景（由 HUDMod.drawBackground 调用）。 */
	public static void request(float gx, float gy, float gw, float gh, float gRadius) {
		if (gw <= 0.5F || gh <= 0.5F) return;
		// 离屏动画（TargetInfo 跟随面板等）里的 drawBackground 只是绘制到离屏缓冲，
		// 不能把固定 HUD 坐标登记成下一帧的主屏模糊矩形，否则会凭空多出一块矩形模糊。
		if (me.eldodebug.soar.utils.buffer.ScreenAnimation.isOffscreenRendering()) return;
		ScaledResolution sr = new ScaledResolution(Minecraft.getMinecraft());
		float sf = sr.getScaleFactor();
		float x = gx * sf, y = gy * sf, w = gw * sf, h = gh * sf;
		float corner = Math.max(0F, Math.min(gRadius * sf, Math.min(w, h) * 0.5F));
		// 轻微羽化边缘，避免头像/图标背景出现硬切；压暗很轻，主要靠模糊提升对比。
		pending.add(new float[] { x, y, w, h, corner, 3.0F, 0.10F });
	}

	/** 在 EventRender2D 触发前调用：消费上一帧记录的矩形并一次性批量模糊。 */
	public static void prepare() {
		if (pending.isEmpty()) { queued = new float[0][]; return; }
		float[][] next = pending.toArray(new float[pending.size()][]);
		pending.clear();
		queued = next;
		KawaseBlur.renderRegionsBatch(RADIUS, queued);
	}
}
