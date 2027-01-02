package me.eldodebug.soar.injection.mixin.mixins.entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import me.eldodebug.soar.injection.interfaces.IMixinEntityPlayer;
import me.eldodebug.soar.injection.interfaces.IMixinRenderPlayer;
import me.eldodebug.soar.management.event.impl.EventRenderPlayer;
import me.eldodebug.soar.management.mods.impl.Skin3DMod;
import me.eldodebug.soar.management.mods.impl.skin3d.render.CustomizableModelPart;
import me.eldodebug.soar.management.mods.impl.skin3d.layers.BodyLayerFeatureRenderer;
import me.eldodebug.soar.management.mods.impl.skin3d.layers.HeadLayerFeatureRenderer;
import me.eldodebug.soar.management.mods.impl.waveycapes.layers.CustomCapeRenderLayer;
import me.eldodebug.soar.utils.SkinUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.RendererLivingEntity;

@Mixin(RenderPlayer.class)
public abstract class MixinRenderPlayer  extends RendererLivingEntity<AbstractClientPlayer> implements IMixinRenderPlayer {

    @Shadow
    private boolean smallArms;
    
    private HeadLayerFeatureRenderer headLayer;
    private BodyLayerFeatureRenderer bodyLayer;
    
    public MixinRenderPlayer(RenderManager p_i46156_1_, ModelBase p_i46156_2_, float p_i46156_3_) {
        super(p_i46156_1_, p_i46156_2_, p_i46156_3_);
    }
    
    @Inject(method = "<init>*", at = @At("RETURN"))
    public void onCreate(CallbackInfo info) {
        headLayer = new HeadLayerFeatureRenderer((RenderPlayer)(Object)this);
        bodyLayer = new BodyLayerFeatureRenderer((RenderPlayer)(Object)this);
        addLayer(new CustomCapeRenderLayer((RenderPlayer)(Object)this, getMainModel()));
    }
    
    @Inject(method = "setModelVisibilities", at = @At("HEAD"))
    private void setModelProperties(AbstractClientPlayer abstractClientPlayer, CallbackInfo info) {
    	
    	if(Skin3DMod.getInstance().isToggled()) {
    		
            ModelPlayer playerModel = (ModelPlayer) getMainModel();
            
            if(Minecraft.getMinecraft().thePlayer.getPositionVector().squareDistanceTo(abstractClientPlayer.getPositionVector()) < Skin3DMod.getInstance().getRenderDistanceLOD() * Skin3DMod.getInstance().getRenderDistanceLOD()) {
                playerModel.bipedHeadwear.isHidden = playerModel.bipedHeadwear.isHidden;
                playerModel.bipedBodyWear.isHidden = playerModel.bipedBodyWear.isHidden;
                playerModel.bipedLeftArmwear.isHidden = playerModel.bipedLeftArmwear.isHidden;
                playerModel.bipedRightArmwear.isHidden = playerModel.bipedRightArmwear.isHidden;
                playerModel.bipedLeftLegwear.isHidden = playerModel.bipedLeftLegwear.isHidden;
                playerModel.bipedRightLegwear.isHidden = playerModel.bipedRightLegwear.isHidden;
            } else {
                if(!abstractClientPlayer.isSpectator()) {
                    playerModel.bipedHeadwear.isHidden = false;
                    playerModel.bipedBodyWear.isHidden = false;
                    playerModel.bipedLeftArmwear.isHidden = false;
                    playerModel.bipedRightArmwear.isHidden = false;
                    playerModel.bipedLeftLegwear.isHidden = false;
                    playerModel.bipedRightLegwear.isHidden = false;
                }
            }
    	}
    }
    
	@Inject(method = "doRender", at = @At("HEAD"), cancellable = true)
    public void preDoRender(AbstractClientPlayer entity, double x, double y, double z, float entityYaw, float partialTicks, CallbackInfo ci) {
		
		EventRenderPlayer event = new EventRenderPlayer(entity, x, y, z, partialTicks);
		event.call();
		
		if(event.isCancelled()) {
			ci.cancel();
		}
	}
	
    @Inject(method = "renderRightArm", at = @At("RETURN"))
    public void renderRightArm(AbstractClientPlayer player, CallbackInfo info) {
    	if(Skin3DMod.getInstance().isToggled()) {
    		renderFirstPersonArm(player, 3, (IMixinEntityPlayer)player);
    	}
    }

    @Inject(method = "renderLeftArm", at = @At("RETURN"))
    public void renderLeftArm(AbstractClientPlayer player, CallbackInfo info) {
    	if(Skin3DMod.getInstance().isToggled()) {
    		renderFirstPersonArm(player, 2, (IMixinEntityPlayer)player);
    	}
    }
    
    public void renderFirstPersonArm(AbstractClientPlayer player, int layerId, IMixinEntityPlayer settings) {
    	
        ModelPlayer modelplayer = (ModelPlayer) getMainModel();
        float pixelScaling = Skin3DMod.getInstance().getBaseVoxelSize();
        
        // 手臂层只在皮肤纹理已经上传完时才能烘出来。新建世界 / 刚进服务器那一刻皮肤正在下载，
        // setup3dLayers 会返回 false 且数组仍是 null；以前这里不看返回值直接下标取值，
        // 于是「新建世界有概率崩」—— 其实就是皮肤没就绪时的空指针。
        CustomizableModelPart[] layers = settings.getSkinLayers();

        if(layers == null) {
            if(!setupModel(player, settings)) {
                return;
            }
            layers = settings.getSkinLayers();
        }

        if(layers == null || layerId < 0 || layerId >= layers.length || layers[layerId] == null) {
            return;
        }
        
        GlStateManager.pushMatrix();
        modelplayer.bipedRightArm.postRender(0.0625F);
        GlStateManager.scale(0.0625, 0.0625, 0.0625);
        GlStateManager.scale(pixelScaling, pixelScaling, pixelScaling);
        
        if(!smallArms) {
            layers[layerId].x = -0.998f*16f;
        } else {
            layers[layerId].x = -0.499f*16;
        }
        
        layers[layerId].render(false);
        
        GlStateManager.popMatrix();
    }
    
    // 必须把 setup3dLayers 的真实结果带出去：它会在皮肤纹理还没上传完 / 尺寸不合法时返回 false，
    // 那时数组根本没被赋值。无条件 return true 会让调用方以为已经就绪，接着就下标取到 null。
    private boolean setupModel(AbstractClientPlayer abstractClientPlayerEntity, IMixinEntityPlayer settings) {
        
        if(!SkinUtils.hasCustomSkin(abstractClientPlayerEntity)) {
            return false;
        }
        
        return SkinUtils.setup3dLayers(abstractClientPlayerEntity, settings, smallArms, null);
    }
    
    @Redirect(method = "renderRightArm", at = @At(value = "FIELD", target = "Lnet/minecraft/client/model/ModelPlayer;isSneak:Z", ordinal = 0))
    private void resetArmState(ModelPlayer modelPlayer, boolean value) {
        modelPlayer.isRiding = modelPlayer.isSneak = false;
    }
    
    @Override
    public HeadLayerFeatureRenderer getHeadLayer() {
        return headLayer;
    }

    @Override
    public BodyLayerFeatureRenderer getBodyLayer() {
        return bodyLayer;
    }

    @Override
    public boolean hasThinArms() {
        return smallArms;
    }
}