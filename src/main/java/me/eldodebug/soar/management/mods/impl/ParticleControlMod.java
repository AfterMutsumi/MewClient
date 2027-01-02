package me.eldodebug.soar.management.mods.impl;

import me.eldodebug.soar.management.event.EventTarget;
import me.eldodebug.soar.management.event.impl.EventAttackEntity;
import me.eldodebug.soar.management.language.TranslateText;
import me.eldodebug.soar.management.mods.Mod;
import me.eldodebug.soar.management.mods.ModCategory;
import me.eldodebug.soar.management.mods.settings.impl.BooleanSetting;
import me.eldodebug.soar.management.mods.settings.impl.NumberSetting;
import net.minecraft.client.particle.EntityAuraFX;
import net.minecraft.client.particle.EntityBlockDustFX;
import net.minecraft.client.particle.EntityBreakingFX;
import net.minecraft.client.particle.EntityBubbleFX;
import net.minecraft.client.particle.EntityCloudFX;
import net.minecraft.client.particle.EntityCrit2FX;
import net.minecraft.client.particle.EntityCritFX;
import net.minecraft.client.particle.EntityDiggingFX;
import net.minecraft.client.particle.EntityDropParticleFX;
import net.minecraft.client.particle.EntityEnchantmentTableParticleFX;
import net.minecraft.client.particle.EntityExplodeFX;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.particle.EntityFishWakeFX;
import net.minecraft.client.particle.EntityFlameFX;
import net.minecraft.client.particle.EntityFootStepFX;
import net.minecraft.client.particle.EntityHeartFX;
import net.minecraft.client.particle.EntityHugeExplodeFX;
import net.minecraft.client.particle.EntityLargeExplodeFX;
import net.minecraft.client.particle.EntityLavaFX;
import net.minecraft.client.particle.EntityNoteFX;
import net.minecraft.client.particle.EntityPickupFX;
import net.minecraft.client.particle.EntityPortalFX;
import net.minecraft.client.particle.EntityRainFX;
import net.minecraft.client.particle.EntityReddustFX;
import net.minecraft.client.particle.EntitySmokeFX;
import net.minecraft.client.particle.EntitySnowShovelFX;
import net.minecraft.client.particle.EntitySpellParticleFX;
import net.minecraft.client.particle.EntitySplashFX;
import net.minecraft.client.particle.EntitySuspendFX;
import net.minecraft.client.particle.MobAppearance;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.util.EnumParticleTypes;

/**
 * 粒子控制（Lunar 风格的自研实现）：
 * 按类别隐藏粒子，并用确定性哈希把整体显示密度降到 0~100%。
 * 只影响渲染（在 EffectRenderer 渲染前过滤），不改变服务端/原版粒子逻辑。
 */
public class ParticleControlMod extends Mod {

	private static ParticleControlMod instance;

	private NumberSetting densitySetting = new NumberSetting(TranslateText.PARTICLE_DENSITY, this, 100.0D, 0.0D, 100.0D, true);
	private BooleanSetting blockSetting = new BooleanSetting(TranslateText.PARTICLE_BLOCKS, this, true);
	private BooleanSetting explosionSetting = new BooleanSetting(TranslateText.PARTICLE_EXPLOSIONS, this, true);
	private BooleanSetting potionSetting = new BooleanSetting(TranslateText.PARTICLE_POTIONS, this, true);
	private BooleanSetting portalSetting = new BooleanSetting(TranslateText.PARTICLE_PORTALS, this, true);
	private BooleanSetting environmentSetting = new BooleanSetting(TranslateText.PARTICLE_ENVIRONMENT, this, true);
	private BooleanSetting statusSetting = new BooleanSetting(TranslateText.PARTICLE_STATUS, this, true);
	private BooleanSetting combatSetting = new BooleanSetting(TranslateText.PARTICLE_COMBAT, this, true);
	private BooleanSetting otherSetting = new BooleanSetting(TranslateText.PARTICLE_OTHER, this, true);

	// 原「粒子效果定制」模组的暴击/锋利粒子倍率也整合到这里，避免模组列表里出现两个粒子模组。
	private BooleanSetting alwaysSharpnessSetting = new BooleanSetting(TranslateText.ALWAYS_SHARPNESS, this, false);
	private BooleanSetting alwaysCriticalsSetting = new BooleanSetting(TranslateText.ALWAYS_CRITICALS, this, false);
	private BooleanSetting sharpnessSetting = new BooleanSetting(TranslateText.SHARPNESS, this, true);
	private BooleanSetting criticalsSetting = new BooleanSetting(TranslateText.CRITICALS, this, false);
	private NumberSetting sharpnessAmountSetting = new NumberSetting(TranslateText.SHARPNESS_AMOUNT, this, 2, 1, 10, true);
	private NumberSetting criticalsAmountSetting = new NumberSetting(TranslateText.CRITICALS_AMOUNT, this, 2, 1, 10, true);

