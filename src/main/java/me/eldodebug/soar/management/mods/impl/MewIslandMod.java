package me.eldodebug.soar.management.mods.impl;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;

import org.lwjgl.nanovg.NVGColor;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.integration.dango.DangoMusicApi;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.event.EventTarget;
import me.eldodebug.soar.management.event.impl.EventAttackEntity;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.HUDMod;
import me.eldodebug.soar.management.mods.settings.impl.BooleanSetting;
import me.eldodebug.soar.management.mods.settings.impl.NumberSetting;
import me.eldodebug.soar.management.mods.settings.impl.TextSetting;
import me.eldodebug.soar.management.mods.settings.impl.combo.Option;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Font;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.utils.Multithreading;
import me.eldodebug.soar.utils.render.blur.HudBackdropBlur;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;

/**
 * Mew Island — local-only final implementation (not uploaded).
 * Normal capsule: leading CD / brand icon, editable custom title on top, current song title below, FPS on right.
 * Overlay (target info / low health): independent springs run in parallel:
 * left pill width + position, CD slide, right info pill width, and content presence each own their own spring.
 * All capsules keep one height (40) and one corner radius (14). Each moving component leaves a short
 * directional trail / mist blur behind its path; old content blurs out while new content blurs in concurrently.
 * Target info is triggered only by attacking an entity, switches immediately, closes on death and otherwise holds ~6s.
 * Lyrics: independent Dango fetch, fit-to-text width, karaoke highlight, blur transitions.
 * Hearts: loaded from the active resource pack's textures/gui/icons.png (reloaded on resource pack change).
 */
public class MewIslandMod extends HUDMod {

	private static final String DANGO_NATIVE_ISLAND = "DynamicIslandModule";
	private static final String DANGO_SONG_CARD = "SongCardModule";
	private static final long MUSIC_PULSE_NANOS = 4000000000L;
	private static final long TEXT_SWAP_NANOS = 300000000L;
	private static final long DISC_FLIP_NANOS = 460000000L;
	private static final long LYRIC_SWAP_NANOS = 620000000L;
	private static final long TARGET_HOLD_NANOS = 6000000000L;
	private static final double TARGET_MAX_DISTANCE = 10.0D;
	private static final long TARGET_SWAP_NANOS = 190000000L;
	private static final long PAUSE_SWITCH_NANOS = 5000000000L;
	private static final long DAMAGE_FLASH_NANOS = 160000000L;
	private static final float INFO_SWAP_SECONDS = 0.36F;
	private static final float TARGET_SWAP_SECONDS = 0.26F;
	private static final long CD_RING_ENTER_NANOS = 700000000L;
	private static final long CD_MODE_SWITCH_NANOS = 360000000L;
	private static final long KILL_BASE_NANOS = 1800000000L;
	private static final long KILL_MAX_NANOS = 5000000000L;
	private static final long KILL_CHECK_INTERVAL_NANOS = 250000000L;
	private static final double KILL_ENEMY_RADIUS = 5.0D;

	// 原版 Tab 玩家列表出现时，灵动岛让位：淡出并轻微上移，松开后恢复，期间不重置任何状态。
	private static final float TAB_HIDE_SECONDS = 0.16F;
	private static final float TAB_SHOW_SECONDS = 0.24F;
	private static final float TAB_HIDE_LIFT = 12F;

	private static final float BASE_H = 40F;
	private static final float LYRIC_H = 18F;
	private static final float LYRIC_GAP = 5F;
	private static final float LYRIC_RESERVE = LYRIC_GAP + LYRIC_H + 4F;
	private static final float PAD = 9F;
	private static final float DISC_D = 24F;
	private static final float TEXT_X = PAD + DISC_D + 7F;
	private static final float CD_ONLY_W = 40F;
	private static final float CAPSULE_GAP = 6F;
	private static final float CAPSULE_RADIUS = 14F;
	/** 右侧信息胶囊从 0 宽长出/收回时的最小圆角种子宽度；避免出现细长竖条。 */
	private static final float PANEL_SEED_W = 28F;
	private static final float HEART_SIZE = 9F;
	private static final float HEART_SPACING = 8.5F;
	private static final float HEARTS_W = HEART_SIZE + HEART_SPACING * 9F;
	private static final float TARGET_AVATAR_SIZE = 26F;
	private static final float TARGET_AVATAR_GAP = 7F;

	private BooleanSetting musicSetting = new BooleanSetting(TranslateText.MEWISLAND_MUSIC, this, true);
	private BooleanSetting fpsSetting = new BooleanSetting(TranslateText.MEWISLAND_FPS, this, true);
	private BooleanSetting healthSetting = new BooleanSetting(TranslateText.MEWISLAND_HEALTH, this, true);
	private NumberSetting healthThresholdSetting = new NumberSetting(TranslateText.MEWISLAND_HEALTH_THRESHOLD, this, 35.0D, 10.0D, 80.0D, true);
	private TextSetting titleSetting = new TextSetting(TranslateText.MEWISLAND_TITLE, this, "Mew");

	private enum Overlay { TARGET, LOW_HEALTH, KILL }

	private static final class HudStyle {
		boolean normal, glow, outline, vanilla, outlineGlow, vanillaGlow, shadow, dark, light;
		boolean gradientFill, blurRequest;
		Color raw1, raw2, accent1, accent2, fillTop, fillBottom, ink, sub;
	}

	private static final class TrackView {
		long id = -1L;
		String key = "", title = "", artist = "";
		ResourceLocation cover;
		float progress;
		boolean hasTrack, playing;
	}

	/** 目标切换时用于淡出的旧目标快照：名字、血量、距离与头像都冻结在切换瞬间。 */
	private static final class TargetSnapshot {
		String name = "", hpText = "", distText = "";
		float hp, maxHp, oldHp;
		long damageNanos;
		boolean player;
		boolean killPage;
		ResourceLocation skin;
	}

	private static final class DiscFlip {
		float scaleX = 1F, scaleY = 1F, liftY;
	}

	/** 连续弹簧通道：状态由当前位置和速度组成，目标改变时从当前值和速度继续，不重置、不重播。 */
	private static final class MorphSpring {
		float value, velocity, target;
		final float stiffness, damping, valueEpsilon, velocityEpsilon;
		final boolean zeroClamp;

		MorphSpring(float stiffness, float damping, float valueEpsilon, float velocityEpsilon) {
			this(stiffness, damping, valueEpsilon, velocityEpsilon, true);
		}

		MorphSpring(float stiffness, float damping, float valueEpsilon, float velocityEpsilon, boolean zeroClamp) {
			this.stiffness = stiffness;
			this.damping = damping;
			this.valueEpsilon = valueEpsilon;
			this.velocityEpsilon = velocityEpsilon;
			this.zeroClamp = zeroClamp;
		}

		void update(float dt) {
			if(value == target && velocity == 0F) return;
			int steps = Math.max(1, Math.min(64, (int) Math.ceil(dt * 240F)));
			float h = dt / steps;
			for(int i = 0; i < steps; i++) {
				float accel = stiffness * (target - value) - damping * velocity;
				velocity += accel * h;
				value += velocity * h;
			}
			if(zeroClamp && target == 0F && value <= 0F) {
				// 收起时越过 0 的部分本来就钳制为普通态，直接收束，避免弹簧在负值区继续空耗时间。
				value = 0F;
				velocity = 0F;
			}
			if(Math.abs(target - value) < valueEpsilon && Math.abs(velocity) < velocityEpsilon) {
				value = target;
				velocity = 0F;
			}
		}

		void snapTo(float next) {
			value = next;
			target = next;
			velocity = 0F;
		}

		boolean settled() {
			return value == target && velocity == 0F;
		}
	}

	private boolean dangoNativeSuppressed, dangoSongCardSuppressed;
	private TrackView lastRenderedTrack;
	private String lastTrackKey;
	private long musicAlertUntil;
	private final long ringEpochNanos = System.nanoTime();
	private long lastFrameNanos;
	private boolean layoutInitialized;
	private float tabListHide;
	private float tabListFade = 1F;
	private boolean tabListHideInitialized;

	// 暂停 5 秒后切回品牌图标
	private String playbackKey = "";
	private boolean playbackWasPlaying;
	private long pauseStartNanos;
	private boolean showCdNow;
	private boolean musicPlayingNow;
	private long cdRingEnterNanos;
	private boolean cdRingWasShown;
	private boolean cdModeInit, cdModePrevVisible, cdModeTransition, cdModeFromCd;
	private long cdModeTransitionStartNanos;

	// 文字切换（模糊淡入淡出 + 旧文字沙子消散）
	private boolean textSwapActive, textSwapTrackChanged;
	private long textSwapStartNanos;
	private TrackView textSwapPrevTrack;
	private static final class SandParticle {
		float x, y, vx, vy, gravity, size, age, delay, maxLife;
		Color color;
	}
	private final List<SandParticle> sandParticles = new ArrayList<SandParticle>();
	private long sandLastUpdateNanos;
	private long sandConsumedSwapStart = -1L;
	private long sandLastBurstNanos;
	private long sandLastSeenNanos;
	private String sandLastTitle = "", sandLastSong = "";
	private boolean sandLastHasSong;
	private float sandLastAlpha = 1F;

	// CD 翻转
	private boolean discFlipActive;
	private float discFlipYaw, discFlipVel, discFlipTargetYaw, discFlipSwapYaw;
	private TrackView discFlipShownTrack, discFlipPendingTrack;

	// 展开层：左侧 CD 胶囊 + 右侧信息胶囊
	private Overlay overlayKind, prevOverlayKind;
	private float infoSwap = 1F;
	private boolean skipInnerClip;
	private float morphEdgeFlash;
	// 收起分两段：先右侧信息胶囊原地收拢到消失，再让左侧主胶囊带弹性回到居中常态。
	private boolean overlayClosing, overlayReturning;
	// 并行弹簧：左壳宽度、左壳中心、CD 相对滑移、右侧信息胶囊宽度、内容显隐各管各的。
	// 每个弹簧都略欠阻尼，收尾带一点弹性过冲；中途反向/再次触打都从当前速度继续，不重置。
	private final MorphSpring shellWidth = new MorphSpring(200F, 17.5F, 0.025F, 0.4F);
	private final MorphSpring shellCenter = new MorphSpring(210F, 19F, 0.02F, 0.3F, false);
	private final MorphSpring discSlide = new MorphSpring(240F, 20F, 0.002F, 0.03F);
	private final MorphSpring panelWidth = new MorphSpring(240F, 18F, 0.05F, 1.2F);
	private final MorphSpring overlayPresence = new MorphSpring(180F, 22F, 0.003F, 0.02F);
	private float activeOverlayW;

	// 目标信息（攻击触发）
	private EntityLivingBase targetEntity;
	private int targetEntityId = -1;
	private boolean targetHiding;
	private long targetHoldUntilNanos;
	private float targetSwap = 1F;
	private TargetSnapshot prevTargetSnapshot;
	private boolean killShowing;
	private TargetSnapshot killSnapshot;
	private long killStartNanos, killHoldUntilNanos, killCheckNanos;
	private boolean killEnemyNearby;
	private long targetDamageNanos;
	private float targetLastHealth = -1F, targetOldHealth = -1F;
	private float playerLastHealth = -1F, playerOldHealth = -1F;
	private long playerDamageNanos;
	private float lowBadgeAlpha;

	private float centerAnchorFrac = Float.NaN;
	private boolean wasEditing;

	public float getCenterAnchorFrac() { return centerAnchorFrac; }
	public void setCenterAnchorFrac(float f) { if(!Float.isNaN(f)) centerAnchorFrac = clamp01(f); }

	// 独立歌词
	private volatile long lyricTrackId = -1L;
	private volatile Object lyricsData;
	private volatile boolean lyricsFetching;
	private long lastLyricFetchAttemptNanos;
	private String lyricTarget = "", lyricPrev = "";
	private String[] lyricChars = new String[0], lyricPrevChars = new String[0];
	private long[] lyricCharStartMs = new long[0], lyricCharEndMs = new long[0];
	private long[] lyricPrevCharStartMs = new long[0], lyricPrevCharEndMs = new long[0];
	private long lyricPosMs;
	private float lyricProgress, lyricPrevProgress;
	private long lyricLineChangedNanos;
	private float lyricAlpha;
	private float lyricRowW = 120F;
	private float lyricRowVel;
	private float lyricMaxTextW = 120F;

	// 当前资源包的 Minecraft 心形贴图
	private int heartFullId = -1, heartHalfId = -1, heartEmptyId = -1;
	private Object heartResourceManager;
	private boolean heartSpritesTried;
	private static volatile boolean heartReloadRequested = true;

	/** 资源包切换或 F3+T 重载后由 MixinMinecraft 调用，下一帧重新加载当前资源包的 icons.png 心形贴图。 */
	public static void markResourceReload() { heartReloadRequested = true; }

	public MewIslandMod() {
		super(TranslateText.MEWISLAND, TranslateText.MEWISLAND_DESCRIPTION);
		setHudLayer(260);
		setToggled(true);
	}

	@EventTarget
	public void onAttackEntity(EventAttackEntity event) {
		try {
			Entity e = event.getEntity();
			if(!(e instanceof EntityLivingBase) || e == mc.thePlayer || mc.thePlayer == null) return;
			EntityLivingBase living = (EntityLivingBase) e;
			if(living.isDead || living.getHealth() <= 0F) return;
			int entityId = living.getEntityId();
			// 用实体 id 识别是否真的换了目标；同一目标受击只刷新保持时间和血条，不重播整页切换动画。
			if(targetEntity == null || targetEntityId != entityId) {
				targetHiding = false;
				if(killShowing) {
					// 击杀提示还在显示时打到了下一个人：把击杀页当作“旧目标”，复用多目标切换动画滑出。
					prevTargetSnapshot = killSnapshot;
					if(prevTargetSnapshot != null) prevTargetSnapshot.killPage = true;
				} else {
					prevTargetSnapshot = targetEntity == null ? null : captureTargetSnapshot(targetEntity);
				}
				killShowing = false;
				targetSwap = 0F;
				targetEntityId = entityId;
				targetLastHealth = living.getHealth();
				targetOldHealth = targetLastHealth;
				targetDamageNanos = 0L;
			}
			targetHiding = false;
			targetEntity = living;
			targetHoldUntilNanos = System.nanoTime() + TARGET_HOLD_NANOS;
		} catch(Throwable ignored) {}
	}

	private TargetSnapshot captureTargetSnapshot(EntityLivingBase te) {
		TargetSnapshot snap = new TargetSnapshot();
		snap.name = targetName(te);
		snap.hp = te.getHealth();
		snap.maxHp = te.getMaxHealth();
		snap.oldHp = targetOldHealth > 0F ? targetOldHealth : snap.hp;
		snap.damageNanos = targetDamageNanos;
		snap.hpText = fmtHp(snap.hp) + " / " + fmtHp(snap.maxHp);
		snap.distText = String.format(Locale.ROOT, "%.1f m", mc.thePlayer == null ? 0F : mc.thePlayer.getDistanceToEntity(te));
		snap.player = te instanceof AbstractClientPlayer;
		if(snap.player) {
			try { snap.skin = ((AbstractClientPlayer) te).getLocationSkin(); } catch(Throwable ignored) { snap.skin = null; }
		}
		return snap;
	}

	private void startKill(EntityLivingBase dead, long now) {
		killSnapshot = captureTargetSnapshot(dead);
		killSnapshot.killPage = true;
		killSnapshot.hp = 0F;
		killSnapshot.hpText = fmtHp(0F) + " / " + fmtHp(killSnapshot.maxHp);
		killShowing = true;
		killStartNanos = now;
		killHoldUntilNanos = now + KILL_MAX_NANOS;
		killCheckNanos = 0L;
		killEnemyNearby = false;
	}

	/** 玩家半径内是否存在其他玩家（排除自己、死亡玩家和同一队伍玩家）。 */
	private boolean hasNearbyEnemyPlayer(double radius) {
		if(mc.thePlayer == null || mc.theWorld == null) return false;
		double r2 = radius * radius;
		try {
			for(Object o : mc.theWorld.playerEntities) {
				if(!(o instanceof EntityPlayer)) continue;
				EntityPlayer p = (EntityPlayer) o;
				if(p == mc.thePlayer || p.isDead || p.getHealth() <= 0F || !p.isEntityAlive()) continue;
				if(mc.thePlayer.isOnSameTeam(p)) continue;
				if(mc.thePlayer.getDistanceSqToEntity(p) <= r2) return true;
			}
		} catch(Throwable ignored) {}
		return false;
	}

	private float computeKillPanelWidth(NanoVGManager nvg, TargetSnapshot snap) {
		String name = snap == null || snap.name == null ? "" : snap.name;
		float prefixW = nvg.getTextWidth("你杀死了 ", 8.8F, Fonts.DEMIBOLD);
		float nameW = Math.min(180F, nvg.getTextWidth(name, 11.4F, Fonts.DEMIBOLD));
		return clamp(prefixW + nameW + PAD * 2F + 4F, 140F, 300F);
	}

