package me.eldodebug.soar.gui.modmenu;

import java.util.HashMap;

import me.eldodebug.soar.management.nanovg.font.MaterialIcons;

/**
 * 模组卡片图标注册表 —— Material Symbols Rounded 码点。
 *
 * <p>7.1.2 原版用一个自制单字符 Icon.ttf，图标大多是「形状相近就凑合」的方块/虚线，
 * 分不清「目标信息」和「生命显示」。v8.0 改用 Google 的 Material Symbols Rounded，
 * 每个模组在此清单里挑一个语义贴切的字形（{@link MaterialIcons}）。</p>
 *
 * <p>挑选原则：</p>
 * <ul>
 *   <li>先按功能语义找最近的字形，不按分类糊一个通用图标 —— 不能所有 HUD 都用 MONITOR/TIMER/BADGE。</li>
 *   <li>131 个启用中的模组，图标两两不重复；下面清单里已下线的模组（Scoreboard/PotionCounter/
 *       MusicInfo/ParticleCustomizer 等）也各自占一个不同的字形，不会和启用中的撞。</li>
 *   <li>字形唯一性按「码点」判断，不只看常量名 —— 例如 {@code MY_LOCATION} 与 {@code GPS_FIXED}
 *       在码点表里是同一个字形（U+E55C），只能留一个用。</li>
 *   <li>只引用 {@link MaterialIcons} 里确实存在的常量，避免编译不过。</li>
 * </ul>
 *
 * <p>查表顺序：先按类 simple name 精确命中，再退到 {@code infer} 里的关键词启发，
 * 最后才按分类给默认图标 —— 这样以后新加的模组也不会顶着一个不对的图标。</p>
 */
public final class ModIcons {

	private static final HashMap<String, String> ICONS = new HashMap<String, String>();

