package me.eldodebug.soar.management.mods.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.event.EventTarget;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.event.impl.EventRenderExpBar;
import me.eldodebug.soar.management.event.impl.EventRenderTooltip;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.HUDMod;
import me.eldodebug.soar.management.mods.settings.impl.BooleanSetting;
import me.eldodebug.soar.management.mods.settings.impl.ComboSetting;
import me.eldodebug.soar.management.mods.settings.impl.combo.Option;
import me.eldodebug.soar.management.nanovg.NanoVGManager;
import me.eldodebug.soar.management.nanovg.font.Fonts;
import me.eldodebug.soar.utils.ColorUtils;
import me.eldodebug.soar.utils.animation.simple.SimpleAnimation;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

public class ModernHotbarMod extends HUDMod {

	private SimpleAnimation animation = new SimpleAnimation(0.0F);
	private SimpleAnimation expAnimation = new SimpleAnimation(0.0F);
	
	private float barX, barY, barWidth, barHeight, selX;
	
	private ComboSetting designSetting = new ComboSetting(TranslateText.DESIGN, this, TranslateText.NORMAL, new ArrayList<Option>(Arrays.asList(
			new Option(TranslateText.NORMAL), new Option(TranslateText.SOAR), new Option(TranslateText.CHILL))));
	
	private BooleanSetting smoothSetting = new BooleanSetting(TranslateText.SMOOTH, this, true);
	
	public ModernHotbarMod() {
		super(TranslateText.MODERN_HOTBAR, TranslateText.MODERN_HOTBAR_DESCRIPTION);
		
		this.setDraggable(false);
	}

	@EventTarget
	public void onRender2D(EventRender2D event) {
		
		NanoVGManager nvg = Soar.getInstance().getNanoVGManager();
		ScaledResolution sr = new ScaledResolution(mc);
		Option option = designSetting.getOption();
		
		nvg.setupAndDraw(() -> drawNanoVG(nvg));
		
        if (mc.getRenderViewEntity() instanceof EntityPlayer) {
        	
            EntityPlayer entityplayer = (EntityPlayer) mc.getRenderViewEntity();
            
            GlStateManager.enableRescaleNormal();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            RenderHelper.enableGUIStandardItemLighting();

            for (int j = 0; j < 9; ++j) {
                int k = sr.getScaledWidth() / 2 - 90 + j * 20 + 2;
                int l = sr.getScaledHeight() - 16 - 3;
                
            	if(option.getTranslate().equals(TranslateText.CHILL)) {
                	l = l + 4;
                }
                
int itemY = l - 4;
                if(!option.getTranslate().equals(TranslateText.CHILL)) {
                	itemY += 3; // 热键栏整体下移了 3px，物品渲染同步下移保持居中
                }
                           renderHotBarItem(j, k, itemY, event.getPartialTicks(), entityplayer);
            }

            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.disableBlend();
        }
	}
	
    private void renderHotBarItem(int index, int xPos, int yPos, float partialTicks, EntityPlayer entityPlayer) {
    	
        ItemStack itemstack = entityPlayer.inventory.mainInventory[index];
        RenderItem itemRenderer = mc.getRenderItem();

        if (itemstack != null) {
            float f = (float) itemstack.animationsToGo - partialTicks;

            if (f > 0.0F) {
                GlStateManager.pushMatrix();
                float f1 = 1.0F + f / 5.0F;
                GlStateManager.translate((float) (xPos + 8), (float) (yPos + 12), 0.0F);
                GlStateManager.scale(1.0F / f1, (f1 + 1.0F) / 2.0F, 1.0F);
                GlStateManager.translate((float) (-(xPos + 8)), (float) (-(yPos + 12)), 0.0F);
            }

            itemRenderer.renderItemAndEffectIntoGUI(itemstack, xPos, yPos);

            if (f > 0.0F) {
                GlStateManager.popMatrix();
            }

            itemRenderer.renderItemOverlays(mc.fontRendererObj, itemstack, xPos, yPos);
        }
    }
    
	private void drawNanoVG(NanoVGManager nvg) {
		
		ScaledResolution sr = new ScaledResolution(mc);
		Option option = designSetting.getOption();
		AccentColor currentColor = Soar.getInstance().getColorManager().getCurrentColor();
		
        if (mc.getRenderViewEntity() instanceof EntityPlayer) {
        	
        	if(!option.getTranslate().equals(TranslateText.CHILL)) {
    			
    			barX = sr.getScaledWidth() / 2.0F - 91;
    			barY = sr.getScaledHeight() - 23;
    			barWidth = 91 * 2;
    			barHeight = 22;
    			
    			if(option.getTranslate().equals(TranslateText.SOAR)) {
    				nvg.drawShadow(barX, barY, barWidth, barHeight, 6);
    				nvg.drawGradientRoundedRect(barX, barY, barWidth, barHeight, 6, ColorUtils.applyAlpha(currentColor.getColor1(), 190), ColorUtils.applyAlpha(currentColor.getColor2(), 190));
    			}else {
    				nvg.drawShadow(barX, barY, barWidth, barHeight, 6);
    				nvg.drawRoundedRect(barX, barY, barWidth, barHeight, 6, new Color(0, 0, 0, 100));
    			}
    		}else {
    			
    			barX = 0;
    			barY = sr.getScaledHeight() - 22;
    			barWidth = sr.getScaledWidth();
    			barHeight = 22;
    			
    			nvg.drawShadow(barX, barY, barWidth, barHeight, 0);
    			nvg.drawRect(barX, barY, barWidth, barHeight, new Color(20, 20, 20, 180));
    		}
    		
            EntityPlayer entityplayer = (EntityPlayer) mc.getRenderViewEntity();
            
            int i = sr.getScaledWidth() / 2;

            if (smoothSetting.isToggled()) {
            	animation.setAnimation(i - 91 - 1 + entityplayer.inventory.currentItem * 20, 18);
            	selX = animation.getValue();
            } else {
                selX = i - 91 - 1 + entityplayer.inventory.currentItem * 20;
            }

        	if(!option.getTranslate().equals(TranslateText.CHILL)) {
    			if(option.getTranslate().equals(TranslateText.SOAR)) {
    				nvg.drawRoundedRect(selX + 1, sr.getScaledHeight() - 23, 22, 22, 6, new Color(255, 255, 255, 140));
        		}else {
        			nvg.drawRoundedRect(selX + 1, sr.getScaledHeight() - 23, 22, 22, 6, new Color(0, 0, 0, 100));
        		}
    		}else {
    			nvg.drawRect(selX + 1, sr.getScaledHeight() - 22, 22, 22, new Color(230, 230, 230, 180));
			}
			drawExperienceBar(nvg, sr, option, currentColor, entityplayer);
		}
	}

