package dev.yooproject.ui;

import java.awt.Color;
import java.awt.Component;

final class AnimatedColor {

    private final Component owner;
    private final int millis;
    private Color current;
    private Color target;
    private Animator.Animation animation;

    AnimatedColor(Component owner, Color initial, int millis) {
        this.owner = owner;
        this.current = initial;
        this.target = initial;
        this.millis = millis;
    }

    Color get() {
        return current;
    }

    void to(Color next) {
        if (next.equals(target)) {
            return;
        }
        target = next;
        if (animation != null) {
            animation.cancel();
        }
        var from = current;
        if (!owner.isShowing()) {
            current = next;
            return;
        }
        animation = Animator.run(millis, Animator.EASE_OUT, t -> {
            current = Theme.mix(from, next, t);
            owner.repaint();
        }, null);
    }

    void snap(Color value) {
        if (animation != null) {
            animation.cancel();
        }
        current = value;
        target = value;
    }
}
