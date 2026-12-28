package me.eldodebug.soar.management.event;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import me.eldodebug.soar.Soar;
import me.eldodebug.soar.management.event.impl.EventRender2D;
import me.eldodebug.soar.management.mods.HudLayerProvider;

public abstract class Event {

	private boolean cancelled;

	// 监听器注册表不变时复用分发列表，避免每个事件每帧都复制 ArrayList / 重新排序 Render2D 监听器
	private static final Map<Class<?>, List<Data>> DISPATCH_CACHE = new HashMap<Class<?>, List<Data>>();
	private static int DISPATCH_CACHE_VERSION = -1;
	private static final Comparator<Data> RENDER2D_ORDER = new Comparator<Data>() {
		@Override
		public int compare(Data a, Data b) {
			int p = Byte.compare(a.priority, b.priority);
			if (p != 0) return p;
			return Integer.compare(layerOf(a.source), layerOf(b.source));
		}
	};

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
			List<Data> callList;
			synchronized(DISPATCH_CACHE) {
				int currentVersion = eventManager.getVersion();
				if (DISPATCH_CACHE_VERSION != currentVersion) {
					DISPATCH_CACHE.clear();
					DISPATCH_CACHE_VERSION = currentVersion;
				}
				callList = DISPATCH_CACHE.get(event.getClass());
				if (callList == null) {
					List<Data> built = new ArrayList<Data>(dataList.size());
					for (Data d : dataList) built.add(d);
					if (event instanceof EventRender2D) {
						Collections.sort(built, RENDER2D_ORDER);
					}
					callList = built;
					DISPATCH_CACHE.put(event.getClass(), callList);
				}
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