	static {

		// HUD 与信息显示：每个模组挑一个能一眼看出「显示什么」的字形

		put("ArmorStatusMod", MaterialIcons.SHIELD);
		put("ArrayListMod", MaterialIcons.FORMAT_LIST_BULLETED);
		put("HealthDisplayMod", MaterialIcons.FAVORITE);
		put("BossHealthMod", MaterialIcons.MONITOR_HEART);
		put("PotionStatusMod", MaterialIcons.MEDICATION);
		put("PotionCounterMod", MaterialIcons.MEDICATION_LIQUID);
		put("ScoreboardMod", MaterialIcons.SCOREBOARD);
		put("TabEditorMod", MaterialIcons.TABLE_ROWS);
		put("PlayerListMod", MaterialIcons.LIST);
		put("PlayerCounterMod", MaterialIcons.GROUP);
		put("PlayerDisplayMod", MaterialIcons.PERSON);
		put("PlayTimeDisplayMod", MaterialIcons.HOURGLASS);
		put("SessionInfoMod", MaterialIcons.HISTORY);
		put("MemoryUsageMod", MaterialIcons.MEMORY);
		put("PingDisplayMod", MaterialIcons.NETWORK_PING);
		put("PitchDisplayMod", MaterialIcons.HEIGHT);
		put("YawDisplayMod", MaterialIcons.COMPASS_CALIBRATION);
		put("ServerIPDisplayMod", MaterialIcons.LAN);
		put("CPSDisplayMod", MaterialIcons.MOUSE);
		put("KeystrokesMod", MaterialIcons.KEYBOARD);
		put("MouseStrokesMod", MaterialIcons.HIGHLIGHT_MOUSE_CURSOR);
		put("GameModeDisplayMod", MaterialIcons.SPORTS_ESPORTS);
		put("ClockMod", MaterialIcons.SCHEDULE);
		put("StopwatchMod", MaterialIcons.TIMER);
		put("CalendarMod", MaterialIcons.CALENDAR_MONTH);
		put("DayCounterMod", MaterialIcons.TIMELAPSE);
		put("FPSDisplayMod", MaterialIcons.MONITOR);
		put("ComboCounterMod", MaterialIcons.SPORTS_MARTIAL_ARTS);
		put("CoordsMod", MaterialIcons.MY_LOCATION);
		put("CompassMod", MaterialIcons.EXPLORE);
		put("SpeedometerMod", MaterialIcons.SPEED);
		put("ReachDisplayMod", MaterialIcons.STRAIGHTEN);
		put("WeatherDisplayMod", MaterialIcons.CLOUD);
		put("ItemInfoMod", MaterialIcons.INFO);
		put("BlockInfoMod", MaterialIcons.VIEW_IN_AR);
		put("PackDisplayMod", MaterialIcons.FOLDER);
		put("InventoryDisplayMod", MaterialIcons.INVENTORY_2);
		put("PlayerPredicatorMod", MaterialIcons.ONLINE_PREDICTION);
		put("UHCOverlayMod", MaterialIcons.OPEN_IN_FULL);
		put("TNTTimerMod", MaterialIcons.BOMB);
		put("SoundSubtitlesMod", MaterialIcons.SUBTITLES);
		put("MusicInfoMod", MaterialIcons.MUSIC_VIDEO);
		put("MewIslandMod", MaterialIcons.PILL);
		put("MinimapMod", MaterialIcons.MAP);
		put("WaypointMod", MaterialIcons.PIN_DROP);
		put("BreadcrumbsMod", MaterialIcons.ROUTE);

		// 移动、视角与手感：跑/潜/转视角/鼠标输入各用不同字形

		put("ToggleSprintMod", MaterialIcons.DIRECTIONS_RUN);
		put("ToggleSneakMod", MaterialIcons.KEYBOARD_ARROW_DOWN);
		put("FreelookMod", MaterialIcons.THREE_SIXTY);
		put("TaplookMod", MaterialIcons.TOUCH_APP);
		put("RearviewMod", MaterialIcons.REAR_CAMERA);
		put("ZoomMod", MaterialIcons.ZOOM_IN);
		put("BowZoomMod", MaterialIcons.TARGET);
		put("RawInputMod", MaterialIcons.INPUT);
		put("SnapTapMod", MaterialIcons.KEYBOARD_KEYS);
		put("NoJumpDelayMod", MaterialIcons.KEYBOARD_DOUBLE_ARROW_UP);
		put("HitDelayFixMod", MaterialIcons.TIMER_OFF);
		put("GodbridgeAssistMod", MaterialIcons.CONSTRUCTION);
		put("MinimalViewBobbingMod", MaterialIcons.DIRECTIONS_WALK);
		put("MotionBlurMod", MaterialIcons.MOTION_BLUR);
		put("SlowSwingMod", MaterialIcons.SWIPE);
		put("MinimalDamageShakeMod", MaterialIcons.VIBRATION);
		put("OldAnimationsMod", MaterialIcons.ANIMATION);
		put("DamageTiltMod", MaterialIcons.ROTATE_RIGHT);
		put("FovModifierMod", MaterialIcons.PANORAMA_WIDE_ANGLE);
		put("FarCameraMod", MaterialIcons.ZOOM_OUT);
		put("CrosshairMod", MaterialIcons.CENTER_FOCUS_WEAK);
		put("HorseStatsMod", MaterialIcons.EMOJI_NATURE);
		put("ForceMainHandMod", MaterialIcons.FLIP);

		// 渲染与视觉：光/水/方块/粒子/换色分开表达

		put("FullbrightMod", MaterialIcons.LIGHTBULB);
		put("ClearGlassMod", MaterialIcons.WINDOW);
		put("ClearWaterMod", MaterialIcons.OPACITY);
		put("BlockOverlayMod", MaterialIcons.HIGHLIGHT);
		put("ChunkBordersMod", MaterialIcons.BORDER_OUTER);
		put("ChunkAnimatorMod", MaterialIcons.TRANSITION_SLIDE);
		put("ItemPhysicsMod", MaterialIcons.ROTATION_3D);
		put("Items2DMod", MaterialIcons.VIEW_COMPACT);
		put("CustomHeldItemsMod", MaterialIcons.BACK_HAND);
		put("GlintColorMod", MaterialIcons.AUTO_AWESOME);
		put("ColorSaturationMod", MaterialIcons.PALETTE);
		put("DamageTintMod", MaterialIcons.COLORIZE);
		put("HitColorMod", MaterialIcons.FORMAT_COLOR_FILL);
		put("HitBoxMod", MaterialIcons.CROP_SQUARE);
		put("ClickEffectMod", MaterialIcons.ADS_CLICK);
		put("DamageParticlesMod", MaterialIcons.GRAIN);
		put("ParticleCustomizerMod", MaterialIcons.AUTO_AWESOME_MOTION);
		put("ParticleControlMod", MaterialIcons.BURST_MODE);
		put("BloodParticlesMod", MaterialIcons.WATER_DROP);
		put("KillEffectsMod", MaterialIcons.CELEBRATION);
		put("ProjectileTrailMod", MaterialIcons.TRAIL_LENGTH);
		put("ShinyPotsMod", MaterialIcons.DIAMOND);
		put("EntityCullingMod", MaterialIcons.VISIBILITY_OFF);
		put("Skin3DMod", MaterialIcons.FACE);
		put("WaveyCapesMod", MaterialIcons.AIR);
		put("MoBendsMod", MaterialIcons.ACCESSIBILITY_NEW);
		put("ModernHotbarMod", MaterialIcons.BOTTOM_APP_BAR);
		put("InventoryMod", MaterialIcons.BACKPACK);

		// 世界、时间与天气

		put("TimeChangerMod", MaterialIcons.CALENDAR_CLOCK);
		put("WeatherChangerMod", MaterialIcons.THUNDERSTORM);
		put("ViaVersionMod", MaterialIcons.SYNC);
		put("HypixelMod", MaterialIcons.STADIUM);
		put("HypixelQuickPlayMod", MaterialIcons.PLAY_ARROW);
		put("MinemenMod", MaterialIcons.EMOJI_EVENTS);

		// 其他：截图、聊天、伪装、设置、声音、名牌等

		put("AppleSkinMod", MaterialIcons.NUTRITION);
		put("AsyncScreenshotMod", MaterialIcons.SCREENSHOT);
		put("AutoTextMod", MaterialIcons.QUICKREPLY);
		put("BorderlessFullscreenMod", MaterialIcons.FULLSCREEN);
		put("ChatMod", MaterialIcons.CHAT);
		put("ChatTranslateMod", MaterialIcons.TRANSLATE);
		put("ClientSpooferMod", MaterialIcons.FINGERPRINT);
		put("DangoIslandMod", MaterialIcons.MUSIC_NOTE);
		put("DangoSongCardMod", MaterialIcons.ALBUM);
		put("DiscordRPCMod", MaterialIcons.FORUM);
		put("FPSBoostMod", MaterialIcons.ROCKET_LAUNCH);
		put("FPSLimiterMod", MaterialIcons.SLOW_MOTION_VIDEO);
		put("FPSSpooferMod", MaterialIcons.FAST_FORWARD);
		put("GlobalSettingsMod", MaterialIcons.SETTINGS);
		put("ClickGuiMod", MaterialIcons.TUNE);
		put("ImageDisplayMod", MaterialIcons.IMAGE);
		put("JumpCircleMod", MaterialIcons.RING_VOLUME);
		put("JumpResetIndicatorMod", MaterialIcons.REPLAY);
		put("KillSoundsMod", MaterialIcons.VOLUME_UP);
		put("NameDisplayMod", MaterialIcons.BADGE);
		put("NameProtectMod", MaterialIcons.PERSON_OFF);
		put("NametagMod", MaterialIcons.LABEL);
		put("NametagsMod", MaterialIcons.TAG);
		put("OverlayEditorMod", MaterialIcons.DASHBOARD_CUSTOMIZE);
		put("QuickSwitchMod", MaterialIcons.SWAP_HORIZ);
		put("ReachCirclesMod", MaterialIcons.RADAR);
		put("ScriptHudMod", MaterialIcons.CODE);
		put("SkinProtectMod", MaterialIcons.PRIVACY);
		put("SoundModifierMod", MaterialIcons.GRAPHIC_EQ);
		put("TargetIndicatorMod", MaterialIcons.TRACK_CHANGES);
		put("TargetInfoMod", MaterialIcons.CENTER_FOCUS_STRONG);
		put("CustomSkyMod", MaterialIcons.WB_TWILIGHT);
		put("PlayerTrailMod", MaterialIcons.GESTURE);
		put("MenuBlurMod", MaterialIcons.BLUR_ON);

	}

