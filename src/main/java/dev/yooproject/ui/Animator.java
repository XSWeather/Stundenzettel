package dev.yooproject.ui;

import javax.swing.Timer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleUnaryOperator;

public final class Animator {

    public static final DoubleUnaryOperator EASE_OUT = t -> 1 - Math.pow(1 - t, 3);
    public static final DoubleUnaryOperator DECELERATE = t -> 1 - Math.pow(1 - t, 4);
    public static final DoubleUnaryOperator EASE_IN_OUT = t -> t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    public static final DoubleUnaryOperator LINEAR = t -> t;

    private static final List<Animation> RUNNING = new ArrayList<>();
    private static final Timer TIMER = new Timer(14, e -> step());

    private Animator() {
    }

    public static Animation run(int millis, DoubleUnaryOperator easing, DoubleConsumer frame, Runnable done) {
        var animation = new Animation(Math.max(1, millis), easing, frame, done);
        RUNNING.add(animation);
        if (!TIMER.isRunning()) {
            TIMER.start();
        }
        frame.accept(0);
        return animation;
    }

    public static Animation run(int millis, DoubleConsumer frame) {
        return run(millis, EASE_OUT, frame, null);
    }

    private static void step() {
        long now = System.nanoTime();
        for (var animation : List.copyOf(RUNNING)) {
            if (animation.cancelled) {
                RUNNING.remove(animation);
                continue;
            }
            double t = Math.min(1, (now - animation.started) / (animation.millis * 1_000_000.0));
            try {
                animation.frame.accept(animation.easing.applyAsDouble(t));
            } catch (RuntimeException e) {
                animation.cancelled = true;
                throw e;
            }
            if (t >= 1) {
                RUNNING.remove(animation);
                if (animation.done != null) {
                    animation.done.run();
                }
            }
        }
        if (RUNNING.isEmpty()) {
            TIMER.stop();
        }
    }

    public static final class Animation {
        private final long started = System.nanoTime();
        private final int millis;
        private final DoubleUnaryOperator easing;
        private final DoubleConsumer frame;
        private final Runnable done;
        private boolean cancelled;

        private Animation(int millis, DoubleUnaryOperator easing, DoubleConsumer frame, Runnable done) {
            this.millis = millis;
            this.easing = easing;
            this.frame = frame;
            this.done = done;
        }

        public void cancel() {
            cancelled = true;
        }
    }
}
