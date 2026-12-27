package me.eldodebug.soar.injection.mixin.mixins.dango;

import java.lang.reflect.Field;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dango's GlassText.composite only captures the screen backdrop when style.solid is false.
 * Our adaptive shader needs the real backdrop for solid (normal) lyrics too, so force the
 * style flag off after construction. The shader distinguishes original glass vs solid via
 * the opacity uniform (0.85 glass, 1.0 solid) and applies adaptive ink/glow to both.
 */
@Pseudo
@Mixin(targets = "me.sorihiko.dango.gfx.GlassTextStyle", remap = false)
public class MixinDangoGlassTextStyle {
    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void soarEnableBackdropForSolid(CallbackInfo ci) {
        try {
            Field solidField = this.getClass().getDeclaredField("solid");
            solidField.setAccessible(true);
            if (solidField.getBoolean(this)) solidField.setBoolean(this, false);
        } catch (Throwable ignored) {
        }
    }
}
