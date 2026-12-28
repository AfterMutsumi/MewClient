package me.eldodebug.soar.integration.dango;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.logger.SoarLogger;
import me.eldodebug.soar.management.event.EventTarget;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.event.impl.EventRender3D;
import me.eldodebug.soar.utils.render.blur.KawaseBlur;
import me.eldodebug.soar.management.event.impl.EventTick;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * DangoMusic（原 Forge 1.8.9 模组）与 Soar 客户端之间的桥。
 *
 * <p>DangoMusic 原本靠 {@code me.sorihiko.dango.forge.DangoMusicMod} 与
 * {@code me.sorihiko.dango.forge.ForgeBridge} 挂在 Forge 的
 * {@code MinecraftForge.EVENT_BUS} / {@code FMLCommonHandler.bus()} 上。Soar 里没有
 * Forge，那两个类没有进包，改由这里转发同样三个时机：</p>
 *
 * <ul>
 *   <li>初始化：{@code LegacyDango.start()}，等价于 FMLInitializationEvent 那一次</li>
 *   <li>每 tick：先 {@code LegacyGl.init()}（幂等，首次真正链接 shader / 载字体），
 *       再 {@code DangoMusic.callEvent(TickEvent.INSTANCE)}，对应 ForgeBridge.onClientTick
 *       的 phase == START 分支</li>
 *   <li>世界渲染末尾：{@code DangoMusic.callEvent(new WorldRenderEndEvent(partialTicks))}，
 *       对应 ForgeBridge.onRenderWorldLast</li>
 * </ul>
 *
 * <p>全部走反射。合进来的 dango class 是「MCP 类名 + SRG 成员名」，而 Soar 源码按 MCP
 * 成员名编译，直接 import 会让构建链必须多挂一份只给 javac 看的 dango jar。反射把这份
 * 依赖推迟到运行期：类不在时只打一条日志，客户端照常启动。</p>
 */
public class DangoBridge implements me.eldodebug.soar.management.mods.HudLayerProvider {

	/** 驾驶舱歌词的绘制层级：默认高于玩家 HUD，可在 HUD 编辑界面上下调整并随 Profile 保存。 */
	private static int cockpitLyricsLayer = 50;

	public static int getCockpitLyricsLayer() {
		return cockpitLyricsLayer;
	}

	public static void setCockpitLyricsLayer(int layer) {
		cockpitLyricsLayer = layer;
		try {
			Soar.getInstance().getEventManager().invalidateDispatchCache();
		} catch (Throwable ignored) {}
	}

	@Override
	public int getHudLayer() {
		return cockpitLyricsLayer;
	}

	@Override
	public void setHudLayer(int layer) {
		cockpitLyricsLayer = layer;
	}

    private static boolean initialized;

    private static boolean available;

    private static boolean tickFailureLogged;

    private static boolean renderFailureLogged;

    /**
     * 诊断开关。生产环境默认静默：只有加 {@code -Dsoar.dango.diag=true} 启动才会打印
     * 事件转发计数、模块 enabled 状态、HUD 弹簧尺寸与帧缓冲顶部取样。
     *
     * <p>保留这段代码的价值在于：以后 HUD 又不见了，不用重新编译就能定位是「没转发」
     * 「模块没启用」还是「画了但被盖住」这三种完全不同的原因。</p>
     */
    private static final boolean DIAG = Boolean.getBoolean("soar.dango.diag");

    /** 诊断计数：证明 Soar 的事件真的每帧/每 tick 转发到了 Dango 侧。 */
    private static int tickCount;

    private static int renderCount;

    private static int renderLogged;

    private static boolean moduleDumped;

    private static Method dangoCallEvent;

    private static Object tickEventInstance;

    private static Object worldRenderEndInstance;
    private static Object hudRenderEventInstance;
    private static Object danceInstance;
    private static Method dancePose;
    private static EntityLivingBase dancingEntity;
    private static float danceSpin;
    private static boolean hudFailureLogged;
    private static Object cockpitModule;
    private static Object cockpitValueObj;
    private static Object cockpitSideValueObj;
    private static Object cockpitTranslationValueObj;
    private static Method cockpitGetMethod;
    private static Method cockpitSideGetMethod;
    private static Method cockpitTranslationGetMethod;
    private static Method cockpitEnabledGetMethod;
    private static Field cockpitSideShownField;
    private static Field cockpitSideObjectField;
    private static Field sideLyricsLastField;
    private static boolean cockpitBound;
    private static boolean cockpitBackdropFailed;
    private static float[] cockpitRowDim;
    private static java.nio.ByteBuffer cockpitSampleBuf;
    private static boolean danceFailureLogged;

    private static Object legacyGlInstance;

    private static Method legacyGlInit;

    private static Object legacyPlatformInstance;

    private static Method legacyPlatformOpenMusicScreen;

    private static Method legacyDangoStart;

    private static Class<?> legacyMusicScreenClass;

    /** 由 {@code Soar.start()} 调用 —— 那时 GL 上下文已经随 startGame 建立好了。 */
    public static void init() {

        if (initialized) {
            return;
        }

        initialized = true;

        try {
            resolve();
        } catch (Throwable t) {
            available = false;
            SoarLogger.error("[dango] DangoMusic 类解析失败，音乐播放器不可用: " + t);
            return;
        }

        try {
            legacyDangoStart.invoke(null);
            SoarLogger.info("[dango] DangoMusic started");
        } catch (Throwable t) {
            available = false;
            Throwable cause = unwrapReflection(t);
            SoarLogger.error("[dango] DangoMusic start 失败: " + cause);
            java.io.StringWriter sw = new java.io.StringWriter();
            cause.printStackTrace(new java.io.PrintWriter(sw));
            SoarLogger.error("[dango] start stack:\n" + sw.toString());
            return;
        }

        available = true;

        // 保持 DangoMusic 原生主题与外观（不再把 Soar 色板注入 Dango）。

        try {
            Soar.getInstance().getEventManager().register(new DangoBridge());
            SoarLogger.info("[dango] DangoMusic 事件桥已注册");
        } catch (Throwable t) {
            SoarLogger.error("[dango] DangoMusic 事件桥注册失败: " + t);
        }
    }