	@EventTarget
	public void onRender2D(EventRender2D event) {
		if(mc.thePlayer == null || mc.theWorld == null) return;
		if(DangoMusicApi.isAvailable()) {
			if(!dangoNativeSuppressed) dangoNativeSuppressed = DangoMusicApi.setModuleEnabled(DANGO_NATIVE_ISLAND, false);
			if(!dangoSongCardSuppressed) dangoSongCardSuppressed = DangoMusicApi.setModuleEnabled(DANGO_SONG_CARD, false);
		}
		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();
		nvg.setupAndDraw(() -> drawIsland(nvg));
	}

	private HudStyle resolveStyle() {
		HudStyle st = new HudStyle();
		try {
			Option opt = GlobalSettingsMod.getInstance().getModThemeSetting().getOption();
			TranslateText t = opt == null ? TranslateText.NORMAL : opt.getTranslate();
			st.normal = TranslateText.NORMAL.equals(t);
			st.glow = TranslateText.GLOW.equals(t);
			st.outline = TranslateText.OUTLINE.equals(t);
			st.vanilla = TranslateText.VANILLA.equals(t);
			st.outlineGlow = TranslateText.OUTLINE_GLOW.equals(t);
			st.vanillaGlow = TranslateText.VANILLA_GLOW.equals(t);
			st.shadow = TranslateText.SHADOW.equals(t);
			st.dark = TranslateText.DARK.equals(t);
			st.light = TranslateText.LIGHT.equals(t);
		} catch(Throwable ignored) {
			st.normal = true;
		}
		AccentColor ac = Soar.getInstance().getColorManager().getHudColor();
		st.raw1 = ac.getColor1();
		st.raw2 = ac.getColor2();
		boolean neutral = st.vanilla || st.shadow;
		st.accent1 = neutral ? new Color(230, 236, 246) : st.raw1;
		st.accent2 = neutral ? new Color(170, 182, 200) : st.raw2;
		if(st.dark || st.light) {
			st.ink = ac.getInterpolateColor(255);
			st.sub = ac.getInterpolateColor(205);
		}else {
			st.ink = new Color(255, 255, 255, 255);
			st.sub = new Color(255, 255, 255, 200);
		}
		if(st.normal || st.glow) {
			st.gradientFill = true;
			// 半透明底色（原来 220 几乎不透）：所有主题都叠背景模糊，底色太实就看不见模糊了。
			st.fillTop = withAlpha(st.raw1, 168);
			st.fillBottom = withAlpha(st.raw2, 168);
		}else if(st.vanilla || st.vanillaGlow || st.outline || st.outlineGlow) {
			// A lighter frosted plate than before: the blurred scene still shows through
			// while white text keeps enough contrast.
			st.fillTop = st.fillBottom = st.vanilla ? new Color(10, 12, 18, 66) : new Color(0, 0, 0, 100);
		}else if(st.light) {
			st.fillTop = st.fillBottom = new Color(240, 240, 240, 168);
		}else if(st.dark) {
			st.fillTop = st.fillBottom = new Color(20, 20, 20, 168);
		}else {
			st.fillTop = st.fillBottom = new Color(0, 0, 0, 90);
		}
		// 所有主题都登记背景模糊：以前只有「原版」主题登记，切到其他主题模糊就失效了。
		st.blurRequest = true;
		return st;
	}

	private TrackView readTrack() {
		TrackView v = new TrackView();
		try {
			if(!DangoMusicApi.isAvailable()) return v;
			Object track = DangoMusicApi.current();
			if(track == null) return v;
			v.hasTrack = true;
			v.id = DangoMusicApi.trackIdOf(track);
			v.title = safe(DangoMusicApi.nameOf(track));
			v.artist = safe(DangoMusicApi.artistsOf(track));
			v.cover = DangoMusicApi.coverOf(track);
			v.playing = DangoMusicApi.isPlaying();
			v.progress = clamp01(DangoMusicApi.progress());
			v.key = v.title + "\n" + v.artist;
		} catch(Throwable ignored) {
			return new TrackView();
		}
		return v;
	}

	private boolean isLowHealth() {
		if(!healthSetting.isToggled() || mc.thePlayer == null) return false;
		if(mc.thePlayer.capabilities != null && mc.thePlayer.capabilities.disableDamage) return false;
		float hp = mc.thePlayer.getHealth(), max = mc.thePlayer.getMaxHealth();
		float threshold = (float) (healthThresholdSetting.getValue() / 100.0D);
		return threshold > 0F && hp > 0F && max > 0F && hp <= max * threshold + 0.001F;
	}

	/** 与原版 GuiIngame.renderGameOverlay 中 Tab 玩家列表的显示条件保持一致。 */
	private boolean isPlayerListVisible() {
		try {
			if(!mc.gameSettings.keyBindPlayerList.isKeyDown()) return false;
			if(!mc.isIntegratedServerRunning()) return true;
			if(mc.thePlayer != null && mc.thePlayer.sendQueue != null && mc.thePlayer.sendQueue.getPlayerInfoMap().size() > 1) return true;
			return mc.theWorld != null && mc.theWorld.getScoreboard() != null && mc.theWorld.getScoreboard().getObjectiveInDisplaySlot(0) != null;
		} catch(Throwable ignored) {
			return false;
		}
	}
	
