package me.eldodebug.soar.gui.mainmenu.impl;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.swing.JFileChooser;

import org.lwjgl.input.Keyboard;
import org.lwjgl.nanovg.NanoVG;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.util.UUIDTypeAdapter;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.mainmenu.GuiSoarMainMenu;
import me.eldodebug.soar.gui.mainmenu.MainMenuScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.LastMessageScene;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.gui.style.IslandDesign;
import me.eldodebug.soar.gui.style.SpringAnim;
import me.eldodebug.soar.logger.SoarLogger;
import me.eldodebug.soar.management.account.Account;
import me.eldodebug.soar.management.account.AccountManager;
import me.eldodebug.soar.management.account.AvatarManager;
import me.eldodebug.soar.management.account.AccountType;
import me.eldodebug.soar.management.account.cookie.CookieAuth;
import me.eldodebug.soar.management.account.cookie.CookieAuthException;
import me.eldodebug.soar.management.account.cookie.CookieParser;
import me.eldodebug.soar.management.account.cookie.TokenImporter;
import me.eldodebug.soar.management.account.microsoft.MicrosoftAuthentication;
import me.eldodebug.soar.management.account.microsoft.MicrosoftBrowserAuth;
import me.eldodebug.soar.management.file.FileManager;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.language.UiText;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Font;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import me.eldodebug.soar.ui.comp.impl.field.CompMainMenuTextBox;
import me.eldodebug.soar.utils.IOUtils;
import me.eldodebug.soar.utils.ImageUtils;
import me.eldodebug.soar.utils.Multithreading;
import me.eldodebug.soar.utils.file.FileUtils;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.ResourceLocation;

/**
 * Account overlay on the main menu.
 *
 * <p>Built from the exact same surfaces as the centre menu: pure translucent
 * black capsules, one soft shadow, white type and accent only on the active tab
 * and primary action. No separate glass material is introduced here.</p>
 */
public class AccountScene extends MainMenuScene {

	// A vertical stack of floating capsules at the left; nothing sits behind it.
	// One island: 40-high capsules, 14 radius, 9 padding, 24 disc, 6 gaps (reference geometry).
	private static final float CARD_W = 228F;
	private static final float PAD = IslandDesign.PAD;
	private static final float INNER = CARD_W - PAD * 2F;

	private static final float HEADER_H = IslandDesign.BASE_H;
	private static final float GAP = IslandDesign.GAP;
	private static final float TAB_Y = HEADER_H + GAP;
	private static final float TAB_H = IslandDesign.BASE_H;
	private static final float TAB_GAP = GAP;
	private static final float TAB_W = (INNER - TAB_GAP * 3F) / 4F;
	private static final float BODY_Y = TAB_Y + TAB_H + GAP;
	private static final float ROW_H = IslandDesign.BASE_H;
	private static final float BOTTOM_PAD = 10F;

	// Compact, content-sized tabs: every row is one 40-high capsule with a 6 gap.
	// Microsoft only needs the browser-login button (the 1/2/3 steps and the lock note are gone).
	private static final float MS_Y = BODY_Y, MS_H = ROW_H;
	private static final float MS_CARD_H = MS_Y + MS_H + BOTTOM_PAD;

	// Offline: self-describing name field (placeholder), optional skin, login button.
	private static final float OFF_NAME_Y = BODY_Y, OFF_NAME_H = ROW_H;
	private static final float OFF_SKIN_Y = OFF_NAME_Y + ROW_H + GAP, OFF_SKIN_H = ROW_H;
	private static final float OFF_LOGIN_Y = OFF_SKIN_Y + ROW_H + GAP, OFF_LOGIN_H = ROW_H;
	private static final float OFF_CARD_H = OFF_LOGIN_Y + OFF_LOGIN_H + BOTTOM_PAD;

	// Token: three self-describing inputs + login button.
	private static final float TK_NAME_Y = BODY_Y, TK_INPUT_H = ROW_H;
	private static final float TK_UUID_Y = TK_NAME_Y + ROW_H + GAP;
	private static final float TK_TOKEN_Y = TK_UUID_Y + ROW_H + GAP, TK_TOKEN_H = ROW_H;
	private static final float TK_BTN_Y = TK_TOKEN_Y + ROW_H + GAP, TK_BTN_H = ROW_H;
	private static final float TK_CARD_H = TK_BTN_Y + TK_BTN_H + BOTTOM_PAD;

	// Cookie: paste field + import/login buttons; a status line appears only when there is feedback.
	private static final float CK_FIELD_Y = BODY_Y, CK_FIELD_H = ROW_H;
	private static final float CK_BTN_Y = CK_FIELD_Y + ROW_H + GAP, CK_BTN_H = ROW_H;
	private static final float CK_STATUS_H = 22F;
	private static final float CK_IMPORT_W = 90F, CK_GAP = GAP;

	private static final float SWAP_SECONDS = 0.36F;

	// 0 微软 / 1 离线 / 2 Token / 3 Cookie
	private int activeTab;
	private int lastActiveTab;
	private float tabSwap = 1F;

	public CompMainMenuTextBox textBox = new CompMainMenuTextBox();
	private final CompMainMenuTextBox uuidBox = new CompMainMenuTextBox();
	private final CompMainMenuTextBox tokenBox = new CompMainMenuTextBox();
	private final CompMainMenuTextBox cookieBox = new CompMainMenuTextBox();

	private volatile boolean cookieBusy;
	private volatile boolean cookieFilePicking;
	private volatile boolean cookieLoginSucceeded;
	private volatile String cookieStatus = "";
	private String cookieClipboard;

	// Token 页：先拿令牌去 Minecraft Services 换真实用户名 + UUID，再写 session；
	// 换身份要连外网，所以和 Cookie 页一样走后台上报。
	private volatile boolean tokenBusy;
	private volatile boolean tokenLoginSucceeded;
	private volatile String tokenStatus = "";

	private File offlineSkin;

	private MicrosoftBrowserAuth browserAuth;
	private boolean authDispatched;
	private boolean loginCompleted;
	private final Map<String, SpringAnim> hoverSprings = new HashMap<String, SpringAnim>();
	private long animLastNanos;
	private float frameDt = 0.016F;

	// 与壁纸卡共用同一根 240/20 开合弹簧（阻尼比 0.645，过冲约 6%，0.27s 到峰、0.52s 收稳）：
	// 回弹明显但不夸张；卡片从左上角账号胶囊原地长出来，宽度和高度一起舒展，内容再慢慢显形。
	private final IslandDesign.Spring geometry = new IslandDesign.Spring(240F, 20F, 0.004F, 0.02F);
	private final IslandDesign.Spring retractSpring = new IslandDesign.Spring(280F, 24F, 0.004F, 0.02F, false);
	private final IslandDesign.Spring presence = new IslandDesign.Spring(180F, 22F, 0.003F, 0.02F);
	// 每个页签内容高度不同，切页时卡片高度跟着这根弹簧平滑长/缩。
	private final IslandDesign.Spring heightSpring = new IslandDesign.Spring(220F, 24F, 0.004F, 0.02F);
	private boolean initialized, closing;

	/** Same screen ruler as the account pill and the wallpaper card, so the card is a true extension of the capsule. */
	/** Proportional chrome scale shared with the pill / wallpaper card (shrinks with the window). */
	private float menuScale(ScaledResolution sr) {
		return Math.max(0.25F, Math.min(1.08F, Math.min(sr.getScaledWidth() / 960F, sr.getScaledHeight() / 540F)));
	}