    public static boolean isAvailable() {
        return available;
    }

    /** 打开 DangoMusic 自己的音乐界面（自绘 Skia 风格界面），关掉后回到游戏。 */
    public static void openScreen() {
        openScreen(null);
    }

    /**
     * 打开 DangoMusic 音乐界面，{@code parent} 作为它的父界面 —— 界面里的返回按钮会回到
     * {@code parent}，而不是直接掉回游戏。{@code parent} 为 null 时与原 Forge 行为一致。
     */
    public static void openScreen(Object parent) {

        if (!available) {
            SoarLogger.info("[dango] openScreen skipped: bridge not available");
            return;
        }

        if (parent == null) {
            try {
                legacyPlatformOpenMusicScreen.invoke(legacyPlatformInstance);
                SoarLogger.info("[dango] opened music screen");
            } catch (Throwable t) {
                SoarLogger.error("[dango] openScreen 失败: " + t);
            }
            return;
        }

        try {
            if (legacyMusicScreenClass == null) {
                try { legacyMusicScreenClass = Class.forName("me.sorihiko.dango.legacy.LegacyMusicScreen", false, DangoBridge.class.getClassLoader()); } catch (Throwable ignored) { legacyMusicScreenClass = null; }
            }
            if (legacyMusicScreenClass == null) {
                legacyPlatformOpenMusicScreen.invoke(legacyPlatformInstance);
                SoarLogger.info("[dango] opened music screen (no screen class, fallback)");
                return;
            }
            // LegacyMusicScreen(GuiScreen parent) —— 参数类型是 notch 的 GuiScreen，
            // 编译期拿不到那个名字，所以按「能被当前界面实例赋值」这个条件挑构造函数。
            Constructor<?> ctor = null;
            for (Constructor<?> candidate : legacyMusicScreenClass.getConstructors()) {
                Class<?>[] params = candidate.getParameterTypes();
                if (params.length == 1 && params[0].isAssignableFrom(parent.getClass())) {
                    ctor = candidate;
                    break;
                }
            }

            if (ctor == null) {
                legacyPlatformOpenMusicScreen.invoke(legacyPlatformInstance);
                SoarLogger.info("[dango] opened music screen (no parent ctor, fallback)");
                return;
            }

            Object screen = ctor.newInstance(parent);
            Minecraft.getMinecraft().displayGuiScreen((GuiScreen) screen);
            SoarLogger.info("[dango] opened music screen with parent " + parent.getClass().getSimpleName());
        } catch (Throwable t) {
            SoarLogger.error("[dango] openScreen(parent) 失败: " + t);
        }
    }

    /**
     * 每 tick 转发。ForgeBridge 只在 {@code TickEvent.ClientTickEvent.phase == START}
     * 时发一次；Soar 的 {@code EventTick} 出自 {@code MixinMinecraft} 的 runTick 注入点，
     * 一侧一次，频率等价。
     */
    @EventTarget
    public void onTick(EventTick event) {

        if (!available) {
            return;
        }

        try {
            // LegacyGl.init() 里 glReady 是纯 static 标记，第一次置 true 后永不重试 ——
            // 所以必须等到 GL 就绪之后再进来，失败了也不会把状态永久锁死在这里。
            legacyGlInit.invoke(legacyGlInstance);
            dangoCallEvent.invoke(null, tickEventInstance);

            if (DIAG) {
                tickCount++;
                if (tickCount == 1) {
                    SoarLogger.info("[dango] diag tick forwarded (first)");
                }
                if (tickCount == 3 && !moduleDumped) {
                    moduleDumped = true;
                    dumpModules();
                }
            }
        } catch (Throwable t) {
            if (!tickFailureLogged) {
                tickFailureLogged = true;
                Throwable cause = unwrapReflection(t);
                SoarLogger.error("[dango] tick 转发失败: " + cause);
                java.io.StringWriter sw = new java.io.StringWriter();
                cause.printStackTrace(new java.io.PrintWriter(sw));
                SoarLogger.error("[dango] tick stack:\n" + sw.toString());
            }
        }
    }

    /** HUD 覆盖层渲染：Dango 的驾驶舱歌词、歌曲卡片等在这里绘制。 */
    @EventTarget
    public void onRender2D(EventRender2D event) {
        if (!available) {
            return;
        }
        try {
            // Dango 用 raw GL 直接画歌词，先提交前面排队的 Soar NanoVG HUD，避免层级颠倒
            Soar.getInstance().getNanoVGManager().flushBatch();
            legacyGlInit.invoke(legacyGlInstance);
            // 驾驶舱遮罩改为由侧栏 Dango SideLyrics.draw() 在算出最终 LayoutBounds 后回调触发，保证每一帧与歌词同一套惯性坐标。
            dangoCallEvent.invoke(null, hudRenderEventInstance);
        } catch (Throwable t) {
            if (!hudFailureLogged) {
                hudFailureLogged = true;
                SoarLogger.error("[dango] HUD 渲染转发失败: " + unwrapReflection(t));
            }
        } finally {
            // Dango LegacyGfx 使用 raw GL11.glColor4f/glUseProgram，不同步 GlStateManager 缓存；
            // 在 Dango HUD 边界强制恢复颜色/纹理/混合状态，避免污染后续 HUD 与聊天/计分板。
            try {
                org.lwjgl.opengl.GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                net.minecraft.client.renderer.GlStateManager.resetColor();
                net.minecraft.client.renderer.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                net.minecraft.client.renderer.GlStateManager.disableLighting();
                net.minecraft.client.renderer.GlStateManager.enableTexture2D();
                net.minecraft.client.renderer.GlStateManager.enableBlend();
                net.minecraft.client.renderer.GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            } catch (Throwable ignored) {}
        }
    }