	private void drawIsland(NanoVGManager nvg) {
		long now = System.nanoTime();
		float dt = lastFrameNanos == 0L ? 0.016F : Math.min(0.25F, (now - lastFrameNanos) / 1000000000F);
		lastFrameNanos = now;
		boolean tabListVisible = isPlayerListVisible();
		if(!tabListHideInitialized) {
			// 首帧直接对齐当前状态，避免启动时从 0 补播一次淡出/淡入。
			tabListHide = tabListVisible ? 1F : 0F;
			tabListHideInitialized = true;
		}
		float tabTarget = tabListVisible ? 1F : 0F;
		if(tabListHide < tabTarget) {
			tabListHide = Math.min(tabTarget, tabListHide + dt / TAB_HIDE_SECONDS);
		}else if(tabListHide > tabTarget) {
			tabListHide = Math.max(tabTarget, tabListHide - dt / TAB_SHOW_SECONDS);
		}
		float tabEase = tabListHide * tabListHide * (3F - 2F * tabListHide);
		tabListFade = 1F - tabEase;
		float timeSec = (now % 86400000000000L) / 1000000000F;
		HudStyle st = resolveStyle();
		ScaledResolution sr = new ScaledResolution(mc);
		float sc = getScale();

		TrackView prevTrack = lastRenderedTrack;
		boolean firstFrame = lastRenderedTrack == null;
		TrackView tv = readTrack();
		boolean trackChanged = !firstFrame && lastTrackKey != null && !tv.key.equals(lastTrackKey);
		if(firstFrame) {
			lastTrackKey = tv.key;
			if(tv.hasTrack && musicSetting.isToggled()) musicAlertUntil = now + MUSIC_PULSE_NANOS;
		}else if(trackChanged) {
			if(tv.hasTrack && musicSetting.isToggled()) musicAlertUntil = now + MUSIC_PULSE_NANOS;
			lastTrackKey = tv.key;
			startDiscFlip(prevTrack, tv);
			textSwapActive = true;
			textSwapTrackChanged = true;
			textSwapStartNanos = now;
			textSwapPrevTrack = prevTrack;
		}
		lastRenderedTrack = tv;

		// 暂停5秒切回品牌图标；切歌后恢复CD；继续播放回到进度环
		musicPlayingNow = tv.hasTrack && tv.playing && musicSetting.isToggled();
		if(!tv.hasTrack || !musicSetting.isToggled()) {
			playbackKey = "";
			playbackWasPlaying = false;
			pauseStartNanos = 0L;
			showCdNow = false;
		}else {
			if(!tv.key.equals(playbackKey)) {
				playbackKey = tv.key;
				playbackWasPlaying = tv.playing;
				pauseStartNanos = tv.playing ? 0L : now;
			}else if(tv.playing) {
				playbackWasPlaying = true;
				pauseStartNanos = 0L;
			}else if(playbackWasPlaying || pauseStartNanos == 0L) {
				playbackWasPlaying = false;
				pauseStartNanos = now;
			}
			showCdNow = tv.playing || pauseStartNanos == 0L || (now - pauseStartNanos) < PAUSE_SWITCH_NANOS;
		}
		boolean cdRingVisible = showCdNow && musicSetting.isToggled() && tv.hasTrack;
		// 每次进入 CD 状态（恢复播放/切歌）都让外圈进度从 0 开始带动画扫到当前进度，不再硬切到实际位置。
		if(cdRingVisible && (!cdRingWasShown || trackChanged)) cdRingEnterNanos = now;
		cdRingWasShown = cdRingVisible;
		// 暂停超过 5 秒 CD→品牌图标、恢复播放 品牌图标→CD：都走同一段小翻转过渡，不再硬切。
		if(cdModeInit && cdRingVisible != cdModePrevVisible) {
			cdModeTransition = true;
			cdModeTransitionStartNanos = now;
			cdModeFromCd = cdModePrevVisible;
		}
		cdModeInit = true;
		cdModePrevVisible = cdRingVisible;

		// 玩家血量记录与单次残影淡出
		float playerHp = mc.thePlayer.getHealth();
		if(playerLastHealth < 0F) {
			playerLastHealth = playerHp;
			playerOldHealth = playerHp;
		}else {
			if(playerHp < playerLastHealth - 0.01F) {
				playerOldHealth = playerLastHealth;
				playerDamageNanos = now;
			}
			playerLastHealth = playerHp;
		}

		// 目标信息：死亡/不存活或最后一次命中后超过 6 秒 → 锁存隐藏并进入收起动画
		boolean targetAlive = false;
		if(targetEntity != null) {
			targetAlive = !targetEntity.isDead && targetEntity.isEntityAlive() && targetEntity.getHealth() > 0F;
			boolean withinHold = now < targetHoldUntilNanos;
			boolean tooFar = mc.thePlayer != null && targetEntity.getDistanceToEntity(mc.thePlayer) > TARGET_MAX_DISTANCE;
			// 自己打死的目标：不立刻收起，先显示“你杀死了 XX”，若附近 5 格内还有其他不在同队的玩家则延长到再次出手或最多 5 秒。
			if(!targetAlive && !targetHiding && !killShowing && now < targetHoldUntilNanos) {
				startKill(targetEntity, now);
			}
			// 与 TargetInfoMod 保持一致：死亡/不存活、超过 10 格或最后一次命中后超过 6 秒都锁存为隐藏。
			if(!targetAlive || !withinHold || tooFar) {
				targetHiding = true;
			}
			if(targetAlive && !targetHiding) {
				float thp = targetEntity.getHealth();
				if(targetLastHealth < 0F) { targetLastHealth = thp; targetOldHealth = thp; }
				else {
					if(thp < targetLastHealth - 0.01F) { targetOldHealth = targetLastHealth; targetDamageNanos = now; }
					targetLastHealth = thp;
				}
			}
		}
		boolean targetPresent = targetEntity != null && targetAlive && !targetHiding;
		boolean lowHealth = isLowHealth();
		if(killShowing) {
			// 击杀环节每 0.25 秒检查一次 5 格内有没有其他玩家（不含自己/队友）；有就保持到再次出手或 5 秒上限。
			if(now >= killCheckNanos) {
				killCheckNanos = now + KILL_CHECK_INTERVAL_NANOS;
				killEnemyNearby = hasNearbyEnemyPlayer(KILL_ENEMY_RADIUS);
			}
			long killElapsed = now - killStartNanos;
			if(killEnemyNearby) {
				if(now >= killHoldUntilNanos) killShowing = false;
			}else if(killElapsed >= KILL_BASE_NANOS) {
				killShowing = false;
			}
		}

		// 右侧信息优先级：当前目标 > 击杀提示 > 低血量面板；自身低血在左侧 CD 卡始终可见。
		Overlay desired = targetPresent ? Overlay.TARGET : (killShowing ? Overlay.KILL : (lowHealth ? Overlay.LOW_HEALTH : null));
		boolean wantOpen = desired != null;
		if(wantOpen) {
			overlayClosing = false;
			overlayReturning = false;
			if(overlayKind == null) {
				overlayKind = desired;
				prevOverlayKind = null;
				infoSwap = 1F;
			}else if(overlayKind != desired) {
				if(overlayKind == Overlay.KILL && desired == Overlay.TARGET && prevTargetSnapshot != null && prevTargetSnapshot.killPage) {
					// 击杀页到新目标：由目标面板的快照切换动画接管，不再叠加一次页面淡入淡出。
					overlayKind = desired;
					prevOverlayKind = null;
					infoSwap = 1F;
				}else {
					prevOverlayKind = overlayKind;
					overlayKind = desired;
					infoSwap = 0F;
				}
			}
		}else if(overlayKind != null && !overlayClosing) {
			overlayClosing = true;
		}
		boolean sidePanelShowing = (targetPresent && overlayKind == Overlay.TARGET) || (killShowing && overlayKind == Overlay.KILL);
		// 目标/击杀面板在右侧时，左侧只保留 CD 小胶囊，自身低血用 CD 上的红色心跳徽标提示，不再扩展成第二个大岛。
		float lowBadgeTarget = (lowHealth && sidePanelShowing) ? 1F : 0F;
		lowBadgeAlpha += (lowBadgeTarget - lowBadgeAlpha) * (1F - (float) Math.exp(-(lowBadgeTarget > lowBadgeAlpha ? 15F : 10F) * dt));
		float baseContentW = computeBaseWidth(nvg, tv, titleSetting.getText());
		if(wantOpen && overlayKind != null) {
			if(overlayKind == Overlay.TARGET) activeOverlayW = computeTargetPanelWidth(nvg, targetEntity);
			else if(overlayKind == Overlay.KILL) activeOverlayW = computeKillPanelWidth(nvg, killSnapshot);
			else activeOverlayW = computeLowHealthPanelWidth(nvg);
		}
		float overlayW = activeOverlayW;
		float shellTargetW = baseContentW;
		float finalLeftCx = 0F;
		if(overlayKind != null) {
			shellTargetW = CD_ONLY_W;
			finalLeftCx = -(overlayW + CAPSULE_GAP) * 0.5F;
		}

		// ===== 展开：各组件并行出发；收起：右胶囊原地收拢完，左侧主胶囊再弹性回中并展开 =====
		boolean holdOpenLayout = wantOpen || (overlayClosing && overlayKind != null);
		if(!layoutInitialized) {
			layoutInitialized = true;
			shellWidth.snapTo(wantOpen ? shellTargetW : baseContentW);
			shellCenter.snapTo(wantOpen ? finalLeftCx : 0F);
			discSlide.snapTo(wantOpen ? 0F : 1F);
			panelWidth.snapTo(wantOpen ? overlayW : 0F);
			overlayPresence.snapTo(wantOpen ? 1F : 0F);
		}else {
			shellWidth.target = holdOpenLayout ? shellTargetW : baseContentW;
			shellCenter.target = holdOpenLayout ? finalLeftCx : 0F;
			discSlide.target = holdOpenLayout ? 0F : 1F;
			panelWidth.target = (wantOpen && overlayKind != null) ? overlayW : 0F;
			overlayPresence.target = wantOpen ? 1F : 0F;
			shellWidth.update(dt);
			shellCenter.update(dt);
			discSlide.update(dt);
			panelWidth.update(dt);
			overlayPresence.update(dt);
		}
		boolean justFinishedClosing = false;
		if(!wantOpen && overlayKind != null && overlayClosing && panelWidth.value <= 0.75F) {
			if(overlayKind == Overlay.KILL) killSnapshot = null;
			overlayKind = null;
			prevOverlayKind = null;
			infoSwap = 1F;
			activeOverlayW = 0F;
			overlayClosing = false;
			overlayReturning = true;
			justFinishedClosing = true;
			panelWidth.snapTo(0F);
			overlayPresence.snapTo(0F);
			if(!targetPresent) { targetEntity = null; targetEntityId = -1; prevTargetSnapshot = null; }
		}
		if(!wantOpen && overlayReturning && !justFinishedClosing && overlayKind == null
				&& shellWidth.settled() && shellCenter.settled() && discSlide.settled()) {
			overlayReturning = false;
		}
		if(infoSwap < 1F) {
			// 每帧最多按 45ms 推进：即使游戏刚发生长卡顿，恢复后仍会把这次页面切换完整播完，不会一帧跳到结尾。
			infoSwap = Math.min(1F, infoSwap + Math.min(dt, 0.045F) / INFO_SWAP_SECONDS);
			if(infoSwap >= 1F) prevOverlayKind = null;
		}
		if(targetSwap < 1F) {
			// 多目标切换：旧目标内容淡出、新目标从另一侧滑入并逐渐清晰；同样按帧限速，卡顿后也能完整播放。
			targetSwap = Math.min(1F, targetSwap + Math.min(dt, 0.045F) / TARGET_SWAP_SECONDS);
			if(targetSwap >= 1F) prevTargetSnapshot = null;
		}

		float presence = clamp01(overlayPresence.value);
		float textSwapP = textSwapActive ? clamp01((now - textSwapStartNanos) / (float) TEXT_SWAP_NANOS) : 1F;
		if(textSwapP >= 1F) { textSwapActive = false; textSwapTrackChanged = false; }
		updateDiscFlip(dt);
		float discFlipP = 1F;
		float cdModeP = 1F;
		if(cdModeTransition) {
			cdModeP = clamp01((now - cdModeTransitionStartNanos) / (float) CD_MODE_SWITCH_NANOS);
			if(cdModeP >= 1F) cdModeTransition = false;
		}
		updateLyrics(nvg, tv, now, dt, Math.max(120F, sr.getScaledWidth() / Math.max(0.2F, sc) - 16F));
		float heartBeat = (float) Math.pow(Math.max(0F, Math.sin(timeSec * 2.4 * Math.PI)), 3.0);

		// ===== 并行几何：全程统一高度 40、统一圆角 14；左壳/右板贴着同一个 6px 间隙各自伸缩 =====
		float shellW = Math.max(36F, shellWidth.value);
		float shellCx = shellCenter.value;
		float shellLeft = shellCx - shellW * 0.5F;
		float shellRight = shellCx + shellW * 0.5F;
		float shellTop = 0F;
		float shellH = BASE_H;
		// 左侧主胶囊始终正常显示 CD/品牌图标。
		float cdAlpha = 1F;
		float panelRawW = overlayKind != null ? Math.max(0F, panelWidth.value) : 0F;
		boolean panelVisible = overlayKind != null && panelRawW > 0.6F;
		// 宽度太小时按 28px 圆角种子呈现并随实际宽度淡入淡出；长出后再由弹簧接管真实宽度。
		float panelW = panelVisible ? Math.max(PANEL_SEED_W, panelRawW) : 0F;
		float panelBgAlpha = panelVisible ? clamp01(panelRawW / PANEL_SEED_W) : 0F;
		// 面板还没长到能容纳整块内容时先不显示内部文字/心形，收起时也在被裁剪前整块淡出。
		float panelContentFit = 0F;
		if(panelVisible && overlayKind != null && activeOverlayW > 1F) {
			float fitA, fitB;
			if(overlayClosing) {
				// 收起：内容透明度随面板宽度一路缩到种子宽平滑降到 0，不再剩 30% 透明就突然消失。
				fitA = PANEL_SEED_W;
				fitB = Math.max(PANEL_SEED_W + 16F, activeOverlayW * 0.88F);
			}else {
				fitA = activeOverlayW * 0.80F;
				fitB = activeOverlayW * 0.95F;
			}
			float fit = clamp01((panelRawW - fitA) / Math.max(0.01F, fitB - fitA));
			panelContentFit = fit * fit * (3F - 2F * fit);
		}
		float panelLeft = shellRight + CAPSULE_GAP;
		float panelTop = 0F;
		float panelH = BASE_H;
		float panelRight = panelLeft + panelW;
		float curveH = BASE_H;
		float leftExtent = Math.max(1F, -shellLeft);
		float rightExtent = panelVisible ? Math.max(shellRight, panelRight) : Math.max(1F, shellRight);
		float totalW = leftExtent + rightExtent;
		float totalH = curveH + LYRIC_RESERVE;
		float normalDiscCx = -baseContentW * 0.5F + PAD + DISC_D * 0.5F;
		float discSlideNow = Math.max(-0.04F, Math.min(1.04F, discSlide.value));
		float cdCx = shellCx + normalDiscCx * discSlideNow;
		float cdCy = BASE_H * 0.5F;
		boolean editing = isEditing() || isDragging();
		boolean legacyReset = getRawHeight() < 30F;
		setWidth((int) Math.ceil(totalW));
		setHeight((int) Math.ceil(totalH));
		float screenW = sr.getScaledWidth();
		// 绘制锚点用浮点精确值：命中框/编辑框仍用整数 setX，但正常渲染不能受 setX 的四舍五入影响，
		// 否则 leftExtent 随弹簧变化时，锚点每帧在 ±0.5 逻辑像素间跳，缩放后会把独立歌词条带着抖。
		float drawAnchorX;
		if(!hasPosition() || legacyReset) {
			if(Float.isNaN(centerAnchorFrac)) centerAnchorFrac = 0.5F;
			centerAnchorFrac = clamp(centerAnchorFrac, 0.1F, 0.9F);
			float anchorPx = centerAnchorFrac * screenW;
			wasEditing = editing;
			setX(Math.round(anchorPx - leftExtent * sc));
			setY(6);
			drawAnchorX = editing ? getX() + leftExtent * sc : anchorPx;
		}else if(editing) {
			wasEditing = true;
			float anchorPx = getX() + leftExtent * sc;
			centerAnchorFrac = clamp01(anchorPx / Math.max(1F, screenW));
			drawAnchorX = anchorPx;
		}else {
			if(wasEditing || Float.isNaN(centerAnchorFrac)) {
				float anchorPx = getX() + leftExtent * sc;
				centerAnchorFrac = clamp01(anchorPx / Math.max(1F, screenW));
				wasEditing = false;
			}
			float anchorPx = centerAnchorFrac * screenW;
			setX(Math.round(anchorPx - leftExtent * sc));
			drawAnchorX = anchorPx;
		}
		float boxX = getX(), boxY = getY();

		// ===== 各组件速度与方向性雾化参数 =====
		float vCenter = shellCenter.velocity;
		float vWidth = shellWidth.velocity;
		float vShellLeft = vCenter - vWidth * 0.5F;
		float vFpsText = vCenter + vWidth * 0.5F;
		float vPanelLeft = vCenter + vWidth * 0.5F;
		float shellExpand = clamp01((shellW - CD_ONLY_W) / Math.max(1F, baseContentW - CD_ONLY_W));
		// 普通文字只在主胶囊足够宽时显示：展开时提前模糊淡出，回归时等胶囊基本展开再淡入，避免被壳边裁成残字。
		float shellFit = easeOutCubic(clamp01((shellExpand - 0.25F) / 0.45F));
		float returnReveal = easeOutCubic(clamp01((shellExpand - 0.78F) / 0.22F));
		float contentVis;
		if(overlayClosing) contentVis = 0F;
		else if(overlayReturning) contentVis = returnReveal;
		else contentVis = (1F - presence) * shellFit;
		float normalAlpha = contentVis;
		float textMotion = clamp01((Math.abs(vShellLeft) + Math.abs(vFpsText)) / 1040F);
		float normalBlur = presence * 1.15F + textMotion * 0.16F;
		float infoIn = presence;
		float infoBlur = (1F - infoIn) * 0.95F + clamp01(Math.abs(vPanelLeft) / 520F) * 0.22F;
		float infoContentAlpha = infoIn * panelContentFit;
		// 歌词条完全独立：目标/低血量展开、收起或回归时都不跟着上方普通内容一起隐藏。
		float lyricVis = clamp01(lyricAlpha);
		float lyricBlur = clamp01(Math.abs(lyricRowVel) / 640F) * 0.35F;
		boolean hasLyricText = !lyricTarget.isEmpty() || !lyricPrev.isEmpty();
		float dangerAmt = 0F;
		float dangerPulse = 0.76F + 0.24F * heartBeat;
		if(overlayKind == Overlay.LOW_HEALTH) dangerAmt = presence * dangerPulse;
		else if(prevOverlayKind == Overlay.LOW_HEALTH && infoSwap < 1F) dangerAmt = (1F - easeInOutCubic(clamp01(infoSwap / 0.8F))) * dangerPulse;
		float dangerLeft = overlayKind == Overlay.LOW_HEALTH ? dangerAmt : lowBadgeAlpha * (0.52F + 0.48F * heartBeat);
		float dangerRight = overlayKind == Overlay.LOW_HEALTH ? dangerAmt : 0F;
		morphEdgeFlash = clamp01(Math.abs(vCenter) / 11F);

		if(tabListFade <= 0.0001F) {
			// 完全隐藏时不提交任何绘制；沙粒模拟继续推进，恢复时不会卡在旧帧。
			if(!sandParticles.isEmpty()) {
				nvg.save();
				nvg.setAlpha(0F);
				drawSandParticles(nvg, now);
				nvg.restore();
			}
			return;
		}
		// 让位动画期间不登记背景模糊，避免下一帧在主屏（尤其 Tab 列表上）留下错位的模糊块。
		if(st.blurRequest && tabListHide <= 0F) {
			if(shellW > 1.2F && shellH > 1.2F) {
				HudBackdropBlur.request(drawAnchorX + shellLeft * sc, boxY + shellTop * sc,
					shellW * sc, shellH * sc, Math.min(CAPSULE_RADIUS, Math.min(shellW, shellH) * 0.5F) * sc);
			}
			if(panelVisible && panelBgAlpha > 0.35F && panelW > 1.2F) {
				HudBackdropBlur.request(drawAnchorX + panelLeft * sc, boxY + panelTop * sc,
					panelW * sc, panelH * sc, Math.min(CAPSULE_RADIUS, Math.min(panelW, panelH) * 0.5F) * sc);
			}
			if(lyricVis > 0.02F && hasLyricText) {
				float rowX = -lyricRowW * 0.5F;
				HudBackdropBlur.request(drawAnchorX + rowX * sc, boxY + (BASE_H + LYRIC_GAP) * sc, lyricRowW * sc, LYRIC_H * sc, LYRIC_H * 0.5F * sc);
			}
		}

		// ===== 锚点局部坐标系：所有元素统一随 HUD 缩放 =====
		nvg.save();
		nvg.setAlpha(tabListFade);
		nvg.translate(drawAnchorX, boxY - tabEase * TAB_HIDE_LIFT * sc);
		NanoVG.nvgScale(nvg.getContext(), sc, sc);
		ensureHeartSprites(nvg);

		// 左卡片外壳（普通胶囊 / 收缩中的 CD 卡片）与右侧独立信息胶囊，全程同一高度与圆角。
		drawCapsuleBg(nvg, st, shellLeft, shellTop, shellW, shellH, now, false, dangerLeft, CAPSULE_RADIUS, 1F);
		if(panelVisible) {
			drawCapsuleBg(nvg, st, panelLeft, panelTop, panelW, panelH, now, true, dangerRight, CAPSULE_RADIUS, panelBgAlpha);
		}
		// 普通页：只在自己壳内裁剪；透明度/模糊/横向拖影随壳的弹簧速度连续变化。
		if(normalAlpha > 0.012F && shellW > 2F && shellH > 2F) {
			nvg.save();
			nvg.scissor(shellLeft + 1F, shellTop + 1F, Math.max(0.5F, shellW - 2F), Math.max(0.5F, shellH - 2F));
			skipInnerClip = true;
			drawNormalPage(nvg, st, shellLeft, shellTop, shellW, shellH, tv, now, textSwapP, discFlipP, 0F, normalBlur, 0F, normalAlpha, vShellLeft, vFpsText);
			skipInnerClip = false;
			nvg.restore();
		}
		// 旧主文字化成沙粒：即使普通内容已淡出，沙粒仍会在主胶囊范围内继续散开消失。
		if(!sandParticles.isEmpty() && shellW > 2F && shellH > 2F) {
			nvg.save();
			nvg.scissor(shellLeft + 1F, shellTop + 1F, Math.max(0.5F, shellW - 2F), Math.max(0.5F, shellH - 2F));
			drawSandParticles(nvg, now);
			nvg.restore();
		}else {
			sandLastUpdateNanos = now;
		}

		// 信息页：目标/低血量内容在自己的胶囊里由模糊变清晰，收起时反向模糊淡出。
		if(panelVisible && overlayKind != null && infoContentAlpha > 0.012F && panelW > 2.2F && panelH > 2.2F) {
			nvg.save();
			nvg.scissor(panelLeft + 1.2F, panelTop + 1.2F, Math.max(0.5F, panelW - 2.4F), Math.max(0.5F, panelH - 2.4F));
			float infoDy = 1.8F * (1F - infoIn);
			float infoScale = 1F - 0.016F * (1F - infoIn);
			float pcx = panelLeft + panelW * 0.5F, pcy = panelH * 0.5F;
			nvg.save();
			nvg.translate(pcx, pcy + infoDy);
			NanoVG.nvgScale(nvg.getContext(), infoScale, infoScale);
			nvg.translate(-pcx, -pcy);
			float infoDirX = Math.abs(vPanelLeft) > 4F ? -Math.signum(vPanelLeft) : 0F;
			float infoMotion = clamp01(Math.abs(vPanelLeft) / 520F);
			skipInnerClip = true;
			drawInfoPageMist(nvg, st, tv, panelLeft, panelTop, panelW, panelH, now, infoContentAlpha, infoBlur, heartBeat, infoDirX, infoMotion);
			skipInnerClip = false;
			nvg.restore();
			nvg.restore();
		}

		// 光盘本体只画一次，始终位于最上层。
		drawCdDisc(nvg, st, tv, now, discFlipP, cdCx, cdCy, cdModeP, cdModeTransition, cdModeFromCd, cdAlpha);
		// 击杀礼花不裁剪在面板里：可以飞出胶囊边缘，再整体被 HUD 坐标系裁掉；切到新目标时随旧页面一起快速淡出。
		boolean killFx = overlayKind == Overlay.KILL || (prevOverlayKind == Overlay.KILL && infoSwap < 1F) || (prevTargetSnapshot != null && prevTargetSnapshot.killPage && targetSwap < 1F);
		if(killFx && panelVisible) {
			float fxAlpha;
			if(overlayKind == Overlay.KILL) fxAlpha = clamp01(presence);
			else if(prevTargetSnapshot != null && prevTargetSnapshot.killPage && targetSwap < 1F) fxAlpha = clamp01(1F - easeInOutCubic(targetSwap));
			else fxAlpha = clamp01(1F - easeInOutCubic(clamp01(infoSwap / 0.55F)));
			drawKillConfetti(nvg, panelLeft + panelW * 0.5F, panelTop + panelH * 0.5F, panelW, panelH, now, fxAlpha);
		}
		// 自身残血且右侧正在显示目标/击杀面板时：左侧 CD 卡加红色心跳外环 + 血量数字徽标，不和右侧信息面板互斥。
		if(lowBadgeAlpha > 0.02F && lowHealth) {
			drawLowBadge(nvg, st, cdCx, cdCy, lowBadgeAlpha, heartBeat, now);
		}

		// 歌词条：独立宽度与位置；展开时随 presence 模糊淡出，收起时模糊淡入，条形自身随宽度变化拖影。
		if(lyricVis > 0.015F && hasLyricText) {
			float lyricTop = BASE_H + LYRIC_GAP;
			drawLyricRow(nvg, st, 0F, lyricTop, lyricRowW, LYRIC_H, lyricVis, now, lyricBlur);
		}
		nvg.restore();
	}

	/** 自身残血且右侧显示目标/击杀面板时：左侧 CD 卡加红色心跳环 + 原版心形血量数字徽标。 */
	private void drawLowBadge(NanoVGManager nvg, HudStyle st, float cx, float cy, float alpha, float heartbeat, long now) {
		if(mc.thePlayer == null || alpha <= 0.02F) return;
		float a = clamp01(alpha);
		float pulse = 0.5F + 0.5F * heartbeat;
		float r = DISC_D * 0.5F;
		Color red = new Color(255, 76, 82, 255);
		float ringA = 0.42F + 0.58F * pulse;
		nvg.drawArc(cx, cy, r + 4.3F, 0F, 360F, 1.7F, withAlpha(red, Math.round(225F * a * ringA)));
		nvg.drawArc(cx, cy, r + 4.3F + (1F - ringA) * 3F, 0F, 360F, 1.0F, withAlpha(red, Math.round(95F * a * (1F - ringA))));
		String hp = fmtHp(mc.thePlayer.getHealth());
		float fs = 7.2F;
		float tw = nvg.getTextWidth(hp, fs, Fonts.DEMIBOLD);
		float hw = 7.0F;
		float bw = tw + hw + 3F + 10F;
		float bh = 12F;
		float bx = cx - bw * 0.5F, by = cy + 7.4F;
		nvg.drawRoundedRect(bx + 0.3F, by + 0.8F, bw, bh, bh * 0.5F, new Color(0, 0, 0, Math.round(120F * a)));
		nvg.drawRoundedRect(bx, by, bw, bh, bh * 0.5F, withAlpha(new Color(186, 28, 38), Math.round(240F * a)));
		nvg.drawOutlineRoundedRect(bx + 0.35F, by + 0.35F, bw - 0.7F, bh - 0.7F, Math.max(1F, bh * 0.5F - 0.35F), 0.7F, withAlpha(new Color(255, 205, 205), Math.round(120F * a)));
		drawHeart(nvg, bx + 5F + hw * 0.5F, by + bh * 0.5F, hw, heartFullId, a);
		nvg.drawTextMid(hp, bx + 5F + hw + 3F, by + bh * 0.5F + 0.1F, withAlpha(Color.WHITE, Math.round(250F * a)), fs, Fonts.DEMIBOLD);
	}

