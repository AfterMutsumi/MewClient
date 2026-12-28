package me.eldodebug.soar.management.mods;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.gui.GuiEditHUD;
import me.eldodebug.soar.management.mods.impl.ModernHotbarMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/**
 * Keeps bottom-docked HUD widgets out of the centred hotbar / XP readout on small windows.
 * Widgets that collide are packed to the left/right of the hotbar and remember their offset
 * from the hotbar edge, so enlarging the window restores the same arrangement.
 */
public final class HudBottomLayout {
    private static final int HOTBAR_HALF = 91;
    private static final int BOTTOM_RESERVED_HEIGHT = 36;
    private static final int GAP = 5;
    private static final List<HUDMod> LEFT = new ArrayList<HUDMod>();
    private static final List<HUDMod> RIGHT = new ArrayList<HUDMod>();
    private static final Comparator<HUDMod> BY_DESC_X = new Comparator<HUDMod>() {
        public int compare(HUDMod a, HUDMod b) { return Integer.compare(b.getX(), a.getX()); }
    };
    private static final Comparator<HUDMod> BY_ASC_X = new Comparator<HUDMod>() {
        public int compare(HUDMod a, HUDMod b) { return Integer.compare(a.getX(), b.getX()); }
    };

    private HudBottomLayout() {}

    public static void resolve() {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.currentScreen instanceof GuiEditHUD || Soar.getInstance().getModManager() == null) return;
            ScaledResolution sr = new ScaledResolution(mc);
            int W = sr.getScaledWidth();
            int H = sr.getScaledHeight();
            int hotbarLeft = W / 2 - HOTBAR_HALF;
            int hotbarRight = W / 2 + HOTBAR_HALF;
            LEFT.clear();
            RIGHT.clear();
            List<HUDMod> left = LEFT;
            List<HUDMod> right = RIGHT;

            for (Mod m : Soar.getInstance().getModManager().getHudMods()) {
                if (!(m instanceof HUDMod)) continue;
                HUDMod hm = (HUDMod) m;
                if (!hm.isToggled() || hm.isHide() || hm.isDragging() || !hm.isAnchorBottom() || hm.isAnchorRight()) continue;
                if (hm instanceof ModernHotbarMod) continue;
                int w = hm.getWidth(), ht = hm.getHeight();
                if (w <= 0 || ht <= 0) continue;
                if (hm.isHotbarDocked()) {
                    int nx = hotbarLeft + hm.getHotbarOffsetX();
                    nx = Math.max(0, Math.min(nx, Math.max(0, W - w)));
                    hm.setX(nx);
                    // Still colliding after clamping? Re-dock below.
                    if (nx < hotbarRight && nx + w > hotbarLeft && hm.getY() + ht > H - BOTTOM_RESERVED_HEIGHT) {
                        hm.clearHotbarDock();
                    } else {
                        continue;
                    }
                }
                boolean bottom = hm.getY() + ht > H - BOTTOM_RESERVED_HEIGHT;
                boolean overlapsHotbar = hm.getX() < hotbarRight + 2 && hm.getX() + w > hotbarLeft - 2;
                if (bottom && overlapsHotbar) {
                    if (hm.getX() + w / 2F < W / 2F) left.add(hm); else right.add(hm);
                }
            }

            // Closest to the hotbar first, pack outward from the hotbar edge.
            Collections.sort(left, BY_DESC_X);
            Collections.sort(right, BY_ASC_X);

            int cursor = hotbarLeft - GAP;
            for (HUDMod hm : left) {
                int w = hm.getWidth();
                int nx = cursor - w;
                if (nx < 2) nx = 2;
                hm.setX(nx);
                hm.dockToHotbar(nx - hotbarLeft);
                cursor = nx - GAP;
            }
            cursor = hotbarRight + GAP;
            for (HUDMod hm : right) {
                int w = hm.getWidth();
                int nx = cursor;
                if (nx + w > W - 2) nx = Math.max(2, W - 2 - w);
                hm.setX(nx);
                hm.dockToHotbar(nx - hotbarLeft);
                cursor = nx + w + GAP;
            }
        } catch (Throwable ignored) {}
    }
}
