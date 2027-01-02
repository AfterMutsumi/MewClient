package me.eldodebug.soar.gui.mainmenu;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.lwjgl.input.Mouse;
import org.lwjgl.nanovg.NanoVG;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.GuiSplashScreen;
import me.eldodebug.soar.gui.mainmenu.impl.AccountScene;
import me.eldodebug.soar.gui.mainmenu.impl.BackgroundScene;
import me.eldodebug.soar.gui.mainmenu.impl.MainScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.AccentColorSelectScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.CheckingDataScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.FirstLoginScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.LastMessageScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.LoginMessageScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.ThemeSelectScene;
import me.eldodebug.soar.gui.mainmenu.impl.welcome.WelcomeMessageScene;
import me.eldodebug.soar.gui.style.IslandDesign;
import me.eldodebug.soar.gui.style.IslandUi;
import me.eldodebug.soar.gui.style.SpringAnim;
import me.eldodebug.soar.management.account.Account;
import me.eldodebug.soar.management.account.AccountManager;
import me.eldodebug.soar.management.account.AvatarManager;
import me.eldodebug.soar.management.event.impl.EventRenderNotification;
import me.eldodebug.soar.management.music.MusicGate;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.management.nanovg.font.Icon;
import me.eldodebug.soar.management.nanovg.font.MaterialIcons;
import me.eldodebug.soar.management.profile.mainmenu.BackgroundManager;
import me.eldodebug.soar.management.profile.mainmenu.impl.Background;
import me.eldodebug.soar.management.profile.mainmenu.impl.CustomBackground;
import me.eldodebug.soar.management.profile.mainmenu.impl.DefaultBackground;
import me.eldodebug.soar.utils.render.blur.KawaseBlur;
import me.eldodebug.soar.utils.MathUtils;
import me.eldodebug.soar.utils.animation.normal.Animation;
import me.eldodebug.soar.utils.animation.normal.Direction;
import me.eldodebug.soar.utils.animation.normal.other.DecelerateAnimation;
import me.eldodebug.soar.utils.mouse.MouseUtils;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.ResourceLocation;

/**
 * Main menu frame: compact chrome around the scene, no decorative panels.
 * All sizes follow the screen height (design reference 960x540) so the menu keeps
 * the proportions of the approved preview at every resolution and GUI scale.
 */
public class GuiSoarMainMenu extends GuiScreen {

	private static final float REF_H = 540F;
	private static final float TOP_BTN = IslandDesign.BASE_H;
	private static final float TOP_BTN_GAP = IslandDesign.GAP;
	private static final float MARGIN = 10F;
	private static final float ACCOUNT_H = IslandDesign.BASE_H;
	private static final float ACCOUNT_ROW_H = 36F;

	private MainMenuScene currentScene;
	/** Open drawers, oldest first: the account card and the wallpaper card can stay open together. */
	private final ArrayList<MainMenuScene> overlays = new ArrayList<MainMenuScene>();
	private boolean autoOpenAccount;
	private long sceneFadeStartNanos;
	// One-time startup transition: the loading screen's dark frame fades away over the menu while
	// the brand mark and the three capsules settle in with the same easeOutCubic + 200/21 spring.
	private static boolean startupIntroDone;
	private boolean introActive;
	private float introElapsed;
	private static final float INTRO_FADE_SECONDS = 0.34F;

	private SpringAnim closeFocusAnimation = new SpringAnim();
	private SpringAnim backgroundSelectFocusAnimation = new SpringAnim();
	private SpringAnim backgroundSpringX = new SpringAnim(0.72F);
	private SpringAnim backgroundSpringY = new SpringAnim(0.30F);

	private boolean openAccount;
	private SpringAnim accountAnimation = new SpringAnim();
	// Pill width follows the selected account name; the spring softens the width change on switches.
	private final SpringAnim accountPillWidthAnim = new SpringAnim();
	private boolean accountPillWidthInit;
	private final SpringAnim accountChipsPresence = new SpringAnim();
	// Separate springs: Add account grows to the RIGHT (240/18), account list drops DOWN (240/18).
	private final IslandDesign.Spring addChipSpring = new IslandDesign.Spring(240F, 18F, 0.004F, 0.02F);
	private final IslandDesign.Spring accountListSpring = new IslandDesign.Spring(240F, 18F, 0.004F, 0.02F);
	private final Map<String, SpringAnim> accountChipHovers = new HashMap<String, SpringAnim>();
	private SpringAnim headerFocusAnimation = new SpringAnim();
	private long animLastNanos;
	private float frameDt = 0.016F;

	private ArrayList<MainMenuScene> scenes = new ArrayList<MainMenuScene>();

	private Account removeAccount;
	// 删除账号的退场动画：点垃圾桶后先把这一行淡出+右滑+微缩，动画跑完才真正从列表里摘掉。
	private Account removingAccount;
	private final SpringAnim removingSpring = new SpringAnim();

	public GuiSoarMainMenu() {

		Soar instance = Soar.getInstance();

		scenes.add(new MainScene(this));
		scenes.add(new AccountScene(this));
		scenes.add(new BackgroundScene(this));
		scenes.add(new WelcomeMessageScene(this));
		scenes.add(new ThemeSelectScene(this));
		scenes.add(new AccentColorSelectScene(this));
		scenes.add(new LoginMessageScene(this));
		scenes.add(new FirstLoginScene(this));
		scenes.add(new LastMessageScene(this));
		scenes.add(new CheckingDataScene(this));

		if(instance.getApi().isFirstLogin()) {
			currentScene = getSceneByClass(WelcomeMessageScene.class);
		} else {
			currentScene = getSceneByClass(MainScene.class);
			if(instance.getAccountManager().getCurrentAccount() == null) {
				autoOpenAccount = true;
			}
		}
	}