	/** CD 光盘本体（封面/品牌图标 + 进度环/旋转弧），完整绘制在 (cx, cy)。 */
	private void drawCdDisc(NanoVGManager nvg, HudStyle st, TrackView tv, long now, float discFlipP, float cx, float cy, float cdModeP, boolean cdModeTransition, boolean cdModeFromCd, float alpha) {
		boolean cdNow = showCdNow && musicSetting.isToggled() && tv != null && tv.hasTrack;
		if(discFlipActive) {
			TrackView discTrack = discFlipYaw >= discFlipSwapYaw ? discFlipPendingTrack : discFlipShownTrack;
			if(discTrack == null) discTrack = tv;
			DiscFlip flip = computeDiscFlipAngle(discFlipYaw);
			drawLeadingDisc(nvg, st, discTrack, cx, cy, DISC_D * 0.5F, now, alpha, flip, cdNow || discFlipActive);
		}else if(cdModeTransition && cdModeP < 1F) {
			float e = easeInOutCubic(cdModeP);
			float angle = (float) Math.PI * e;
			DiscFlip flip = new DiscFlip();
			flip.scaleX = Math.max(0.06F, Math.abs((float) Math.cos(angle)));
			flip.scaleY = 1F + 0.05F * (float) Math.sin(Math.PI * cdModeP);
			flip.liftY = -2.4F * (float) Math.sin(Math.PI * cdModeP);
			boolean cdPhase = cdModeP >= 0.5F ? !cdModeFromCd : cdModeFromCd;
			drawLeadingDisc(nvg, st, tv, cx, cy, DISC_D * 0.5F, now, alpha, flip, cdPhase);
		}else {
			drawLeadingDisc(nvg, st, tv, cx, cy, DISC_D * 0.5F, now, alpha, null, cdNow);
		}
	}

	/** 翻页接缝：柔和折缝阴影 + 极细高光，随翻页进度从下往上移动，给滚动翻页增加层次。 */
	/** 绘制信息页（目标/低血量）；低血与目标互相切换时做完整的旧页上滑模糊淡出、新页自下滑上并由模糊变清晰。 */
	private void drawInfoPageMist(NanoVGManager nvg, HudStyle st, TrackView tv, float x, float y, float w, float h, long now, float alpha, float blur, float heartbeat, float motionDirX, float motionStrength) {
		float a = clamp01(alpha);
		if(a <= 0.012F) return;
		if(infoSwap < 1F && prevOverlayKind != null && overlayKind != null) {
			float s = clamp01(infoSwap);
			float oldT = easeInOutCubic(clamp01(s / 0.52F));
			float newT = easeOutCubic(clamp01((s - 0.14F) / 0.86F));
			float oldA = a * (1F - oldT);
			float newA = a * newT;
			float pcx = x + w * 0.5F, pcy = y + h * 0.5F;
			if(oldA > 0.012F) {
				nvg.save();
				nvg.translate(pcx, pcy - 3.2F * oldT);
				float oldScale = 1F - 0.025F * oldT;
				NanoVG.nvgScale(nvg.getContext(), oldScale, oldScale);
				nvg.translate(-pcx, -pcy);
				drawInfoKind(nvg, prevOverlayKind, st, tv, x, y, w, h, now, oldA, Math.min(1F, blur + oldT * 0.75F), heartbeat, 0F, 0F);
				nvg.restore();
			}
			if(newA > 0.012F) {
				nvg.save();
				nvg.translate(pcx, pcy + 3.4F * (1F - newT));
				float inScale = 1F - 0.025F * (1F - newT);
				NanoVG.nvgScale(nvg.getContext(), inScale, inScale);
				nvg.translate(-pcx, -pcy);
				drawInfoKind(nvg, overlayKind, st, tv, x, y, w, h, now, newA, Math.min(1F, blur + (1F - newT) * 0.85F), heartbeat, motionDirX, motionStrength);
				nvg.restore();
			}
		}else if(overlayKind != null) {
			drawInfoKind(nvg, overlayKind, st, tv, x, y, w, h, now, a, blur, heartbeat, motionDirX, motionStrength);
		}
	}

	private void drawInfoKind(NanoVGManager nvg, Overlay kind, HudStyle st, TrackView tv, float x, float y, float w, float h, long now, float alpha, float blur, float heartbeat, float motionDirX, float motionStrength) {
		if(kind == Overlay.TARGET) {
			// 收起途中仍绘制最后的目标信息并由外层按进度淡出，避免外壳里先空一截。
			if(targetEntity == null) return;
			drawTargetPanel(nvg, st, tv, x, y, w, h, now, alpha, x, w, blur, motionDirX, motionStrength);
		}else if(kind == Overlay.KILL) {
			if(killSnapshot == null) return;
			drawKillPanel(nvg, st, x, y, w, h, now, alpha, blur, killSnapshot, x, w, motionDirX, motionStrength);
		}else if(kind == Overlay.LOW_HEALTH) {
			if(mc.thePlayer == null) return;
			drawLowHealthPanel(nvg, st, x, y, w, h, now, alpha, heartbeat, x, w, blur, motionDirX, motionStrength);
		}
	}

	/** 翻页时叠多层由外到内收紧的柔和雾团（全部限制在胶囊内部），用于遮盖翻页中缝与硬边。 */
	/** CD 被推出去时的交界雾化：两层横向柔雾叠在分离缝上。 */
	/** 分离阶段的主胶囊外壳：圆角矩形减去一个内凹圆孔（圆孔贴着被推出的 CD 圆盘），并按 HUD 主题填充/描边。 */
	/** 生成“圆角矩形减去圆形缺口”的闭合多边形：右侧保持圆角，左侧为贴合 CD 圆盘的内凹弧。 */
	/** 按 HUD 主题绘制胶囊外壳；alphaMul 用于右侧信息胶囊以圆角种子淡入/淡出。 */
	private void drawCapsuleBg(NanoVGManager nvg, HudStyle st, float x, float y, float w, float h, long now, boolean rightCapsule, float dangerAmt, float radius, float alphaMul) {
		if(w <= 1F || h <= 1F) return;
		float am = clamp01(alphaMul);
		if(am <= 0.008F) return;
		radius = Math.max(0F, Math.min(radius, Math.min(w, h) * 0.5F));
		if(st.vanilla) {
			// 与 HUDMod.drawBackground 的原版主题逐项一致：相同强度阴影 + 相同半透明黑底，不额外提亮/加描边。
			// 阴影透明度随 alphaMul 连续缩放：右侧胶囊淡入/淡出时阴影不会在阈值处突然出现或消失。
			if(am > 0.004F) {
				nvg.save();
				nvg.setAlpha(am * tabListFade);
				nvg.drawShadow(x, y, w, h, radius, 7);
				nvg.restore();
			}
			nvg.drawRoundedRect(x, y, w, h, radius, scaleAlpha(st.fillTop, am));
			if(dangerAmt > 0.001F) {
				float da = clamp01(dangerAmt);
				// 低血量面板：红色内晕 + 加粗红描边，独立于目标信息，一眼能看出是自己在危险。
				nvg.drawRoundedRect(x, y, w, h, radius, new Color(214, 38, 48, Math.round(52F * da * am)));
				nvg.drawGradientOutlineRoundedRect(x - 0.15F, y - 0.15F, w + 0.3F, h + 0.3F, Math.max(1F, radius + 0.15F), 1.0F, withAlpha(new Color(255, 205, 208), Math.round(90F * da * am)), withAlpha(new Color(255, 205, 208), Math.round(55F * da * am)));
				Color d = new Color(255, 92, 99, 255);
				nvg.drawGradientOutlineRoundedRect(x + 0.35F, y + 0.35F, w - 0.7F, h - 0.7F, Math.max(1F, radius - 0.35F), 1.7F, withAlpha(d, Math.round(250F * da * am)), withAlpha(d, Math.round(190F * da * am)));
			}
			return;
		}
		if(am > 0.004F) {
			nvg.save();
			nvg.setAlpha(am * tabListFade);
			if(st.glow || st.vanillaGlow || st.outlineGlow) {
				nvg.drawGradientShadow(x, y + 0.8F, w, h, radius, st.raw1, st.raw2);
			}else if(st.outline) {
				nvg.drawShadow(x - 1F, y - 0.5F, w + 2F, h + 2F, radius + 1F, 5);
			}else {
				nvg.drawShadow(x, y + 1F, w, h, radius, (st.dark || st.light) ? 4 : 5);
			}
			nvg.restore();
		}
		if(st.outline || st.outlineGlow) {
			nvg.drawGradientOutlineRoundedRect(x - 0.8F, y - 0.8F, w + 1.6F, h + 1.6F, radius + 0.8F, 1.4F, scaleAlpha(st.raw1, am), scaleAlpha(st.raw2, am));
		}
		Color fillA = scaleAlpha(st.fillTop, am), fillB = scaleAlpha(st.fillBottom, am);
		if(st.gradientFill) {
			nvg.drawGradientRoundedRect(x, y, w, h, radius, fillA, fillB);
		}else {
			nvg.drawRoundedRect(x, y, w, h, radius, fillA);
		}
		Color edgeA = withAlpha(mix(st.accent1, Color.WHITE, 0.25F), 150);
		Color edgeB = withAlpha(st.accent2, 85);
		if(dangerAmt > 0.001F) {
			float da = clamp01(dangerAmt);
			nvg.drawRoundedRect(x, y, w, h, radius, new Color(214, 38, 48, Math.round(48F * da * am)));
			Color d = new Color(255, 92, 99, 255);
			edgeA = mix(edgeA, withAlpha(d, 248), da);
			edgeB = mix(edgeB, withAlpha(d, 190), da);
			nvg.drawGradientOutlineRoundedRect(x + 0.3F, y + 0.3F, w - 0.6F, h - 0.6F, Math.max(1F, radius - 0.3F), 1.2F, withAlpha(d, Math.round(250F * da * am)), withAlpha(d, Math.round(190F * da * am)));
		}
		if(morphEdgeFlash > 0.02F) {
			float f = clamp01(morphEdgeFlash);
			edgeA = withAlpha(mix(edgeA, Color.WHITE, 0.22F * f), clampAlpha(edgeA.getAlpha() + Math.round(28F * f)));
			edgeB = withAlpha(mix(edgeB, Color.WHITE, 0.15F * f), clampAlpha(edgeB.getAlpha() + Math.round(16F * f)));
		}
		edgeA = scaleAlpha(edgeA, am);
		edgeB = scaleAlpha(edgeB, am);
		if(st.outline || st.outlineGlow) {
			nvg.drawOutlineRoundedRect(x + 0.7F, y + 0.7F, w - 1.4F, h - 1.4F, Math.max(1F, radius - 0.7F), 0.5F, new Color(0, 0, 0, 36));
		}else {
			nvg.drawGradientOutlineRoundedRect(x + 0.4F, y + 0.4F, w - 0.8F, h - 0.8F, Math.max(1F, radius - 0.4F), 0.85F, edgeA, edgeB);
		}
	}

	/** 普通页内容（标题/歌曲/FPS）；文字按各自运动方向拖影，透明度/模糊/拖影随壳弹簧连续变化。 */
	private void drawNormalPage(NanoVGManager nvg, HudStyle st, float x, float y, float w, float h, TrackView tv, long now, float textP, float discFlipP, float discAlpha, float extraBlur, float extraDy, float alpha, float titleVelX, float fpsVelX) {
		boolean swappingText = textSwapActive && textP < 1F;
		float sandCy = y + h * 0.5F;
		float sandTextX = x + TEXT_X;
		float sandFpsW = getFpsSlotWidth(nvg);
		float sandTextLimit = Math.max(24F, x + w - PAD - sandTextX - (sandFpsW > 0F ? sandFpsW + 9F : 0F));
		String curTitle = safe(titleSetting.getText()).trim();
		String curSong = tv != null && tv.hasTrack ? safe(tv.title) : "";
		boolean hadOldText = !sandLastTitle.isEmpty() || !sandLastSong.isEmpty();
		if(swappingText && textSwapTrackChanged) {
			// 换歌：旧文字不再直接淡出，而是化成沙粒散开；新文字再干净淡入。
			if(sandConsumedSwapStart != textSwapStartNanos) {
				spawnSandBurst(nvg, sandLastTitle, sandLastSong, sandLastHasSong, sandTextX, sandCy, sandTextLimit, st.ink, st.sub);
				sandConsumedSwapStart = textSwapStartNanos;
				sandLastBurstNanos = now;
			}
		}else {
			boolean textChanged = sandLastSeenNanos != 0L && hadOldText && (!curTitle.equals(sandLastTitle) || !curSong.equals(sandLastSong));
			boolean fadingOut = sandLastAlpha > 0.45F && alpha < sandLastAlpha - 0.055F;
			if(textChanged || (fadingOut && now - sandLastBurstNanos > 280000000L)) {
				spawnSandBurst(nvg, sandLastTitle, sandLastSong, sandLastHasSong, sandTextX, sandCy, sandTextLimit, st.ink, st.sub);
				sandLastBurstNanos = now;
			}
		}
		sandLastTitle = curTitle;
		sandLastSong = curSong;
		sandLastHasSong = !curSong.isEmpty();
		sandLastAlpha = alpha;
		sandLastSeenNanos = now;
		if(alpha <= 0.015F) return;
		float trail = swappingText ? (float) Math.sin(Math.PI * clamp01(textP)) : 0F;
		if(swappingText && textSwapTrackChanged) {
			float ease = easeOutCubic(textP);
			drawBaseText(nvg, st, tv, x, y, w, h, now, ease * alpha, (1F - ease) + extraBlur, 2.2F * (1F - ease) + extraDy, 0F, -1F, trail, 0F, trail);
		}else {
			float titleDirX = Math.abs(titleVelX) > 4F ? -Math.signum(titleVelX) : 0F;
			float titleStrength = clamp01(Math.abs(titleVelX) / 520F);
			float fpsDirX = Math.abs(fpsVelX) > 4F ? -Math.signum(fpsVelX) : 0F;
			float fpsStrength = clamp01(Math.abs(fpsVelX) / 520F);
			drawBaseText(nvg, st, tv, x, y, w, h, now, alpha, extraBlur, extraDy, titleDirX, 0F, titleStrength, fpsDirX, fpsStrength);
		}
	}

	/** 旧文字化为细沙：沿文字区域取样，左→右错峰起尘，向下轻飘并逐渐透明。 */
	private void spawnSandBurst(NanoVGManager nvg, String title, String song, boolean hadSong, float textX, float cy, float textLimit, Color ink, Color sub) {
		boolean hasTitle = title != null && !title.isEmpty();
		if(hasTitle) {
			spawnSandRow(nvg, nvg.getLimitText(title, 9.6F, Fonts.DEMIBOLD, textLimit), textX, hadSong ? cy - 4.4F : cy, textLimit, 9.6F, Fonts.DEMIBOLD, ink);
		}
		if(hadSong && song != null && !song.isEmpty()) {
			if(hasTitle) {
				spawnSandRow(nvg, nvg.getLimitText(song, 7.4F, Fonts.MEDIUM, textLimit), textX, cy + 5.4F, textLimit, 7.4F, Fonts.MEDIUM, sub);
			}else {
				spawnSandRow(nvg, nvg.getLimitText(song, 8.8F, Fonts.MEDIUM, textLimit), textX, cy, textLimit, 8.8F, Fonts.MEDIUM, sub);
			}
		}
	}

	private void spawnSandRow(NanoVGManager nvg, String text, float startX, float centerY, float maxW, float fs, Font font, Color base) {
		if(text == null || text.isEmpty()) return;
		float width = Math.min(maxW, nvg.getTextWidth(text, fs, font));
		if(width < 1.2F) return;
		int count = (int) Math.min(120F, Math.max(14F, width * 0.62F));
		for(int i = 0; i < count && sandParticles.size() < 420; i++) {
			SandParticle p = new SandParticle();
			float rx = (float) Math.random() * width;
			p.x = startX + rx;
			p.y = centerY - fs * 0.5F + (float) Math.random() * fs;
			p.vx = (rx / width - 0.5F) * 14F + ((float) Math.random() - 0.5F) * 8F;
			p.vy = -8F + (float) Math.random() * 14F;
			p.gravity = 22F + (float) Math.random() * 16F;
			p.size = 0.65F + (float) Math.random() * 1.15F;
			p.delay = (rx / width) * 0.16F + (float) Math.random() * 0.035F;
			p.age = 0F;
			p.maxLife = 0.55F + (float) Math.random() * 0.40F;
			float bright = (float) Math.random();
			Color grain = bright > 0.72F ? mix(base, Color.WHITE, 0.28F) : (bright < 0.22F ? mix(base, Color.BLACK, 0.22F) : base);
			p.color = withAlpha(grain, Math.round(base.getAlpha() * (0.62F + 0.32F * (float) Math.random())));
			sandParticles.add(p);
		}
	}