	private float uiScale(ScaledResolution sr) {
		float k = menuScale(sr);
		float fitW = (sr.getScaledWidth() - 24F) / CARD_W;
		float fitH = (sr.getScaledHeight() - 40F) / TK_CARD_H;
		k = Math.min(k, Math.max(0.5F, Math.min(fitW, fitH)));
		return Math.max(0.25F, k);
	}

	/** Content height of one tab in logical units (Microsoft is the shortest, Token the tallest). */
	private float tabCardHeight(int tab) {
		if(tab == 1) return OFF_CARD_H;
		if(tab == 2) return TK_CARD_H + (tokenStatus != null && !tokenStatus.isEmpty() ? GAP + CK_STATUS_H : 0F);
		if(tab == 3) return CK_BTN_Y + CK_BTN_H + BOTTOM_PAD + (cookieStatus != null && !cookieStatus.isEmpty() ? GAP + CK_STATUS_H : 0F);
		return MS_CARD_H;
	}

	private float activeProgress() {
		return closing ? retractSpring.value : geometry.value;
	}

	/** Vertical unfolding of the card: same soft eased curve as the wallpaper card (no vertical bounce). */
	private float heightCurve(float e) {
		return IslandDesign.fit(e, 0.06F, 0.82F);
	}

	/** Header glides from capsule metrics to full header metrics on a smoothstep curve of the same spring. */
	private float headerMorph(float e) {
		return IslandDesign.fit(e, 0.04F, 0.94F);
	}

	/** Tabs + body bloom across the latter half of the expansion, multiplied by the presence spring. */
	private float bodyReveal(float e) {
		// Starts at 82% so the card is already wide enough to hold the tab row before it becomes visible.
		return IslandDesign.fit(e, 0.82F, 0.985F);
	}

	private void resetState() {
		initialized = false;
		closing = false;
		geometry.snapTo(0F);
		retractSpring.snapTo(0F);
		presence.snapTo(0F);
		activeTab = 0;
		lastActiveTab = 0;
		tabSwap = 1F;
		cookieStatus = "";
		cookieClipboard = null;
		tokenStatus = "";
		heightSpring.snapTo(tabCardHeight(0));
		animLastNanos = 0L;
		clearFocus();
	}

	public AccountScene(GuiSoarMainMenu parent) {
		super(parent);
		// 必须在构造函数里设：账号抽屉走的是 openOverlayAt()，不会经过 initScene()，
		// 写进 initScene 的话输入框仍是默认的 256 字符上限，微软令牌（1000+ 字符）会被静默截断。
		applyInputLimits();
	}

	@Override
	public void initScene() {
		applyInputLimits();
		resetState();
	}

	/** 输入框长度上限：默认只有 256 字符，微软的 Minecraft 令牌有 1000+ 字符，必须放开。 */
	private void applyInputLimits() {
		textBox.setMaxStringLength(64);
		uuidBox.setMaxStringLength(64);
		tokenBox.setMaxStringLength(8192);
		cookieBox.setMaxStringLength(8192);
	}

	/** Grows out of the Add account capsule; reopening while closing resumes the live springs. */
	public void openOverlayAt(float screenX, float screenY) {
		if(closing) {
			closing = false;
			geometry.value = retractSpring.value;
			geometry.velocity = retractSpring.velocity;
			geometry.target = 1F;
			retractSpring.snapTo(0F);
			heightSpring.target = tabCardHeight(activeTab);
			return;
		}
		if(initialized) return;
		initialized = true;
		geometry.snapTo(0F);
		retractSpring.snapTo(0F);
		presence.snapTo(0F);
		activeTab = 0;
		lastActiveTab = 0;
		tabSwap = 1F;
		cookieStatus = "";
		cookieClipboard = null;
		tokenStatus = "";
		heightSpring.snapTo(tabCardHeight(0));
		animLastNanos = 0L;
		clearFocus();
		hoverSprings.clear();
	}

	@Override
	public void onSceneClosed() {
		resetState();
	}

	public void closeOverlay() {
		if(closing) return;
		closing = true;
		clearFocus();
		// Same retract spring as the wallpaper card: start from the live opening state so an early close stays continuous.
		retractSpring.value = geometry.value;
		retractSpring.velocity = geometry.velocity;
		retractSpring.target = 0F;
	}

	private void clearFocus() {
		textBox.setFocused(false);
		uuidBox.setFocused(false);
		tokenBox.setFocused(false);
		cookieBox.setFocused(false);
	}

	private void finishClose() {
		closing = false;
		geometry.snapTo(0F);
		retractSpring.snapTo(0F);
		presence.snapTo(0F);
		GuiSoarMainMenu menu = getParent();
		if(menu.getCurrentScene() == this) {
			setCurrentScene(getSceneByClass(MainScene.class));
		}else {
			menu.closeOverlay(this);
		}
	}

	/** Live shell rectangle: the top-left account pill itself grows into the card (left/top stay put). */
	private float[] shellRect(ScaledResolution sr) {
		float u = uiScale(sr);
		float fullW = CARD_W * u;
		float fullH = Math.max(1F, heightSpring.value) * u;
		float pillX = getParent().accountPillX(sr), pillY = getParent().accountPillY(sr);
		float pillW = Math.max(1F, getParent().accountPillWidth(Soar.getInstance().getNanoVGManager(), sr));
		float pillH = Math.max(1F, getParent().accountPillHeight(sr));
		float raw = activeProgress();
		float ec = IslandDesign.clamp01(raw);
		// Negative progress is the close overshoot past the closed pill: damp it to a gentle squeeze
		// so the widget softly rebounds instead of snapping shut (width gets a slightly stronger
		// squeeze than height so the rebound reads clearly on the capsule).
		float eW = raw < 0F ? Math.max(-0.10F, raw * 1.2F) : Math.min(1.12F, raw);
		float eH = raw < 0F ? Math.max(-0.08F, raw * 0.6F) : Math.min(1.12F, raw);
		float hProgress = raw < 0F ? eH : heightCurve(ec);
		// Like the in-game island, the capsule is the anchor: only width/height grow out of it.
		float w = pillW + (fullW - pillW) * eW;
		float h = pillH + (fullH - pillH) * hProgress;
		return new float[] { pillX, pillY, Math.max(1F, w), Math.max(1F, h) };
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		if(!initialized) return;
		ScaledResolution sr = new ScaledResolution(mc);
		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();

		long animNow = System.nanoTime();
		if(animLastNanos != 0L) {
			// Real elapsed time (no 0.001s floor): animation speed must not depend on frame rate.
			frameDt = Math.min(0.1F, Math.max(0.00001F, (animNow - animLastNanos) / 1000000000F));
		}
		animLastNanos = animNow;

		// 打开：geometry(220/24) 从左上角账号胶囊原地放大，几乎不过冲；收回：retractSpring(280/24,zeroClamp=false) 轻压一下再回弹。
		if(closing) {
			retractSpring.target = 0F;
			retractSpring.update(frameDt);
			if(retractSpring.settled()) {
				finishClose();
				return;
			}
		}else {
			geometry.target = 1F;
			geometry.update(frameDt);
		}
		presence.target = closing ? 0F : 1F;
		presence.update(frameDt);
		heightSpring.target = tabCardHeight(activeTab);
		heightSpring.update(frameDt);
		if(tabSwap < 1F) {
			tabSwap = Math.min(1F, tabSwap + Math.min(frameDt, 0.045F) / SWAP_SECONDS);
			if(tabSwap >= 1F) lastActiveTab = activeTab;
		}

		pollBrowserAuth(instance);
		if(tokenLoginSucceeded) {
			tokenLoginSucceeded = false;
			tokenBox.setText("");
			uuidBox.setText("");
			tokenStatus = "";
			getAfterLoginRunnable().run();
			return;
		}
		if(cookieLoginSucceeded) {
			cookieLoginSucceeded = false;
			cookieBox.setText("");
			cookieClipboard = null;
			cookieStatus = "";
			getAfterLoginRunnable().run();
			return;
		}

		float[] r = shellRect(sr);
		final float fx = r[0], fy = r[1], fw = r[2], fh = r[3];
		final int drawMouseX = mouseX, drawMouseY = mouseY;
		final float pt = partialTicks;
		nvg.setupAndDraw(() -> drawNanoVG(drawMouseX, drawMouseY, pt, sr, instance, nvg, fx, fy, fw, fh, 1F));
	}

