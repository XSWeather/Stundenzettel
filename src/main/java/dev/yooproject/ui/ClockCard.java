package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.service.TimeClock;
import dev.yooproject.service.Timesheet;

import javax.swing.Box;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class ClockCard extends Card {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final Timesheet sheet;
    private final TimeClock clock;
    private final Supplier<Duration> limit;
    private final Consumer<RuntimeException> onError;
    private final StatusChip chip = new StatusChip();
    private final TimerDisplay display = new TimerDisplay();
    private final JLabel detail = new JLabel(" ");
    private final DayBar bar = new DayBar();
    private final JComboBox<String> project = new JComboBox<>();
    private final HintField activity = new HintField(I18n.t("clock.activityHint"), 18);
    private final FluentButton primary = new FluentButton(I18n.t("clock.in"), new Glyph(Glyph.Kind.PLAY, 14), FluentButton.Kind.PRIMARY);
    private final FluentButton stop = new FluentButton(I18n.t("clock.out"), new Glyph(Glyph.Kind.STOP, 14), FluentButton.Kind.STANDARD);
    private TimeClock.Status shown;
    private List<String> offered = List.of();
    private boolean syncing;

    ClockCard(Timesheet sheet, TimeClock clock, Supplier<Duration> limit, Consumer<RuntimeException> onError) {
        super(new BorderLayout(0, 14));
        this.sheet = sheet;
        this.clock = clock;
        this.limit = limit;
        this.onError = onError;

        var title = new JLabel(I18n.t("clock.title"));
        title.setFont(Theme.SUBTITLE);
        title.setForeground(Theme.TEXT);
        var top = Theme.panel(new BorderLayout());
        top.add(title, BorderLayout.WEST);
        top.add(chip, BorderLayout.EAST);

        detail.setFont(Theme.CAPTION);
        detail.setForeground(Theme.TEXT_SECONDARY);
        var center = Theme.panel(new BorderLayout(0, 6));
        center.add(display, BorderLayout.NORTH);
        center.add(detail, BorderLayout.CENTER);
        center.add(bar, BorderLayout.SOUTH);

        project.setToolTipText(I18n.t("entry.project"));
        activity.setToolTipText(I18n.t("clock.activityHint"));
        var fields = Theme.panel(new GridLayout(1, 2, 8, 0));
        fields.add(project);
        fields.add(activity);

        primary.addActionListener(e -> run(this::primaryAction));
        stop.addActionListener(e -> run(() -> clock.clockOut()));
        var buttons = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.add(primary);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(stop);

        var bottom = Theme.panel(new BorderLayout(0, 12));
        bottom.add(fields, BorderLayout.NORTH);
        bottom.add(buttons, BorderLayout.SOUTH);

        add(top, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        var describe = new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                clock.describe(text(), activity.getText());
            }
        };
        activity.addFocusListener(describe);
        project.addActionListener(e -> {
            if (!syncing) {
                run(() -> clock.describe(text(), activity.getText()));
            }
        });
        activity.addActionListener(e -> {
            if (clock.status() == TimeClock.Status.OFF) {
                run(this::primaryAction);
            } else {
                clock.describe(text(), activity.getText());
            }
        });
        reloadProjects();
        refresh();
    }

    private void primaryAction() {
        switch (clock.status()) {
            case OFF -> clock.clockIn(text(), activity.getText());
            case PAUSED -> clock.resume();
            case RUNNING -> clock.pause();
        }
    }

    private void run(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            onError.accept(e);
        }
        refresh();
    }

    private String text() {
        return Objects.toString(project.getSelectedItem(), "");
    }

    void reloadProjects() {
        offered = sheet.projects();
        fill(text());
    }

    private void fill(String current) {
        syncing = true;
        try {
            var choices = new ArrayList<String>();
            choices.add("");
            choices.addAll(offered);
            if (!current.isEmpty() && !choices.contains(current)) {
                choices.add(current);
            }
            project.removeAllItems();
            choices.forEach(project::addItem);
            project.setSelectedItem(current);
        } finally {
            syncing = false;
        }
    }

    void refresh() {
        var status = clock.status();
        var state = clock.state().orElse(null);
        var target = sheet.contract().dailyTarget();
        var today = clock.netToday();
        var choices = sheet.projects();
        if (!choices.equals(offered)) {
            offered = choices;
            fill(text());
        }

        display.set(status == TimeClock.Status.OFF ? today : clock.runningNet(), status);
        chip.set(status);
        bar.set(today, sheet.isWorkingDay(sheet.today()) ? target : Duration.ZERO, limit.get());

        var text = new StringBuilder();
        if (state != null) {
            text.append(I18n.t("clock.since", HM.format(state.start()))).append("  ·  ")
                    .append(I18n.t("clock.pauseValue", Durations.format(clock.runningPause()))).append("  ·  ");
        }
        text.append(I18n.t("clock.today", Durations.format(today), Durations.format(sheet.target(sheet.today()))));
        detail.setText(text.toString());

        primary.setEnabled(status != TimeClock.Status.OFF || sheet.isEditable(sheet.today()));
        if (status != shown) {
            shown = status;
            switch (status) {
                case OFF -> {
                    primary.setText(I18n.t("clock.in"));
                    primary.setIcon(new Glyph(Glyph.Kind.PLAY, 14));
                }
                case RUNNING -> {
                    primary.setText(I18n.t("clock.pause"));
                    primary.setIcon(new Glyph(Glyph.Kind.PAUSE, 14));
                }
                case PAUSED -> {
                    primary.setText(I18n.t("clock.resume"));
                    primary.setIcon(new Glyph(Glyph.Kind.PLAY, 14));
                }
            }
            stop.setVisible(status != TimeClock.Status.OFF);
            if (state != null) {
                fill(state.project());
                if (!activity.isFocusOwner()) {
                    activity.setText(state.activity());
                }
            } else {
                reloadProjects();
            }
            revalidate();
        }
    }

    private static final class StatusChip extends JComponent {
        private TimeClock.Status status = TimeClock.Status.OFF;
        private final javax.swing.Timer pulse = new javax.swing.Timer(40, e -> repaint());

        StatusChip() {
            setOpaque(false);
            setFont(Theme.CAPTION_STRONG);
        }

        void set(TimeClock.Status next) {
            status = next;
            if (next == TimeClock.Status.RUNNING) {
                pulse.start();
            } else {
                pulse.stop();
            }
            revalidate();
            repaint();
        }

        @Override
        public void removeNotify() {
            pulse.stop();
            super.removeNotify();
        }

        private String label() {
            return I18n.t("clock.status." + status.name());
        }

        private Color color() {
            return switch (status) {
                case RUNNING -> Theme.POSITIVE;
                case PAUSED -> Theme.WARNING;
                case OFF -> Theme.TEXT_SECONDARY;
            };
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(getFont()).stringWidth(label()) + 34, 24);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                var color = color();
                g.setColor(Theme.mix(color, Color.WHITE, 0.88));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
                float cy = getHeight() / 2f;
                if (status == TimeClock.Status.RUNNING) {
                    double phase = (System.nanoTime() / 1e9) % 1.6 / 1.6;
                    float ring = (float) (4 + phase * 6);
                    g.setColor(Theme.alpha(color, (int) (120 * (1 - phase))));
                    g.fill(new Ellipse2D.Float(14 - ring, cy - ring, ring * 2, ring * 2));
                }
                g.setColor(color);
                g.fill(new Ellipse2D.Float(10, cy - 4, 8, 8));
                g.setFont(getFont());
                var fm = g.getFontMetrics();
                g.drawString(label(), 24, (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
            } finally {
                g.dispose();
            }
        }
    }

    private static final class TimerDisplay extends JComponent {
        private Duration value = Duration.ZERO;
        private TimeClock.Status status = TimeClock.Status.OFF;

        TimerDisplay() {
            setOpaque(false);
        }

        void set(Duration next, TimeClock.Status nextStatus) {
            if (!next.equals(value) || nextStatus != status) {
                value = next;
                status = nextStatus;
                repaint();
            }
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, getFontMetrics(Theme.CLOCK).getHeight() + 2);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                var full = Durations.clock(value);
                int split = full.lastIndexOf(':');
                var main = full.substring(0, split);
                var seconds = full.substring(split);
                g.setFont(Theme.CLOCK);
                var fm = g.getFontMetrics();
                int baseline = fm.getAscent();
                g.setColor(status == TimeClock.Status.PAUSED ? Theme.TEXT_SECONDARY : Theme.TEXT);
                g.drawString(main, 0, baseline);
                g.setFont(Theme.CLOCK.deriveFont(Theme.CLOCK.getSize2D() * 0.6f));
                g.setColor(Theme.TEXT_DISABLED);
                g.drawString(seconds, fm.stringWidth(main) + 2, baseline);
            } finally {
                g.dispose();
            }
        }
    }

    private static final class DayBar extends JComponent {
        private Duration worked = Duration.ZERO;
        private Duration target = Duration.ZERO;
        private Duration limit = Duration.ofHours(10);
        private double shown;
        private Animator.Animation animation;

        DayBar() {
            setOpaque(false);
        }

        void set(Duration nextWorked, Duration nextTarget, Duration nextLimit) {
            worked = nextWorked;
            target = nextTarget;
            limit = nextLimit;
            double ratio = Math.min(1, (double) worked.toSeconds() / Math.max(1, limit.toSeconds()));
            if (Math.abs(ratio - shown) < 0.002) {
                return;
            }
            if (animation != null) {
                animation.cancel();
            }
            double from = shown;
            animation = Animator.run(400, Animator.DECELERATE, t -> {
                shown = from + (ratio - from) * t;
                repaint();
            }, null);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, 16);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                float w = getWidth();
                float y = 6;
                g.setColor(Theme.STROKE);
                g.fill(new RoundRectangle2D.Float(0, y, w, 6, 6, 6));
                boolean over = !target.isZero() && worked.compareTo(target) > 0;
                g.setColor(worked.compareTo(limit) >= 0 ? Theme.NEGATIVE : over ? Theme.WARNING : Theme.ACCENT);
                g.fill(new RoundRectangle2D.Float(0, y, (float) (w * shown), 6, 6, 6));
                if (!target.isZero()) {
                    float x = (float) (w * Math.min(1, (double) target.toSeconds() / Math.max(1, limit.toSeconds())));
                    g.setColor(Theme.TEXT_SECONDARY);
                    g.fill(new RoundRectangle2D.Float(x - 1, y - 3, 2, 12, 2, 2));
                }
            } finally {
                g.dispose();
            }
        }
    }
}
