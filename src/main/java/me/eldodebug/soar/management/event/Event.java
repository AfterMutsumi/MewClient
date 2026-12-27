package me.eldodebug.soar.management.event;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.mods.HudLayerProvider;

public abstract class Event {

	private boolean cancelled;

	public Event call() {
		this.cancelled = false;
		Event.call(this);
		return this;
	}

	public boolean isCancelled() {
		return this.cancelled;
	}

	public void setCancelled(boolean cancelled) {
		this.cancelled = cancelled;
	}

	private static void call(Event event) {
		
		Soar instance = Soar.getInstance();
		EventManager eventManager = instance.getEventManager();
		ArrayHelper<Data> dataList = eventManager.get(event.getClass());
		
		if (dataList != null) {
			List<Data> callList = new ArrayList<Data>();
			for (Data d : dataList) callList.add(d);
			if (event instanceof EventRender2D) {
				Collections.sort(callList, new Comparator<Data>() {
					@Override
					public int compare(Data a, Data b) {
						int p = Byte.compare(a.priority, b.priority);
						if (p != 0) return p;
						return Integer.compare(layerOf(a.source), layerOf(b.source));
					}
				});
			}
			for (Data data : callList) {
				try {
					data.target.invoke(data.source, event);
				} catch (IllegalAccessException e) {
					e.printStackTrace();
				} catch (InvocationTargetException e) {
					e.printStackTrace();
				}
			}
		}
	}

	private static int layerOf(Object source) {
		return source instanceof HudLayerProvider ? ((HudLayerProvider) source).getHudLayer() : Integer.MIN_VALUE;
	}
}