	/** Full-screen first-login screen reuses the account card at its open state. */
	protected void drawNanoVG(int mouseX, int mouseY, float partialTicks, ScaledResolution sr, Soar instance, NanoVGManager nvg) {
		if(!initialized) {
			initialized = true;
			closing = false;
			geometry.snapTo(1F);
			retractSpring.snapTo(0F);
			presence.snapTo(1F);
			activeTab = 0;
			lastActiveTab = 0;
			tabSwap = 1F;
			cookieStatus = "";
			heightSpring.snapTo(tabCardHeight(0));
		}
		frameDt = 0.016F;
		float[] r = shellRect(sr);
		drawNanoVG(mouseX, mouseY, partialTicks, sr, instance, nvg, r[0], r[1], r[2], r[3], 1F);
	}

	private void drawNanoVG(int mouseX, int mouseY, float partialTicks, ScaledResolution sr, Soar instance, NanoVGManager nvg,
			float x, float y, float w, float h, float ignoredAlpha) {
		if(w <= 0.5F || h <= 0.5F) return;
		float u = uiScale(sr);
		float localW = w / u, localH = h / u;
		float raw = activeProgress();
		float ec = IslandDesign.clamp01(raw);
		float menuK = menuScale(sr);
		float compactRatio = menuK / u;
		// Same corner radius as the account pill / dropdown widgets at every stage.
		float widgetR = IslandDesign.RADIUS * menuK;
		float compactRadius = Math.min(widgetR, Math.max(1F, getParent().accountPillHeight(sr)) * 0.5F);
		float fullRadius = Math.min(widgetR, Math.min(w, h) * 0.5F);
		float radius = compactRadius + (fullRadius - compactRadius) * IslandDesign.fit(ec, 0F, 0.80F);
		radius = Math.max(0F, Math.min(radius, Math.min(w, h) * 0.5F));
		IslandDesign.capsuleBg(nvg, x, y, w, h, radius, 1F);
		nvg.save();
		nvg.translate(x, y);
		nvg.scale(0F, 0F, u);
		// The live shell is the only clip; body visibility is a separate curve, not a hard cut.
		nvg.scissor(1F, 1F, Math.max(0.5F, localW - 2F), Math.max(0.5F, localH - 2F));
		int localMouseX = Math.round((mouseX - x) / u);
		int localMouseY = Math.round((mouseY - y) / u);
		// 同一根弹簧的平滑 S 曲线：头部从胶囊尺寸/位置缓缓滑成卡片头部（全程锚在左上角）。
		float hm = headerMorph(ec);
		float chipWLocal = Math.max(1F, getParent().accountPillWidth(Soar.getInstance().getNanoVGManager(), sr) / u);
		// 正文（页签 + 内容）在壳体长到后段时由透到实，再由 180/22 存在感弹簧收拢到位，不空壳也不突兀弹出。
		float bodyPresence = IslandDesign.clamp01(presence.value);
		float bodyA = bodyPresence * bodyReveal(ec);
		// Keep the original account pill alive through the whole growth: its avatar + name + chevron
		// glide in place (never following the shell centre) into the card header, like the island's CD disc.
		drawHeader(nvg, instance, localMouseX, localMouseY, chipWLocal, hm, localW, compactRatio);
		textBox.setFontColor(IslandDesign.INK);
		uuidBox.setFontColor(IslandDesign.INK);
		tokenBox.setFontColor(IslandDesign.INK);
		cookieBox.setFontColor(IslandDesign.INK);
		if(bodyA > 0.012F) {
			float settle = 1F - bodyPresence;
			float bodyCx = CARD_W * 0.5F, bodyCy = (BODY_Y + Math.max(1F, heightSpring.value)) * 0.5F;
			nvg.save();
			nvg.pushAlpha(bodyA);
			nvg.translate(0F, 2F * settle);
			nvg.scale(bodyCx, bodyCy, 1F - 0.018F * settle);
			drawTabs(nvg, localMouseX, localMouseY);
			if(tabSwap < 1F && lastActiveTab != activeTab) {
				// Sequential, never overlapping: the old page is completely gone (s >= 0.42) before
				// the new page starts fading in (s >= 0.44).
				float s = IslandDesign.clamp01(tabSwap);
				float oldT = IslandDesign.easeInOutCubic(IslandDesign.clamp01(s / 0.42F));
				float newT = IslandDesign.easeOutCubic(IslandDesign.clamp01((s - 0.44F) / 0.56F));
				float oldA = 1F - oldT;
				if(oldA > 0.012F) {
					nvg.save();
					nvg.setAlpha(oldA);
					nvg.translate(0F, -3.2F * oldT);
					nvg.scale(bodyCx, bodyCy, 1F - 0.025F * oldT);
					drawTabBody(nvg, lastActiveTab, instance, localMouseX, localMouseY, partialTicks);
					nvg.restore();
				}
				if(newT > 0.012F) {
					nvg.save();
					nvg.setAlpha(newT);
					nvg.translate(0F, 3.4F * (1F - newT));
					nvg.scale(bodyCx, bodyCy, 1F - 0.025F * (1F - newT));
					drawTabBody(nvg, activeTab, instance, localMouseX, localMouseY, partialTicks);
					nvg.restore();
				}
			}else {
				drawTabBody(nvg, activeTab, instance, localMouseX, localMouseY, partialTicks);
			}
			nvg.popAlpha();
			nvg.restore();
		}
		nvg.restore();
	}

	private void drawTabBody(NanoVGManager nvg, int tab, Soar instance, int mouseX, int mouseY, float partialTicks) {
		if(tab == 0) {
			// Just the browser-login button: the 1/2/3 steps and the lock note were redundant.
			drawMicrosoftCard(nvg, instance, mouseX, mouseY);
		}else if(tab == 1) {
			drawOfflineTab(nvg, mouseX, mouseY, partialTicks);
		}else if(tab == 2) {
			drawTokenTab(nvg, mouseX, mouseY, partialTicks);
		}else {
			drawCookieTab(nvg, mouseX, mouseY, partialTicks);
		}
	}

	private void drawCloseButton(NanoVGManager nvg, float closeX, float closeY, int mouseX, int mouseY) {
		boolean closeHover = MouseUtils.isInside(mouseX, mouseY, (int) closeX, (int) closeY, 24, 24);
		SpringAnim hs = hoverSprings.computeIfAbsent("close", k -> new SpringAnim());
		hs.update(closeHover ? 1F : 0F, 200F, 21F, frameDt);
		float hov = IslandDesign.clamp01(hs.value);
		IslandDesign.iconDisc(nvg, closeX + 12F, closeY + 12F, IslandDesign.DISC_D, MaterialIcons.CLOSE, Fonts.MATERIAL, 0.24F + 0.3F * hov, 1F);
	}

