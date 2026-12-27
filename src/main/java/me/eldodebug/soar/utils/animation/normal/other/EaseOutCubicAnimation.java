package me.eldodebug.soar.utils.animation.normal.other;

import me.eldodebug.soar.utils.animation.normal.Animation;
import me.eldodebug.soar.utils.animation.normal.Direction;

/** 由快到慢的三次缓出曲线：起步快、尾部慢慢停住，用于二级页面滑入。 */
public class EaseOutCubicAnimation extends Animation {

	public EaseOutCubicAnimation(int ms, double endPoint) {
		super(ms, endPoint);
		this.reset();
	}

	public EaseOutCubicAnimation(int ms, double endPoint, Direction direction) {
		super(ms, endPoint, direction);
		this.reset();
	}

	@Override
	protected boolean correctOutput() {
		return true;
	}

	@Override
	protected double getEquation(double x) {
		double t = Math.min(1.0D, Math.max(0.0D, x / (double) duration)) - 1.0D;
		return 1.0D - Math.pow(1.0D - Math.min(1.0D, Math.max(0.0D, x / (double) duration)), 5.0D);
	}
}