	private void drawSandParticles(NanoVGManager nvg, long now) {
		if(sandParticles.isEmpty()) { sandLastUpdateNanos = now; return; }
		if(sandLastUpdateNanos == 0L) sandLastUpdateNanos = now;
		float dt = Math.min(0.05F, Math.max(0F, (now - sandLastUpdateNanos) / 1000000000F));
		sandLastUpdateNanos = now;
		for(int i = sandParticles.size() - 1; i >= 0; i--) {
			SandParticle p = sandParticles.get(i);
			p.age += dt;
			if(p.age > p.delay + p.maxLife) { sandParticles.remove(i); continue; }
			if(p.age < p.delay) continue;
			p.x += p.vx * dt;
			p.y += p.vy * dt;
			p.vy += p.gravity * dt;
			p.vx *= (1F - 1.6F * dt);
			float t = clamp01((p.age - p.delay) / p.maxLife);
			float a = (1F - t) * (1F - t) * clamp01(t * 14F);
			int alpha = Math.round(p.color.getAlpha() * a);
			if(alpha > 2) nvg.drawRect(p.x, p.y, p.size, p.size, withAlpha(p.color, alpha));
		}
	}

	private void drawBaseText(NanoVGManager nvg, HudStyle st, TrackView tv, float capsuleX, float capsuleY, float capsuleW, float capsuleH, long now, float alpha, float blur, float dy, float trailDirX, float trailDirY, float trailStrength, float fpsDirX, float fpsStrength) {
		if(alpha <= 0.01F) return;
		float cy = capsuleY + capsuleH * 0.5F + dy;
		float textX = capsuleX + TEXT_X;
		float right = capsuleX + capsuleW - PAD;
		// 布局用按位数固定的预留槽宽（同位数帧率跳动时槽宽不变，不会挤左边文字）；
		// 绘制位置用实际宽度，保证文字贴右对齐。
		float fpsW = getFpsSlotWidth(nvg);
		float fpsDrawW = getFpsTextWidth(nvg);
		float textLimit = Math.max(24F, right - textX - (fpsW > 0F ? fpsW + 9F : 0F));
		String custom = titleSetting.getText();
		custom = custom == null ? "" : custom.trim();
		boolean hasCustom = !custom.isEmpty();
		boolean hasSong = tv != null && tv.hasTrack && !safe(tv.title).isEmpty();
		String song = hasSong ? safe(tv.title) : "";
		float textEnd = textX;
		if(hasCustom) {
			// 有自定义文字：保持原来的两行/单行布局。
			float topY = hasSong ? cy - 4.4F : cy;
			drawBlurTextMidMotion(nvg, nvg.getLimitText(custom, 9.6F, Fonts.DEMIBOLD, textLimit), textX, topY, st.ink, 9.6F, Fonts.DEMIBOLD, blur, alpha, trailDirX, trailDirY, trailStrength);
			textEnd = textX + Math.min(textLimit, nvg.getTextWidth(custom, 9.6F, Fonts.DEMIBOLD));
			if(hasSong) {
				drawBlurTextMidMotion(nvg, nvg.getLimitText(song, 7.4F, Fonts.MEDIUM, textLimit), textX, cy + 5.4F, st.sub, 7.4F, Fonts.MEDIUM, blur, alpha, trailDirX, trailDirY, trailStrength);
				textEnd = Math.max(textEnd, textX + Math.min(textLimit, nvg.getTextWidth(song, 7.4F, Fonts.MEDIUM)));
			}
		}else if(hasSong) {
			// 自定义文字为空时歌名单独一行垂直居中，不再保留空白第一行。
			drawBlurTextMidMotion(nvg, nvg.getLimitText(song, 8.8F, Fonts.MEDIUM, textLimit), textX, cy, st.sub, 8.8F, Fonts.MEDIUM, blur, alpha, trailDirX, trailDirY, trailStrength);
			textEnd = textX + Math.min(textLimit, nvg.getTextWidth(song, 8.8F, Fonts.MEDIUM));
		}
		if(fpsSetting.isToggled()) {
			String fps = getFpsText();
			float fpsX = right - fpsDrawW;
			// 无文字时 FPS 紧挨圆盘右侧；有文字时保留间距，避免压到文字。
			if((!hasCustom && !hasSong) || fpsX >= textEnd + 8F) drawBlurTextMidMotion(nvg, fps, fpsX, cy, st.sub, 8.8F, Fonts.MEDIUM, blur, alpha * 0.95F, fpsDirX, 0F, fpsStrength);
		}
	}

	private void startDiscFlip(TrackView prevTrack, TrackView nextTrack) {
		if(!discFlipActive) {
			discFlipActive = true;
			discFlipYaw = 0F;
			discFlipVel = 0F;
			discFlipTargetYaw = 180F;
			discFlipSwapYaw = 90F;
			discFlipShownTrack = prevTrack;
			discFlipPendingTrack = nextTrack;
			return;
		}
		// 快速连切：不重置角度/速度，从当前翻面姿态继续。
		if(discFlipYaw < discFlipSwapYaw) {
			// 还没翻到新封面：把待显示的曲目换成最新这首，继续同一段翻转。
			discFlipPendingTrack = nextTrack;
		} else {
			// 已翻出新封面：再向前加半圈，并在下一个中点切到最新曲目。
			discFlipShownTrack = discFlipPendingTrack != null ? discFlipPendingTrack : prevTrack;
			discFlipPendingTrack = nextTrack;
			discFlipSwapYaw = discFlipTargetYaw + 90F;
			discFlipTargetYaw += 180F;
		}
	}

	private void updateDiscFlip(float dt) {
		if(!discFlipActive) return;
		dt = Math.min(dt, 0.25F);
		int steps = Math.max(1, Math.min(64, (int) Math.ceil(dt * 240F)));
		float h = dt / steps;
		for(int i = 0; i < steps; i++) {
			float accel = 200F * (discFlipTargetYaw - discFlipYaw) - 22.5F * discFlipVel;
			discFlipVel += accel * h;
			discFlipYaw += discFlipVel * h;
		}
		if(Math.abs(discFlipTargetYaw - discFlipYaw) < 0.06F && Math.abs(discFlipVel) < 0.6F) {
			discFlipYaw = 0F;
			discFlipVel = 0F;
			discFlipTargetYaw = 0F;
			discFlipSwapYaw = 0F;
			discFlipActive = false;
			discFlipShownTrack = null;
			discFlipPendingTrack = null;
		}
	}

	private DiscFlip computeDiscFlipAngle(float yaw) {
		DiscFlip f = new DiscFlip();
		float local = yaw - (float) Math.floor(yaw / 180F) * 180F;
		float rad = (float) Math.toRadians(local);
		float s = Math.abs((float) Math.sin(rad));
		f.scaleX = Math.max(0.03F, Math.abs((float) Math.cos(rad)));
		f.scaleY = 1F + 0.04F * s;
		f.liftY = -s * 2.4F;
		return f;
	}

	private void drawLeadingDisc(NanoVGManager nvg, HudStyle st, TrackView tv, float cx, float cy, float r,
			long now, float alpha, DiscFlip flip, boolean cdTrack) {
		if(alpha <= 0.01F) return;
		long ctx = nvg.getContext();
		nvg.save();
		if(flip != null && (Math.abs(flip.scaleX - 1F) > 0.001F || Math.abs(flip.scaleY - 1F) > 0.001F || Math.abs(flip.liftY) > 0.01F)) {
			nvg.translate(cx, cy + flip.liftY);
			NanoVG.nvgScale(ctx, Math.max(0.03F, flip.scaleX), Math.max(0.05F, flip.scaleY));
			nvg.translate(-cx, -cy);
		}
		if(cdTrack) {
			if(tv.cover != null) {
				nvg.drawRoundedTexture(tv.cover, cx - r, cy - r, r * 2F, r * 2F, r, alpha);
			}else {
				drawGradientDisc(nvg, cx, cy, r, withAlpha(st.vanilla ? new Color(255, 255, 255, 60) : st.accent1, Math.round(235F * alpha)),
						withAlpha(st.vanilla ? new Color(255, 255, 255, 28) : st.accent2, Math.round(235F * alpha)));
				nvg.drawCenteredTextMid(Icon.MUSIC, cx, cy, withAlpha(Color.WHITE, Math.round(245F * alpha)), r * 0.85F, Fonts.ICON);
			}
			nvg.drawArc(cx, cy, r * 0.34F, 0F, 360F, 0.7F, withAlpha(Color.WHITE, Math.round(70F * alpha)));
			nvg.drawArc(cx, cy, r - 1.2F, 205F, 262F, 1.0F, withAlpha(Color.WHITE, Math.round(100F * alpha)));
			Color ring = st.vanilla ? new Color(255, 255, 255, 205) : mix(st.accent1, Color.WHITE, 0.32F);
			float ra = alpha;
			nvg.drawArc(cx, cy, r + 2.1F, 0F, 360F, 0.8F, withAlpha(ring, Math.round(48F * ra)));
			float targetProgress = tv == null ? 0F : clamp01(tv.progress);
			// 进度环从 -90° 起点开始，每次进入 CD 状态时从 0 用缓出曲线扫到当前真实进度，不再一上来就整段硬切。
			float enterP = cdRingEnterNanos == 0L ? 1F : clamp01((now - cdRingEnterNanos) / (float) CD_RING_ENTER_NANOS);
			float enter = easeOutCubic(enterP);
			float progress = targetProgress * enter;
			if(progress > 0.002F) {
				float end = -90F + 360F * progress;
				float rr = r + 2.1F;
				// 圆头进度线：外层低透明柔光 + 细主线 + 两端圆帽，起点和尾巴不再是一截硬邦邦的方头线。
				nvg.drawArc(cx, cy, rr, -90F, end, 3.2F, withAlpha(ring, Math.round(46F * ra)));
				nvg.drawArc(cx, cy, rr, -90F, end, 1.3F, withAlpha(ring, Math.round(238F * ra * (0.55F + 0.45F * enter))));
				float capA = (float) Math.toRadians(-90F), capB = (float) Math.toRadians(end);
				float capR = 0.72F + 0.28F * enter;
				nvg.drawCircle(cx + (float) Math.cos(capA) * rr, cy + (float) Math.sin(capA) * rr, capR, withAlpha(ring, Math.round(225F * ra)));
				nvg.drawCircle(cx + (float) Math.cos(capB) * rr, cy + (float) Math.sin(capB) * rr, capR + 0.15F, withAlpha(Color.WHITE, Math.round(242F * ra)));
			}
		}else {
			// 品牌图标/提示图标：外圈缓慢旋转
			Color stateAccent = st.accent1;
			Color bg1, bg2, glyphColor;
			String glyph = Icon.SOAR;
			if(st.gradientFill || st.vanilla) {
				bg1 = new Color(255, 255, 255, Math.round(58F * alpha));
				bg2 = new Color(255, 255, 255, Math.round(26F * alpha));
				glyphColor = withAlpha(Color.WHITE, Math.round(248F * alpha));
			}else {
				bg1 = withAlpha(mix(stateAccent, Color.WHITE, 0.18F), Math.round(255F * alpha));
				bg2 = withAlpha(mix(stateAccent, Color.BLACK, 0.16F), Math.round(255F * alpha));
				glyphColor = withAlpha(Color.WHITE, Math.round(250F * alpha));
			}
			drawGradientDisc(nvg, cx, cy, r, bg1, bg2);
			nvg.drawCenteredTextMid(glyph, cx, cy, glyphColor, 11F, Fonts.ICON);
			Color ring = st.vanilla ? new Color(255, 255, 255, Math.round(140F * alpha)) : withAlpha(mix(stateAccent, Color.WHITE, 0.3F), Math.round(240F * alpha));
			nvg.drawArc(cx, cy, r + 2.6F, 0F, 360F, 0.65F, withAlpha(ring, Math.round(42F * alpha)));
			// 用连续计时并对 360° 取模，避免旧代码每 100 秒从 9500° 跳回 0° 造成顿挫
			float spin = (float) (((now - ringEpochNanos) / 1000000000.0D * 95.0D) % 360.0D);
			float rArc = r + 2.6F;
			nvg.drawArc(cx, cy, rArc, spin, spin + 105F, 1.25F, withAlpha(ring, Math.round(215F * alpha)));
			// 两端都用圆帽收尾，尾端不再是斜切的直线边。
			double angTail = Math.toRadians(spin);
			double ang = Math.toRadians(spin + 105F);
			nvg.drawCircle(cx + (float) Math.cos(angTail) * rArc, cy + (float) Math.sin(angTail) * rArc, 0.72F, withAlpha(ring, Math.round(215F * alpha)));
			nvg.drawCircle(cx + (float) Math.cos(ang) * rArc, cy + (float) Math.sin(ang) * rArc, 0.72F, withAlpha(Color.WHITE, Math.round(225F * alpha)));
		}
		nvg.restore();
	}

	/** 目标面板：多目标切换时旧目标快照向一侧淡出，新目标从另一侧滑入并由模糊变清晰；面板宽度由弹簧平滑过渡。 */
	private void drawTargetPanel(NanoVGManager nvg, HudStyle st, TrackView tv, float x, float y, float w, float h, long now, float ease, float visX, float visW, float extraBlur, float motionDirX, float motionStrength) {
		if(targetEntity == null && prevTargetSnapshot == null) return;
		if(targetSwap < 1F && prevTargetSnapshot != null && targetEntity != null) {
			float s = clamp01(targetSwap);
			float oldT = easeInOutCubic(clamp01(s / 0.50F));
			float newT = easeOutCubic(clamp01((s - 0.12F) / 0.88F));
			float pcx = x + w * 0.5F, pcy = y + h * 0.5F;
			if(oldT < 0.999F) {
				nvg.save();
				nvg.translate(pcx - 4.6F * oldT, pcy - 1.4F * oldT);
				float os = 1F - 0.022F * oldT;
				NanoVG.nvgScale(nvg.getContext(), os, os);
				nvg.translate(-pcx, -pcy);
				drawTargetPage(nvg, st, x, y, w, h, now, ease * (1F - oldT), visX, visW, Math.min(1F, extraBlur + oldT * 0.72F), 0F, 0F, prevTargetSnapshot);
				nvg.restore();
			}
			if(newT > 0.012F) {
				nvg.save();
				nvg.translate(pcx + 5.2F * (1F - newT), pcy + 2.0F * (1F - newT));
				float ns = 1F - 0.022F * (1F - newT);
				NanoVG.nvgScale(nvg.getContext(), ns, ns);
				nvg.translate(-pcx, -pcy);
				drawTargetPage(nvg, st, x, y, w, h, now, ease * newT, visX, visW, Math.min(1F, extraBlur + (1F - newT) * 0.85F), 0F, 0F, null);
				nvg.restore();
			}
		}else {
			drawTargetPage(nvg, st, x, y, w, h, now, ease, visX, visW, extraBlur, motionDirX, motionStrength, null);
		}
	}