	/**
	 * One header the whole time: compact pill metrics (matching the real top-left pill pixel
	 * for pixel) glide into the full header. The avatar and name are anchored to the capsule's
	 * top-left corner and never follow the shell's vertical centre, so they cannot dip down and
	 * snap back up. One font weight the whole way (matches the pill) - no mid-flight font swap.
	 */
	private void drawHeader(NanoVGManager nvg, Soar instance, int mouseX, int mouseY, float pillWLocal, float hm,
			float wLocal, float compactRatio) {
		Account acc = instance.getAccountManager().getCurrentAccount();
		String title, subtitle;
		if(acc != null) {
			title = acc.getName();
			subtitle = accountTypeLabel(acc);
		}else {
			title = UiText.get("ui.account.title", "账号");
			subtitle = UiText.get("ui.account.subtitle", "登录 · 切换 · 皮肤");
		}
		hm = IslandDesign.clamp01(hm);
		float bm = compactRatio + (1F - compactRatio) * hm;
		float cy = 20F * bm;
		float discCx = 21F * bm;
		float discDia = IslandDesign.DISC_D * bm;

		if(acc != null) {
			// 走 AvatarManager：缓存里没有时它会后台按 UUID 拉一次头像，不用先登录这个账号。
			File headFile = AvatarManager.getInstance().getHeadFile(acc);
			float dx = discCx - discDia * 0.5F, dy = cy - discDia * 0.5F;
			if(headFile != null && headFile.exists()) {
				nvg.drawRoundedImage(headFile, dx, dy, discDia, discDia, discDia * 0.5F, 1F);
			}else {
				ResourceLocation skin = new ResourceLocation("textures/entity/steve.png");
				if(mc.getSession() != null && acc.getName().equals(mc.getSession().getUsername()) && mc.thePlayer != null) {
					skin = mc.thePlayer.getLocationSkin();
				}
				nvg.drawPlayerHead(skin, dx, dy, discDia, discDia, discDia * 0.5F);
			}
		}else {
			IslandDesign.iconDisc(nvg, discCx, cy, discDia, MaterialIcons.PERSON, Fonts.MATERIAL, 0F, 1F);
		}

		float textX = IslandDesign.TEXT_X * bm;
		float compactMax = Math.max(20F, pillWLocal - (IslandDesign.TEXT_X + 10F + IslandDesign.PAD) * compactRatio);
		float fullMax = CARD_W - PAD - IslandDesign.TEXT_X - 30F;
		float maxName = compactMax + (fullMax - compactMax) * hm;
		// Small tolerance: sub-pixel rounding at the pill's exact fitted width must never flip the
		// name into an ellipsis ("MSS_Y…") during the first/last frames of the morph.
		float fitMax = maxName + 0.75F;
		float nameSize = 8.8F * compactRatio + (10.0F - 8.8F * compactRatio) * hm;
		// Long names stay readable: shrink the title a little instead of cutting it off with an ellipsis.
		float titleW = nvg.getTextWidth(title, nameSize, Fonts.MEDIUM);
		if(titleW > fitMax && titleW > 1F) {
			nameSize = Math.max(6.4F, nameSize * fitMax / titleW);
		}
		IslandUi.text(nvg, IslandUi.fit(nvg, title, nameSize, Fonts.MEDIUM, fitMax), textX,
				cy - 5.6F * hm, IslandDesign.INK, nameSize, Fonts.MEDIUM);

		float subA = IslandDesign.fit(hm, 0.72F, 1.0F);
		if(subA > 0.012F) {
			nvg.save();
			nvg.pushAlpha(subA);
			IslandUi.text(nvg, IslandUi.fit(nvg, subtitle, 6.8F, Fonts.DEMIBOLD, fullMax), textX,
					cy + 7.4F * hm, IslandDesign.SUB, 6.8F, Fonts.DEMIBOLD);
			nvg.popAlpha();
			nvg.restore();
		}

		float chevA = 1F - IslandDesign.fit(hm, 0.02F, 0.34F);
		if(chevA > 0.012F) {
			nvg.save();
			nvg.pushAlpha(chevA);
			// Anchored to the real pill width while hm is small (exactly where the main pill draws it),
			// so the close squeeze can never slide the chevron on top of the account name.
			float pillEdge = pillWLocal - (IslandDesign.PAD + 5F) * compactRatio;
			float shellEdge = wLocal - (IslandDesign.PAD + 5F) * bm;
			float chx = pillEdge + (shellEdge - pillEdge) * hm;
			drawChevron(nvg, chx, cy, new Color(255, 255, 255, 165), 2.8F * compactRatio, 1.1F * compactRatio);
			nvg.popAlpha();
			nvg.restore();
		}

		float closeA = IslandDesign.fit(hm, 0.75F, 0.98F);
		if(closeA > 0.012F) {
			nvg.save();
			nvg.pushAlpha(closeA);
			drawCloseButton(nvg, wLocal - IslandDesign.PAD - IslandDesign.DISC_D, cy - IslandDesign.DISC_D * 0.5F, mouseX, mouseY);
			nvg.popAlpha();
			nvg.restore();
		}
	}

	private void drawChevron(NanoVGManager nvg, float cx, float cy, Color color, float halfW, float lineW) {
		long ctx = nvg.getContext();
		NanoVG.nvgBeginPath(ctx);
		NanoVG.nvgMoveTo(ctx, cx - halfW, cy - halfW * 0.45F);
		NanoVG.nvgLineTo(ctx, cx, cy + halfW * 0.50F);
		NanoVG.nvgLineTo(ctx, cx + halfW, cy - halfW * 0.45F);
		NanoVG.nvgStrokeColor(ctx, nvg.getColor(color));
		NanoVG.nvgStrokeWidth(ctx, lineW);
		NanoVG.nvgLineCap(ctx, NanoVG.NVG_ROUND);
		NanoVG.nvgLineJoin(ctx, NanoVG.NVG_ROUND);
		NanoVG.nvgStroke(ctx);
	}

	private void drawTabs(NanoVGManager nvg, int mouseX, int mouseY) {
		String[] labels = new String[] { "微软", "离线", "Token", "Cookie" };
		// Direct old-to-new highlight only: no travelling position through the intermediate tabs.
		boolean swapping = tabSwap < 1F && lastActiveTab != activeTab;
		float sel = IslandDesign.easeOutCubic(IslandDesign.clamp01(IslandDesign.clamp01(tabSwap) / 0.22F));
		for(int i = 0; i < 4; i++) {
			float tx = PAD + i * (TAB_W + TAB_GAP);
			boolean hover = MouseUtils.isInside(mouseX, mouseY, (int) tx, (int) TAB_Y, (int) Math.ceil(TAB_W), (int) Math.ceil(TAB_H));
			float w;
			if(swapping) {
				if(i == activeTab) w = sel;
				else if(i == lastActiveTab) w = 1F - sel;
				else w = 0F;
			}else {
				w = i == activeTab ? 1F : 0F;
			}
			w = IslandDesign.clamp01(w);
			float hov = hover ? 1F : 0F;
			float opacity = Math.min(1F, 0.56F + 0.44F * w + 0.08F * hov);
			float brightness = 0.03F + 0.30F * w + 0.06F * hov;
			IslandDesign.capsule(nvg, tx, TAB_Y, TAB_W, TAB_H, IslandDesign.RADIUS, brightness, opacity);
			Color base = hover ? IslandDesign.INK : IslandDesign.SUB;
			Color col = IslandDesign.mix(base, Color.WHITE, w);
			IslandUi.textCentered(nvg, IslandUi.fit(nvg, labels[i], 7.8F, Fonts.DEMIBOLD, TAB_W - 6F), tx + TAB_W * 0.5F, TAB_Y + TAB_H * 0.5F, col, 7.8F, Fonts.DEMIBOLD);
		}
	}

