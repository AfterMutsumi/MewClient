package me.eldodebug.soar.injection.mixin.mixins.gui;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.lwjgl.opengl.GL11;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.mods.HudBottomLayout;
import me.eldodebug.soar.management.mods.HUDMod;
import me.eldodebug.soar.management.event.Event;
import net.minecraft.client.gui.GuiNewChat;
import me.eldodebug.soar.gui.GuiEditHUD;
import me.eldodebug.soar.gui.modmenu.GuiModMenu;
import me.eldodebug.soar.injection.interfaces.IMixinGuiIngame;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.utils.render.blur.HudBackdropBlur;
import me.eldodebug.soar.management.event.impl.EventRenderCrosshair;
import me.eldodebug.soar.management.event.impl.EventRenderDamageTint;
import me.eldodebug.soar.management.event.impl.EventRenderExpBar;
import me.eldodebug.soar.management.event.impl.EventRenderNotification;
import me.eldodebug.soar.management.event.impl.EventRenderPlayerStats;
import me.eldodebug.soar.management.event.impl.EventRenderPumpkinOverlay;
import me.eldodebug.soar.management.event.impl.EventRenderScoreboard;
import me.eldodebug.soar.management.event.impl.EventRenderSelectedItem;
import me.eldodebug.soar.management.event.impl.EventRenderTooltip;
import me.eldodebug.soar.management.event.impl.EventRenderVisualizer;
import me.eldodebug.soar.management.mods.impl.OldAnimationsMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.profiler.Profiler;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.util.ResourceLocation;

@Mixin(GuiIngame.class)
public abstract class MixinGuiIngame implements IMixinGuiIngame {

	@Shadow
	public abstract boolean showCrosshair();
	
	@Final
	@Shadow
	private Minecraft mc;
	
	@Shadow
    private int updateCounter;
	
	@Shadow
    private int remainingHighlightTicks;
	
	@Shadow
    private ItemStack highlightingItemStack;
	
    public int prevAmount;
    