	/** 经验显示：普通主题保持热键栏上方细线；翱翔/冰冷主题占满底栏，经验信息放到物品栏右侧，避免压进物品栏。 */
	private void drawExperienceBar(NanoVGManager nvg, ScaledResolution sr, Option option, AccentColor currentColor, EntityPlayer player) {
		boolean chill = option.getTranslate().equals(TranslateText.CHILL);
		boolean soar = option.getTranslate().equals(TranslateText.SOAR);
		float target = Math.max(0.0F, Math.min(1.0F, player.experience));
		expAnimation.setAnimation(target * 100.0F, 18);
		float progress = Math.max(0.0F, Math.min(1.0F, expAnimation.getValue() / 100.0F));
		float screenW = sr.getScaledWidth();
		float screenH = sr.getScaledHeight();
		String level = String.valueOf(player.experienceLevel);
		Color numberShadow = new Color(0, 0, 0, 150);

		if(soar || chill) {
			// Special themes occupy the whole bottom bar: place level + progress to the RIGHT of the 182px hotbar.
			float centerY = screenH - 11.5F;
			float expStart = screenW / 2.0F + 91.0F + 12.0F;
			float expEnd = screenW - 12.0F;
			if(expEnd - expStart < 24.0F) return;
			float levelSize = 8.6F;
			float levelW = nvg.getTextWidth(level, levelSize, Fonts.DEMIBOLD);
			float levelX = expStart + levelW * 0.5F;
			float barStart = expStart + Math.max(15.0F, levelW + 8.0F);
			float barW = expEnd - barStart;
			if(barW > 10.0F) barW = Math.min(156.0F, barW);
			if(soar) {
				float contentW = Math.min(expEnd - expStart, (barStart - expStart) + Math.max(0.0F, barW));
				nvg.drawRoundedRect(expStart - 7.0F, centerY - 9.0F, contentW + 14.0F, 18.0F, 9.0F, new Color(16, 16, 22, 115));
			}
			float lineY = centerY - 1.2F;
			float lineH = 2.4F;
			Color lineBg = soar ? new Color(255, 255, 255, 52) : new Color(255, 255, 255, 46);
			Color lineFill = soar ? new Color(255, 255, 255, 228) : new Color(255, 255, 255, 232);
			if(barW > 10.0F) {
				nvg.drawRoundedRect(barStart, lineY, barW, lineH, lineH / 2.0F, lineBg);
				if(progress > 0.001F) {
					float fillW = Math.max(lineH, barW * progress);
					nvg.drawRoundedRect(barStart, lineY, fillW, lineH, lineH / 2.0F, lineFill);
				}
			}
			nvg.drawCenteredTextMid(level, levelX, centerY + 0.7F, numberShadow, levelSize, Fonts.DEMIBOLD);
			nvg.drawCenteredTextMid(level, levelX, centerY, Color.WHITE, levelSize, Fonts.DEMIBOLD);
			return;
		}

		float hotbarTop = barY;
		float lineW = barWidth - 16.0F;
		float lineX = screenW / 2.0F - lineW / 2.0F;
		float lineY = hotbarTop - 4.0F;
		float lineH = 2.4F;
		Color lineBg = new Color(10, 12, 16, 150);
		Color lineFill = new Color(142, 226, 168, 235);
		nvg.drawRoundedRect(lineX, lineY, lineW, lineH, lineH / 2.0F, lineBg);
		if(progress > 0.001F) {
			float fillW = Math.max(lineH, lineW * progress);
			nvg.drawRoundedRect(lineX, lineY, fillW, lineH, lineH / 2.0F, lineFill);
		}
		float levelX = screenW / 2.0F;
		float levelY = hotbarTop - 8.0F;
		nvg.drawCenteredTextMid(level, levelX, levelY + 0.7F, numberShadow, 7.2F, Fonts.DEMIBOLD);
		nvg.drawCenteredTextMid(level, levelX, levelY, Color.WHITE, 7.2F, Fonts.DEMIBOLD);
	}

	@EventTarget
	public void onRenderTooltip(EventRenderTooltip event) {
		event.setCancelled(true);
	}
	
	@EventTarget
	public void onRenderExpBar(EventRenderExpBar event) {
		// 三种 hotbar 都由 drawExperienceBar 自绘经验条，原版经验条不再重复绘制。
		event.setCancelled(true);
	}
}