	private void drawMicrosoftCard(NanoVGManager nvg, Soar instance, int mouseX, int mouseY) {
		float x = PAD, y = MS_Y, w = INNER, h = MS_H;
		boolean hovered = MouseUtils.isInside(mouseX, mouseY, (int) x, (int) y, (int) Math.ceil(w), (int) Math.ceil(h));
		SpringAnim sp = hoverSprings.computeIfAbsent("microsoft", k -> new SpringAnim());
		sp.update(hovered ? 1F : 0F, 200F, 21F, frameDt);
		float hov = sp.value;
		IslandDesign.primaryCapsule(nvg, x, y, w, h, IslandDesign.RADIUS, hov, true, 1F);

		float cy = y + h * 0.5F;
		float badgeCx = x + 27F;
		float sz = 5.1F, gap = 1.1F;
		float bx = badgeCx - sz - gap * 0.5F, by = cy - sz - gap * 0.5F;
		nvg.drawRoundedRect(bx, by, sz, sz, 1.0F, new Color(247, 78, 30));
		nvg.drawRoundedRect(bx + sz + gap, by, sz, sz, 1.0F, new Color(127, 186, 0));
		nvg.drawRoundedRect(bx, by + sz + gap, sz, sz, 1.0F, new Color(0, 164, 239));
		nvg.drawRoundedRect(bx + sz + gap, by + sz + gap, sz, sz, 1.0F, new Color(255, 185, 0));

		String label = microsoftLabel(instance);
		IslandUi.text(nvg, IslandUi.fit(nvg, label, 9.0F, Fonts.DEMIBOLD, w - 82F), x + 48F, cy - 4.6F, new Color(255, 255, 255, 250), 9.0F, Fonts.DEMIBOLD);
		String hint = microsoftHint(instance);
		if(hint != null && !hint.isEmpty()) {
			hint = IslandUi.fit(nvg, hint, 6.4F, Fonts.REGULAR, w - 80F);
			IslandUi.text(nvg, hint, x + 48F, cy + 7.4F, new Color(255, 255, 255, 215), 6.4F, Fonts.REGULAR);
		}
		float arrowShift = IslandDesign.clamp01(hov) * 1.4F;
		IslandUi.glyph(nvg, MaterialIcons.ARROW_FORWARD, x + w - 20F + arrowShift, cy, new Color(255, 255, 255, 245), 10.0F);
	}

	private void drawOfflineTab(NanoVGManager nvg, int mouseX, int mouseY, float partialTicks) {
		// The field placeholder already says what to type, so no label above it.
		textBox.setPosition(PAD, OFF_NAME_Y, INNER, OFF_NAME_H);
		textBox.setEmptyText(Icon.PENCIL, UiText.get("ui.account.name_placeholder", "输入玩家名称"));
		textBox.draw(mouseX, mouseY, partialTicks);

		boolean skinHovered = MouseUtils.isInside(mouseX, mouseY, (int) PAD, (int) OFF_SKIN_Y, (int) Math.ceil(INNER), (int) Math.ceil(OFF_SKIN_H));
		SpringAnim skinSpring = hoverSprings.computeIfAbsent("offline_skin", k -> new SpringAnim());
		skinSpring.update(skinHovered ? 1F : 0F, 200F, 21F, frameDt);
		IslandDesign.softCapsule(nvg, PAD, OFF_SKIN_Y, INNER, OFF_SKIN_H, IslandDesign.RADIUS, skinSpring.value, 1F, 1F);
		float cy = OFF_SKIN_Y + OFF_SKIN_H * 0.5F;
		IslandDesign.iconDisc(nvg, PAD + PAD + IslandDesign.DISC_D * 0.5F, cy, IslandDesign.DISC_D, MaterialIcons.PERSON, Fonts.MATERIAL, 0.18F, 1F);
		String skinLabel = offlineSkin != null ? UiText.get("ui.account.offline_skin_selected", "已选择皮肤 · 点击更换") : UiText.get("ui.account.offline_skin", "选择皮肤（可选）");
		skinLabel = IslandUi.fit(nvg, skinLabel, 8.0F, Fonts.DEMIBOLD, INNER - IslandDesign.TEXT_X - PAD);
		IslandUi.text(nvg, skinLabel, PAD + IslandDesign.TEXT_X, cy, IslandDesign.INK, 8.0F, Fonts.DEMIBOLD);

		drawPillButton(PAD, OFF_LOGIN_Y, INNER, OFF_LOGIN_H, TranslateText.LOGIN.getText(), mouseX, mouseY, nvg, true, "offline_login", true);
	}

	private void drawTokenTab(NanoVGManager nvg, int mouseX, int mouseY, float partialTicks) {
		// Self-describing inputs: each placeholder (and icon) already tells what to paste.
		textBox.setPosition(PAD, TK_NAME_Y, INNER, TK_INPUT_H);
		textBox.setEmptyText(Icon.PENCIL, UiText.get("ui.account.name_placeholder", "输入玩家名称"));
		textBox.draw(mouseX, mouseY, partialTicks);

		uuidBox.setPosition(PAD, TK_UUID_Y, INNER, TK_INPUT_H);
		uuidBox.setEmptyText(Icon.CLIPBOARD, TranslateText.TOKEN_LOGIN_UUID.getText());
		uuidBox.draw(mouseX, mouseY, partialTicks);

		tokenBox.setPosition(PAD, TK_TOKEN_Y, INNER, TK_TOKEN_H);
		tokenBox.setEmptyText(Icon.KEY, TranslateText.TOKEN_LOGIN_TOKEN.getText());
		tokenBox.draw(mouseX, mouseY, partialTicks);

		String submitLabel = tokenBusy
				? UiText.get("ui.account.cookie_verifying", "正在验证…")
				: TranslateText.TOKEN_LOGIN_SUBMIT.getText();
		drawPillButton(PAD, TK_BTN_Y, INNER, TK_BTN_H, submitLabel, mouseX, mouseY, nvg, !tokenBusy, "token_login", true);

		if(tokenStatus != null && !tokenStatus.isEmpty()) {
			drawWrapped(nvg, tokenStatus, PAD, TK_BTN_Y + TK_BTN_H + GAP + 6.5F, 6.8F, IslandDesign.INK, INNER, 12.5F, 2);
		}
	}

	private void drawCookieTab(NanoVGManager nvg, int mouseX, int mouseY, float partialTicks) {
		cookieBox.setPosition(PAD, CK_FIELD_Y, INNER, CK_FIELD_H);
		cookieBox.setEmptyText(Icon.KEY, UiText.get("ui.account.cookie_placeholder", "粘贴 Cookie 请求头或令牌"));
		cookieBox.draw(mouseX, mouseY, partialTicks);

		String importLabel = cookieBusy ? UiText.get("ui.account.cookie_verifying", "正在验证…") : UiText.get("ui.account.cookie_import", "导入文件");
		drawPillButton(PAD, CK_BTN_Y, CK_IMPORT_W, CK_BTN_H, importLabel, mouseX, mouseY, nvg, !cookieBusy, "cookie_import", false);
		drawPillButton(PAD + CK_IMPORT_W + CK_GAP, CK_BTN_Y, INNER - CK_IMPORT_W - CK_GAP, CK_BTN_H, UiText.get("ui.account.cookie_submit", "登录"), mouseX, mouseY, nvg, !cookieBusy, "cookie_login", true);

		// Only real feedback (verifying / error / invalid) gets a line under the buttons; the card
		// grows just enough for it and shrinks back when the message clears.
		if(cookieStatus != null && !cookieStatus.isEmpty()) {
			drawWrapped(nvg, cookieStatus, PAD, CK_BTN_Y + CK_BTN_H + GAP + 6.5F, 6.8F, IslandDesign.INK, INNER, 12.5F, 2);
		}
	}