	@Redirect(method = "renderGameOverlay", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;showCrosshair()Z"))
	public boolean preRenderCrosshair(GuiIngame guiIngame) {
		EventRenderCrosshair event = new EventRenderCrosshair();
		event.call();
		boolean result = !event.isCancelled() && showCrosshair();
		mc.getTextureManager().bindTexture(new ResourceLocation("textures/gui/icons.png"));
		return result;
	}
	
	
	@Inject(method = "renderGameOverlay", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;enableBlend()V", ordinal = 0, shift = At.Shift.AFTER), cancellable = true)
	public void preRenderGameOverlay(float partialTicks, CallbackInfo callback) {
        GlStateManager.disableAlpha();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    	new EventRenderVisualizer(partialTicks).call();
		GlStateManager.enableBlend();
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.enableAlpha();
        resetHudGlState();
	}
	
	private static void resetHudGlState() {
		// 直接写 raw GL 白色，避免 GlStateManager 缓存以为已经是白色而跳过；同时关掉世界渲染残留的光照/雾。
		GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
		GlStateManager.resetColor();
		GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
		GlStateManager.disableLighting();
		GlStateManager.disableFog();

		// 混合 + alpha test 一起拉回原版 GUI 契约，否则会漏到同一帧后面画的界面里。
		//
		// 原版 renderGameOverlay 开头 enableBlend()、结尾 enableAlpha()，就是在向
		// currentScreen.drawScreen 交付「混合开、alpha test 开」这两个前提；
		// EntityRenderer.updateCameraAndRender 的顺序也保证 HUD 先于界面绘制。
		// 本客户端在 TAIL 插了 EventRender2D，NanoVG 收尾是裸 GL11.glDisable(GL_ALPHA_TEST)，
		// HUD 模组里也有 GlStateManager.disableBlend() 收尾（ModernHotbarMod / MinimapMod 等），
		// 裸 GL 绕过缓存后，缓存的 enableAlpha()/enableBlend() 会被短路成空操作。
		// 表现就是 GuiScreenBook：book.png 透明区 RGB 全白、alpha=0，混合或 alpha test
		// 任一被关掉都按不透明写屏，整块书皮变白矩形。
		// raw 与 GlStateManager 两边都写：raw 保证实际状态，GlStateManager 保证缓存不再骗人。
		GL11.glEnable(GL11.GL_BLEND);
		GlStateManager.enableBlend();
		GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

		GL11.glEnable(GL11.GL_ALPHA_TEST);
		GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
		GlStateManager.enableAlpha();
		GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
		GlStateManager.enableTexture2D();
	}

	@Inject(method = "renderGameOverlay", at = @At("TAIL"))
    public void postRenderGameOverlay(float partialTicks, CallbackInfo ci) {
		
		resetHudGlState();
		new EventRenderDamageTint(partialTicks).call();
		
		// F3 调试界面由原版在 renderGameOverlay 内先画；自定义 HUD 不能再盖在它上面。
		if(!(mc.currentScreen instanceof GuiEditHUD) && !mc.gameSettings.showDebugInfo) {
			HudBottomLayout.resolve();
			HudBackdropBlur.prepare();
			NanoVGManager hudNvg = Soar.getInstance().getNanoVGManager();
			EventRender2D render2D = new EventRender2D(partialTicks);
			// 聊天栏也被编进了 HUD 层级：先画层级低于聊天栏的监听器，提交掉 NanoVG 批次，
			// 再按原版状态画聊天栏，最后画比聊天栏更高的监听器，这样就实现了「聊天栏上下层」。
			hudNvg.beginBatch();
			try {
				Event.callRender2DLayer(render2D, HUDMod.chatLayer, true);
				hudNvg.flushBatch();
				drawDeferredChat();
				Event.callRender2DLayer(render2D, HUDMod.chatLayer, false);
			} finally {
				hudNvg.endBatch();
			}
			if(!(mc.currentScreen instanceof GuiModMenu)) {
				new EventRenderNotification().call();
			}
		} else {
			// 自定义 HUD 不画时（F3 / HUD 编辑界面），被拦下的原版聊天栏仍要照常画出来。
			drawDeferredChat();
		}

		// HUD 全部画完后再收一次：各模组自己的 finally/收尾不一定干净，这里统一兜底，
		// 保证同帧后面的 GuiScreen.drawScreen 拿到的是「混合开、混合模式 770/771、白色、有贴图」。
		resetHudGlState();
	}
	
	private static boolean chatDeferred;
	private static int chatDeferredCounter;

	/**
	 * 原版 renderGameOverlay 里画聊天栏的那次 drawChat 先拦下来：聊天栏要按 HUD 层级顺序在 HUD 之间画，
	 * 不能固定画在自定义 HUD 之前（那样 HUD 会一直挡住它）。
	 */
	@Redirect(method = "renderGameOverlay", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiNewChat;drawChat(I)V"))
	public void deferChatDraw(GuiNewChat chat, int updateCounter) {
		chatDeferred = true;
		chatDeferredCounter = updateCounter;
	}

	/** 按原版 drawChat 调用点相同的 GL 准备（混合/关 alpha test/translate 0,(height-48),0）画被延后的聊天栏。 */
	private void drawDeferredChat() {
		if(!chatDeferred) {
			return;
		}
		chatDeferred = false;
		ScaledResolution sr = new ScaledResolution(mc);
		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		GlStateManager.disableAlpha();
		GlStateManager.pushMatrix();
		GlStateManager.translate(0.0F, (float)(sr.getScaledHeight() - 48), 0.0F);
		mc.ingameGUI.getChatGUI().drawChat(chatDeferredCounter);
		GlStateManager.popMatrix();
		GlStateManager.enableAlpha();
	}
	
    @Redirect(method = "renderPlayerStats", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;drawTexturedModalRect(IIIIII)V"))
    public void drawTexturedModalRect(GuiIngame gui, int x, int y, int textureX, int textureY, int width, int height) {
    	
    	OldAnimationsMod mod = OldAnimationsMod.getInstance();
    	
    	if(mod.isToggled() && mod.getHealthSetting().isToggled()) {
        	if(textureX != prevAmount + 54) {
            	gui.drawTexturedModalRect(x, y, textureX, textureY, width, height);
        	}
    	}else {
        	gui.drawTexturedModalRect(x, y, textureX, textureY, width, height);
    	}
    }
    
	@Inject(method = "renderBossHealth", at = @At("HEAD"), cancellable = true)
	public void preRenderBossHealth(CallbackInfo ci) {
    	mc.getTextureManager().bindTexture(Gui.icons);
		ci.cancel();
	}
	
    @Redirect(method = "renderPlayerStats", at = @At(value = "INVOKE", target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V"))
    public void endStartSection(Profiler p, String s) {
    	
        p.endStartSection(s);
        
        if(s.equals("health")) {
        	
            EntityPlayer entityplayer = (EntityPlayer) mc.getRenderViewEntity();        
            int i = 16;

            if (entityplayer.isPotionActive(Potion.poison)) {
                i += 36;
            } else if (entityplayer.isPotionActive(Potion.wither)) {
                i += 72;
            }
            
            prevAmount = i;
        }
    }
    
    @Inject(method = "renderPlayerStats", at = @At("TAIL"))
    public void postRenderPlayerStats(ScaledResolution scaledRes, CallbackInfo ci) {
    	
    	if(mc.getRenderViewEntity() instanceof EntityPlayer) {
    		
        	EntityPlayer entityplayer = (EntityPlayer) mc.getRenderViewEntity();
        	Entity entity = entityplayer.ridingEntity;
        	
        	if(entity == null) {
        		new EventRenderPlayerStats().call();
        	}
    	}
    }

    @Inject(method = "renderPumpkinOverlay", at = @At("HEAD"), cancellable = true)
    private void preRenderPumpkinOverlay(ScaledResolution scaledRes, CallbackInfo ci) {
    	
    	EventRenderPumpkinOverlay event = new EventRenderPumpkinOverlay();
    	event.call();
    	
    	if(event.isCancelled()) {
    		ci.cancel();
    	}
    }
    
	@Inject(method = "renderSelectedItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;tryBlendFuncSeparate(IIII)V", shift = Shift.AFTER))
	public void renderSelectedItem(ScaledResolution p_181551_1_, CallbackInfo ci) {
		
		if (this.remainingHighlightTicks > 0 && this.highlightingItemStack != null) {
			int k = (int)((float)this.remainingHighlightTicks * 256.0F / 10.0F);
			
	        if (k > 255) {
	            k = 255;
	        }
	        
			EventRenderSelectedItem event = new EventRenderSelectedItem(16777215 + (k << 24));
			event.call();
		}
	}
    
	@Inject(method = "renderTooltip", at = @At("HEAD"), cancellable = true)
    public void renderTooltip(ScaledResolution sr, float partialTicks, CallbackInfo ci) {
		
        EventRenderTooltip event = new EventRenderTooltip(partialTicks);
        event.call();
        
        if(event.isCancelled()) {
        	ci.cancel();
        }
    }
	
	@Inject(method = "renderExpBar", at = @At("HEAD"), cancellable = true)
    public void preRenderExpBar(ScaledResolution scaledRes, int x, CallbackInfo ci) {
		
    	EventRenderExpBar event = new EventRenderExpBar();
    	event.call();
    	
    	if(event.isCancelled()) {
    		ci.cancel();
    	}
    }
	
	@Inject(method = "renderScoreboard", at = @At("HEAD"), cancellable = true)
    private void preRenderScoreboard(ScoreObjective objective, ScaledResolution scaledRes, CallbackInfo ci) {
		
		EventRenderScoreboard event = new EventRenderScoreboard(objective);
		event.call();
		
		if(event.isCancelled()) {
			ci.cancel();
		}
	}
	
	@Override
	public int getUpdateCounter() {
		return updateCounter;
	}
}