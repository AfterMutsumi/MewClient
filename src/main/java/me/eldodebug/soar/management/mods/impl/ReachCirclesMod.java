package me.eldodebug.soar.management.mods.impl;

import java.awt.Color;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.lwjgl.opengl.GL11;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.color.AccentColor;
import me.eldodebug.soar.management.event.EventTarget;
import me.eldodebug.soar.management.event.impl.EventRender3D;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.Mod;
import me.eldodebug.soar.management.mods.ModCategory;
import me.eldodebug.soar.management.mods.settings.impl.NumberSetting;
import me.eldodebug.soar.utils.ColorUtils;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;

public class ReachCirclesMod extends Mod {

	private NumberSetting lineWidthSetting = new NumberSetting(TranslateText.LINE_WIDTH, this, 2, 1, 5, true);

	/** 只圈这个距离内的玩家：再远既没战斗意义，又是每帧逐人射线的开销大头。 */
	private static final double MAX_DISTANCE = 24.0D;
	/** 可见性（canEntityBeSeen 射线）按玩家缓存，同一个玩家 250ms 才重算一次。 */
	private static final long VISIBLE_INTERVAL = 250L;
	/** 距离换算成平方，循环里做乘法比较，避免每帧每人一次开方。 */
	private static final double MAX_DISTANCE_SQ = MAX_DISTANCE * MAX_DISTANCE;

	private final Map<Entity, Long> visibleCheckedAt = new HashMap<Entity, Long>();
	private final Map<Entity, Boolean> visibleCache = new HashMap<Entity, Boolean>();
	
	public ReachCirclesMod() {
		super(TranslateText.REACH_CIRCLES, TranslateText.REACH_CIRCLES_DESCRIPTION, ModCategory.RENDER);
	}
	
	@EventTarget
	public void onRender3D(EventRender3D event) {
		
		if(mc.theWorld == null || mc.thePlayer == null) {
			visibleCheckedAt.clear();
			visibleCache.clear();
			return;
		}

        GL11.glPushMatrix();
        GL11.glDisable(3553);
        GL11.glEnable(3042);
        GL11.glBlendFunc(770, 771);
        GL11.glDisable(2929);
        GL11.glEnable(2848);
        GL11.glDepthMask(false);

		long now = System.currentTimeMillis();
		Iterator<Entity> iterator = mc.theWorld.loadedEntityList.iterator();

        while (iterator.hasNext()) {
            Object o = iterator.next();
            if(!(o instanceof EntityPlayer)) continue;
            EntityPlayer entity = (EntityPlayer) o;

			if(entity == mc.thePlayer || entity.isInvisible() || entity.isSneaking() || entity.isDead || entity.getHealth() <= 0F) continue;

			// 距离预筛：超出的既不放射线也不画环，这是人多时最大的省。
			double distSq = mc.thePlayer.getDistanceSqToEntity(entity);
			if(distSq > MAX_DISTANCE_SQ) {
				visibleCache.remove(entity);
				visibleCheckedAt.remove(entity);
				continue;
			}

			// 可见性缓存：同一个玩家 250ms 才打一次 canEntityBeSeen 射线。
			Long checkedAt = visibleCheckedAt.get(entity);
			Boolean visible = visibleCache.get(entity);
			if(checkedAt == null || visible == null || now - checkedAt.longValue() >= VISIBLE_INTERVAL) {
				visible = Boolean.valueOf(entity.canEntityBeSeen(mc.thePlayer));
				visibleCache.put(entity, visible);
				visibleCheckedAt.put(entity, Long.valueOf(now));
			}
			if(!visible.booleanValue()) continue;

            double posX = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * (double) event.getPartialTicks() - mc.getRenderManager().viewerPosX;
            double posY = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * (double) event.getPartialTicks() - mc.getRenderManager().viewerPosY;
            double posZ = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * (double) event.getPartialTicks() - mc.getRenderManager().viewerPosZ;

            this.circle(posX, posY, posZ, mc.playerController.isInCreativeMode() ? 4.7D : 3.4D);
        }

		// 缓存里已经离开世界或走远的实体不再占引用。
		if(visibleCache.size() > 64) {
			visibleCache.keySet().removeIf(e -> e.isDead || !mc.theWorld.loadedEntityList.contains(e));
			visibleCheckedAt.keySet().removeIf(e -> !visibleCache.containsKey(e));
		}

        GL11.glDepthMask(true);
        GL11.glDisable(2848);
        GL11.glEnable(2929);
        GL11.glDisable(3042);
        GL11.glEnable(3553);
        GL11.glPopMatrix();
	}
	
    private void circle(double x, double y, double z, double rad) {
    	
    	AccentColor currentColor = Soar.getInstance().getColorManager().getCurrentColor();
    	
        GL11.glPushMatrix();
        Color color = ColorUtils.applyAlpha(currentColor.getInterpolateColor(), 120);
        
        GL11.glLineWidth(lineWidthSetting.getValueFloat());
        ColorUtils.setColor(color.getRGB());
        GL11.glBegin(1);

        for (int i = 0; i <= 90; ++i) {
            ColorUtils.setColor(color.getRGB(), 0.4F);
            GL11.glVertex3d(x + rad * Math.cos((double) i * 6.283185307179586D / 45.0D), y, z + rad * Math.sin((double) i * 6.283185307179586D / 45.0D));
        }

        GL11.glEnd();
        GL11.glPopMatrix();
    }
}