	private float drawPillButton(float x, float y, float width, float height, String label, int mouseX, int mouseY, NanoVGManager nvg, boolean enabled, String key, boolean primary) {
		boolean hovered = enabled && MouseUtils.isInside(mouseX, mouseY, (int) x, (int) y, (int) Math.ceil(width), (int) Math.ceil(height));
		SpringAnim sp = hoverSprings.computeIfAbsent("pill:" + key, k -> new SpringAnim());
		sp.update(hovered ? 1F : 0F, 200F, 21F, frameDt);
		float hov = sp.value;
		float r = Math.min(IslandDesign.RADIUS, height * 0.5F);
		if(primary) {
			IslandDesign.primaryCapsule(nvg, x, y, width, height, r, hov, enabled, 1F);
		}else {
			IslandDesign.softCapsule(nvg, x, y, width, height, r, hov, enabled ? 1F : 0F, 1F);
		}
		Color textColor = enabled ? Color.WHITE : new Color(255, 255, 255, 120);
		IslandUi.textCentered(nvg, IslandUi.fit(nvg, label, 8.6F, Fonts.DEMIBOLD, width - 16F), x + width * 0.5F, y + height * 0.5F, textColor, 8.6F, Fonts.DEMIBOLD);
		return hov;
	}

	private void drawWrapped(NanoVGManager nvg, String text, float x, float startCenterY, float size, Color color, float maxWidth, float lineHeight, int maxLines) {
		if(text == null || text.isEmpty() || maxLines <= 0) return;
		StringBuilder line = new StringBuilder();
		int lines = 0;
		float y = startCenterY;
		for(int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			if(ch == '\n') {
				if(line.length() > 0) {
					IslandUi.text(nvg, line.toString(), x, y, color, size, Fonts.REGULAR);
					lines++;
					y += lineHeight;
					line.setLength(0);
					if(lines >= maxLines) return;
				}
				continue;
			}
			line.append(ch);
			if(nvg.getTextWidth(line.toString(), size, Fonts.REGULAR) > maxWidth && line.length() > 1) {
				line.setLength(line.length() - 1);
				IslandUi.text(nvg, line.toString(), x, y, color, size, Fonts.REGULAR);
				lines++;
				y += lineHeight;
				line.setLength(0);
				if(lines >= maxLines) return;
				if(ch != ' ') line.append(ch);
			}
		}
		if(line.length() > 0 && lines < maxLines) {
			IslandUi.text(nvg, line.toString(), x, y, color, size, Fonts.REGULAR);
		}
	}

	private String accountTypeLabel(Account acc) {
		if(acc == null) return UiText.get("ui.account.type.none", "未登录");
		AccountType type = acc.getType();
		if(type == null) return UiText.get("ui.account.type.unknown", "未知登录");
		switch(type) {
			case MICROSOFT: return UiText.get("ui.account.type.microsoft", "微软正版");
			case LAUNCHER: return UiText.get("ui.account.type.launcher", "启动器正版");
			case TOKEN: return UiText.get("ui.account.type.token", "Token 登录");
			case OFFLINE: return UiText.get("ui.account.type.offline", "离线登录");
			case COOKIE: return UiText.get("ui.account.type.cookie", "Cookie 登录");
			default: return UiText.get("ui.account.type.unknown", "未知登录");
		}
	}

	public boolean containsScreenPoint(int mouseX, int mouseY) {
		if(!initialized) return false;
		ScaledResolution sr = new ScaledResolution(mc);
		float[] r = shellRect(sr);
		return mouseX >= r[0] - 4F && mouseX <= r[0] + r[2] + 4F && mouseY >= r[1] - 4F && mouseY <= r[1] + r[3] + 4F;
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		ScaledResolution sr = new ScaledResolution(mc);
		Soar instance = Soar.getInstance();
		AccountManager accountManager = instance.getAccountManager();
		FileManager fileManager = instance.getFileManager();
		if(!initialized || closing) return;
		float[] r = shellRect(sr);
		float x = r[0], y = r[1], w = r[2], h = r[3];
		if(mouseButton == 0 && (mouseX < x - 4F || mouseX > x + w + 4F || mouseY < y - 4F || mouseY > y + h + 4F)) {
			closeOverlay();
			return;
		}
		float u = uiScale(sr);
		int localX = Math.round((mouseX - x) / u);
		int localY = Math.round((mouseY - y) / u);
		if(mouseButton == 0 && activeProgress() < 0.985F) return;
		if(mouseButton == 0 && MouseUtils.isInside(localX, localY, (int) (CARD_W - PAD - IslandDesign.DISC_D), 8, 24, 24)) {
			closeOverlay();
			return;
		}
		if(mouseButton != 0) return;
		for(int i = 0; i < 4; i++) {
			float tx = PAD + i * (TAB_W + TAB_GAP);
			if(MouseUtils.isInside(localX, localY, (int) tx, (int) TAB_Y, (int) Math.ceil(TAB_W), (int) Math.ceil(TAB_H))) {
				if(i != activeTab) {
					lastActiveTab = activeTab;
					activeTab = i;
					tabSwap = 0F;
					clearFocus();
				}
				return;
			}
		}
		if(activeTab == 0) {
			if(MouseUtils.isInside(localX, localY, (int) PAD, (int) MS_Y, (int) Math.ceil(INNER), (int) Math.ceil(MS_H))) {
				startMicrosoftLogin(instance);
			}
			return;
		}else if(activeTab == 1) {
			if(MouseUtils.isInside(localX, localY, (int) PAD, (int) OFF_SKIN_Y, (int) Math.ceil(INNER), (int) Math.ceil(OFF_SKIN_H))) {
				Multithreading.runAsync(() -> {
					File selectSkin = FileUtils.selectImageFile();
					if(selectSkin != null) {
						try {
							File copyFile = new File(fileManager.getCacheDir(), "skin/" + selectSkin.getName());
							BufferedImage image = ImageIO.read(selectSkin);
							if(image != null && image.getWidth() == 64 && image.getHeight() == 64) {
								FileUtils.copyFile(selectSkin, copyFile);
								offlineSkin = copyFile;
							}
						} catch(Exception e) {}
					}
				});
				return;
			}
			if(MouseUtils.isInside(localX, localY, (int) PAD, (int) OFF_LOGIN_Y, (int) Math.ceil(INNER), (int) Math.ceil(OFF_LOGIN_H))) {
				loginOffline(accountManager, fileManager);
				return;
			}
			textBox.mouseClicked(localX, localY, mouseButton);
			return;
		}else if(activeTab == 2) {
			if(MouseUtils.isInside(localX, localY, (int) PAD, (int) TK_BTN_Y, (int) Math.ceil(INNER), (int) Math.ceil(TK_BTN_H))) {
				loginWithToken(accountManager);
				return;
			}
			textBox.mouseClicked(localX, localY, mouseButton);
			uuidBox.mouseClicked(localX, localY, mouseButton);
			tokenBox.mouseClicked(localX, localY, mouseButton);
			return;
		}else {
			if(MouseUtils.isInside(localX, localY, (int) PAD, (int) CK_BTN_Y, (int) Math.floor(CK_IMPORT_W), (int) Math.ceil(CK_BTN_H))) {
				pickCookieFile();
				return;
			}
			if(MouseUtils.isInside(localX, localY, (int) (PAD + CK_IMPORT_W + CK_GAP), (int) CK_BTN_Y, (int) Math.ceil(INNER - CK_IMPORT_W - CK_GAP), (int) Math.ceil(CK_BTN_H))) {
				startCookieLogin(cookieClipboard != null ? cookieClipboard : cookieBox.getText().trim());
				return;
			}
			cookieBox.mouseClicked(localX, localY, mouseButton);
		}
	}

