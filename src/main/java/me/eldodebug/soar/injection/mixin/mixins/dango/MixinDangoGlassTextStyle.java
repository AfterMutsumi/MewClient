package me.eldodebug.soar.injection.mixin.mixins.dango;

import java.lang.reflect.Field;

import me.eldodebug.soar.integration.dango.DangoCockpitGlow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mew Client: Dango's GlassTextStyle is also used by the cockpit side lyrics with solid=true.
 * Even in that solid branch the original style still enables an additive halo and strong
 * emission, which blows out to a bright glow when the backdrop is bright/highly saturated.
 * For solid cockpit text, adapt ink contrast and glow to the sampled backdrop: dark/low-saturation\n * backdrops keep light text with a gentle halo; bright or vivid backdrops get darker neutral ink and no
 * additive halo. This replaces the old fixed halo/emission and removes the need for a blurred mask.
 */
@Pseudo
@Mixin(targets = "me.sorihiko.dango.gfx.GlassTextStyle", remap = false)
public class MixinDangoGlassTextStyle {

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void soarAdaptTextStyle(CallbackInfo ci) {
        try {
            Field solidField = this.getClass().getDeclaredField("solid");
            solidField.setAccessible(true);
            boolean originalSolid = solidField.getBoolean(this);
            float ink = DangoCockpitGlow.inkNeed();
            float glow = DangoCockpitGlow.glowNeed();

            // Glass mode is kept on dark, low-saturation backdrops. On bright or vivid backdrops the glass
            // layer would refract/bloom the bright scene, so it falls back to the adaptive solid ink style.
            if (!originalSolid && (ink < 0.72F || glow < 0.50F)) {
                solidField.setBoolean(this, true);
            }

            Field haloField = this.getClass().getDeclaredField("halo");
            haloField.setAccessible(true);
            float originalHalo = haloField.getFloat(this);
            haloField.setFloat(this, originalHalo * glow * 0.55F);

            Field emissionField = this.getClass().getDeclaredField("emission");
            emissionField.setAccessible(true);
            float originalEmission = emissionField.getFloat(this);
            emissionField.setFloat(this, Math.min(originalEmission, 0.02F + 0.08F * glow));

            Field brightnessField = this.getClass().getDeclaredField("brightness");
            brightnessField.setAccessible(true);
            float originalBrightness = brightnessField.getFloat(this);
            brightnessField.setFloat(this, Math.max(0.20F, Math.min(originalBrightness, 0.22F + 0.78F * ink)));

            Field tintTextField = this.getClass().getDeclaredField("tintText");
            tintTextField.setAccessible(true);
            tintTextField.setFloat(this, tintTextField.getFloat(this) * ink);
        } catch (Throwable ignored) {
        }
    }
}