    private static Object cockpitPendingSettings;
    public static void setCockpitSettings(Object settings) { cockpitPendingSettings = settings; }
    private static Field cockpitCentersField;
    private static Field cockpitScrollField;
    private static Field cockpitAppearField;
    private static Method cockpitCenterAtMethod;
    private static Method cockpitWrapMethod;
    private static Method cockpitLayoutRowsMethod;
    private static final HashMap<Integer, Float> cockpitRowWidths = new HashMap<Integer, Float>();
    private static String cockpitRowSongKey;
    private static final float[] cockpitRowRects = new float[32];
    private static final float[] cockpitRowFades = new float[16];
    private static long cockpitLastNanos;
    private static Object cockpitTextCanvas;
    private static Method cockpitSmoothWidthMethod;
    private static boolean cockpitTextMeasureBound;
    private static boolean cockpitMaskFailureLogged;
    private static long cockpitMetricsNanos;
    private static boolean cockpitMetricsInit;
    private static float cockpitBackdropLum = 0.25F;
    private static float cockpitBackdropChroma = 0.15F;

    /** 绑定 LyricsModule.side(SideLyrics) 与 SideLyrics.last(Frame)，并尝试绑定 Dango 自身文字宽度测量。 */
    private static boolean bindCockpitLayout() {
        if (cockpitBound) return cockpitModule != null;
        cockpitBound = true;
        try {
            Object module = moduleInstance("me.sorihiko.dango.module.impls.music.LyricsModule");
            if (module == null) return false;
            Class<?> cls = module.getClass();
            Field sideField = cls.getDeclaredField("side");
            sideField.setAccessible(true);
            cockpitSideObjectField = sideField;
            Object sideObj = sideField.get(module);
            Field lastField = sideObj.getClass().getDeclaredField("last");
            lastField.setAccessible(true);
            sideLyricsLastField = lastField;
            Class<?> sideCls = sideObj.getClass();
            cockpitCentersField = sideCls.getDeclaredField("centers");
            cockpitCentersField.setAccessible(true);
            cockpitScrollField = sideCls.getDeclaredField("scroll");
            cockpitScrollField.setAccessible(true);
            cockpitAppearField = sideCls.getDeclaredField("appear");
            cockpitAppearField.setAccessible(true);
            cockpitCenterAtMethod = sideCls.getDeclaredMethod("centerAt", float[].class, float.class);
            cockpitCenterAtMethod.setAccessible(true);
            cockpitWrapMethod = sideCls.getDeclaredMethod("wrap", String.class, float.class, float.class, int.class);
            cockpitWrapMethod.setAccessible(true);
            ClassLoader layoutLoader = DangoBridge.class.getClassLoader();
            Class<?> frameCls = Class.forName("me.sorihiko.dango.module.impls.music.SideLyrics$Frame", true, layoutLoader);
            Class<?> settingsCls = Class.forName("me.sorihiko.dango.module.impls.music.SideLyrics$Settings", true, layoutLoader);
            cockpitLayoutRowsMethod = sideCls.getDeclaredMethod("layoutRows", frameCls, settingsCls, float.class, float.class);
            cockpitLayoutRowsMethod.setAccessible(true);
            cockpitModule = module;
            try {
                ClassLoader loader = DangoBridge.class.getClassLoader();
                Class<?> dc = Class.forName("me.sorihiko.dango.DangoClient", true, loader);
                Object client = dc.getField("INSTANCE").get(null);
                Object gfx = dc.getMethod("getGfx").invoke(client);
                Object tc = gfx.getClass().getMethod("getText").invoke(gfx);
                if (tc != null) {
                    Method sw = tc.getClass().getMethod("smoothWidth", String.class, float.class, int.class);
                    cockpitTextCanvas = tc;
                    cockpitSmoothWidthMethod = sw;
                }
            } catch (Throwable ignored) { cockpitTextCanvas = null; cockpitSmoothWidthMethod = null; }
            cockpitTextMeasureBound = true;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Dango SideLyrics.draw() 在 updateSway()/layoutRows() 之后回调：
     * 使用 Dango 真实行中心/滚动/全局 appear 和逐行实时字号（15 + 6*activeWeight）构造一条单连续轮廓。
     */
    public static void onCockpitLayout(float bx, float by, float bw, float bh, float rowH, float scale, boolean alignRight) {
        // CSS: cockpit mask disabled — adaptive lyrics now live in the GlassText shader.
        if (true) return;
        if (!available || cockpitMaskFailureLogged || bw <= 0.0F || bh <= 0.0F || rowH <= 0.0F || scale <= 0.0F) return;
        try {
            if (!bindCockpitLayout()) return;
            long now = System.nanoTime();
            float dt = cockpitLastNanos == 0L ? 0.016F : (now - cockpitLastNanos) / 1.0E9F;
            cockpitLastNanos = now;
            dt = Math.max(0.001F, Math.min(0.10F, dt));
            Object sideObj = cockpitSideObjectField.get(cockpitModule);
            Object frame = sideLyricsLastField.get(sideObj);
            if (frame == null) return;
            float appear = cockpitAppearField.getFloat(sideObj);
            if (appear <= 0.001F) return;
            Object settings = cockpitPendingSettings;
            if (settings == null) return;
            boolean showTranslation = true;
            try { showTranslation = ((Boolean) settings.getClass().getMethod("getTranslation").invoke(settings)).booleanValue(); } catch (Throwable ignored) {}
            java.util.List<?> lines = (java.util.List<?>) frame.getClass().getMethod("getLines").invoke(frame);
            if (lines == null || lines.isEmpty()) return;
            float[] centers = (float[]) cockpitLayoutRowsMethod.invoke(sideObj, frame, settings, bw, rowH);
            if (centers == null || centers.length <= 1) return;
            float scroll = cockpitScrollField.getFloat(sideObj);
            float currentCenter = ((Number) cockpitCenterAtMethod.invoke(sideObj, centers, scroll)).floatValue();
            String songKey = (String) frame.getClass().getMethod("getKey").invoke(frame);
            if (songKey != null && !songKey.equals(cockpitRowSongKey)) { cockpitRowSongKey = songKey; cockpitRowWidths.clear(); }
            for (int i = 0; i < 32; i++) cockpitRowRects[i] = 0.0F;
            for (int i = 0; i < 16; i++) cockpitRowFades[i] = 0.0F;
            float centerY = by + bh * 0.5F;
            float growAlpha = 1.0F - (float) Math.exp(-dt / 0.10F);
            float shrinkAlpha = 1.0F - (float) Math.exp(-dt / 0.24F);
            int count = 0;
            float topBound = 0.0F, bottomBound = 0.0F;
            for (int li = 0; li < lines.size() && count < 8; li++) {
                int centerIndex = li + 1;
                if (centerIndex >= centers.length) break;
                float rowOffset = centers[centerIndex] - currentCenter;
                float rowDist = Math.abs(rowOffset) / rowH;
                float visRaw = Math.max(0.0F, Math.min(1.0F, (3.85F - rowDist) / 1.6F));
                float rowVisibility = visRaw * visRaw * (3.0F - 2.0F * visRaw);
                // 垂直线性距离：当前行最实，上下越远越透明（连续插值后由 shader 按 y 平滑渐变）
                float activeDist = Math.abs(centerIndex - scroll);
                float fadeRaw = Math.max(0.0F, Math.min(1.0F, 1.0F - activeDist / 3.35F));
                float fadeEnvelope = fadeRaw * fadeRaw * (3.0F - 2.0F * fadeRaw);
                rowVisibility = rowVisibility * fadeEnvelope;
                if (rowVisibility <= 0.012F) continue;
                Object line = lines.get(li);
                String text = (String) line.getClass().getMethod("getText").invoke(line);
                String tr = "";
                try { Object tv = line.getClass().getMethod("getTranslation").invoke(line); if (tv instanceof String) tr = (String) tv; } catch (Throwable ignored) {}
                // Dango drawRows: 当前行放大权重 = clamp(1 - |行号 - scroll|), 实际字号 = 15 + 6*权重；换行始终按 21 号计算。
                float activeWeight = Math.max(0.0F, Math.min(1.0F, 1.0F - Math.abs(centerIndex - scroll)));
                float rowSize = 15.0F + 6.0F * activeWeight;
                // 只用 Dango 实际换行结果在当前实时字号下的最宽渲染行宽，不再用未换行整句长度或对数扩展。
                float contentW = measureWrappedWidth(text, bw, 21.0F, rowSize, 3);
                if (showTranslation && tr != null && !tr.trim().isEmpty()) {
                    contentW = Math.max(contentW, measureWrappedWidth(tr, bw, 11.0F, 11.0F, 2));
                }
                float padX = 12.0F;
                float targetW = Math.max(56.0F, Math.min(bw + padX * 2.0F, contentW + padX * 2.0F));
                Float previous = cockpitRowWidths.get(li);
                float rowWidth;
                if (previous == null) rowWidth = targetW;
                else { float alpha = targetW > previous ? growAlpha : shrinkAlpha; rowWidth = previous + (targetW - previous) * alpha; }
                cockpitRowWidths.put(li, rowWidth);
                float rowY = centerY + rowOffset;
                float prevCenterY = centerY + (centers[li] - currentCenter);
                float prevGap = Math.max(1.0F, rowY - prevCenterY);
                float nextCenterY = (li + 2 < centers.length) ? centerY + (centers[li + 2] - currentCenter) : rowY + rowH;
                float nextGap = Math.max(1.0F, nextCenterY - rowY);
                // 每行一个实际宽度的圆角矩形；上下各延伸一个圆角半径，使邻行自然重叠，再由 shader 做 SDF Smooth Union。
                float cornerLogical = 19.0F;
                float overlapV = 5.0F;
                float rectTop = rowY - prevGap * 0.5F - overlapV;
                float rectBottom = rowY + nextGap * 0.5F + overlapV;
                float rectX = alignRight ? (bx + bw + padX - rowWidth) : (bx - padX);
                float rectY = rectTop;
                float rectH = rectBottom - rectTop;
                cockpitRowRects[count * 4] = rectX * scale;
                cockpitRowRects[count * 4 + 1] = rectY * scale;
                cockpitRowRects[count * 4 + 2] = rowWidth * scale;
                cockpitRowRects[count * 4 + 3] = rectH * scale;
                cockpitRowFades[count * 2] = rowY * scale;
                cockpitRowFades[count * 2 + 1] = rowVisibility;
                count++;
            }
            if (count == 0) return;
            float lastRowCenterFade = cockpitRowFades[(count - 1) * 2];
            float lastRowVisFade = cockpitRowFades[(count - 1) * 2 + 1];
            for (int i = count; i < 8; i++) { cockpitRowFades[i * 2] = lastRowCenterFade; cockpitRowFades[i * 2 + 1] = lastRowVisFade; }
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                float rx0 = cockpitRowRects[i * 4], ry0 = cockpitRowRects[i * 4 + 1];
                float rw0 = cockpitRowRects[i * 4 + 2], rh0 = cockpitRowRects[i * 4 + 3];
                minX = Math.min(minX, rx0); minY = Math.min(minY, ry0);
                maxX = Math.max(maxX, rx0 + rw0); maxY = Math.max(maxY, ry0 + rh0);
            }
            float regionX = minX;
            float regionY = minY;
            float regionW = Math.max(8.0F, maxX - minX);
            float regionH = Math.max(8.0F, maxY - minY);
            float maskAlpha = Math.max(0.0F, Math.min(1.0F, appear));
            float temporalAlpha = 1.0F - (float) Math.exp(-dt / 0.12F);
            // 行内平台 + 行间圆滑过渡；统一 SDF 遮罩状态由 Dango appear 整体淡出。
            // 自适应歌词：采样文字背后的真实画面亮度/饱和度，驱动实心字的对比度与柔光强度；不再铺亚克力模糊底。
            long metricNow = System.nanoTime();
            if(!cockpitMetricsInit || metricNow - cockpitMetricsNanos > 120000000L) {
                float[] metrics = new float[2];
                sampleBackdropMetrics(Minecraft.getMinecraft(), Math.round(regionX), Math.round(regionY), Math.round(regionW), Math.round(regionH), metrics);
                cockpitBackdropLum = metrics[0];
                cockpitBackdropChroma = metrics[1];
                cockpitMetricsNanos = metricNow;
                cockpitMetricsInit = true;
            }
            DangoCockpitGlow.update(cockpitBackdropLum, cockpitBackdropChroma, dt);
        } catch (Throwable t) {
            cockpitMaskFailureLogged = true;
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            SoarLogger.warn("[dango] 驾驶舱单轮廓遮罩失败（将不再重试）:\n" + sw.toString());
        }
    }

    private static float measureWrappedWidth(String text, float maxWidth, float wrapSize, float drawSize, int maxLines) {
        if (text == null || text.isEmpty()) return 0.0F;
        float best = 0.0F;
        boolean measured = false;
        try {
            if (cockpitWrapMethod != null) {
                Object wrapped = cockpitWrapMethod.invoke(cockpitSideObjectField.get(cockpitModule), text, maxWidth, wrapSize, maxLines);
                if (wrapped instanceof java.util.List) {
                    for (Object part : (java.util.List<?>) wrapped) {
                        if (part instanceof String) best = Math.max(best, measureLyricWidth((String) part, drawSize));
                    }
                    measured = true;
                }
            }
        } catch (Throwable ignored) {}
        if (!measured) best = Math.min(maxWidth, measureLyricWidth(text, drawSize));
        return best;
    }

    private static float measureWrappedWidth(String text, float maxWidth, float size, int maxLines) {
        if (text == null || text.isEmpty()) return 0.0F;
        float best = 0.0F;
        boolean measured = false;
        try {
            if (cockpitWrapMethod != null) {
                Object wrapped = cockpitWrapMethod.invoke(cockpitSideObjectField.get(cockpitModule), text, maxWidth, size, maxLines);
                if (wrapped instanceof java.util.List) {
                    for (Object part : (java.util.List<?>) wrapped) {
                        if (part instanceof String) best = Math.max(best, measureLyricWidth((String) part, size));
                    }
                    measured = true;
                }
            }
        } catch (Throwable ignored) {}
        if (!measured) best = Math.min(maxWidth, measureLyricWidth(text, size));
        return best;
    }

    private static float measureLyricWidth(String text, float size) {
        if (text == null || text.isEmpty()) return 0.0F;
        try {
            if (cockpitSmoothWidthMethod != null && cockpitTextCanvas != null) {
                Object result = cockpitSmoothWidthMethod.invoke(cockpitTextCanvas, text, size, 1);
                if (result instanceof Number) {
                    float w = ((Number) result).floatValue();
                    if (w > 0.0F) return w;
                }
            }
        } catch (Throwable ignored) { cockpitSmoothWidthMethod = null; }
        // 后备估算：Dango 文本画布不可用时按字符宽度估算（中文字符≈字号，拉丁≈0.55倍字号）。
        float sum = 0.0F;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)) sum += size * 0.32F;
            else if (cp >= 0x2E80) sum += size;
            else if (Character.isUpperCase(cp)) sum += size * 0.68F;
            else sum += size * 0.55F;
        }
        return sum;
    }

    /** 采样整个歌词区域背后的平均亮度(0~1)与平均色度(0~1)，用于统一决定压暗与模糊强度。 */
    private static void sampleBackdropMetrics(Minecraft mc, int rx, int ry, int rw, int rh, float[] out) {
        try {
            int dw = mc.displayWidth, dh = mc.displayHeight;
            int x = Math.max(0, rx), y = Math.max(0, ry);
            int w = Math.min(rw, dw - x), h = Math.min(rh, dh - y);
            if (w <= 0 || h <= 0) { out[0] = 0.4F; out[1] = 0.2F; return; }
            int bytes = w * h * 4;
            if (cockpitSampleBuf == null || cockpitSampleBuf.capacity() < bytes) cockpitSampleBuf = BufferUtils.createByteBuffer(bytes);
            cockpitSampleBuf.clear();
            mc.getFramebuffer().bindFramebuffer(true);
            GL11.glReadPixels(x, dh - (y + h), w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, cockpitSampleBuf);
            float sumLum = 0.0F, sumChroma = 0.0F; int count = 0;
            int stepX = Math.max(1, w / 12), stepY = Math.max(1, h / 12);
            for (int yy = 0; yy < h; yy += stepY) {
                for (int xx = 0; xx < w; xx += stepX) {
                    int idx = (yy * w + xx) * 4;
                    if (idx + 2 >= cockpitSampleBuf.limit()) continue;
                    float r = (cockpitSampleBuf.get(idx) & 255) / 255.0F;
                    float g = (cockpitSampleBuf.get(idx + 1) & 255) / 255.0F;
                    float b = (cockpitSampleBuf.get(idx + 2) & 255) / 255.0F;
                    sumLum += 0.2126F * r + 0.7152F * g + 0.0722F * b;
                    float max = Math.max(r, Math.max(g, b));
                    float min = Math.min(r, Math.min(g, b));
                    sumChroma += max - min;
                    count++;
                }
            }
            if (count > 0) { out[0] = sumLum / count; out[1] = sumChroma / count; } else { out[0] = 0.4F; out[1] = 0.2F; }
        } catch (Throwable t) { out[0] = 0.4F; out[1] = 0.2F; }
    }

    /**
     * 跳舞：在 RendererLivingEntity.doRender 前应用 Dango Dance.pose() 的旋转与伸缩矩阵，
     * 等价于 ForgeBridge.onRenderLivingPre。
     */
    public static void applyDance(Object rawEntity, double x, double y, double z) {
        if (!available || dancePose == null || !(rawEntity instanceof EntityLivingBase)) {
            return;
        }
        try {
            Object poseObj = dancePose.invoke(danceInstance);
            if (!(poseObj instanceof float[])) {
                return;
            }
            float[] pose = (float[]) poseObj;
            if (pose.length < 2 || Float.isNaN(pose[0]) || Float.isNaN(pose[1]) || pose[1] <= 0.0F) {
                return;
            }
            EntityLivingBase entity = (EntityLivingBase) rawEntity;
            danceSpin = pose[0];
            entity.renderYawOffset += danceSpin;
            entity.prevRenderYawOffset += danceSpin;
            entity.rotationYawHead += danceSpin;
            entity.prevRotationYawHead += danceSpin;
            float stretch = pose[1];
            float lateral = 1.0F / (float) Math.sqrt((double) stretch);
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            GlStateManager.scale(lateral, stretch, lateral);
            GlStateManager.translate(-x, -y, -z);
            dancingEntity = entity;
        } catch (Throwable t) {
            if (!danceFailureLogged) {
                danceFailureLogged = true;
                SoarLogger.warn("[dango] 跳舞姿态应用失败: " + unwrapReflection(t));
            }
        }
    }

    /** 对应 ForgeBridge.onRenderLivingPost：还原旋转并弹出矩阵。 */
    public static void postDance(Object rawEntity) {
        if (dancingEntity == null || !(rawEntity instanceof EntityLivingBase) || dancingEntity != rawEntity) {
            return;
        }
        EntityLivingBase entity = dancingEntity;
        dancingEntity = null;
        entity.renderYawOffset -= danceSpin;
        entity.prevRenderYawOffset -= danceSpin;
        entity.rotationYawHead -= danceSpin;
        entity.prevRotationYawHead -= danceSpin;
        GlStateManager.popMatrix();
    }

    /**
     * 世界渲染末尾转发。{@code EventRender3D} 出自
     * {@code MixinEntityRenderer#renderWorldPass} 对 {@code renderHand} 字段的注入
     * （shift = BEFORE），此时投影还是 3D 那套、MODELVIEW 已位移到相机位置，与 Forge
     * {@code RenderWorldLastEvent} 语义一致 —— Dango 的浮动歌词正需要这个时机。
     */
    @EventTarget
    public void onRender3D(EventRender3D event) {

        if (!available) {
            return;
        }

        try {
            int bindingBefore = -1;
            if (DIAG) {
                try {
                    bindingBefore = GL11.glGetInteger(36006);
                } catch (Throwable ignored) {
                    // 极端情况下拿不到，保持 -1
                }
            }

            dangoCallEvent.invoke(null, worldRenderEndInstance);

            if (!DIAG) {
                return;
            }

            renderCount++;

            if (renderCount == 1) {
                SoarLogger.info("[dango] diag render forwarded (first) partialTicks=" + event.getPartialTicks());
            } else if (renderCount == 2 || renderCount == 10 || renderCount == 60
                    || renderCount == 300 || renderCount == 1800) {
                if (renderLogged < 6) {
                    renderLogged++;
                    SoarLogger.info("[dango] diag render forwarded " + renderCount);
                }
            }

            // 诊断：渲染阶段再 dump 一次弹簧尺寸 + 直接从帧缓冲读回顶部像素。
            // 前者判定「render 是不是提前 return 了」，后者判定「画了但看不见」。
            if (renderCount == 300 || renderCount == 1800) {
                int bindingAfter = -1;
                try {
                    bindingAfter = GL11.glGetInteger(36006);
                } catch (Throwable ignored) {
                    // ignore
                }
                SoarLogger.info("[dango] diag fbo frame" + renderCount
                        + " before=" + bindingBefore + " after=" + bindingAfter
                        + " screen=" + Minecraft.getMinecraft().displayWidth + "x" + Minecraft.getMinecraft().displayHeight);
                dumpIsland("frame" + renderCount);
                probeTop("frame" + renderCount, "current");
                probeTop("frame" + renderCount, "screen");
            }
        } catch (Throwable t) {
            if (!renderFailureLogged) {
                renderFailureLogged = true;
                SoarLogger.error("[dango] world render 转发失败: " + t);
            }
        }
    }


    /** 诊断用：按类名取一个已注册模块实例，取不到返回 null。 */
    private static Object moduleInstance(String className) {

        ClassLoader loader = DangoBridge.class.getClassLoader();

        try {
            Class<?> dangoMusic = Class.forName("me.sorihiko.dango.DangoMusic", true, loader);
            Object companion = dangoMusic.getField("Companion").get(null);
            Object instance = companion.getClass().getMethod("getInstance").invoke(companion);
            if (instance == null) {
                return null;
            }
            Object moduleManager = dangoMusic.getMethod("getModuleManager").invoke(instance);
            Class<?> type = Class.forName(className, true, loader);
            return moduleManager.getClass().getMethod("get", Class.class).invoke(moduleManager, type);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 诊断用：打印 DynamicIslandModule 的弹簧尺寸 / 可见性状态。 */
    private static void dumpIsland(String tag) {

        Object module = moduleInstance("me.sorihiko.dango.module.impls.music.DynamicIslandModule");
        if (module == null) {
            SoarLogger.info("[dango] diag island " + tag + ": module is null");
            return;
        }

        Object ctx = readField(module, "context");
        SoarLogger.info("[dango] diag island " + tag
                + " enabled=" + readField(module, "enabled")
                + " w=" + readFloat(module, "w")
                + " h=" + readFloat(module, "h")
                + " vw=" + readFloat(module, "vw")
                + " vh=" + readFloat(module, "vh")
                + " alpha=" + readFloat(module, "contentAlpha")
                + " shown=" + readField(module, "shown")
                + " lastNanos=" + readField(module, "lastNanos")
                + " glass=" + readSetting(module, "glass")
                + " scale=" + readSetting(module, "scale")
                + " ctx=" + (ctx == null ? "null" : ctx.getClass().getSimpleName()));
    }

    /**
     * 诊断用：直接把当前绑定帧缓冲顶部 96 行像素读回来，统计亮度。
     *
     * <p>这是唯一能区分「Dango 根本没画」与「画了但被别的东西盖住 / 画在视口外」的手段 ——
     * 截图是帧末的结果，读回是这一帧这个时刻的结果。</p>
     */
    private static void probeTop(String tag, String target) {

        int width = Minecraft.getMinecraft().displayWidth;
        int height = Minecraft.getMinecraft().displayHeight;
        int band = Math.min(96, height);

        int previous = -1;
        if ("screen".equals(target)) {
            try {
                previous = GL11.glGetInteger(36006);
                org.lwjgl.opengl.EXTFramebufferObject.glBindFramebufferEXT(
                        org.lwjgl.opengl.EXTFramebufferObject.GL_FRAMEBUFFER_EXT, 0);
            } catch (Throwable t) {
                SoarLogger.error("[dango] diag probeTop " + tag + " bind screen failed: " + t);
                return;
            }
        }

        java.nio.ByteBuffer buffer = BufferUtils.createByteBuffer(width * band * 4);

        try {
            GL11.glReadPixels(0, height - band, width, band, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
        } catch (Throwable t) {
            SoarLogger.error("[dango] diag probeTop " + tag + " readPixels failed: " + t);
            buffer = null;
        } finally {
            if ("screen".equals(target) && previous >= 0) {
                try {
                    org.lwjgl.opengl.EXTFramebufferObject.glBindFramebufferEXT(
                            org.lwjgl.opengl.EXTFramebufferObject.GL_FRAMEBUFFER_EXT, previous);
                } catch (Throwable ignored) {
                    // ignore
                }
            }
        }

        if (buffer == null) {
            return;
        }

        int maxLuma = 0;
        int bright = 0;
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = -1;
        int maxY = -1;

        for (int row = 0; row < band; row++) {
            for (int col = 0; col < width; col++) {
                int idx = (row * width + col) * 4;
                int r = buffer.get(idx) & 0xFF;
                int g = buffer.get(idx + 1) & 0xFF;
                int b = buffer.get(idx + 2) & 0xFF;
                int luma = (r * 299 + g * 587 + b * 114) / 1000;
                if (luma > maxLuma) {
                    maxLuma = luma;
                }
                if (luma > 200) {
                    bright++;
                    // row 0 = 屏幕最上面一行（我们是从底部往上读的）
                    int screenY = band - 1 - row;
                    if (col < minX) minX = col;
                    if (col > maxX) maxX = col;
                    if (screenY < minY) minY = screenY;
                    if (screenY > maxY) maxY = screenY;
                }
            }
        }

        SoarLogger.info("[dango] diag probeTop " + tag + "/" + target + " size=" + width + "x" + band
                + " maxLuma=" + maxLuma + " bright(>200)=" + bright
                + " bbox=" + (maxX < 0 ? "none" : "(" + minX + "," + minY + ")-(" + maxX + "," + maxY + ")"));
    }

    /**
     * 诊断用：把 4 个音乐模块的 enabled 状态、以及 DynamicIslandModule 的弹簧尺寸/内容透明度
     * 打印出来。HUD 不出现时，靠这几个数字区分「模块没启用」和「尺寸弹簧没长起来」。
     */
    private static void dumpModules() {

        ClassLoader loader = DangoBridge.class.getClassLoader();

        String[] names = new String[] {
                "me.sorihiko.dango.module.impls.music.NeteaseMusicModule",
                "me.sorihiko.dango.module.impls.music.LyricsModule",
                "me.sorihiko.dango.module.impls.music.SongCardModule",
                "me.sorihiko.dango.module.impls.music.DynamicIslandModule"
        };

        StringBuilder sb = new StringBuilder("[dango] diag modules:");

        Class<?> dangoMusic;
        Object instance;
        Object moduleManager;
        try {
            dangoMusic = Class.forName("me.sorihiko.dango.DangoMusic", true, loader);
            Object companion = dangoMusic.getField("Companion").get(null);
            instance = companion.getClass().getMethod("getInstance").invoke(companion);
            if (instance == null) {
                SoarLogger.info("[dango] diag modules: DangoMusic instance is null");
                return;
            }
            moduleManager = dangoMusic.getMethod("getModuleManager").invoke(instance);
        } catch (Throwable t) {
            SoarLogger.error("[dango] diag modules 反射失败: " + t);
            return;
        }

        for (String name : names) {
            try {
                Class<?> type = Class.forName(name, true, loader);
                Object module = moduleManager.getClass().getMethod("get", Class.class).invoke(moduleManager, type);
                if (module == null) {
                    sb.append(' ').append(type.getSimpleName()).append("=null");
                    continue;
                }
                Object enabled = type.getMethod("getEnabled").invoke(module);
                sb.append(' ').append(type.getSimpleName()).append('=').append(enabled);

                if ("DynamicIslandModule".equals(type.getSimpleName())) {
                    sb.append(" w=").append(readFloat(module, "w"));
                    sb.append(" h=").append(readFloat(module, "h"));
                    sb.append(" vw=").append(readFloat(module, "vw"));
                    sb.append(" vh=").append(readFloat(module, "vh"));
                    sb.append(" alpha=").append(readFloat(module, "contentAlpha"));
                    sb.append(" shown=").append(readField(module, "shown"));
                    sb.append(" lastNanos=").append(readField(module, "lastNanos"));
                }
            } catch (Throwable t) {
                sb.append(' ').append(name.substring(name.lastIndexOf('.') + 1)).append("=ERR(")
                        .append(t.getClass().getSimpleName()).append(')');
            }
        }

        SoarLogger.info(sb.toString());

        dumpListeners(instance);
    }

    /** 诊断用：直接读 Dango EventManager 的 listenerStore，确认 WorldRenderEndEvent 真的有订阅者。 */
    private static void dumpListeners(Object dangoMusic) {

        try {
            Object eventManager = dangoMusic.getClass().getMethod("getEventManager").invoke(dangoMusic);
            Field storeField = eventManager.getClass().getDeclaredField("listenerStore");
            storeField.setAccessible(true);
            Object store = storeField.get(eventManager);
            if (!(store instanceof java.util.Map)) {
                SoarLogger.info("[dango] diag listeners: listenerStore is " + store);
                return;
            }
            java.util.Map<?, ?> map = (java.util.Map<?, ?>) store;
            StringBuilder sb = new StringBuilder("[dango] diag listeners keys=").append(map.size());
            for (java.util.Map.Entry<?, ?> entry : map.entrySet()) {
                Object value = entry.getValue();
                int size = value instanceof java.util.Collection ? ((java.util.Collection<?>) value).size() : -1;
                String key = String.valueOf(entry.getKey());
                sb.append(' ').append(key.substring(key.lastIndexOf('.') + 1)).append(':').append(size);
            }
            SoarLogger.info(sb.toString());
        } catch (Throwable t) {
            SoarLogger.error("[dango] diag listeners 反射失败: " + t);
        }
    }

    private static Object readField(Object target, String field) {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field f = type.getDeclaredField(field);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            } catch (Throwable t) {
                return "ERR";
            }
        }
        return "ERR";
    }

    private static Object readFloat(Object target, String field) {
        return readField(target, field);
    }

    /** 诊断用：读 Dango 的 BooleanValue / FloatValue 这类配置对象，取出它当前的值。 */
    private static Object readSetting(Object target, String field) {
        Object value = readField(target, field);
        if (value == null || value instanceof String) {
            return value;
        }
        for (String method : new String[] { "get", "getValue" }) {
            try {
                return value.getClass().getMethod(method).invoke(value);
            } catch (Throwable ignored) {
                // 试下一个
            }
        }
        return value;
    }

    private static Throwable unwrapReflection(Throwable t) {
        Throwable c = t;
        while (c instanceof java.lang.reflect.InvocationTargetException && ((java.lang.reflect.InvocationTargetException) c).getTargetException() != null) {
            c = ((java.lang.reflect.InvocationTargetException) c).getTargetException();
        }
        return c;
    }

    private static void resolve() throws Exception {

        ClassLoader loader = DangoBridge.class.getClassLoader();

        Class<?> dangoEvent = Class.forName("me.sorihiko.dango.event.Event", true, loader);
        Class<?> dangoMusic = Class.forName("me.sorihiko.dango.DangoMusic", true, loader);
        dangoCallEvent = dangoMusic.getMethod("callEvent", dangoEvent);

        Class<?> tickEvent = Class.forName("me.sorihiko.dango.events.TickEvent", true, loader);
        tickEventInstance = tickEvent.getField("INSTANCE").get(null);

        Class<?> worldRenderEnd = Class.forName("me.sorihiko.dango.events.WorldRenderEndEvent", true, loader);
        // v1.8.0 起事件改为 Kotlin object，只能取 INSTANCE，不再有 (float) 构造器
        worldRenderEndInstance = worldRenderEnd.getField("INSTANCE").get(null);

        Class<?> hudRender = Class.forName("me.sorihiko.dango.events.HudRenderEvent", true, loader);
        hudRenderEventInstance = hudRender.getField("INSTANCE").get(null);
        try {
            Class<?> dance = Class.forName("me.sorihiko.dango.music.Dance", true, loader);
            danceInstance = dance.getField("INSTANCE").get(null);
            dancePose = dance.getMethod("pose");
        } catch (Throwable t) {
            SoarLogger.warn("[dango] Dance 绑定失败（跳舞功能不可用）: " + t);
            danceInstance = null;
            dancePose = null;
        }

        Class<?> legacyGl = Class.forName("me.sorihiko.dango.legacy.LegacyGl", true, loader);
        legacyGlInstance = legacyGl.getField("INSTANCE").get(null);
        legacyGlInit = legacyGl.getMethod("init");

        Class<?> legacyPlatform = Class.forName("me.sorihiko.dango.legacy.LegacyPlatform", true, loader);
        legacyPlatformInstance = legacyPlatform.getField("INSTANCE").get(null);
        legacyPlatformOpenMusicScreen = legacyPlatform.getMethod("openMusicScreen");

        Class<?> legacyDango = Class.forName("me.sorihiko.dango.legacy.LegacyDango", true, loader);
        legacyDangoStart = legacyDango.getMethod("start");

        // 不在初始化阶段预加载 LegacyMusicScreen（它在部分类加载器下会抛 CNFE，导致整个桥接失败）；
        // 仅按需在 openScreen(parent) 中懒加载，M 键直接走 LegacyPlatform.openMusicScreen()。
        legacyMusicScreenClass = null;

        if (tickEventInstance == null || worldRenderEndInstance == null || legacyGlInstance == null || legacyPlatformInstance == null) {
            throw new IllegalStateException("dango singleton INSTANCE is null");
        }
    }
}