	private String microsoftLabel(Soar instance) {
		if(browserAuth != null) {
			MicrosoftBrowserAuth.State state = browserAuth.getState();
			if(state == MicrosoftBrowserAuth.State.WAITING || state == MicrosoftBrowserAuth.State.EXCHANGING) {
				return UiText.get("ui.account.microsoft_waiting", "等待浏览器授权…");
			}
			if(state == MicrosoftBrowserAuth.State.DONE) {
				return UiText.get("ui.account.microsoft_done", "授权成功，正在登录…");
			}
			if(state == MicrosoftBrowserAuth.State.FAILED) {
				return UiText.get("ui.account.microsoft_retry", "授权失败，点击重试");
			}
		}
		return UiText.get("ui.account.microsoft_login", TranslateText.MICROSOFT_LOGIN.getText());
	}

	private String microsoftHint(Soar instance) {
		if(browserAuth != null) {
			if(browserAuth.getState() == MicrosoftBrowserAuth.State.WAITING) {
				return UiText.get("ui.account.microsoft_waiting_hint", "已打开浏览器 · 再次点击可复制授权链接");
			}
			if(browserAuth.getState() == MicrosoftBrowserAuth.State.FAILED) {
				String message = browserAuth.getMessage();
				if(message != null && !message.isEmpty()) return message;
			}
			return null;
		}
		String state = instance.getAccountManager().getAuthenticator().getLoginState();
		if("failed".equals(state)) return UiText.get("ui.account.microsoft_retry", "授权失败，点击重试");
		return UiText.get("ui.account.microsoft_hint", "使用系统浏览器完成微软正版授权");
	}

	private void startMicrosoftLogin(Soar instance) {

		MicrosoftAuthentication authenticator = instance.getAccountManager().getAuthenticator();

		if(browserAuth != null && browserAuth.getState() == MicrosoftBrowserAuth.State.WAITING) {
			IOUtils.copyStringToClipboard(browserAuth.getAuthUrl());
			return;
		}

		if("failed".equals(authenticator.getLoginState())) {
			authenticator.resetLoginState();
		}

		authDispatched = false;
		loginCompleted = false;
		browserAuth = new MicrosoftBrowserAuth();

		String url = browserAuth.begin();

		if(url != null) {
			MicrosoftBrowserAuth.openInBrowser(url);
		}
	}

	/**
	 * 每帧轮询浏览器授权进度，拿到 token 就灌进同一条 Xbox 链路，最后一次性把界面切走。
	 */
	protected void pollBrowserAuth(Soar instance) {

		if(browserAuth == null) {
			return;
		}

		MicrosoftAuthentication authenticator = instance.getAccountManager().getAuthenticator();

		if(browserAuth.getState() == MicrosoftBrowserAuth.State.DONE && !authDispatched) {

			// 换 token 要连几次外网，放到线程里做，否则界面会卡住
			authDispatched = true;

			final String accessToken = browserAuth.getAccessToken();
			final String refreshToken = browserAuth.getRefreshToken();

			Multithreading.runAsync(() -> authenticator.loginWithTokens(accessToken, refreshToken));

			return;
		}

		if("done".equals(authenticator.getLoginState()) && !loginCompleted) {

			loginCompleted = true;
			browserAuth = null;
			authenticator.resetLoginState();

			getAfterLoginRunnable().run();

			return;
		}

		if(browserAuth.getState() == MicrosoftBrowserAuth.State.FAILED) {
			authenticator.resetLoginState();
		}
	}

	// 离线登录：UUID/Token 用占位值，皮肤走本地缓存
	private void loginOffline(AccountManager accountManager, FileManager fileManager) {

		File renameFile = new File(fileManager.getCacheDir(), "skin/" + textBox.getText() + ".png");
		File headDir = new File(fileManager.getCacheDir(), "head");

		Account acc = new Account(textBox.getText(), "0", "0", AccountType.OFFLINE);

		if(offlineSkin != null) {
			offlineSkin.renameTo(renameFile);
			offlineSkin = renameFile;
		}

		if(offlineSkin != null && offlineSkin.exists()) {

			acc.setSkinFile(offlineSkin);

			try {

				BufferedImage rawImage = ImageIO.read(offlineSkin);
				BufferedImage headImage = ImageUtils.scissor(rawImage, 8, 8, 8, 8);
				BufferedImage layerImage = ImageUtils.scissor(rawImage, 40, 8, 8, 8);
				BufferedImage conbineImage = ImageUtils.combine(headImage, layerImage);

				ImageIO.write(ImageUtils.resize(conbineImage, 128, 128), "png", new File(headDir, acc.getName() + ".png"));
			} catch(Exception e) {}
		}

		if(accountManager.getAccountByName(acc.getName()) == null) {
			accountManager.getAccounts().add(acc);
		}

        accountManager.switchAccount(acc);

        offlineSkin = null;

        getAfterLoginRunnable().run();
	}