	/** 绘制一页目标内容：snap 不为空时画旧目标快照，否则画当前目标实体。 */
	private void drawTargetPage(NanoVGManager nvg, HudStyle st, float x, float y, float w, float h, long now, float ease, float visX, float visW, float extraBlur, float motionDirX, float motionStrength, TargetSnapshot snap) {
		if(snap != null && snap.killPage) {
			drawKillPanel(nvg, st, x, y, w, h, now, ease, extraBlur, snap, visX, visW, motionDirX, motionStrength);
			return;
		}
		EntityLivingBase te = targetEntity;
		if(snap == null && te == null) return;
		float cy = y + h * 0.5F;
		float contentX = x + PAD + 1F;
		boolean hasAvatar = snap != null ? snap.player : (te instanceof AbstractClientPlayer);
		if(hasAvatar) {
			float avatarAlpha = clamp01(ease);
			ResourceLocation skin = snap != null ? snap.skin : (mc.getTextureManager() != null && te instanceof AbstractClientPlayer ? ((AbstractClientPlayer) te).getLocationSkin() : null);
			if(avatarAlpha > 0.012F && skin != null) {
				nvg.drawPlayerHead(skin, contentX, cy - TARGET_AVATAR_SIZE * 0.5F, TARGET_AVATAR_SIZE, TARGET_AVATAR_SIZE, 6.5F, avatarAlpha);
			}
			contentX += TARGET_AVATAR_SIZE + TARGET_AVATAR_GAP;
		}
		float right = x + w - PAD - 1F;
		float avail = Math.max(20F, right - contentX);
		String name = snap != null ? snap.name : targetName(te);
		String hpText = snap != null ? snap.hpText : (fmtHp(te.getHealth()) + " / " + fmtHp(te.getMaxHealth()));
		float hp = snap != null ? snap.hp : te.getHealth(), max = snap != null ? snap.maxHp : te.getMaxHealth();
		String distText = snap != null ? snap.distText : String.format(Locale.ROOT, "%.1f m", mc.thePlayer == null ? 0F : mc.thePlayer.getDistanceToEntity(te));
		float a1 = ease;
		if(a1 <= 0.012F) return;
		float clipLeft = Math.max(x + 1.5F, visX + 1.5F);
		float clipRight = Math.min(x + w - 1.5F, visX + visW - 1.5F);
		if(clipRight - clipLeft < 0.5F) return;
		nvg.save();
		if(!skipInnerClip) nvg.scissor(clipLeft, y + 1.5F, Math.max(1F, clipRight - clipLeft), Math.max(1F, h - 3F));
		float distW = nvg.getTextWidth(distText, 7.4F, Fonts.MEDIUM);
		float nameLimit = Math.max(18F, avail - distW - 8F);
		float topY = cy - 10.4F;
		String limitedName = nvg.getLimitText(name, 9.4F, Fonts.DEMIBOLD, nameLimit);
		drawBlurTextMidMotion(nvg, limitedName, contentX, topY + 0.6F, new Color(0, 0, 0, 150), 9.4F, Fonts.DEMIBOLD, extraBlur, a1 * 0.8F, motionDirX, 0F, motionStrength);
		drawBlurTextMidMotion(nvg, limitedName, contentX, topY, st.ink, 9.4F, Fonts.DEMIBOLD, extraBlur, a1, motionDirX, 0F, motionStrength);
		drawBlurTextMidMotion(nvg, distText, right - distW, topY + 0.3F, st.sub, 7.4F, Fonts.MEDIUM, extraBlur, a1 * 0.95F, motionDirX, 0F, motionStrength);
		float heartsY = cy + 6.2F;
		if(snap != null) {
			boolean flash = now - snap.damageNanos < DAMAGE_FLASH_NANOS && snap.oldHp > snap.hp + 0.01F;
			drawHeartRow(nvg, contentX, heartsY, snap.hp, snap.maxHp, snap.oldHp, flash, snap.damageNanos, now, a1);
		}else {
			drawTargetHearts(nvg, contentX, heartsY, te, now, a1);
		}
		float hpW = nvg.getTextWidth(hpText, 8.2F, Fonts.DEMIBOLD);
		float hpX = right - hpW;
		drawBlurTextMidMotion(nvg, hpText, hpX + 0.45F, heartsY + 0.6F, new Color(0, 0, 0, 170), 8.2F, Fonts.DEMIBOLD, extraBlur, a1 * 0.85F, motionDirX, 0F, motionStrength);
		drawBlurTextMidMotion(nvg, hpText, hpX, heartsY, new Color(255, 255, 255, 246), 8.2F, Fonts.DEMIBOLD, extraBlur, a1, motionDirX, 0F, motionStrength);
		nvg.restore();
	}

	/** 击杀提示页：爆破式弹出文字 + 下划线扫开；礼花粒子在 drawKillConfetti 里单独画，可以飞出胶囊。 */
	private void drawKillPanel(NanoVGManager nvg, HudStyle st, float x, float y, float w, float h, long now, float ease, float extraBlur, TargetSnapshot snap, float visX, float visW, float motionDirX, float motionStrength) {
		if(snap == null) return;
		float a = clamp01(ease);
		if(a <= 0.012F) return;
		float clipLeft = Math.max(x + 1.5F, visX + 1.5F);
		float clipRight = Math.min(x + w - 1.5F, visX + visW - 1.5F);
		if(clipRight - clipLeft < 0.5F) return;
		nvg.save();
		if(!skipInnerClip) nvg.scissor(clipLeft, y + 1.5F, Math.max(1F, clipRight - clipLeft), Math.max(1F, h - 3F));
		long elapsed = Math.max(0L, now - killStartNanos);
		float t = clamp01(elapsed / 460000000F);
		float pop = 0.86F + 0.14F * easeOutBack(t);
		float alphaIn = easeOutCubic(clamp01(t / 0.72F));
		float textA = a * alphaIn;
		float pcx = x + w * 0.5F, pcy = y + h * 0.5F;
		String prefix = "你杀死了";
		String name = snap.name == null ? "" : snap.name;
		float prefixSize = 8.8F, nameSize = 11.4F;
		float avail = Math.max(40F, w - PAD * 2F - 4F);
		float prefixW = nvg.getTextWidth(prefix + " ", prefixSize, Fonts.DEMIBOLD);
		name = nvg.getLimitText(name, nameSize, Fonts.DEMIBOLD, Math.max(24F, avail - prefixW));
		float nameW = nvg.getTextWidth(name, nameSize, Fonts.DEMIBOLD);
		float totalW = prefixW + nameW;
		float startX = pcx - totalW * 0.5F;
		float ty = pcy - 2.2F;
		float blurTotal = clamp01(extraBlur + (1F - easeOutCubic(clamp01(t / 0.8F))) * 0.55F);
		Color prefixCol = st.vanilla ? new Color(255, 204, 208, 255) : withAlpha(mix(st.accent1, Color.WHITE, 0.55F), 245);
		Color nameCol = st.vanilla ? Color.WHITE : mix(st.ink, Color.WHITE, 0.35F);
		nvg.save();
		nvg.translate(pcx, ty);
		NanoVG.nvgScale(nvg.getContext(), pop, pop);
		nvg.translate(-pcx, -ty);
		drawBlurTextMidMotion(nvg, prefix + " ", startX, ty, prefixCol, prefixSize, Fonts.DEMIBOLD, blurTotal, textA, motionDirX, 0F, motionStrength);
		drawBlurTextMidMotion(nvg, name, startX + prefixW, ty, nameCol, nameSize, Fonts.DEMIBOLD, blurTotal, textA, motionDirX, 0F, motionStrength);
		float barT = easeOutCubic(clamp01((elapsed - 110000000F) / 420000000F));
		float barW = totalW * 0.86F * barT;
		if(barW > 0.5F) {
			Color barCol = st.vanilla ? new Color(255, 224, 228, 235) : mix(st.accent1, Color.WHITE, 0.45F);
			float barY = pcy + 8.6F;
			Color bc = withAlpha(barCol, Math.round(barCol.getAlpha() * textA));
			nvg.drawRoundedRect(pcx - barW * 0.5F, barY, barW, 1.5F, 0.75F, bc);
			nvg.drawCircle(pcx - barW * 0.5F, barY + 0.75F, 1.1F, bc);
			nvg.drawCircle(pcx + barW * 0.5F, barY + 0.75F, 1.1F, bc);
		}
		nvg.restore();
		nvg.restore();
	}

	/** 击杀礼花：固定种子的确定性粒子从右侧面板向两侧上方喷射，带重力、旋转与渐隐；不影响重复渲染或截图。 */
	private void drawKillConfetti(NanoVGManager nvg, float cx, float cy, float w, float h, long now, float alpha) {
		float a = clamp01(alpha);
		if(a <= 0.01F) return;
		float t = (now - killStartNanos) / 1000000000F;
		if(t < 0F || t > 1.35F) return;
		long ctx = nvg.getContext();
		float flashT = clamp01(t / 0.42F);
		if(flashT < 1F) {
			drawRadialGlow(nvg, cx, cy - 2F, w * 0.42F + 26F * flashT, new Color(255, 212, 120, 255), (1F - flashT) * 0.30F * a);
		}
		Color[] palette = new Color[] { new Color(255, 214, 102), new Color(255, 108, 128), new Color(255, 152, 204), Color.WHITE, new Color(138, 214, 255), new Color(180, 255, 158) };
		float life = 1F - clamp01(t / 1.35F);
		float fade = a * life;
		for(int i = 0; i < 26; i++) {
			long seed = killStartNanos ^ (0x9E3779B97F4A7C15L * (i + 1));
			float r1 = ((seed >>> 1) & 0xFFFF) / 65535F;
			float r2 = ((seed >>> 17) & 0xFFFF) / 65535F;
			float r3 = ((seed >>> 33) & 0xFFFF) / 65535F;
			float r4 = ((seed >>> 49) & 0xFFFF) / 65535F;
			float side = (i & 1) == 0 ? -1F : 1F;
			float ox = cx + side * (w * 0.10F + r1 * w * 0.30F);
			float oy = cy - h * 0.30F - r2 * h * 0.16F;
			float vx = side * (38F + r3 * 105F) + (r4 - 0.5F) * 26F;
			float vy = -(82F + r2 * 120F) - r4 * 45F;
			float px = ox + vx * t;
			float py = oy + vy * t + 0.5F * 360F * t * t;
			float sz = 2.6F + r1 * 2.8F;
			float rot = (r2 - 0.5F) * 4F + (r3 - 0.5F) * 10F * t;
			Color base = palette[i % palette.length];
			int ca = Math.round(base.getAlpha() * fade * (0.55F + 0.45F * r3));
			if(ca <= 2) continue;
			nvg.save();
			nvg.translate(px, py);
			NanoVG.nvgRotate(ctx, rot);
			nvg.drawRoundedRect(-sz * 0.5F, -sz * 0.28F, sz, sz * 0.56F, sz * 0.20F, withAlpha(base, ca));
			nvg.restore();
		}
	}

	private void drawLowHealthPanel(NanoVGManager nvg, HudStyle st, float x, float y, float w, float h, long now, float ease, float heartbeat, float visX, float visW, float extraBlur, float motionDirX, float motionStrength) {
		float cy = y + h * 0.5F;
		float contentX = x + PAD + 1F;
		float right = x + w - PAD - 1F;
		float clipLeft = Math.max(x + 1.5F, visX + 1.5F);
		float clipRight = Math.min(x + w - 1.5F, visX + visW - 1.5F);
		if(clipRight - clipLeft < 0.5F) return;
		nvg.save();
		if(!skipInnerClip) nvg.scissor(clipLeft, y + 1.5F, Math.max(1F, clipRight - clipLeft), Math.max(1F, h - 3F));
		float pulse = 0.5F + 0.5F * heartbeat;
		// 左侧明显放大的原版红心：带心跳红色柔光，和“打别人”的目标面板一眼区分开。
		float iconSize = 13.5F + 1.6F * heartbeat;
		float iconCx = contentX + 8.5F;
		drawRadialGlow(nvg, iconCx, cy, 11.5F + 3.5F * pulse, new Color(255, 70, 82, 255), ease * (0.28F + 0.28F * heartbeat));
		drawHeart(nvg, iconCx, cy + 0.2F, iconSize, heartFullId, ease);
		float textX = contentX + 19F;
		String label = TranslateText.MEWISLAND_LOW_HEALTH.getText();
		String hpText = fmtHp(mc.thePlayer.getHealth()) + " / " + fmtHp(mc.thePlayer.getMaxHealth());
		float labelW = nvg.getTextWidth(label, 10.2F, Fonts.DEMIBOLD);
		float hpW = nvg.getTextWidth(hpText, 9.4F, Fonts.DEMIBOLD);
		float topY = cy - 10.4F;
		drawBlurTextMidMotion(nvg, label, textX, topY, new Color(255, 226, 228, 255), 10.2F, Fonts.DEMIBOLD, extraBlur, ease, motionDirX, 0F, motionStrength);
		drawBlurTextMidMotion(nvg, hpText, Math.max(textX + labelW + 7F, right - hpW), topY, new Color(255, 240, 240, 255), 9.4F, Fonts.DEMIBOLD, extraBlur, ease, motionDirX, 0F, motionStrength);
		drawPlayerHearts(nvg, textX, cy + 6.4F, now, ease);
		nvg.restore();
	}

	private void drawPlayerHearts(NanoVGManager nvg, float x, float cy, long now, float alpha) {
		float hp = mc.thePlayer.getHealth();
		float old = playerOldHealth;
		boolean flash = now - playerDamageNanos < DAMAGE_FLASH_NANOS && old > hp + 0.01F;
		drawHeartRow(nvg, x, cy, hp, mc.thePlayer.getMaxHealth(), old, flash, playerDamageNanos, now, alpha);
	}

	private void drawTargetHearts(NanoVGManager nvg, float x, float cy, EntityLivingBase te, long now, float alpha) {
		float hp = te.getHealth();
		float old = targetOldHealth;
		boolean flash = now - targetDamageNanos < DAMAGE_FLASH_NANOS && old > hp + 0.01F;
		drawHeartRow(nvg, x, cy, hp, te.getMaxHealth(), old, flash, targetDamageNanos, now, alpha);
	}

	private static int heartSlots(float maxHp) {
		if(maxHp <= 0F) return 10;
		return Math.max(1, Math.min(10, (int) Math.ceil(maxHp / 2.0F - 0.001F)));
	}

	private static float heartsWidthFor(float maxHp) {
		int slots = heartSlots(maxHp);
		return HEART_SIZE + HEART_SPACING * Math.max(0, slots - 1);
	}

	/** 原版心形：按最大生命值决定格数（玩家10格/史莱姆8格/牛5格）；每格先铺空心容器再叠整心/半心。
	 *  受伤时丢失的心形只做一次 160ms 的闪光淡出（半心级精度）并轻微上跳，不再在旧/新血量之间循环闪多次。 */
	private void drawHeartRow(NanoVGManager nvg, float x, float cy, float hp, float maxHp, float oldHp, boolean flash, long damageStartNanos, long now, float alpha) {
		if(alpha <= 0.01F) return;
		int slots = heartSlots(maxHp);
		long elapsed = Math.max(0L, now - damageStartNanos);
		boolean damaged = oldHp > hp + 0.001F && damageStartNanos > 0L;
		boolean flashing = flash && damaged && elapsed < DAMAGE_FLASH_NANOS;
		float flashT = flashing ? clamp01(elapsed / (float) DAMAGE_FLASH_NANOS) : 1F;
		float pulseDy = flashing ? (float) Math.sin(Math.PI * flashT) * (1F - flashT) * 1.1F : 0F;
		float rowCy = cy - pulseDy;
		for(int i = 0; i < slots; i++) {
			float hx = x + HEART_SIZE * 0.5F + i * HEART_SPACING;
			drawHeart(nvg, hx, rowCy, HEART_SIZE, heartEmptyId, alpha);
		}
		for(int i = 0; i < slots; i++) {
			float base = i * 2F;
			float units = hp - base;
			if(units <= 0.001F) continue;
			int img = units >= 1.5F ? heartFullId : heartHalfId;
			float hx = x + HEART_SIZE * 0.5F + i * HEART_SPACING;
			drawHeart(nvg, hx, rowCy, HEART_SIZE, img, alpha);
		}
		if(flashing) {
			float ghostAlpha = alpha * (1F - flashT) * (1F - flashT);
			if(ghostAlpha > 0.012F) {
				// 只补画这一击损失的心形部分，让它一次性淡出；之后直接使用当前血量，不再来回切旧血量。
				for(int i = 0; i < slots; i++) {
					float curU = clamp(hp - i * 2F, 0F, 2F);
					float oldU = clamp(oldHp - i * 2F, 0F, 2F);
					if(oldU <= curU + 0.001F) continue;
					float hx = x + HEART_SIZE * 0.5F + i * HEART_SPACING;
					int img = oldU >= 1.5F ? heartFullId : heartHalfId;
					drawHeart(nvg, hx, rowCy, HEART_SIZE, img, ghostAlpha);
				}
			}
		}
	}

	/** 始终从当前已启用资源包加载 textures/gui/icons.png；切换资源包后重新读取。 */
	private void ensureHeartSprites(NanoVGManager nvg) {
		Object rm = mc.getResourceManager();
		if(rm != heartResourceManager || heartReloadRequested) {
			heartReloadRequested = false;
			heartResourceManager = rm;
			heartSpritesTried = false;
			long ctx = nvg.getContext();
			try {
				if(heartFullId > 0) NanoVG.nvgDeleteImage(ctx, heartFullId);
				if(heartHalfId > 0) NanoVG.nvgDeleteImage(ctx, heartHalfId);
				if(heartEmptyId > 0) NanoVG.nvgDeleteImage(ctx, heartEmptyId);
			} catch(Throwable ignored) {}
			heartFullId = -1; heartHalfId = -1; heartEmptyId = -1;
		}
		if(!heartSpritesTried) {
			heartSpritesTried = true;
			try {
				InputStream is = mc.getResourceManager().getResource(new ResourceLocation("textures/gui/icons.png")).getInputStream();
				BufferedImage sheet = ImageIO.read(is);
				try { is.close(); } catch(Throwable ignored) {}
				if(sheet == null) return;
				heartEmptyId = createNvgRegionImage(nvg, sheet, 16, 0, 9, 9);
				heartFullId = createNvgRegionImage(nvg, sheet, 52, 0, 9, 9);
				heartHalfId = createNvgRegionImage(nvg, sheet, 61, 0, 9, 9);
			} catch(Throwable ignored) {}
		}
	}

