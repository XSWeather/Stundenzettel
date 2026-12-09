package dev.yooproject.model;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

public record ClockState(LocalDateTime start, LocalDateTime pausedSince, Duration paused, String project, String activity,
                         boolean autoPaused) {

    public ClockState {
        Objects.requireNonNull(start, "start");
        paused = paused == null ? Duration.ZERO : paused;
        project = Text.plain(project, TimeEntry.MAX_PROJECT);
        activity = Text.plain(activity, TimeEntry.MAX_ACTIVITY);
    }

    public static ClockState startingAt(LocalDateTime start, String project, String activity) {
        return new ClockState(start, null, Duration.ZERO, project, activity, false);
    }

    public boolean isPaused() {
        return pausedSince != null;
    }

    public Duration pauseAt(LocalDateTime now) {
        return isPaused() ? paused.plus(Duration.between(pausedSince, now)) : paused;
    }

    public Duration netAt(LocalDateTime now) {
        var net = Duration.between(start, now).minus(pauseAt(now));
        return net.isNegative() ? Duration.ZERO : net;
    }

    public ClockState pause(LocalDateTime since, boolean automatic) {
        return isPaused() ? this : new ClockState(start, since, paused, project, activity, automatic);
    }

    public ClockState resume(LocalDateTime now, boolean countPause) {
        if (!isPaused()) {
            return this;
        }
        var total = countPause ? paused.plus(Duration.between(pausedSince, now)) : paused;
        return new ClockState(start, null, total, project, activity, false);
    }

    public ClockState describe(String newProject, String newActivity) {
        return new ClockState(start, pausedSince, paused, newProject, newActivity, autoPaused);
    }
}
