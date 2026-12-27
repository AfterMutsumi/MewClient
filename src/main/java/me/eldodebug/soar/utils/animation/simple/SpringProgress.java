package me.eldodebug.soar.utils.animation.simple;

/**
 * Critically damped spring progress in [0, 1]. It keeps position and velocity between
 * frames, so reversing or reopening a sub-page mid-flight never jumps.
 */
public final class SpringProgress {

	private float value;
	private float velocity;
	private long lastNanos;

	public SpringProgress(float initial) {
		reset(initial);
	}

	public void reset(float initial) {
		this.value = Math.max(0F, Math.min(1F, initial));
		this.velocity = 0F;
		this.lastNanos = System.nanoTime();
	}

	public float getValue() {
		return value;
	}

	public float update(float target) {
		long now = System.nanoTime();
		long elapsed = now - lastNanos;
		lastNanos = now;
		if(elapsed <= 0L) {
			return value;
		}
		float dt = Math.min(elapsed / 1000000000.0F, 0.05F);
		float omega = 16.0F;
		int steps = Math.max(1, (int) Math.ceil(dt / 0.008F));
		float h = dt / steps;
		for(int i = 0; i < steps; i++) {
			float accel = omega * omega * (target - value) - 2.0F * omega * velocity;
			velocity += accel * h;
			value += velocity * h;
		}
		if(value < 0.0F) { value = 0.0F; if(velocity < 0.0F) velocity = 0.0F; }
		if(value > 1.0F) { value = 1.0F; if(velocity > 0.0F) velocity = 0.0F; }
		if(Math.abs(target - value) < 0.001F && Math.abs(velocity) < 0.01F) {
			value = target;
			velocity = 0.0F;
		}
		return value;
	}
}