	/** 内部小工具：HashMap.put 的简写。 */
	private static void put(String key, String value) {
		ICONS.put(key, value);
	}

	private ModIcons() {
	}

	public static String iconFor(String className) {

		if (className == null || className.length() == 0) {
			return null;
		}

		String exact = ICONS.get(className);

		if (exact != null) {
			return exact;
		}

		return infer(className);
	}

	/**
	 * 关键词兜底。给「以后新加、还没进清单」的模组一个语义不算错的图标，
	 * 比一律返回分类默认图标要好认。顺序按先窄后宽：越具体的词越靠前。
	 */
	private static String infer(String className) {

		if (className.contains("TargetIndicator")) {
			return MaterialIcons.TRACK_CHANGES;
		}

		if (className.contains("TargetInfo") || className.contains("Target")) {
			return MaterialIcons.CENTER_FOCUS_STRONG;
		}

		if (className.contains("Crosshair") || className.contains("Aim")) {
			return MaterialIcons.CENTER_FOCUS_WEAK;
		}

		if (className.contains("Nametag") || className.contains("Name")) {
			return MaterialIcons.LABEL;
		}

		if (className.contains("Scoreboard")) {
			return MaterialIcons.SCOREBOARD;
		}

		if (className.contains("FPS") || className.contains("Ram") || className.contains("Memory")) {
			return MaterialIcons.MONITOR;
		}

		if (className.contains("Stopwatch")) {
			return MaterialIcons.TIMER;
		}

		if (className.contains("Clock") || className.contains("Time")) {
			return MaterialIcons.SCHEDULE;
		}

		if (className.contains("Coords")) {
			return MaterialIcons.MY_LOCATION;
		}

		if (className.contains("Compass") || className.contains("Yaw") || className.contains("Pitch")) {
			return MaterialIcons.EXPLORE;
		}

		if (className.contains("Music") || className.contains("Dango")) {
			return MaterialIcons.MUSIC_NOTE;
		}

		if (className.contains("Kill")) {
			return MaterialIcons.CELEBRATION;
		}

		if (className.contains("Sound")) {
			return MaterialIcons.VOLUME_UP;
		}

		if (className.contains("Screenshot") || className.contains("Camera")) {
			return MaterialIcons.SCREENSHOT;
		}

		if (className.contains("Image")) {
			return MaterialIcons.IMAGE;
		}

		if (className.contains("Chat") || className.contains("Translate")) {
			return MaterialIcons.TRANSLATE;
		}

		if (className.contains("Key")) {
			return MaterialIcons.KEYBOARD;
		}

		if (className.contains("Health") || className.contains("Hurt") || className.contains("Damage")) {
			return MaterialIcons.FAVORITE;
		}

		if (className.contains("Potion")) {
			return MaterialIcons.MEDICATION;
		}

		if (className.contains("Skin")) {
			return MaterialIcons.FACE;
		}

		if (className.contains("Block")) {
			return MaterialIcons.HIGHLIGHT;
		}

		if (className.contains("Overlay")) {
			return MaterialIcons.DASHBOARD_CUSTOMIZE;
		}

		if (className.contains("Player") || className.contains("User")) {
			return MaterialIcons.PERSON;
		}

		if (className.contains("Score") || className.contains("List")) {
			return MaterialIcons.FORMAT_LIST_BULLETED;
		}

		if (className.contains("Sprint") || className.contains("Run")) {
			return MaterialIcons.DIRECTIONS_RUN;
		}

		if (className.contains("Sneak") || className.contains("Walk")) {
			return MaterialIcons.DIRECTIONS_WALK;
		}

		if (className.contains("Jump")) {
			return MaterialIcons.KEYBOARD_DOUBLE_ARROW_UP;
		}

		if (className.contains("Speed")) {
			return MaterialIcons.SPEED;
		}

		return null;
	}
}