	private float s(ScaledResolution sr) {
		// Proportional to the window on both axes: shrinking the window shrinks the top buttons,
		// account pill, footer and drawers by the same ratio (no 0.82 floor keeping them oversized).
		return Math.max(0.25F, Math.min(1.08F, Math.min(sr.getScaledWidth() / 960F, sr.getScaledHeight() / REF_H)));
	}

	@Override
	public void initGui() {

		currentScene.initGui();

		// 上面那行会把场景切进主菜单（可能触发场景回调），所以暂停放在最后。
		// 只暂停，不负责续播：真正的恢复点在世界加载（SoarHandler.onLoadWorld → MusicGate.resumeOnWorldJoin）。
		MusicGate.pauseForMenu();
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {

		// The main menu is on screen: loading is over, stop repainting the loading frame on display swaps.
		GuiSplashScreen.finish();

		ScaledResolution sr = new ScaledResolution(mc);

		long animNow = System.nanoTime();
		if(animLastNanos != 0L) {
			// Real elapsed time, never clamped up: a 0.001s floor made high-FPS menus (well above
			// 1000 fps) advance every account/UI spring faster than wall-clock time.
			frameDt = Math.min(0.1F, Math.max(0.00001F, (animNow - animLastNanos) / 1000000000F));
		}
		animLastNanos = animNow;

		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		boolean isFirstLogin = instance.getApi().isFirstLogin();

		if(removeAccount != null) {
			// 先起退场动画，不要立刻从列表里摘：不然那一行会瞬间消失，看着像没反应。
			removingAccount = removeAccount;
			removingSpring.snapTo(0F);
			removeAccount = null;
		}

		if(removingAccount != null) {
			removingSpring.update(1F, 190F, 24F, frameDt);
			if(removingSpring.value >= 0.995F) {
				// 交给 AccountManager：删当前账号时它会顺手切到下一个，不会留下悬空指针
				instance.getAccountManager().removeAccount(removingAccount);
				removingAccount = null;
				removingSpring.snapTo(0F);
			}
		}
		updateAccountPillWidth(instance.getAccountManager(), nvg, sr);

		// Start the one-time startup transition only when the very first screen is the main menu.
		if(!startupIntroDone) {
			if(!(currentScene instanceof MainScene) || isFirstLogin) {
				startupIntroDone = true;
				introActive = false;
			} else if(!introActive && introElapsed == 0F) {
				introActive = true;
			}
		}

		// Parallax is the pointer's position across the whole window, centred at 0.5.
		// Offsets stay symmetric around the centre and never clip at the screen edge.
		float px = mc.displayWidth > 0 ? Mouse.getX() / (float) mc.displayWidth : 0.5F;
		float py = mc.displayHeight > 0 ? Mouse.getY() / (float) mc.displayHeight : 0.5F;
		px = Math.max(0F, Math.min(1F, px));
		py = Math.max(0F, Math.min(1F, py));
		if(me.eldodebug.soar.debug.UiCapture.isEnabled()) {
			Float fx = me.eldodebug.soar.debug.UiCapture.forcedParallaxX();
			Float fy = me.eldodebug.soar.debug.UiCapture.forcedParallaxY();
			if(fx != null) px = fx;
			if(fy != null) py = fy;
		}
		backgroundSpringX.update(px, 150F, 22F, frameDt);
		backgroundSpringY.update(py, 150F, 22F, frameDt);

		BackgroundManager backgroundManager = instance.getProfileManager().getBackgroundManager();
		nvg.setupAndDraw(() -> drawNanoVG(sr, instance, nvg));

		// Blur the current frame directly every frame, like the original GitHub main menu.
		// Nothing is cached or shifted with the parallax offset, so the wallpaper edges can never
		// smear or stretch, and the smooth iteration blend keeps the blur slider free of steps.
		float backgroundBlur = backgroundManager.getBlurRadius();
		if(backgroundBlur > 0.25F) {
			try {
				KawaseBlur.renderFullScreenFresh(backgroundBlur);
			} catch (Throwable ignored) {}
		}

		nvg.setupAndDraw(() -> {
			int overlayAlpha = (int) Math.min(255, Math.round(backgroundManager.getOverlayAlpha()));
			if(overlayAlpha > 0) {
				nvg.drawRect(0, 0, sr.getScaledWidth(), sr.getScaledHeight(), new Color(0, 0, 0, overlayAlpha));
			}
		});

		if(currentScene != null) {
			currentScene.drawScreen(mouseX, mouseY, partialTicks);
		}
		if(autoOpenAccount && overlays.isEmpty() && currentScene instanceof MainScene) {
			autoOpenAccount = false;
			openOverlay(getSceneByClass(AccountScene.class), 0F, sr.getScaledHeight() * 0.5F);
		}
		for(int i = 0; i < overlays.size(); i++) {
			overlays.get(i).drawScreen(mouseX, mouseY, partialTicks);
		}

		nvg.setupAndDraw(() -> {
			if(!isFirstLogin) {
				drawButtons(mouseX, mouseY, sr, nvg);
			}
			drawFooter(sr, instance, nvg);
		});

		if(!isFirstLogin && !isOverlayOpen(AccountScene.class)) {
			drawAccount(mouseX, mouseY, instance, nvg);
		}

		nvg.setupAndDraw(() -> {
			new EventRenderNotification().call();
		});

		// Startup transition: the dark loading frame + centred SOAR mark (identical to GuiSplashScreen)
		// stays on the first menu frames, then dissolves with easeOutCubic over INTRO_FADE_SECONDS.
		// Progress advances per rendered frame (capped at 0.05s), so a startup stall can never skip
		// the fade or leave the loading mark replaced by a black gap.
		if(introActive) {
			float p = IslandUi.clamp01(introElapsed / INTRO_FADE_SECONDS);
			if(p < 1F) {
				final float ia = 1F - IslandUi.easeOutCubic(p);
				final float sw = sr.getScaledWidth(), sh = sr.getScaledHeight();
				nvg.setupAndDraw(() -> GuiSplashScreen.drawFrame(nvg, sw, sh, ia));
			}
			introElapsed += Math.min(frameDt, 0.05F);
			if(introElapsed >= INTRO_FADE_SECONDS) {
				startupIntroDone = true;
				introActive = false;
			}
		}

		super.drawScreen(mouseX, mouseY, partialTicks);
	}

	// ===================== footer =====================

	private void drawFooter(ScaledResolution sr, Soar instance, NanoVGManager nvg) {
		float k = s(sr);
		float y = sr.getScaledHeight() - 8F * k;
		float sw = sr.getScaledWidth();

		String left = "Mew Client " + instance.getVersion();
		IslandUi.text(nvg, left, 10F * k, y, new Color(255, 255, 255, 190), 6.0F * k, Fonts.MEDIUM);
		IslandUi.textRight(nvg, "Copyright Mojang AB. Do not distribute!", sw - 10F * k, y, new Color(255, 255, 255, 160), 5.6F * k, Fonts.REGULAR);
	}

	private void drawNanoVG(ScaledResolution sr, Soar instance, NanoVGManager nvg) {

		Background currentBackground = instance.getProfileManager().getBackgroundManager().getCurrentBackground();

		float bgX = backgroundOffsetX();
		float bgY = backgroundOffsetY();
		float bgWidth = sr.getScaledWidth() + BACKGROUND_OVERSCAN_X;
		float bgHeight = sr.getScaledHeight() + BACKGROUND_OVERSCAN_Y;

		if(currentBackground instanceof DefaultBackground) {
			DefaultBackground bg = (DefaultBackground) currentBackground;
			nvg.drawImageCover(bg.getImage(), bgX, bgY, bgWidth, bgHeight, 0F);
		}else if(currentBackground instanceof CustomBackground) {
			CustomBackground bg = (CustomBackground) currentBackground;
			nvg.drawImageCover(bg.getImage(), bgX, bgY, bgWidth, bgHeight, 0F);
		}
	}

	private static final int BACKGROUND_OVERSCAN_X = 21;
	private static final int BACKGROUND_OVERSCAN_Y = 20;

	private float backgroundOffsetX() {
		float nx = Math.max(0F, Math.min(1F, backgroundSpringX.value));
		return -BACKGROUND_OVERSCAN_X * (1F - nx);
	}

	private float backgroundOffsetY() {
		float ny = Math.max(0F, Math.min(1F, backgroundSpringY.value));
		return -BACKGROUND_OVERSCAN_Y * (1F - ny);
	}

	// ===================== top-right buttons =====================

	private float closeButtonX(ScaledResolution sr) {
		float k = s(sr);
		return sr.getScaledWidth() - MARGIN * k - TOP_BTN * k;
	}

	public float wallpaperButtonX(ScaledResolution sr) {
		float k = s(sr);
		return closeButtonX(sr) - TOP_BTN_GAP * k - TOP_BTN * k;
	}

	public float wallpaperButtonY(ScaledResolution sr) {
		return MARGIN * s(sr);
	}

	public float topButtonSize(ScaledResolution sr) {
		return TOP_BTN * s(sr);
	}

	public float accountPillX(ScaledResolution sr) {
		return MARGIN * s(sr);
	}

	public float accountPillY(ScaledResolution sr) {
		return MARGIN * s(sr);
	}

	public float accountPillHeight(ScaledResolution sr) {
		return ACCOUNT_H * s(sr);
	}

	/** Visual pill width, animated so switching accounts resizes the capsule smoothly. */
	public float accountPillWidth(NanoVGManager nvg, ScaledResolution sr) {
		if(!accountPillWidthInit) return accountHeaderWidth(Soar.getInstance().getAccountManager(), nvg, sr);
		return Math.max(1F, accountPillWidthAnim.value);
	}

	private void updateAccountPillWidth(AccountManager accountManager, NanoVGManager nvg, ScaledResolution sr) {
		float target = accountHeaderWidth(accountManager, nvg, sr);
		if(!accountPillWidthInit) {
			accountPillWidthAnim.snapTo(target);
			accountPillWidthInit = true;
		}
		accountPillWidthAnim.update(target, 200F, 21F, frameDt);
	}

	private void drawButtons(int mouseX, int mouseY, ScaledResolution sr, NanoVGManager nvg) {
		float k = s(sr);
		float closeX = closeButtonX(sr);
		float wallX = wallpaperButtonX(sr);
		float top = MARGIN * k;
		float size = TOP_BTN * k;

		boolean closeHover = MouseUtils.isInside(mouseX, mouseY, (int) closeX, (int) top, (int) Math.ceil(size), (int) Math.ceil(size));
		boolean wallHover = MouseUtils.isInside(mouseX, mouseY, (int) wallX, (int) top, (int) Math.ceil(size), (int) Math.ceil(size));
		closeFocusAnimation.update(closeHover ? 1F : 0F, 200F, 21F, frameDt);
		backgroundSelectFocusAnimation.update(wallHover ? 1F : 0F, 200F, 21F, frameDt);

		// The wallpaper card grows directly out of the image button: BackgroundScene draws the
		// button's shell and its disc (gliding into the card header) while open, and the close button
		// dissolves under the growing glass, fading back in as the card shrinks into the button.
		BackgroundScene bgOpen = getOverlay(BackgroundScene.class);
		if(bgOpen == null) {
			IslandUi.topButton(nvg, wallX, top, size, size, MaterialIcons.IMAGE,
					IslandUi.clamp01(backgroundSelectFocusAnimation.value), null, false, 1F);
		}
		float closeOpacity = bgOpen != null ? bgOpen.getCloseButtonOpacity() : 1F;
		if(closeOpacity > 0.012F) {
			IslandUi.topButton(nvg, closeX, top, size, size, MaterialIcons.CLOSE,
					IslandUi.clamp01(closeFocusAnimation.value), null, true, closeOpacity);
		}
	}

	// ===================== account switcher =====================

	private float accountNameFont(ScaledResolution sr) {
		return 8.8F * s(sr);
	}

	private float maxAccountNameWidth(AccountManager accountManager, NanoVGManager nvg, ScaledResolution sr) {
		float font = accountNameFont(sr);
		float max = 0F;
		for(Account acc : accountManager.getAccounts()) {
			float w = nvg.getTextWidth(acc.getName(), font, Fonts.MEDIUM);
			if(w > max) max = w;
		}
		return Math.max(24F * s(sr), max);
	}

	private static float pillFixedWidth(float k) {
		// left pad 9 + disc 24 + gap 6 + chevron 10 + right pad 9
		return (IslandDesign.PAD + IslandDesign.DISC_D + IslandDesign.GAP + 10F + IslandDesign.PAD) * k;
	}

	/** Target pill width: follows the SELECTED account's name and leaves room for the Add button on the right. */
	private float accountHeaderWidth(AccountManager accountManager, NanoVGManager nvg, ScaledResolution sr) {
		float k = s(sr);
		float fixed = pillFixedWidth(k);
		Account current = accountManager.getCurrentAccount();
		float nameW = current != null
				? nvg.getTextWidth(current.getName(), accountNameFont(sr), Fonts.MEDIUM)
				: maxAccountNameWidth(accountManager, nvg, sr);
		float rightLimit = wallpaperButtonX(sr) - 10F * k;
		float maxPill = rightLimit - MARGIN * k - TOP_BTN_GAP * k - ACCOUNT_H * k;
		float maxName = Math.max(24F * k, maxPill - fixed);
		// Small cushion (2k) so the animated width settling a fraction below its target can never
		// push the selected name into an ellipsis.
		float nameSlot = Math.max(24F * k, Math.min(nameW + 2F * k, maxName));
		return fixed + nameSlot;
	}

	private void drawAccount(int mouseX, int mouseY, Soar instance, NanoVGManager nvg) {
		Account currentAccount = instance.getAccountManager().getCurrentAccount();
		nvg.setupAndDraw(() -> drawAccountNanoVG(mouseX, mouseY, instance, nvg, currentAccount));
	}

	private void drawAccountNanoVG(int mouseX, int mouseY, Soar instance, NanoVGManager nvg, Account currentAccount) {
		AccountManager accountManager = instance.getAccountManager();
		if(currentAccount == null) return;

		ScaledResolution sr = new ScaledResolution(mc);
		float k = s(sr);
		boolean firstLogin = instance.getApi().isFirstLogin();
		if(firstLogin) {
			// during onboarding only the account card is on screen; keep the old top-left chrome hidden
		}

		float headerW = accountPillWidth(nvg, sr);
		float hx = MARGIN * k, hy = MARGIN * k;
		float progressRaw = accountAnimation.update(openAccount ? 1F : 0F, 200F, 21F, frameDt);
		float progress = IslandUi.clamp01(progressRaw);
		float headerH = ACCOUNT_H * k;
		float radius = Math.min(IslandDesign.RADIUS * k, headerH * 0.5F);

		boolean headerHover = MouseUtils.isInside(mouseX, mouseY, (int) hx, (int) hy, (int) Math.ceil(headerW), (int) Math.ceil(headerH));
		headerFocusAnimation.update(headerHover || openAccount ? 1F : 0F, 200F, 21F, frameDt);
		float hh = IslandUi.clamp01(headerFocusAnimation.value);

		IslandDesign.capsule(nvg, hx, hy, headerW, headerH, radius, hh, 1F);

		// round avatar inside the 24px header slot
		// 走 AvatarManager：缓存里没有时按 UUID 后台拉一次，不用先登录这个账号。
		File headFile = AvatarManager.getInstance().getHeadFile(currentAccount);
		float avSize = IslandDesign.DISC_D * k;
		float avX = hx + IslandDesign.PAD * k, avY = hy + (headerH - avSize) * 0.5F;
		if(headFile != null && headFile.exists()) {
			nvg.drawRoundedImage(headFile, avX, avY, avSize, avSize, avSize * 0.5F);
		}else if(mc.getSession() != null && currentAccount.getName().equals(mc.getSession().getUsername())) {
			nvg.drawPlayerHead(mc.thePlayer != null ? mc.thePlayer.getLocationSkin() : new ResourceLocation("textures/entity/steve.png"), avX, avY, avSize, avSize, avSize * 0.5F);
		}else {
			nvg.drawPlayerHead(new ResourceLocation("textures/entity/steve.png"), avX, avY, avSize, avSize, avSize * 0.5F);
		}

		String name = currentAccount.getName();
		float font = accountNameFont(sr);
		float nameSlot = Math.max(10F * k, headerW - pillFixedWidth(k));
		float nameW = nvg.getTextWidth(name, font, Fonts.MEDIUM);
		String fitted = nameW <= nameSlot + 0.75F * k ? name : IslandUi.fit(nvg, name, font, Fonts.MEDIUM, nameSlot);
		float nameX = hx + IslandDesign.TEXT_X * k;
		nvg.drawTextMid(fitted, nameX, hy + headerH * 0.5F, Color.WHITE, font, Fonts.MEDIUM);

		// Chevron turns around its own centre like an icon, never bobbing up and down.
		float chx = hx + headerW - (IslandDesign.PAD + 5F) * k;
		float chy = hy + headerH * 0.5F;
		Color chc = IslandDesign.mix(new Color(255, 255, 255, 165), Color.WHITE, hh);
		nvg.save();
		nvg.translate(chx, chy);
		NanoVG.nvgRotate(nvg.getContext(), (float) Math.toRadians(180F * IslandUi.clamp01(progress)));
		drawChevron(nvg, 0F, 0F, chc, 2.8F * k, 1.1F * k);
		nvg.restore();

		accountChipsPresence.update(openAccount ? 1F : 0F, 180F, 22F, frameDt);
		addChipSpring.target = openAccount ? 1F : 0F;
		addChipSpring.update(frameDt);
		accountListSpring.target = openAccount ? 1F : 0F;
		accountListSpring.update(frameDt);
		float chipPresence = IslandUi.clamp01(accountChipsPresence.value);
		if(progress <= 0.01F && chipPresence <= 0.01F && addChipSpring.value <= 0.01F && accountListSpring.value <= 0.01F) return;
		drawAccountChips(nvg, mouseX, mouseY, instance, currentAccount);
	}

	private static final class AccountChipLayout {
		ArrayList<Account> others = new ArrayList<Account>();
		float[] rowYs;
		float addX, addW;
		float listX, listY, listW, listH, rowH, rowGap, padH, padV, rowX, rowW;
		float k, pad, textX, disc, headerH, hy, gap, font;
	}

	/**
	 * Expanded account switcher layout: Add account grows to the RIGHT of the main pill, while
	 * previous accounts live inside one dropdown container that drops DOWNWARD under the pill.
	 * Every row is the same height as the main account pill.
	 */
	private AccountChipLayout accountChipLayout(AccountManager am, NanoVGManager nvg, ScaledResolution sr, Account current) {
		AccountChipLayout L = new AccountChipLayout();
		float k = s(sr);
		L.k = k;
		L.pad = IslandDesign.PAD * k;
		L.textX = IslandDesign.TEXT_X * k;
		L.disc = IslandDesign.DISC_D * k;
		L.font = 8.4F * k;
		L.headerH = ACCOUNT_H * k;
		L.hy = MARGIN * k;
		L.gap = TOP_BTN_GAP * k;
		float hx = MARGIN * k;
		float headerW = accountPillWidth(nvg, sr);
		float rightLimit = wallpaperButtonX(sr) - 10F * k;
		for(Account acc : am.getAccounts()) {
			if(!acc.equals(current)) L.others.add(acc);
		}
		int n = L.others.size();
		float colMax = Math.max(1F, rightLimit - hx);
		L.padH = 5F * k;
		L.padV = 5F * k;
		L.rowGap = 2F * k;
		L.rowH = ACCOUNT_H * k;
		float maxName = 0F;
		for(Account acc : L.others) {
			// No artificial cap: long names get container width too (clamped to the screen below).
			float nw = nvg.getTextWidth(acc.getName(), L.font, Fonts.MEDIUM);
			if(nw > maxName) maxName = nw;
		}
		float rowNeeded = (8F + IslandDesign.DISC_D + 6F + 9F + 10F + 8F) * k + maxName;
		L.listX = hx;
		L.listY = L.hy + L.headerH + L.gap;
		L.listW = Math.min(colMax, Math.max(headerW, rowNeeded + L.padH * 2F));
		L.rowX = L.listX + L.padH;
		L.rowW = Math.max(1F, L.listW - L.padH * 2F);
		L.listH = n > 0 ? L.padV * 2F + n * L.rowH + (n - 1) * L.rowGap : 0F;
		L.rowYs = new float[n];
		for(int r = 0; r < n; r++) {
			L.rowYs[r] = L.listY + L.padV + r * (L.rowH + L.rowGap);
		}
		L.addX = hx + headerW + L.gap;
		// Plus-only add button: square, same height and corner radius as the account pill.
		L.addW = Math.max(0F, Math.min(Math.max(0F, rightLimit - L.addX), L.headerH));
		return L;
	}

	/** Screen rect of the Add account capsule while the switcher is expanded: {x, y, w, h}. */
	public float[] addAccountChipRect(ScaledResolution sr) {
		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();
		AccountManager am = Soar.getInstance().getAccountManager();
		AccountChipLayout L = accountChipLayout(am, nvg, sr, am.getCurrentAccount());
		return new float[] { L.addX, L.hy, L.addW, L.headerH };
	}

	private void drawAccountChips(NanoVGManager nvg, int mouseX, int mouseY, Soar instance, Account current) {
		AccountManager am = instance.getAccountManager();
		ScaledResolution sr = new ScaledResolution(mc);
		AccountChipLayout L = accountChipLayout(am, nvg, sr, current);

        // ---- Add account: plus-only button springs to the RIGHT of the main pill ----
		float pA = addChipSpring.value;
		if(pA > 0.001F) {
			float grow = IslandUi.clamp(pA, 0F, 1.08F);
			float addW = Math.max(0F, L.addW * grow);
			if(addW >= 0.5F) {
				boolean hovered = pA > 0.6F && MouseUtils.isInside(mouseX, mouseY, (int) L.addX, (int) L.hy, (int) Math.ceil(L.addW), (int) Math.ceil(L.headerH));
				SpringAnim hs = accountChipHovers.computeIfAbsent("__add", key -> new SpringAnim());
				hs.update(hovered ? 1F : 0F, 200F, 21F, frameDt);
				float hov = IslandUi.clamp01(hs.value);
				float chipA = IslandUi.clamp01(pA * 1.5F);
				float slide = (1F - IslandUi.easeOutCubic(IslandUi.clamp01(pA))) * -10F * L.k;
				float drawX = L.addX + slide;
				float addR = Math.min(IslandDesign.RADIUS * L.k, L.headerH * 0.5F);
				IslandDesign.capsule(nvg, drawX, L.hy, addW, L.headerH, addR, hov, chipA);
				float contentT = IslandUi.easeOutCubic(IslandUi.clamp01((pA - 0.18F) / 0.52F));
				if(contentT > 0.012F) {
					nvg.save();
					nvg.scissor(drawX + 1F, L.hy + 1F, Math.max(0.5F, addW - 2F), Math.max(0.5F, L.headerH - 2F));
					IslandDesign.iconDisc(nvg, drawX + addW * 0.5F, L.hy + L.headerH * 0.5F, L.disc, MaterialIcons.ADD, Fonts.MATERIAL, 0F, contentT);
					nvg.restore();
				}
			}
		}

		// ---- Previous accounts: one dropdown container that springs DOWNWARD ----
		int n = L.others.size();
		if(n == 0) return;
		float pL = accountListSpring.value;
		if(pL <= 0.001F) return;
		float grow = IslandUi.clamp(pL, 0F, 1.03F);
		float visibleH = Math.max(1F, L.listH * grow);
		float listA = IslandUi.clamp01(pL * 1.35F);
		// Single cohesive container (not separate islands): holds every previous account row.
		IslandDesign.capsuleBg(nvg, L.listX, L.listY, L.listW, visibleH, IslandDesign.RADIUS * L.k, listA);
		nvg.save();
		nvg.scissor(L.listX + 1F, L.listY + 1F, Math.max(0.5F, L.listW - 2F), Math.max(0.5F, visibleH - 2F));
		for(int r = 0; r < n; r++) {
			Account acc = L.others.get(r);
			float rowY = L.rowYs[r];
			// Staggered ease-out curve: each row slides down into place while fading in.
			float rowT = IslandUi.clamp01((pL - 0.08F - r * 0.06F) / 0.60F);
			float e = IslandUi.easeOutCubic(rowT);
			if(e <= 0.012F) continue;
			// 正在删除的行：按退场进度淡出 + 右滑 + 微缩，让「点了垃圾桶」有明确反馈。
			float rm = acc == removingAccount ? IslandUi.clamp01(removingSpring.value) : 0F;
			if(rm >= 0.995F) continue;
			e *= 1F - rm;
			boolean hovered = pL > 0.75F && MouseUtils.isInside(mouseX, mouseY, (int) L.rowX, (int) rowY, (int) Math.ceil(L.rowW), (int) Math.ceil(L.rowH));
			SpringAnim hs = accountChipHovers.computeIfAbsent(acc.getName(), key -> new SpringAnim());
			hs.update(hovered ? 1F : 0F, 200F, 21F, frameDt);
			float hov = IslandUi.clamp01(hs.value);
			// Separate hover feedback for the trash button: red disc + red, slightly larger icon.
			float delCx = L.rowX + L.rowW - 14F * L.k;
			float delCy = rowY + L.rowH * 0.5F;
			float delR = 12F * L.k;
			float ddx = mouseX - delCx, ddy = mouseY - delCy;
			boolean delHovered = hovered && ddx * ddx + ddy * ddy <= delR * delR;
			SpringAnim delSpring = accountChipHovers.computeIfAbsent(acc.getName() + "__del", key -> new SpringAnim());
			delSpring.update(delHovered ? 1F : 0F, 200F, 21F, frameDt);
			float delHov = IslandUi.clamp01(delSpring.value);
			float dy = (e - 1F) * 8F * L.k;
			nvg.save();
			nvg.pushAlpha(Math.max(0F, e));
			nvg.translate((acc == removingAccount ? 14F * L.k * rm : 0F), dy);

			// Row highlight recedes while the pointer is on the trash button so the delete target is unambiguous.
			float rowR = Math.min(IslandDesign.RADIUS * L.k, L.rowH * 0.5F);
			nvg.drawRoundedRect(L.rowX, rowY, L.rowW, L.rowH, rowR, new Color(255, 255, 255, Math.round(8F + 38F * hov * (1F - 0.65F * delHov))));
			float cy = rowY + L.rowH * 0.5F;
			File ah = AvatarManager.getInstance().getHeadFile(acc);
			float ax = L.rowX + 8F * L.k, ay = cy - L.disc * 0.5F;
			if(ah != null && ah.exists()) {
				nvg.drawRoundedImage(ah, ax, ay, L.disc, L.disc, L.disc * 0.5F, 1F);
			}else {
				nvg.drawPlayerHead(new ResourceLocation("textures/entity/steve.png"), ax, ay, L.disc, L.disc, L.disc * 0.5F, 1F);
			}
			float nameX = L.rowX + (8F + IslandDesign.DISC_D + 6F) * L.k;
			float nameMax = Math.max(0F, L.rowX + L.rowW - 14F * L.k - 8F * L.k - nameX);
			if(nameMax > 6F * L.k) {
				String an = IslandUi.fit(nvg, acc.getName(), L.font, Fonts.MEDIUM, nameMax);
				int nameAlpha = Math.round((hovered ? 255F : 232F) * (1F - 0.25F * delHov));
				nvg.drawTextMid(an, nameX, cy, new Color(255, 255, 255, nameAlpha), L.font, Fonts.MEDIUM);
			}
			if(delHov > 0.01F) {
				nvg.drawCircle(delCx, cy, delR, new Color(255, 84, 84, Math.round(84F * delHov)));
			}
			Color delCol = IslandDesign.mix(new Color(255, 255, 255, hovered ? 255 : 195), new Color(255, 112, 112, 255), delHov);
			nvg.drawCenteredTextMid(MaterialIcons.DELETE, delCx, cy, delCol, 9.5F * L.k * (1F + 0.14F * delHov), Fonts.MATERIAL);
			nvg.popAlpha();
			nvg.restore();
		}
		nvg.restore();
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

	// ===================== interaction =====================

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton) {

		ScaledResolution sr = new ScaledResolution(mc);
		float k = s(sr);
		float top = MARGIN * k;
		float btnSize = TOP_BTN * k;

		Soar instance = Soar.getInstance();
		NanoVGManager nvg = instance.getNanoVGManager();
		AccountManager accountManager = instance.getAccountManager();
		boolean isFirstLogin = instance.getApi().isFirstLogin();

		if(mouseButton == 0 && !isFirstLogin) {

			// Close is clickable only while still visible (it fades under the wallpaper card).
			BackgroundScene bgOpen = getOverlay(BackgroundScene.class);
			float closeVisible = bgOpen != null ? bgOpen.getCloseButtonOpacity() : 1F;
			if(closeVisible > 0.45F && MouseUtils.isInside(mouseX, mouseY, (int) closeButtonX(sr), (int) top, (int) Math.ceil(btnSize), (int) Math.ceil(btnSize))) {
				mc.shutdown();
				return;
			}

			// While the wallpaper scene is open its image card lives at the shifted position and is
			// hit-tested by BackgroundScene itself; its original spot reopens it when it is closed.
			// Opening it never closes the account card: both drawers can stay open side by side.
			if(bgOpen == null && MouseUtils.isInside(mouseX, mouseY, (int) wallpaperButtonX(sr), (int) top, (int) Math.ceil(btnSize), (int) Math.ceil(btnSize))) {
				openAccount = false;
				openOverlay(getSceneByClass(BackgroundScene.class), mouseX, mouseY);
				return;
			}

			Account currentAccount = accountManager.getCurrentAccount();
			if(currentAccount != null) {
				float headerW = Math.max(accountHeaderWidth(accountManager, nvg, sr), accountPillWidth(nvg, sr));
				float hx = MARGIN * k, hy = MARGIN * k;
				float headerH = ACCOUNT_H * k;

				boolean accountDrawerActive = getOverlay(AccountScene.class) != null;
				if(!accountDrawerActive && MouseUtils.isInside(mouseX, mouseY, (int) hx, (int) hy, (int) Math.ceil(headerW), (int) Math.ceil(headerH))) {
					// 一级菜单永远是胶囊下拉（旧账号列表 + 右侧加号）；只有点加号才打开账号大卡片。
					// 壁纸卡片开着时也一样：下拉展开在它旁边，两只抽屉互不关闭。
					openAccount = !openAccount;
					return;
				}

				if(openAccount && !accountDrawerActive) {
					// Contained dropdown list under the pill + Add account capsule on the right of the main pill.
					AccountChipLayout L = accountChipLayout(accountManager, nvg, sr, currentAccount);
					for(int i = 0; i < L.others.size(); i++) {
						if(MouseUtils.isInside(mouseX, mouseY, (int) L.rowX, (int) L.rowYs[i], (int) Math.ceil(L.rowW), (int) Math.ceil(L.rowH))) {
							Account acc = L.others.get(i);
							float delCx = L.rowX + L.rowW - 14F * L.k;
							float delCy = L.rowYs[i] + L.rowH * 0.5F;
							float dx = mouseX - delCx, dy = mouseY - delCy;
							float delR = 12F * L.k;
							if(dx * dx + dy * dy <= delR * delR) {
								removeAccount = acc;
								return;
							}
							accountManager.switchAccount(acc);
							openAccount = false;
							return;
						}
					}
					if(MouseUtils.isInside(mouseX, mouseY, (int) L.addX, (int) L.hy, (int) Math.ceil(L.addW), (int) Math.ceil(L.headerH))) {
						openOverlay(getSceneByClass(AccountScene.class), mouseX, mouseY);
						return;
					}
					// Clicking anywhere else folds the switcher back and still lets the scene consume the click.
					openAccount = false;
				}
			}
		}

		// 从上往下找命中的抽屉：上面的抽屉优先，点中哪个就把哪个提到最前（键盘焦点也跟着它）。
		MainMenuScene clickedOverlay = null;
		for(int i = overlays.size() - 1; i >= 0; i--) {
			MainMenuScene scene = overlays.get(i);
			if(mouseButton != 0 || containsOverlayPoint(scene, mouseX, mouseY)) {
				clickedOverlay = scene;
				break;
			}
		}
		if(clickedOverlay != null) {
			bringToFront(clickedOverlay);
			clickedOverlay.mouseClicked(mouseX, mouseY, mouseButton);
		} else if(!overlays.isEmpty()) {
			if(mouseButton == 0) {
				// 抽屉外的点击只收起最上层的抽屉，另一个抽屉保持打开，不再把同一次点击透传给主菜单。
				MainMenuScene topOverlay = getTopOverlay();
				if(topOverlay instanceof AccountScene) {
					((AccountScene) topOverlay).closeOverlay();
				} else if(topOverlay instanceof BackgroundScene) {
					((BackgroundScene) topOverlay).closeOverlay();
				}
				return;
			}
		} else {
			currentScene.mouseClicked(mouseX, mouseY, mouseButton);
		}
		try {
			super.mouseClicked(mouseX, mouseY, mouseButton);
		} catch (IOException e) {}
	}

	@Override
	public void mouseReleased(int mouseX, int mouseY, int mouseButton) {
		if(!overlays.isEmpty()) {
			for(int i = overlays.size() - 1; i >= 0; i--) {
				overlays.get(i).mouseReleased(mouseX, mouseY, mouseButton);
			}
		} else {
			currentScene.mouseReleased(mouseX, mouseY, mouseButton);
		}
	}

	@Override
	public void keyTyped(char typedChar, int keyCode) {
		if(!overlays.isEmpty()) {
			getTopOverlay().keyTyped(typedChar, keyCode);
		} else {
			currentScene.keyTyped(typedChar, keyCode);
		}
	}

	@Override
	public void onGuiClosed() {
		currentScene.onGuiClosed();
		for(int i = 0; i < overlays.size(); i++) {
			overlays.get(i).onGuiClosed();
		}
	}

	public MainMenuScene getCurrentScene() {
		return currentScene;
	}

	public void setCurrentScene(MainMenuScene currentScene) {
		if(this.currentScene != null) {
			this.currentScene.onSceneClosed();
		}
		for(int i = 0; i < overlays.size(); i++) {
			overlays.get(i).onSceneClosed();
		}
		overlays.clear();
		this.openAccount = false;
		this.accountAnimation.snapTo(0F);
		accountChipsPresence.snapTo(0F);
		addChipSpring.snapTo(0F);
		accountListSpring.snapTo(0F);
		this.headerFocusAnimation.snapTo(0F);
		this.currentScene = currentScene;
		sceneFadeStartNanos = System.nanoTime();
		if(this.currentScene != null) {
			this.currentScene.clearOpenOrigin();
			this.currentScene.initScene();
		}
	}

	/** 从点击位置展开的切换：二级页会围绕 (originX, originY) 弹簧放大出来。 */
	public void setCurrentScene(MainMenuScene currentScene, float originX, float originY) {
		setCurrentScene(currentScene);
		if(currentScene != null) currentScene.setOpenOrigin(originX, originY);
	}

	public boolean isDoneBackgroundAnimation() {
		return currentScene == null || System.nanoTime() - sceneFadeStartNanos > 240000000L;
	}

	// ===================== overlay drawers =====================

	/**
	 * Drawers live together: the account card and the wallpaper card can both stay open at the
	 * same time (account on the left, wallpaper on the right), each with its own spring state.
	 * The list order is the z-order; the last entry is the topmost / focused drawer.
	 */
	public void openOverlay(MainMenuScene scene, float originX, float originY) {
		if(scene == null) return;
		// Fold the dropdown with its normal spring animation; never snap it shut for the wallpaper
		// card (the pill stays visible and must close smoothly).
		openAccount = false;
		if(scene instanceof AccountScene) {
			// The whole pill is hidden while the account card is open, so collapse its dropdown state
			// right now; otherwise the frozen open dropdown (plus button, account row, rotated chevron)
			// flashes back for a moment when the card closes into the pill.
			accountAnimation.snapTo(0F);
			accountChipsPresence.snapTo(0F);
			addChipSpring.snapTo(0F);
			accountListSpring.snapTo(0F);
			headerFocusAnimation.snapTo(0F);
		}
		if(overlays.contains(scene)) {
			bringToFront(scene);
			openOverlayAt(scene, originX, originY);
			return;
		}
		overlays.add(scene);
		openOverlayAt(scene, originX, originY);
	}

	private void openOverlayAt(MainMenuScene scene, float originX, float originY) {
		if(scene instanceof AccountScene) {
			((AccountScene) scene).openOverlayAt(originX, originY);
		} else if(scene instanceof BackgroundScene) {
			((BackgroundScene) scene).openOverlayAt(originX, originY);
		} else {
			scene.clearOpenOrigin();
			scene.setOpenOrigin(originX, originY);
			scene.initScene();
		}
	}

	/** Topmost drawer (also kept for the debug capture hooks). */
	public MainMenuScene getOverlayScene() {
		return getTopOverlay();
	}

	private MainMenuScene getTopOverlay() {
		return overlays.isEmpty() ? null : overlays.get(overlays.size() - 1);
	}

	private boolean isOverlayOpen(Class<? extends MainMenuScene> clazz) {
		return getOverlay(clazz) != null;
	}

	public boolean isOverlayOpen(MainMenuScene scene) {
		return scene != null && overlays.contains(scene);
	}

	@SuppressWarnings("unchecked")
	private <T extends MainMenuScene> T getOverlay(Class<T> clazz) {
		for(int i = 0; i < overlays.size(); i++) {
			if(clazz.isInstance(overlays.get(i))) {
				return (T) overlays.get(i);
			}
		}
		return null;
	}

	private void bringToFront(MainMenuScene scene) {
		if(overlays.remove(scene)) {
			overlays.add(scene);
		}
	}

	private boolean containsOverlayPoint(MainMenuScene scene, int mouseX, int mouseY) {
		if(scene instanceof AccountScene) {
			return ((AccountScene) scene).containsScreenPoint(mouseX, mouseY);
		}
		if(scene instanceof BackgroundScene) {
			return ((BackgroundScene) scene).containsScreenPoint(mouseX, mouseY);
		}
		return true;
	}

	/** Called by a drawer after its retract animation has fully collapsed into its entry. */
	public void closeOverlay(MainMenuScene scene) {
		if(scene == null || !overlays.remove(scene)) return;
		scene.onSceneClosed();
	}

	/** Immediately closes every drawer (used when leaving the main menu). */
	public void hideOverlay() {
		for(int i = 0; i < overlays.size(); i++) {
			overlays.get(i).onSceneClosed();
		}
		overlays.clear();
		openAccount = false;
		accountAnimation.snapTo(0F);
		accountChipsPresence.snapTo(0F);
		addChipSpring.snapTo(0F);
		accountListSpring.snapTo(0F);
		headerFocusAnimation.snapTo(0F);
	}

	/** Immediately removes one drawer (e.g. after a successful login) without touching the others. */
	public void hideOverlay(MainMenuScene scene) {
		if(scene == null) return;
		if(overlays.remove(scene)) {
			scene.onSceneClosed();
		}
	}

	public MainMenuScene getSceneByClass(Class<? extends MainMenuScene > clazz) {
		for(MainMenuScene s : scenes) {
			if(s.getClass().equals(clazz)) {
				return s;
			}
		}
		return null;
	}

	public Color getBackgroundColor() {
		return new Color(9, 11, 16, 210);
	}
}