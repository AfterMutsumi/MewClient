package me.eldodebug.soar.integration.dango;

/**
 * Per-frame typography adaptation for Dango's cockpit lyrics.
 *
 * Two independent needs are derived from the backdrop behind the lyrics:
 *  - inkNeed: still use light text on dark/mid backdrops, switch to darker neutral ink on bright ones.
 *  - glowNeed: additive halo only on dark AND low-saturation backdrops; bright or vivid backdrops get none.
 * Both values are smoothed so moving between sky and ground never pops the text style.
 */
public final class DangoCockpitGlow {
    private static float inkNeed = 1.0F;
    private static float glowNeed = 1.0F;

    private DangoCockpitGlow() {}

    public static void update(float luminance, float chroma, float dt) {
        luminance = clamp(luminance);
        chroma = clamp(chroma);
        // Light text stays readable on dark and on ordinary grass; switch to dark ink only on bright areas.
        float targetInk = 1.0F - smoothstep(0.40F, 0.66F, luminance);
        // Additive light halo is only useful on dark, low-saturation backgrounds.
        float satGate = 1.0F - 0.72F * smoothstep(0.20F, 0.60F, chroma);
        float targetGlow = targetInk * satGate;
        float a = 1.0F - (float) Math.exp(-Math.max(0.001F, Math.min(0.08F, dt)) / 0.16F);
        inkNeed += (targetInk - inkNeed) * a;
        glowNeed += (targetGlow - glowNeed) * a;
        inkNeed = clamp(inkNeed);
        glowNeed = clamp(glowNeed);
    }

    public static float inkNeed() { return inkNeed; }
    public static float glowNeed() { return glowNeed; }

    private static float smoothstep(float a, float b, float x) {
        float t = clamp((x - a) / (b - a));
        return t * t * (3.0F - 2.0F * t);
    }

    private static float clamp(float v) { return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v); }
}
