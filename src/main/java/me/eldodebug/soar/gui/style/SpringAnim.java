package me.eldodebug.soar.gui.style;

/**
 * Shared spring for main-menu motion: a damped spring with real overshoot,
 * integrated in sub-steps so it stays stable at any frame rate.
 */
public final class SpringAnim {

	public float value;
	public float velocity;

	public SpringAnim() {
	}

	public SpringAnim(float initial) {
		this.value = initial;
	}

	public void snapTo(float v) {
		value = v;
		velocity = 0F;
	}

	public float update(float target, float stiffness, float damping, float dtSecs) {
		if(dtSecs <= 0F) return value;
		dtSecs = Math.min(dtSecs, 0.1F);
		int steps = Math.max(1, Math.min(8, (int) Math.ceil(dtSecs * 240F)));
		float h = dtSecs / steps;
		for(int i = 0; i < steps; i++) {
			float accel = (target - value) * stiffness - velocity * damping;
			velocity += accel * h;
			value += velocity * h;
		}
		return value;
	}

	public boolean settled() {
		return Math.abs(velocity) < 0.02F && Math.abs(value) < 0.02F;
	}
}