	public ParticleControlMod() {
		super(TranslateText.PARTICLE_CONTROL, TranslateText.PARTICLE_CONTROL_DESCRIPTION, ModCategory.RENDER);
		instance = this;
	}

	public static ParticleControlMod getInstance() {
		return instance;
	}

	@EventTarget
	public void onAttackEntity(EventAttackEntity event) {
		try {
			EntityPlayer player = mc.thePlayer;
			if(player == null || !(event.getEntity() instanceof EntityLivingBase)) return;
			int sMultiplier = sharpnessAmountSetting.getValueInt();
			int cMultiplier = criticalsAmountSetting.getValueInt();
			boolean critical = criticalsSetting.isToggled() && player.fallDistance > 0.0F && !player.onGround && !player.isOnLadder() && !player.isInWater() && !player.isPotionActive(Potion.blindness) && player.ridingEntity == null;
			boolean sharpness = sharpnessSetting.isToggled() && EnchantmentHelper.getModifierForCreature(player.getHeldItem(), ((EntityLivingBase) event.getEntity()).getCreatureAttribute()) > 0;
			if(critical || alwaysCriticalsSetting.isToggled()) {
				for(int i = 0; i < cMultiplier - 1; i++) mc.effectRenderer.emitParticleAtEntity(event.getEntity(), EnumParticleTypes.CRIT);
			}
			if(alwaysSharpnessSetting.isToggled() || sharpness) {
				for(int i = 0; i < sMultiplier - 1; i++) mc.effectRenderer.emitParticleAtEntity(event.getEntity(), EnumParticleTypes.CRIT_MAGIC);
			}
		} catch(Throwable ignored) {}
	}

	/** 是否绘制这一颗粒子。每帧每颗粒子调用一次，必须快速且无内存分配。 */
	public boolean shouldRenderParticle(EntityFX particle) {
		if(particle == null || !isToggled()) return true;
		int density = densitySetting.getValueInt();
		if(density <= 0) return false;
		if(!categoryEnabled(particle)) return false;
		if(density >= 100) return true;
		// 用粒子实例的 identity hash 做稳定抽样：同一颗粒子在整个生命周期里要么一直显示要么一直隐藏，不会逐帧闪烁。
		int h = System.identityHashCode(particle);
		h ^= (h >>> 16);
		h *= 0x7feb352d;
		h ^= (h >>> 15);
		h *= 0x846ca68b;
		h ^= (h >>> 16);
		return ((h & 0x7fffffff) % 100) < density;
	}

	private boolean categoryEnabled(EntityFX p) {
		if(p instanceof EntityBlockDustFX || p instanceof EntityBreakingFX || p instanceof EntityDiggingFX
				|| p instanceof EntitySnowShovelFX || p instanceof EntityFootStepFX) {
			return blockSetting.isToggled();
		}
		if(p instanceof EntityExplodeFX || p instanceof EntityLargeExplodeFX || p instanceof EntityHugeExplodeFX) {
			return explosionSetting.isToggled();
		}
		if(p instanceof EntitySpellParticleFX || p instanceof EntitySplashFX || p instanceof EntityBubbleFX) {
			return potionSetting.isToggled();
		}
		if(p instanceof EntityPortalFX || p instanceof EntitySuspendFX || p instanceof MobAppearance
				|| p instanceof EntityEnchantmentTableParticleFX) {
			return portalSetting.isToggled();
		}
		if(p instanceof EntityFlameFX || p instanceof EntitySmokeFX || p instanceof EntityCloudFX
				|| p instanceof EntityReddustFX || p instanceof EntityLavaFX || p instanceof EntityRainFX
				|| p instanceof EntityFishWakeFX || p instanceof EntityDropParticleFX || p instanceof EntityAuraFX) {
			return environmentSetting.isToggled();
		}
		if(p instanceof EntityHeartFX || p instanceof EntityNoteFX || p instanceof EntityPickupFX) {
			return statusSetting.isToggled();
		}
		if(p instanceof EntityCritFX || p instanceof EntityCrit2FX) {
			return combatSetting.isToggled();
		}
		return otherSetting.isToggled();
	}
}
