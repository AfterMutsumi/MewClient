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
		
		List<Data> callList = dispatchList(event);
		
		if (callList != null) {
			for (Data data : callList) {
				invoke(data, event);
			}
		}
	}

	/**
	 * 只派发 EventRender2D 里位于聊天栏某一侧的监听器：below=true 派发层级小于 split 的（先画、会被聊天栏盖住），
	 * below=false 派发层级 >= split 的（后画、盖在聊天栏上面）。其它不是 {@link HudLayerProvider} 的监听器按最小层级算，
	 * 与排序规则 {@link #layerOf(Object)} 保持一致。
	 */
	public static void callRender2DLayer(EventRender2D event, int split, boolean below) {
		// 私有字段不能通过子类引用访问（EventRender2D 视图下 cancelled 不可见），走 setter。
		event.setCancelled(false);
		List<Data> callList = dispatchList(event);
		if(callList == null) {
			return;
		}
		for(Data data : callList) {
			int layer = layerOf(data.source);
			if(below ? layer >= split : layer < split) {
				continue;
			}
			invoke(data, event);
		}
	}

	private static void invoke(Data data, Event event) {
		try {
			data.target.invoke(data.source, event);
		} catch (IllegalAccessException e) {
			e.printStackTrace();
		} catch (InvocationTargetException e) {
			e.printStackTrace();
		}
	}

	private static List<Data> dispatchList(Event event) {
		
		Soar instance = Soar.getInstance();
		EventManager eventManager = instance.getEventManager();
		ArrayHelper<Data> dataList = eventManager.get(event.getClass());
		
		if (dataList == null) {
			return null;
		}
		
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
		return callList;
	}

	private static int layerOf(Object source) {
		return source instanceof HudLayerProvider ? ((HudLayerProvider) source).getHudLayer() : Integer.MIN_VALUE;
	}
}