	// Cookie 登录：Cookie 文件 / Cookie 请求头 / 刷新令牌 / Minecraft 访问令牌
	private void pickCookieFile() {

		if(cookieBusy || cookieFilePicking) {
			return;
		}

		cookieFilePicking = true;

		Multithreading.runAsync(() -> {
			try {
				JFileChooser chooser = new JFileChooser();

				if(chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION || chooser.getSelectedFile() == null) {
					return;
				}

				File file = chooser.getSelectedFile();

				if(file.length() > 4L * 1024L * 1024L) {
					cookieStatus = UiText.get("ui.account.cookie_invalid", "无法识别 Cookie 或令牌格式");
					return;
				}

				String content = CookieParser.decodeBytes(Files.readAllBytes(file.toPath()));
				startCookieLogin(content);
			} catch(Throwable t) {
				cookieStatus = UiText.get("ui.account.cookie_failed", "登录失败");
				SoarLogger.error("Unable to read cookie file: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
			} finally {
				cookieFilePicking = false;
			}
		});
	}

	private void startCookieLogin(String raw) {

		if(cookieBusy) {
			return;
		}

		if(raw == null || raw.trim().isEmpty()) {
			cookieStatus = UiText.get("ui.account.cookie_empty", "请粘贴 Cookie 请求头或令牌");
			return;
		}

		final String input = raw.trim();

		cookieBusy = true;
		cookieStatus = UiText.get("ui.account.cookie_verifying", "正在验证 Cookie…");

		Multithreading.runAsync(() -> {
			try {
				CookieAuth.MinecraftProfile profile = authenticateCookieInput(input);
				AccountManager accountManager = Soar.getInstance().getAccountManager();
				Account account = new Account(profile.name, profile.uuid, profile.token, AccountType.COOKIE);
				account.setMsRefreshToken(profile.refreshToken);

				Account old = accountManager.getAccountByName(profile.name);

				if(old != null) {
					account.setSkinFile(old.getSkinFile());
					accountManager.getAccounts().remove(old);
				}

				try {
					FileManager fileManager = Soar.getInstance().getFileManager();
					File headDir = new File(fileManager.getCacheDir(), "head");

					if(!headDir.exists()) {
						fileManager.createDir(headDir);
					}

					accountManager.getAuthenticator().getSkinDownloader().downloadFace(headDir, profile.name, UUIDTypeAdapter.fromString(profile.uuid));
				} catch(Throwable ignored) {}

				accountManager.getAccounts().add(account);
				accountManager.applyStoredSession(account);
				accountManager.setCurrentAccount(account);
				accountManager.save();
				cookieLoginSucceeded = true;
			} catch(Throwable t) {
				cookieStatus = cookieErrorMessage(t);
				SoarLogger.error("Cookie login failed: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
			} finally {
				cookieBusy = false;
			}
		});
	}

	private CookieAuth.MinecraftProfile authenticateCookieInput(String raw) throws Exception {

		String input = raw.trim();

		// 允许直接粘贴浏览器请求头里的 "Cookie: a=b; c=d"
		if(input.regionMatches(true, 0, "Cookie:", 0, 7)) {
			input = input.substring(7).trim();
		}

		try {
			return CookieAuth.authenticate(CookieParser.fromText(input));
		} catch(CookieAuthException parseFailed) {
			java.util.List<String> tokens = TokenImporter.extractValues(input);

			if(!tokens.isEmpty()) {
				return TokenImporter.importSingleToken(tokens.get(0));
			}

			throw parseFailed;
		}
	}

	// Token 页专用的错误文案：不能复用 Cookie 那套，否则贴令牌失败会提示「请重新获取 Cookie」。
	private String tokenErrorMessage(Throwable t) {

		String message = t.getMessage() == null ? "" : t.getMessage();
		String lower = message.toLowerCase();

		if(lower.contains("rate-limit")) {
			return UiText.get("ui.account.cookie_ratelimit", "请求过于频繁，请稍后再试");
		}
		if(lower.contains("rejected") || lower.contains("invalid") || lower.contains("expired")
				|| lower.contains("profile lookup failed") || lower.contains("token")) {
			return UiText.get("ui.account.token_invalid", "令牌无效或已过期，请重新获取");
		}
		return UiText.get("ui.account.token_failed", "登录失败") + ": " + message;
	}

	private String cookieErrorMessage(Throwable t) {

		String message = t.getMessage() == null ? "" : t.getMessage();
		String lower = message.toLowerCase();

		if(lower.contains("missing microsoft session cookies") || lower.contains("no login.live.com cookies") || lower.contains("missing a valid msa")) {
			return UiText.get("ui.account.cookie_incomplete", "Cookie 里缺少微软登录凭据");
		}
		if(lower.contains("unrecognized cookie format") || lower.contains("unrecognized import format") || lower.contains("invalid")) {
			return UiText.get("ui.account.cookie_invalid", "无法识别 Cookie 或令牌格式");
		}
		if(lower.contains("rate-limit")) {
			return UiText.get("ui.account.cookie_ratelimit", "请求过于频繁，请稍后再试");
		}
		if(lower.contains("doesn't have minecraft") || lower.contains("noxbox")) {
			return UiText.get("ui.account.cookie_noxbox", "该账号未关联 Minecraft");
		}
		if(lower.contains("expired") || lower.contains("rejected") || lower.contains("failed") || lower.contains("unexpected") || lower.contains("unable to parse")) {
			return UiText.get("ui.account.cookie_expired", "凭据已失效，请重新获取 Cookie");
		}
		return UiText.get("ui.account.cookie_failed", "登录失败") + ": " + message;
	}

	/**
	 * Token 登录：先拿令牌去 Minecraft Services 换真实用户名 + UUID，再写 session。
	 * <p>直接把令牌当 session 用是不行的：微软的 Minecraft 访问令牌里没有 {@code name} 字段
	 * （只有 {@code pfd[0].name}），解析不出名字就会退回占位名和离线 UUID，服务器验证必然失败。
	 * 换身份要连外网，所以和 Cookie 页一样放后台线程，结果回到主线程再切界面。</p>
	 */
	private void loginWithToken(AccountManager accountManager) {

		if(tokenBusy) {
			return;
		}

		final String token = tokenBox.getText().trim();

		if(token.isEmpty()) {
			return;
		}

		// 名字 / UUID 留空就用令牌换回来的真实身份；填了就以填的为准。
		final String manualName = textBox.getText().trim();
		final String manualUuid = uuidBox.getText().trim();

		tokenBusy = true;
		tokenStatus = UiText.get("ui.account.cookie_verifying", "正在验证…");

		Multithreading.runAsync(() -> {
			try {
				CookieAuth.MinecraftProfile profile = CookieAuth.profileFromAccessToken(token);

				String name = manualName.isEmpty() ? profile.name : manualName;
				String uuid = manualUuid.isEmpty() ? profile.uuid : manualUuid;

				Account account = new Account(name, uuid, token, AccountType.TOKEN);

				Account old = accountManager.getAccountByName(name);

				if(old != null) {
					account.setSkinFile(old.getSkinFile());
					accountManager.getAccounts().remove(old);
				}

				try {
					FileManager fileManager = Soar.getInstance().getFileManager();
					File headDir = new File(fileManager.getCacheDir(), "head");

					if(!headDir.exists()) {
						fileManager.createDir(headDir);
					}

					accountManager.getAuthenticator().getSkinDownloader().downloadFace(headDir, name, UUIDTypeAdapter.fromString(uuid));
				} catch(Throwable ignored) {}

				accountManager.getAccounts().add(account);
				accountManager.applyStoredSession(account);
				accountManager.setCurrentAccount(account);
				accountManager.save();
				tokenLoginSucceeded = true;
			} catch(Throwable t) {
				tokenStatus = tokenErrorMessage(t);
				SoarLogger.error("Token login failed: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
			} finally {
				tokenBusy = false;
			}
		});
	}

	private String offlineUuid(String name) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString();
	}

	@Override
	public void keyTyped(char typedChar, int keyCode) {
		if(closing) return;

		if(activeTab == 3 && cookieBox.isFocused()) {
			boolean ctrl = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
			if(ctrl && keyCode == Keyboard.KEY_V) {
				String clip = IOUtils.getStringFromClipboard();
				if(clip != null && !clip.trim().isEmpty()) {
					cookieClipboard = clip.trim();
					cookieBox.setText(UiText.get("ui.account.cookie_pasted", "已粘贴 Cookie，点击登录"));
				}
				return;
			}
			if(cookieClipboard != null && !ctrl && (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE || typedChar >= 32)) {
				cookieClipboard = null;
				cookieBox.setText("");
			}
			cookieBox.keyTyped(typedChar, keyCode);
		}else if(activeTab == 1) {
			textBox.keyTyped(typedChar, keyCode);
		}else if(activeTab == 2) {
			textBox.keyTyped(typedChar, keyCode);
			uuidBox.keyTyped(typedChar, keyCode);
			tokenBox.keyTyped(typedChar, keyCode);
		}

		if(keyCode == Keyboard.KEY_ESCAPE) {
			boolean anyFocused = (activeTab == 3 && cookieBox.isFocused())
					|| (activeTab == 1 && textBox.isFocused())
					|| (activeTab == 2 && (textBox.isFocused() || uuidBox.isFocused() || tokenBox.isFocused()));
			if(!anyFocused) closeOverlay();
		}
	}

	private Runnable getAfterLoginRunnable() {

		return new Runnable() {
			@Override
			public void run() {
				if(Soar.getInstance().getApi().isFirstLogin()) {
					setCurrentScene(getSceneByClass(LastMessageScene.class));
				}else if(getParent().isOverlayOpen(AccountScene.this)) {
					// 只收起账号抽屉；如果旁边还开着壁纸卡片，它保持原样。
					getParent().hideOverlay(AccountScene.this);
				}else {
					setCurrentScene(getSceneByClass(MainScene.class));
				}
			}
		};
	}

}