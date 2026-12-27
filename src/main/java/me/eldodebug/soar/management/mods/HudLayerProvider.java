package me.eldodebug.soar.management.mods;

/** 可参与 EventRender2D 前后绘制层级排序的渲染者。值越大越晚绘制、显示在越上层。 */
public interface HudLayerProvider {
	int getHudLayer();
	void setHudLayer(int layer);
}
