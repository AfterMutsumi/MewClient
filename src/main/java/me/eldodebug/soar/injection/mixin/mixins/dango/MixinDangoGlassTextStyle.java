package me.eldodebug.soar.injection.mixin.mixins.dango;

import java.lang.reflect.Field;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mew Client: Dango's GlassTextStyle is also used by the cockpit side lyrics with solid=true.
 * Even in that solid branch the original style still enables an additive halo and strong
 * emission, which blows out to a bright glow when the backdrop is bright/highly saturated.
 * For solid cockpit text, keep the fill clean and turn the additive halo off.
 */
@Pseudo
@Mixin(targets = "me.sorihiko.dango.gfx.GlassTextStyle", remap = false)
public class MixinDangoGlassTextStyle {

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void soarTameSolidTextGlow(CallbackInfo ci) {
        try {
            Field solidField = this.getClass().getDeclaredField("solid");
            solidField.setAccessible(true);
            if (!solidField.getBoolean(this)) {
                return;
            }
            Field haloField = this.getClass().getDeclaredField("halo");
            haloField.setAccessible(true);
            haloField.setFloat(this, 0.0F);

            Field emissionField = this.getClass().getDeclaredField("emission");
            emissionField.setAccessible(true);
            float emission = emissionField.getFloat(this);
            if (emission > 0.04F) {
                emissionField.setFloat(this, 0.04F);
            }
        } catch (Throwable ignored) {
        }
    }
}
