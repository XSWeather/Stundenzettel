package dev.yooproject.ui;

import java.awt.AWTEvent;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;

final class IdleMonitor implements AutoCloseable {

    private static final long THROTTLE_NANOS = 1_500_000_000L;

    private final Runnable onActivity;
    private final AWTEventListener listener = event -> activity();
    private Point lastPointer;
    private long lastSignal;

    IdleMonitor(Runnable onActivity) {
        this.onActivity = onActivity;
        Toolkit.getDefaultToolkit().addAWTEventListener(listener,
                AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK | AWTEvent.MOUSE_WHEEL_EVENT_MASK);
    }

    void poll() {
        try {
            var info = MouseInfo.getPointerInfo();
            if (info == null) {
                return;
            }
            var point = info.getLocation();
            if (lastPointer != null && !lastPointer.equals(point)) {
                activity();
            }
            lastPointer = point;
        } catch (RuntimeException ignored) {
        }
    }

    private void activity() {
        long now = System.nanoTime();
        if (now - lastSignal > THROTTLE_NANOS) {
            lastSignal = now;
            onActivity.run();
        }
    }

    @Override
    public void close() {
        Toolkit.getDefaultToolkit().removeAWTEventListener(listener);
    }
}