	private int createNvgRegionImage(NanoVGManager nvg, BufferedImage sheet, int sx, int sy, int w, int h) {
		java.nio.ByteBuffer bb = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4);
		for(int y = 0; y < h; y++) {
			for(int x = 0; x < w; x++) {
				int p = (sx + x < 0 || sy + y < 0 || sx + x >= sheet.getWidth() || sy + y >= sheet.getHeight()) ? 0 : sheet.getRGB(sx + x, sy + y);
				bb.put((byte) ((p >> 16) & 0xFF));
				bb.put((byte) ((p >> 8) & 0xFF));
				bb.put((byte) (p & 0xFF));
				bb.put((byte) ((p >> 24) & 0xFF));
			}
		}
		bb.flip();
		return NanoVG.nvgCreateImageRGBA(nvg.getContext(), w, h, 0, bb);
	}

	private void drawHeart(NanoVGManager nvg, float cx, float cy, float size, int imageId, float alpha) {
		if(alpha <= 0.01F) return;
		if(imageId <= 0) {
			nvg.drawRoundedRect(cx - size * 0.4F, cy - size * 0.35F, size * 0.8F, size * 0.7F, size * 0.2F, withAlpha(new Color(220, 40, 50), Math.round(230F * alpha)));
			return;
		}
		long ctx = nvg.getContext();
		NVGPaint paint = NVGPaint.calloc();
		NanoVG.nvgImagePattern(ctx, cx - size * 0.5F, cy - size * 0.5F, size, size, 0F, imageId, clamp01(alpha), paint);
		NanoVG.nvgBeginPath(ctx);
		NanoVG.nvgRect(ctx, cx - size * 0.5F, cy - size * 0.5F, size, size);
		NanoVG.nvgFillPaint(ctx, paint);
		NanoVG.nvgFill(ctx);
		NanoVG.nvgClosePath(ctx);
		paint.free();
	}

	private void updateLyrics(NanoVGManager nvg, TrackView tv, long now, float dt, float maxRowW) {
		Object data = null;
		if(musicSetting.isToggled() && tv.hasTrack && tv.id > 0L) {
			if(lyricTrackId != tv.id) {
				lyricTrackId = tv.id;
				lyricsData = null;
				lyricsFetching = false;
				lastLyricFetchAttemptNanos = 0L;
				// 快速切歌时保留上一句歌词到新歌词加载完成，再按句做模糊淡入淡出，避免歌词条闪断。
			}
			if(lyricsData == null && !lyricsFetching && now - lastLyricFetchAttemptNanos > 5000000000L) {
				lastLyricFetchAttemptNanos = now;
				lyricsFetching = true;
				final long fid = tv.id;
				Multithreading.runAsync(() -> {
					Object fetched = null;
					try { fetched = DangoMusicApi.fetchLyrics(fid); } catch(Throwable ignored) {}
					if(lyricTrackId == fid) {
						lyricsData = fetched;
						lyricsFetching = false;
					}
				});
			}
			data = lyricsData;
		}else if(!tv.hasTrack) {
			lyricTrackId = -1L;
			lyricsData = null;
			lyricsFetching = false;
		}
		String newText = "";
		float newProgress = 0F;
		String[] newChars = null;
		long[] newStarts = null, newEnds = null;
		long newPosMs = lyricPosMs;
		if(data != null) {
			long posMs = DangoMusicApi.positionMs();
			DangoMusicApi.LyricReading r = DangoMusicApi.readLyric(data, posMs);
			if(r != null && r.text != null && !r.text.trim().isEmpty()) {
				newText = r.text.trim();
				newProgress = clamp01(r.progress);
				newChars = r.chars;
				newStarts = r.charStartMs;
				newEnds = r.charEndMs;
				newPosMs = posMs;
			}
		}
		if(newText.isEmpty() && tv.hasTrack && musicSetting.isToggled()) {
			String fallback = safe(DangoMusicApi.currentLyricLine()).trim();
			if(!fallback.isEmpty()) { newText = fallback; newProgress = 0.45F; newChars = null; newStarts = null; newEnds = null; }
		}
		if(!newText.equals(lyricTarget)) {
			lyricPrev = lyricTarget;
			lyricPrevProgress = lyricProgress;
			lyricPrevChars = lyricChars;
			lyricPrevCharStartMs = lyricCharStartMs;
			lyricPrevCharEndMs = lyricCharEndMs;
			lyricTarget = newText;
			lyricChars = newChars != null ? newChars : new String[0];
			lyricCharStartMs = newStarts != null ? newStarts : new long[0];
			lyricCharEndMs = newEnds != null ? newEnds : new long[0];
			lyricLineChangedNanos = now;
			lyricProgress = newProgress;
			lyricPosMs = newPosMs;
		}else if(!newText.isEmpty()) {
			lyricProgress = newProgress;
			lyricPosMs = newPosMs;
			if(newChars != null && newChars.length == newText.length()) {
				lyricChars = newChars;
				lyricCharStartMs = newStarts;
				lyricCharEndMs = newEnds;
			}
		}
		// 目标/低血量展开时歌词条也保持显示，不再隐藏
		float targetAlpha = (musicSetting.isToggled() && tv.hasTrack && !lyricTarget.isEmpty()) ? 1F : 0F;
		lyricAlpha += (targetAlpha - lyricAlpha) * (1F - (float) Math.exp(-(targetAlpha > lyricAlpha ? 12F : 15F) * dt));
		if(lyricAlpha < 0.012F && lyricTarget.isEmpty()) {
			lyricPrev = "";
			lyricPrevChars = new String[0];
			lyricPrevCharStartMs = new long[0];
			lyricPrevCharEndMs = new long[0];
		}

		String cur = lyricTarget, prev = lyricPrev;
		float p = clamp01((now - lyricLineChangedNanos) / (float) LYRIC_SWAP_NANOS);
		lyricMaxTextW = Math.max(24F, maxRowW - 30F);
		float targetRowW;
		String widthLine = !cur.isEmpty() ? cur : prev;
		targetRowW = widthLine.isEmpty() ? 46F : nvg.getTextWidth(widthLine, 8.2F, Fonts.DEMIBOLD) + 30F;
		targetRowW = clamp(targetRowW, 38F, Math.max(120F, maxRowW));
		float prevRowW = lyricRowW;
		lyricRowW += (targetRowW - lyricRowW) * (1F - (float) Math.exp(-15F * dt));
		if(dt > 0.0001F) {
			float instVel = (lyricRowW - prevRowW) / dt;
			lyricRowVel += (instVel - lyricRowVel) * (1F - (float) Math.exp(-22F * dt));
		}else {
			lyricRowVel *= 0.8F;
		}
	}

	private void drawLyricRow(NanoVGManager nvg, HudStyle st, float centerX, float topY, float w, float h, float alpha, long now, float extraBlur) {
		float r = h * 0.5F;
		float rowX = centerX - w * 0.5F;
		nvg.save();
		nvg.setAlpha(clamp01(alpha) * tabListFade);
		if(st.gradientFill) {
			nvg.drawGradientRoundedRect(rowX, topY, w, h, r, withAlpha(st.raw1, 168), withAlpha(st.raw2, 168));
		}else {
			nvg.drawRoundedRect(rowX, topY, w, h, r, st.fillTop);
		}
		if(st.outline || st.outlineGlow) {
			nvg.drawGradientOutlineRoundedRect(rowX, topY, w, h, r, 0.9F, withAlpha(st.raw1, 185), withAlpha(st.raw2, 185));
		}else if(!st.vanilla) {
			nvg.drawOutlineRoundedRect(rowX + 0.4F, topY + 0.4F, w - 0.8F, h - 0.8F, Math.max(1F, r - 0.4F), 0.6F, withAlpha(st.accent1, 55));
		}
		Color noteColor = st.vanilla ? new Color(255, 255, 255, 225) : withAlpha(mix(st.accent1, st.ink, 0.35F), 235);
		nvg.drawCenteredTextMid(Icon.MUSIC, rowX + 7.8F, topY + h * 0.5F, noteColor, 6.8F, Fonts.ICON);

		String current = lyricTarget, previous = lyricPrev;
		if(current.isEmpty() && previous.isEmpty()) { nvg.restore(); return; }
		float textLimit = Math.max(12F, lyricMaxTextW);
		float cy = topY + h * 0.5F;
		float p = clamp01((now - lyricLineChangedNanos) / (float) LYRIC_SWAP_NANOS);
		Color hi = st.vanilla ? new Color(255, 255, 255, 255) : withAlpha(mix(st.ink, st.accent1, 0.22F), 255);
		long ctx = nvg.getContext();
		// 只把整条歌词限制在歌词条内部；逐字绘制本身不再用矩形裁剪切字。
		nvg.save();
		nvg.scissor(rowX + 11F, topY + 1F, Math.max(1F, w - 22F), Math.max(1F, h - 2F));
		if(!current.isEmpty() && !previous.isEmpty() && p < 1F) {
			// 旧句：轻微上浮 + 缩小 + 真正散焦模糊，后半程先完全退场；新句延后进入，从下方带一点回弹上浮并由模糊变清晰。
			float outRaw = clamp01(p / 0.62F);
			float outEase = easeInOutCubic(outRaw);
			if(outRaw < 0.997F) {
				float outAlpha = clamp01((1F - outRaw) / 0.52F);
				nvg.save();
				nvg.translate(centerX, cy);
				float os = 1F - 0.045F * outEase;
				NanoVG.nvgScale(ctx, os, os);
				nvg.translate(-centerX, -cy - 5.8F * outEase);
				drawKaraokeLine(nvg, previous, lyricPrevChars, lyricPrevCharStartMs, lyricPrevCharEndMs, lyricPosMs, lyricPrevProgress,
					centerX, cy, textLimit, hi, outAlpha, 1.7F * outEase + 0.05F);
				nvg.restore();
			}
			if(p > 0.27F) {
				float inRaw = clamp01((p - 0.27F) / 0.73F);
				float inEase = easeOutCubic(inRaw);
				float inAlpha = clamp01(inEase * 1.18F);
				nvg.save();
				nvg.translate(centerX, cy);
				float ns = 0.94F + 0.06F * inEase;
				NanoVG.nvgScale(ctx, ns, ns);
				nvg.translate(-centerX, -cy + 5.4F * (1F - inEase));
				drawKaraokeLine(nvg, current, lyricChars, lyricCharStartMs, lyricCharEndMs, lyricPosMs, lyricProgress,
					centerX, cy, textLimit, hi, inAlpha, 1.6F * (1F - inEase));
				nvg.restore();
			}
		}else if(!current.isEmpty()) {
			drawKaraokeLine(nvg, current, lyricChars, lyricCharStartMs, lyricCharEndMs, lyricPosMs, lyricProgress,
				centerX, cy, textLimit, hi, 1F, 0F);
		}else {
			float outP = easeInOutCubic(clamp01((now - lyricLineChangedNanos) / 320000000F));
			if(outP < 0.995F) {
				nvg.save();
				nvg.translate(centerX, cy);
				float os = 1F - 0.045F * outP;
				NanoVG.nvgScale(ctx, os, os);
				nvg.translate(-centerX, -cy - 5.2F * outP);
				drawKaraokeLine(nvg, previous, lyricPrevChars, lyricPrevCharStartMs, lyricPrevCharEndMs, lyricPosMs, lyricPrevProgress,
					centerX, cy, textLimit, hi, 1F - outP, 1.6F * outP + 0.05F);
				nvg.restore();
			}
		}
		nvg.restore();
		nvg.restore();
	}

	/** 多采样柔焦文字（保持原文字颜色，不叠白雾）：只给正在进出场的歌词用。 */
	private void drawLyricMidBlurred(NanoVGManager nvg, String text, float x, float y, Color c, float fs, float blur) {
		if(blur <= 0.05F) { nvg.drawTextMid(text, x, y, c, fs, Fonts.DEMIBOLD); return; }
		float rad = Math.min(2.7F, blur * 1.65F);
		int baseA = c.getAlpha();
		for(int iy = -1; iy <= 1; iy++) {
			for(int ix = -1; ix <= 1; ix++) {
				if(ix == 0 && iy == 0) continue;
				float w = (ix == 0 || iy == 0) ? 0.14F : 0.075F;
				int a = Math.round(baseA * w);
				if(a > 1) nvg.drawTextMid(text, x + ix * rad, y + iy * rad * 0.85F, withAlpha(c, a), fs, Fonts.DEMIBOLD);
			}
		}
		nvg.drawTextMid(text, x, y, withAlpha(c, Math.round(baseA * 0.30F)), fs, Fonts.DEMIBOLD);
	}

	private void drawLyricPenBlurred(NanoVGManager nvg, String text, float penX, float baseline, Color c, float fs, float blur) {
		if(blur <= 0.05F) { nvg.drawTextAtPen(text, penX, baseline, c, fs, Fonts.DEMIBOLD); return; }
		float rad = Math.min(2.5F, blur * 1.55F);
		int baseA = c.getAlpha();
		for(int iy = -1; iy <= 1; iy++) {
			for(int ix = -1; ix <= 1; ix++) {
				if(ix == 0 && iy == 0) continue;
				float w = (ix == 0 || iy == 0) ? 0.14F : 0.075F;
				int a = Math.round(baseA * w);
				if(a > 1) nvg.drawTextAtPen(text, penX + ix * rad, baseline + iy * rad * 0.85F, withAlpha(c, a), fs, Fonts.DEMIBOLD);
			}
		}
		nvg.drawTextAtPen(text, penX, baseline, withAlpha(c, Math.round(baseA * 0.30F)), fs, Fonts.DEMIBOLD);
	}

	/** 卡拉 OK 逐字歌词：未唱部分是半透明底字；已唱字符按各自时间戳逐个点亮（整字淡入，不再竖切字形），
	 *  当前正在唱的字（尤其是长音）带柔和的强调色泛光，让进度一眼可见。 */
	private void drawKaraokeLine(NanoVGManager nvg, String text, String[] chars, long[] starts, long[] ends, long positionMs, float fallbackProgress, float centerX, float y, float maxWidth, Color color, float alpha, float blur) {
		if(text == null || text.isEmpty() || alpha <= 0.012F) return;
		int len = text.length();
		boolean haveChars = chars != null && starts != null && ends != null && chars.length == len && starts.length == len && ends.length == len;
		float fs = 8.2F;
		StringBuilder fit = new StringBuilder();
		int fitCount = 0;
		for(int i = 0; i < len; i++) {
			String seg = haveChars ? (chars[i] == null ? "" : chars[i]) : text.substring(i, i + 1);
			String probe = fit.toString() + seg;
			if(i > 0 && nvg.getTextWidth(probe, fs, Fonts.DEMIBOLD) > maxWidth) break;
			fit.append(seg);
			fitCount = i + 1;
		}
		if(fitCount <= 0) return;
		boolean truncated = fitCount < len;
		int timedCount = fitCount;
		if(truncated) {
			int keep = fit.length();
			while(keep > 1 && nvg.getTextWidth(fit.substring(0, keep) + "…", fs, Fonts.DEMIBOLD) > maxWidth) keep--;
			fit.setLength(keep);
			timedCount = keep;
			fit.append("…");
		}
		String drawString = fit.toString();
		int drawLen = drawString.length();
		String[] drawSegs = new String[drawLen];
		boolean[] blank = new boolean[drawLen];
		for(int i = 0; i < drawLen; i++) {
			if(i < timedCount) {
				drawSegs[i] = haveChars ? (chars[i] == null ? "" : chars[i]) : text.substring(i, i + 1);
			}else {
				drawSegs[i] = "…";
			}
			blank[i] = drawSegs[i].isEmpty() || Character.isWhitespace(drawSegs[i].charAt(0));
		}
		float totalW = nvg.getTextWidth(drawString, fs, Fonts.DEMIBOLD);
		float startX = centerX - totalW * 0.5F;
		float pen0 = nvg.getTextPenLeft(drawString, startX, fs, Fonts.DEMIBOLD);
		float baseline = nvg.getTextBaseline(drawString, y, fs, Fonts.DEMIBOLD);
		float[] penX = new float[drawLen + 1];
		penX[0] = pen0;
		for(int i = 0; i < drawLen; i++) penX[i + 1] = pen0 + nvg.getTextAdvance(drawString.substring(0, i + 1), fs, Fonts.DEMIBOLD);
		float lineAlpha = clamp01(alpha);
		float[] light = new float[timedCount];
		int activeIdx = -1;
		float activeP = 0F;
		if(haveChars) {
			for(int i = 0; i < timedCount; i++) {
				if(blank[i]) { light[i] = 1F; continue; }
				if(positionMs < starts[i]) { light[i] = 0F; continue; }
				if(positionMs >= ends[i]) { light[i] = 1F; continue; }
				long span = Math.max(1L, ends[i] - starts[i]);
				float ramp = Math.min(150F, (float) span);
				light[i] = easeOutCubic(clamp01((positionMs - starts[i]) / Math.max(1F, ramp)));
				activeIdx = i;
				activeP = clamp01((positionMs - starts[i]) / (float) span);
			}
		}else {
			float fb = clamp01(fallbackProgress);
			int nonSpace = 0;
			for(int i = 0; i < timedCount; i++) if(!blank[i]) nonSpace++;
			float charPos = fb * Math.max(1, nonSpace);
			int passed = 0;
			for(int i = 0; i < timedCount; i++) {
				if(blank[i]) { light[i] = 1F; continue; }
				float d = charPos - passed;
				if(d <= 0F) { light[i] = 0F; }
				else if(d >= 1F) { light[i] = 1F; passed++; }
				else { light[i] = d; activeIdx = i; activeP = d; passed++; }
			}
		}
		// 整句未唱底字一次画完整，不裁切。
		Color dim = withAlpha(color, Math.round(color.getAlpha() * lineAlpha * 0.30F));
		if(dim.getAlpha() > 2) drawLyricMidBlurred(nvg, drawString, startX, y, dim, fs, blur);
		// 当前字泛光：长音时更强并带呼吸，只包住当前这个字。
		if(activeIdx >= 0 && activeIdx < timedCount && !blank[activeIdx] && lineAlpha > 0.02F) {
			String seg = drawSegs[activeIdx];
			float span = haveChars ? Math.max(1F, (float) (ends[activeIdx] - starts[activeIdx])) : 260F;
			float longNote = clamp01((span - 180F) / 520F);
			float pulse = 0.5F + 0.5F * (float) Math.sin(positionMs * 0.006D);
			float strength = (0.35F + 0.65F * longNote) * (0.55F + 0.45F * pulse);
			float rad = 0.8F + 1.0F * strength;
			Color glow = withAlpha(color, Math.round(color.getAlpha() * lineAlpha * (0.025F + 0.045F * strength)));
			if(glow.getAlpha() > 2) {
				for(int k = 0; k < 8; k++) {
					double ang = Math.PI * 2.0 * k / 8.0;
					drawLyricPenBlurred(nvg, seg, penX[activeIdx] + (float) Math.cos(ang) * rad, baseline + (float) Math.sin(ang) * rad * 0.85F, glow, fs, blur);
				}
				Color halo = withAlpha(color, Math.round(color.getAlpha() * lineAlpha * (0.012F + 0.02F * strength)));
				drawLyricPenBlurred(nvg, seg, penX[activeIdx] - rad * 1.25F, baseline, halo, fs, blur);
				drawLyricPenBlurred(nvg, seg, penX[activeIdx] + rad * 1.25F, baseline, halo, fs, blur);
			}
		}
		// 已唱字符逐个整字点亮。
		Color on = withAlpha(color, Math.round(color.getAlpha() * lineAlpha));
		for(int i = 0; i < timedCount; i++) {
			float lt = clamp01(light[i]);
			if(lt <= 0.015F || blank[i]) continue;
			Color shadow = new Color(0, 0, 0, Math.round(115F * lineAlpha * lt));
			if(shadow.getAlpha() > 2) drawLyricPenBlurred(nvg, drawSegs[i], penX[i] + 0.32F, baseline + 0.55F, shadow, fs, blur);
			drawLyricPenBlurred(nvg, drawSegs[i], penX[i], baseline, withAlpha(on, Math.round(on.getAlpha() * lt)), fs, blur);
		}
		if(truncated) {
			drawLyricPenBlurred(nvg, "…", penX[timedCount], baseline, withAlpha(on, Math.round(on.getAlpha() * 0.72F)), fs, blur);
		}
	}

	private void drawBlurTextMid(NanoVGManager nvg, String text, float x, float y, Color color, float size, Font font, float blur, float alpha) {
		if(text == null || text.isEmpty() || alpha <= 0.012F) return;
		// 干净的透明度渐变，不叠多点重影，避免文字发白起雾。
		nvg.drawTextMid(text, x, y, withAlpha(color, Math.round(color.getAlpha() * clamp01(alpha))), size, font);
	}

	private void drawGradientDisc(NanoVGManager nvg, float cx, float cy, float r, Color c1, Color c2) {
		long ctx = nvg.getContext();
		NVGPaint paint = NVGPaint.calloc();
		NanoVG.nvgBeginPath(ctx);
		NanoVG.nvgCircle(ctx, cx, cy, r);
		NanoVG.nvgLinearGradient(ctx, cx - r, cy - r, cx + r, cy + r, nvg.getColor(c1), nvg.getColor(c2), paint);
		NanoVG.nvgFillPaint(ctx, paint);
		NanoVG.nvgFill(ctx);
		paint.free();
	}

	/** 当前帧率文本：绘制和量宽共用同一份，140 帧到 46200 帧都能算准。 */
	private String getFpsText() {
		return Minecraft.getDebugFPS() + " FPS";
	}

	/** 当前帧率文本的实际宽度（关闭帧率显示时为 0）。以前固定按 "888 FPS" 预留，数字一多就被裁掉。 */
	private float getFpsTextWidth(NanoVGManager nvg) {
		return fpsSetting.isToggled() ? nvg.getTextWidth(getFpsText(), 8.8F, Fonts.MEDIUM) : 0F;
	}

	/**
	 * 帧率槽的预留宽度（布局用）：按「当前帧率的位数」算一个固定槽宽（每位取最宽的数字）。
	 * 这样 474→531 这种同位数帧率跳动时预留宽度不变，岛宽不抖、旁边文字也不被挤；
	 * 位数变了（99→100、9999→46200）槽宽才跟着改，岛宽弹簧自然伸缩，数字始终放得下。
	 */
	private float getFpsSlotWidth(NanoVGManager nvg) {
		if(!fpsSetting.isToggled()) return 0F;
		int digits = String.valueOf(Minecraft.getDebugFPS()).length();
		char widestChar = '0';
		float widest = 0F;
		for(char c = '0'; c <= '9'; c++) {
			float w = nvg.getTextWidth(String.valueOf(c), 8.8F, Fonts.MEDIUM);
			if(w > widest) { widest = w; widestChar = c; }
		}
		// 用「最宽数字重复 digits 位 + ' FPS'」整串量宽：单字墨迹宽不包含字符间距，整串才准。
		StringBuilder sb = new StringBuilder(digits + 4);
		for(int i = 0; i < digits; i++) sb.append(widestChar);
		sb.append(" FPS");
		return nvg.getTextWidth(sb.toString(), 8.8F, Fonts.MEDIUM);
	}

	private float computeBaseWidth(NanoVGManager nvg, TrackView tv, String customTitle) {
		String custom = customTitle == null ? "" : customTitle.trim();
		String song = tv != null && tv.hasTrack ? safe(tv.title) : "";
		boolean hasCustom = !custom.isEmpty();
		boolean hasSong = !song.isEmpty();
		float fpsW = getFpsSlotWidth(nvg);
		float fpsReserve = fpsW > 0F ? fpsW + 9F : 0F;
		if(!hasCustom && !hasSong) {
			// 没有自定义文字也没有歌名：不留文字槽，只按圆盘 + 右侧帧率贴合，中间不再留空。
			if(fpsW > 0F) return Math.max(CD_ONLY_W, PAD + DISC_D + 6F + fpsW + PAD);
			return CD_ONLY_W;
		}
		if(!hasCustom) {
			// 只有歌名：单行显示，字号与 drawBaseText 一致。
			float songOnlyW = Math.min(160F, nvg.getTextWidth(song, 8.8F, Fonts.MEDIUM));
			return clamp(TEXT_X + songOnlyW + fpsReserve + PAD, CD_ONLY_W, 310F);
		}
		float customW = Math.min(160F, nvg.getTextWidth(custom, 9.6F, Fonts.DEMIBOLD));
		float songW = Math.min(160F, nvg.getTextWidth(song, 7.4F, Fonts.MEDIUM));
		float textW = Math.max(Math.max(18F, customW), songW);
		return clamp(TEXT_X + textW + fpsReserve + PAD, 140F, 310F);
	}

	private float computeLowHealthPanelWidth(NanoVGManager nvg) {
		String label = TranslateText.MEWISLAND_LOW_HEALTH.getText();
		float labelW = nvg.getTextWidth(label, 10.2F, Fonts.DEMIBOLD);
		// 血量数字用固定预留宽度，回血/掉血时面板宽度不抖动
		float hpW = nvg.getTextWidth("000.0 / 000.0", 9.4F, Fonts.DEMIBOLD);
		float colW = Math.max(labelW + 7F + hpW, heartsWidthFor(mc.thePlayer == null ? 20F : mc.thePlayer.getMaxHealth()));
		return clamp(colW + 19F + PAD * 2F + 2F, 148F, 316F);
	}

	private float computeTargetPanelWidth(NanoVGManager nvg, EntityLivingBase te) {
		if(te == null) return 150F;
		String name = targetName(te);
		float nameW = Math.min(150F, nvg.getTextWidth(name, 9.4F, Fonts.DEMIBOLD));
		// 距离和血量数字用固定预留宽度，避免数字每跳一下胶囊宽度跟着抖动
		float distW = nvg.getTextWidth("000.0 m", 7.4F, Fonts.MEDIUM);
		float hpW = nvg.getTextWidth("000.0 / 000.0", 8.2F, Fonts.DEMIBOLD);
		float heartsW = heartsWidthFor(te.getMaxHealth());
		float avatarBlock = te instanceof AbstractClientPlayer ? TARGET_AVATAR_SIZE + TARGET_AVATAR_GAP : 0F;
		float colW = Math.max(Math.max(heartsW + 7F + hpW, 100F), Math.min(190F, Math.max(nameW, 44F) + 8F + distW));
		return clamp(colW + avatarBlock + PAD * 2F + 2F, 150F, 330F);
	}

	private static String targetName(EntityLivingBase te) {
		if(te instanceof AbstractClientPlayer) {
			// 玩家目标只取游戏档案里的正常玩家名，不拼接服务器显示名/队伍前缀（离线服常见正版绿勾前缀会显示成一长串）。
			try {
				String profileName = ((AbstractClientPlayer) te).getGameProfile() != null ? ((AbstractClientPlayer) te).getGameProfile().getName() : null;
				if(profileName == null || profileName.trim().isEmpty()) profileName = te.getName();
				String clean = sanitizeTargetName(profileName);
				if(!clean.isEmpty()) return clean;
			} catch(Throwable ignored) {}
		}
		try {
			String n = te.getDisplayName() == null ? "" : te.getDisplayName().getUnformattedText();
			n = sanitizeTargetName(n);
			if(!n.isEmpty()) return n;
		} catch(Throwable ignored) {}
		String fallback = sanitizeTargetName(te.getName());
		return fallback.isEmpty() ? "Target" : fallback;
	}

	/** 去掉旧版颜色格式符、控制字符和常见重复空白，保留正常名称文字。 */
	private static String sanitizeTargetName(String raw) {
		if(raw == null) return "";
		StringBuilder sb = new StringBuilder();
		boolean lastSpace = false;
		for(int i = 0; i < raw.length(); i++) {
			char ch = raw.charAt(i);
			if(ch == '\u00a7') { i++; continue; }
			if(ch < 32 || ch == 127 || Character.isISOControl(ch)) continue;
			if(Character.isWhitespace(ch) || ch == '\u00a0') {
				if(!lastSpace && sb.length() > 0) { sb.append(' '); lastSpace = true; }
				continue;
			}
			lastSpace = false;
			sb.append(ch);
		}
		while(sb.length() > 0 && sb.charAt(sb.length() - 1) == ' ') sb.deleteCharAt(sb.length() - 1);
		return sb.toString();
	}

	/** 胶囊运动残影：按弹簧速度沿运动方向叠出渐显渐隐的柔边残影，速度归零自动消失。 */
	/** 文字运动残影：朝着运动方向拖出几层越来越模糊、越来越淡的虚影，再画清晰正文。 */
	private void drawBlurTextMidMotion(NanoVGManager nvg, String text, float x, float y, Color color, float size, Font font, float blur, float alpha, float dirX, float dirY, float strength) {
		if(text == null || text.isEmpty() || alpha <= 0.012F) return;
		drawBlurTextMid(nvg, text, x, y, color, size, font, blur, alpha);
	}

	/** 柔边径向光晕：用于 CD 翻转横向拖影和掉血白色闪光。 */
	private void drawRadialGlow(NanoVGManager nvg, float cx, float cy, float r, Color color, float alpha) {
		if(alpha <= 0.005F || r <= 0.1F) return;
		long ctx = nvg.getContext();
		NVGPaint paint = NVGPaint.calloc();
		try {
			int a = clampAlpha(Math.round(color.getAlpha() * clamp01(alpha)));
			NanoVG.nvgBeginPath(ctx);
			NanoVG.nvgCircle(ctx, cx, cy, r);
			NanoVG.nvgRadialGradient(ctx, cx, cy, 0F, r, nvg.getColor(withAlpha(color, a)), nvg.getColor(withAlpha(color, 0)), paint);
			NanoVG.nvgFillPaint(ctx, paint);
			NanoVG.nvgFill(ctx);
			NanoVG.nvgClosePath(ctx);
		} finally {
			paint.free();
		}
	}

	private void drawDiscFlipSmear(NanoVGManager nvg, HudStyle st, float cx, float cy, float r, float flipScaleX, float alpha) {
		float s = clamp01((1F - Math.abs(flipScaleX)) * 2.2F);
		if(s <= 0.02F || alpha <= 0.01F) return;
		Color c = st.vanilla ? Color.WHITE : mix(st.accent1, Color.WHITE, 0.45F);
		long ctx = nvg.getContext();
		nvg.save();
		nvg.translate(cx, cy);
		NanoVG.nvgScale(ctx, 1.55F, 0.95F);
		nvg.translate(-cx, -cy);
		drawRadialGlow(nvg, cx, cy, r * 1.55F, c, 0.30F * s * alpha);
		nvg.restore();
	}

	/** 未钳制的线性插值：供弹簧进度使用，允许轻微过冲，收束后自然停在目标值。 */
	private static float lerpRaw(float a, float b, float t) {
		return a + (b - a) * t;
	}

	/** 向下翻页的折页阴影：一条带柔和渐变的阴影带随翻页从上扫到下，加极淡纸边高光。 */
	/** 翻页时中央胶囊上的高光带：非常克制的一层柔光，不再糊成大块白色。 */
	/** 两粒胶囊之间的通透细颈：很淡的同色玻璃质感，中间收腰，随间距平滑出现/拉细/消失。 */
	/** 第二阶段曲线：起步柔、末段缓慢收束（末速 0.85），让 CD 左推和右展尾段自然重叠。 */
	private static float pushCurve(float x) {
		x = clamp01(x);
		return 2.15F * x * x - 1.15F * x * x * x;
	}

	/** 第三阶段曲线：先柔和长出，末段明显减速（末速 0.38），主弹簧的极小过冲只作用在收尾的轻微回弹上。 */
	private static float growCurve(float x) {
		x = clamp01(x);
		return 2.62F * x * x - 1.62F * x * x * x;
	}

	private static String fmtHp(float h) {
		float r = Math.round(h);
		if(Math.abs(h - r) < 0.05F) return String.valueOf((int) r);
		return String.format(Locale.ROOT, "%.1f", h);
	}

	private static float easeInOutCubic(float x) {
		x = clamp01(x);
		return x < 0.5F ? 4F * x * x * x : 1F - (float) Math.pow(-2F * x + 2F, 3.0) / 2F;
	}

	private static float easeOutBack(float t) {
		float c1 = 1.70158F;
		float c3 = c1 + 1F;
		float u = clamp01(t) - 1F;
		return 1F + c3 * u * u * u + c1 * u * u;
	}

	private static float easeOutCubic(float x) {
		x = clamp01(x);
		float inv = 1F - x;
		return 1F - inv * inv * inv;
	}

	private static String safe(String s) { return s == null ? "" : s; }
	private static float clamp(float value, float min, float max) { return value < min ? min : (value > max ? max : value); }
	private static float clamp01(float value) { return value < 0F ? 0F : (value > 1F ? 1F : value); }
	private static int clampAlpha(int alpha) { return alpha < 0 ? 0 : (alpha > 255 ? 255 : alpha); }
	private static Color withAlpha(Color color, int alpha) { return new Color(color.getRed(), color.getGreen(), color.getBlue(), clampAlpha(alpha)); }
	private static Color scaleAlpha(Color color, float mul) { return withAlpha(color, Math.round(color.getAlpha() * clamp01(mul))); }
	private static Color mix(Color a, Color b, float t) {
		t = clamp01(t);
		return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t), (int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
	}
}