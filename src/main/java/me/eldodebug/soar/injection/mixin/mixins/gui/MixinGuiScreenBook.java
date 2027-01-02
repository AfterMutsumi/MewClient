package me.eldodebug.soar.injection.mixin.mixins.gui;

import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.renderer.GlStateManager;

@Mixin(GuiScreenBook.class)
public abstract class MixinGuiScreenBook extends GuiScreen {

    /** 1.8.9 里 alpha test 的默认阈值（原版 GlStateManager.alphaFunc 的 ref 参数）。 */
    private static final float ALPHA_REF = 0.1F;

    /**
     * 画书之前，把 GL 状态拉回原版 GUI 的默认态。
     *
     * <p>原版 {@code GuiScreenBook.drawScreen} 第一句只有 {@code color(1,1,1,1)} + bindTexture(book.png)
     * + drawTexturedModalRect：既不自己 enableBlend，也不画背景，更不动 alpha test。
     * 它完整依赖「进界面前混合是开的、alpha test 是开的」这两个前提。</p>
     *
     * <p>这两个前提由原版 {@code EntityRenderer.updateCameraAndRender} 提供——它先
     * {@code renderGameOverlay}（开头 enableBlend、结尾 enableAlpha），再 {@code currentScreen.drawScreen}。
     * 但本客户端在 {@code renderGameOverlay} 的 TAIL 里插了自定义 HUD（EventRender2D），
     * 而 NanoVG 收尾用的是裸 {@code GL11.glDisable(GL_ALPHA_TEST)}，HUD 模组里也有直接用
     * {@code GL11.glDisable(3042)} / {@code GlStateManager.disableBlend()} 收尾的。
     * 裸 GL 绕过了 GlStateManager 的缓存，于是缓存与实际状态对不上，后续
     * {@code enableAlpha()} / {@code enableBlend()} 被缓存短路成空操作，状态就一直错到界面里。</p>
     *
     * <p>错到书本上的表现是可精确验证的：book.png 里 192x192 书皮以外的区域是
     * RGB 全白、alpha=0 的透明像素（实测角落 (0,0)/(250,250) 均为 (255,255,255,0)）。
     * 混合一关，这些像素按不透明写屏 → 整块书皮变成白色矩形；只有中间本身不透明的
     * 书页和边框正常——正是用户截图里的画面。</p>
     *
     * <p>所以这里在绘制入口把状态显式拉正，不去赌前面谁收尾干不干净。raw GL 与
     * GlStateManager 两边都写：raw 保证实际状态，GlStateManager 保证缓存不再骗人。
     * 只在书本界面生效，其它界面不受影响。</p>
     */
    @Inject(method = "drawScreen", at = @At("HEAD"))
    private void fixBookRenderState(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        // 混合：透明书皮要靠它把 alpha=0 的区域放过去。
        GL11.glEnable(GL11.GL_BLEND);
        GlStateManager.enableBlend();
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        // alpha test：原版靠它直接丢弃 alpha=0 的像素，是第二道保险。
        // 两个都开，任意一个被上游状态污染时画面仍然正确。
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, ALPHA_REF);
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(GL11.GL_GREATER, ALPHA_REF);

        // 颜色与贴图：书本自己的 drawScreen 也会设一次白色，这里提前设好，
        // 让后面的字体和按钮渲染不会继承 HUD 留下的半透明色。
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableTexture2D();
    }

    @Inject(method = "drawScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiScreenBook;handleComponentHover(Lnet/minecraft/util/IChatComponent;II)V"))
    private void callSuper(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Inject(method = "drawScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiScreenBook;handleComponentHover(Lnet/minecraft/util/IChatComponent;II)V", shift = At.Shift.AFTER), cancellable = true)
    private void cancelFurtherRendering(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        ci.cancel();
    }
}
