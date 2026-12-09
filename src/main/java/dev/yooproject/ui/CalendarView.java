package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Contract;
import dev.yooproject.model.DayType;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.Durations;
import dev.yooproject.model.WorkDay;
import dev.yooproject.service.Timesheet;
import dev.yooproject.service.WorkTimeRules;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Stroke;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.List;
import java.util.TreeSet;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class CalendarView extends JComponent {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int HEADER = 30;
    private static final int WEEK_COLUMN = 34;
    private static final int SUM_COLUMN = 74;
    private static final int ROWS = 6;
    private static final float GAP = 6f;
    private static final float ARC = 12f;
    private static final float PADDING = 10f;
    private static final Stroke HAIRLINE = new BasicStroke(1f);
    private static final Stroke FOCUS = new BasicStroke(2f);
    private static final Stroke BAR = new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final AlphaComposite FADED = AlphaComposite.SrcOver.derive(0.38f);

    private final Timesheet sheet;
    private final Supplier<Duration> limit;
    private float reveal = 1f;
    private int revealDirection;
    private Animator.Animation revealAnimation;
    private final LocalDate[] cells = new LocalDate[ROWS * 7];
    private YearMonth month;
    private final TreeSet<LocalDate> selected = new TreeSet<>();
    private LocalDate anchor;
    private LocalDate lead;
    private LocalDate hover;
    private Consumer<LocalDate> onSelect = date -> { };
    private Consumer<LocalDate> onActivate = date -> { };
    private Function<List<LocalDate>, JPopupMenu> popup = dates -> null;

    public CalendarView(Timesheet sheet, Supplier<Duration> limit) {
        this.sheet = sheet;
        this.limit = limit;
        this.anchor = sheet.today();
        this.lead = anchor;
        this.selected.add(anchor);
        setFocusable(true);
        setOpaque(false);
        setPreferredSize(new Dimension(840, 600));
        setMinimumSize(new Dimension(620, 420));
        ToolTipManager.sharedInstance().registerComponent(this);
        showMonth(YearMonth.from(lead));
        installMouse();
        installKeys();
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaintCell(lead);
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaintCell(lead);
            }
        });
    }

    public void onSelect(Consumer<LocalDate> listener) {
        onSelect = Objects.requireNonNull(listener);
    }

    public void onActivate(Consumer<LocalDate> listener) {
        onActivate = Objects.requireNonNull(listener);
    }

    public void popupMenu(Function<List<LocalDate>, JPopupMenu> factory) {
        popup = Objects.requireNonNull(factory);
    }

    public void bind(KeyStroke key, Runnable action) {
        var name = key.toString();
        getInputMap(WHEN_FOCUSED).put(key, name);
        getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    public LocalDate lead() {
        return lead;
    }

    public YearMonth month() {
        return month;
    }

    public List<LocalDate> selection() {
        return List.copyOf(selected);
    }

    public void select(LocalDate date, boolean extend) {
        if (!extend) {
            anchor = date;
        }
        lead = date;
        selected.clear();
        var from = anchor.isBefore(lead) ? anchor : lead;
        var to = anchor.isBefore(lead) ? lead : anchor;
        from.datesUntil(to.plusDays(1)).forEach(selected::add);
        reveal(date);
    }

    public void toggle(LocalDate date) {
        if (selected.contains(date) && selected.size() > 1) {
            selected.remove(date);
        } else {
            selected.add(date);
        }
        anchor = date;
        lead = date;
        reveal(date);
    }

    private void reveal(LocalDate date) {
        var target = YearMonth.from(date);
        if (!target.equals(month)) {
            int direction = target.isAfter(month) ? 1 : -1;
            showMonth(target);
            animateReveal(direction);
        }
        repaint();
        onSelect.accept(date);
    }

    private void showMonth(YearMonth next) {
        month = next;
        var first = next.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (int i = 0; i < cells.length; i++) {
            cells[i] = first.plusDays(i);
        }
    }

    private void animateReveal(int direction) {
        if (!isShowing()) {
            return;
        }
        if (revealAnimation != null) {
            revealAnimation.cancel();
        }
        revealDirection = direction;
        revealAnimation = Animator.run(260, Animator.DECELERATE, t -> {
            reveal = (float) t;
            repaint();
        }, () -> reveal = 1f);
    }

    private boolean isSelected(LocalDate date) {
        return selected.contains(date);
    }

    private float cellWidth() {
        return (getWidth() - WEEK_COLUMN - SUM_COLUMN) / 7f;
    }

    private float cellHeight() {
        return (getHeight() - HEADER) / (float) ROWS;
    }

    private int indexAt(Point point) {
        int col = (int) Math.floor((point.x - WEEK_COLUMN) / cellWidth());
        int row = (int) Math.floor((point.y - HEADER) / cellHeight());
        return col < 0 || col > 6 || row < 0 || row >= ROWS ? -1 : row * 7 + col;
    }

    private int indexOf(LocalDate date) {
        long index = ChronoUnit.DAYS.between(cells[0], date);
        return index >= 0 && index < cells.length ? (int) index : -1;
    }

    private Rectangle bounds(int index) {
        float cw = cellWidth();
        float ch = cellHeight();
        int x = (int) (WEEK_COLUMN + (index % 7) * cw);
        int y = (int) (HEADER + (index / 7) * ch);
        return new Rectangle(x - 1, y - 1, (int) Math.ceil(cw) + 2, (int) Math.ceil(ch) + 2);
    }

    private void repaintCell(LocalDate date) {
        if (date == null) {
            return;
        }
        int index = indexOf(date);
        if (index >= 0) {
            repaint(bounds(index));
        }
    }

    private void setHover(LocalDate date) {
        if (Objects.equals(date, hover)) {
            return;
        }
        repaintCell(hover);
        hover = date;
        repaintCell(hover);
    }

    private void installMouse() {
        var mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int index = indexAt(e.getPoint());
                setHover(index < 0 ? null : cells[index]);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                setHover(null);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                int index = indexAt(e.getPoint());
                if (index < 0) {
                    return;
                }
                var date = cells[index];
                if (SwingUtilities.isLeftMouseButton(e)) {
                    boolean repeated = date.equals(lead);
                    if ((e.isControlDown() || e.isMetaDown()) && !e.isShiftDown()) {
                        toggle(date);
                    } else {
                        select(date, e.isShiftDown());
                        if (e.getClickCount() == 2 && repeated && !e.isShiftDown()) {
                            onActivate.accept(date);
                        }
                    }
                } else if (!isSelected(date)) {
                    select(date, false);
                }
                showPopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                showPopup(e);
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    private void showPopup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        var menu = popup.apply(selection());
        if (menu != null) {
            menu.show(this, e.getX(), e.getY());
        }
    }

    private void showPopupAtLead() {
        int index = indexOf(lead);
        var menu = popup.apply(selection());
        if (menu != null && index >= 0) {
            var cell = bounds(index);
            menu.show(this, cell.x + cell.width / 2, cell.y + cell.height / 2);
        }
    }

    private void installKeys() {
        bind("LEFT", () -> select(lead.minusDays(1), false));
        bind("RIGHT", () -> select(lead.plusDays(1), false));
        bind("UP", () -> select(lead.minusWeeks(1), false));
        bind("DOWN", () -> select(lead.plusWeeks(1), false));
        bind("shift LEFT", () -> select(lead.minusDays(1), true));
        bind("shift RIGHT", () -> select(lead.plusDays(1), true));
        bind("shift UP", () -> select(lead.minusWeeks(1), true));
        bind("shift DOWN", () -> select(lead.plusWeeks(1), true));
        bind("PAGE_UP", () -> select(lead.minusMonths(1), false));
        bind("PAGE_DOWN", () -> select(lead.plusMonths(1), false));
        bind("HOME", () -> select(sheet.today(), false));
        bind("ENTER", () -> onActivate.accept(lead));
        bind("CONTEXT_MENU", this::showPopupAtLead);
        bind("shift F10", this::showPopupAtLead);
    }

    private void bind(String key, Runnable action) {
        bind(KeyStroke.getKeyStroke(key), action);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            float cw = cellWidth();
            float ch = cellHeight();
            var today = sheet.today();
            var contract = sheet.contract();
            paintHeader(g, cw, contract);
            if (reveal < 1f) {
                g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0.05f, reveal)));
                g.translate((1 - reveal) * 24 * revealDirection, 0);
            }
            for (int row = 0; row < ROWS; row++) {
                long worked = 0;
                long target = 0;
                for (int col = 0; col < 7; col++) {
                    var date = cells[row * 7 + col];
                    var day = sheet.day(date);
                    var dayTarget = sheet.target(date);
                    worked += day.worked().toSeconds();
                    if (!date.isAfter(today)) {
                        target += dayTarget.toSeconds();
                    }
                    paintCell(g, WEEK_COLUMN + col * cw, HEADER + row * ch, cw, ch, date, day, dayTarget, today, contract);
                }
                paintWeek(g, row, ch, worked, target, !cells[row * 7].isAfter(today));
            }
        } finally {
            g.dispose();
        }
    }

    private void paintHeader(Graphics2D g, float cw, Contract contract) {
        g.setFont(Theme.CAPTION_STRONG);
        var fm = g.getFontMetrics();
        int baseline = (HEADER - fm.getHeight()) / 2 + fm.getAscent() - 2;
        g.setColor(Theme.TEXT_SECONDARY);
        drawCentered(g, I18n.t("calendar.week"), 0, WEEK_COLUMN, baseline);
        for (int i = 0; i < 7; i++) {
            var day = DayOfWeek.of(i + 1);
            g.setColor(contract.workDays().contains(day) ? Theme.TEXT_SECONDARY : Theme.TEXT_DISABLED);
            drawCentered(g, I18n.weekdayShort(day), WEEK_COLUMN + i * cw, cw, baseline);
        }
        g.setColor(Theme.TEXT_SECONDARY);
        var label = I18n.t("calendar.weekTotal");
        g.drawString(label, getWidth() - 6 - fm.stringWidth(label), baseline);
    }

    private void paintCell(Graphics2D g, float cellX, float cellY, float cw, float ch, LocalDate date,
                           WorkDay day, Duration target, LocalDate today, Contract contract) {
        float x = cellX + GAP / 2;
        float y = cellY + GAP / 2;
        float w = cw - GAP;
        float h = ch - GAP;
        var clip = g.getClipBounds();
        if (clip != null && !clip.intersects(x - 2, y - 2, w + 4, h + 4)) {
            return;
        }

        var holiday = sheet.holidays().nameOf(date).orElse(null);
        boolean selected = isSelected(date);
        boolean free = holiday != null || !contract.workDays().contains(date.getDayOfWeek());
        boolean inMonth = date.getMonthValue() == month.getMonthValue() && date.getYear() == month.getYear();
        var shape = new RoundRectangle2D.Float(x, y, w, h, ARC, ARC);

        g.setColor(selected ? Theme.ACCENT_SOFT
                : date.equals(hover) ? Theme.HOVER
                : holiday != null ? Theme.HOLIDAY
                : free ? Theme.SURFACE_ALT
                : Theme.SURFACE);
        g.fill(shape);
        g.setColor(selected ? Theme.ACCENT : Theme.STROKE);
        g.setStroke(selected && date.equals(lead) && isFocusOwner() ? FOCUS : HAIRLINE);
        g.draw(shape);

        var composite = g.getComposite();
        if (!inMonth) {
            g.setComposite(FADED);
        }
        paintDayNumber(g, x, y, date, date.equals(today), free);
        paintIndicators(g, x, y, w, day);
        paintText(g, x, y, w, h, holiday, day);
        paintFooter(g, x, y, w, h, day, target);
        g.setComposite(composite);
    }

    private void paintDayNumber(Graphics2D g, float x, float y, LocalDate date, boolean today, boolean free) {
        g.setFont(Theme.BODY_STRONG);
        var fm = g.getFontMetrics();
        var text = Integer.toString(date.getDayOfMonth());
        float cx = x + 20;
        float cy = y + 19;
        if (today) {
            g.setColor(Theme.ACCENT);
            g.fill(new Ellipse2D.Float(cx - 13, cy - 13, 26, 26));
            g.setColor(Color.WHITE);
        } else {
            g.setColor(free ? Theme.TEXT_SECONDARY : Theme.TEXT);
        }
        g.drawString(text, cx - fm.stringWidth(text) / 2f, cy - fm.getHeight() / 2f + fm.getAscent());
    }

    private void paintIndicators(Graphics2D g, float x, float y, float w, WorkDay day) {
        float right = x + w - PADDING;
        if (!WorkTimeRules.check(day, limit.get()).isEmpty()) {
            var triangle = new Path2D.Float();
            triangle.moveTo(right - 5, y + 12);
            triangle.lineTo(right, y + 21);
            triangle.lineTo(right - 10, y + 21);
            triangle.closePath();
            g.setColor(Theme.WARNING);
            g.fill(triangle);
            right -= 16;
        }
        if (!day.note().isEmpty()) {
            g.setColor(Theme.TEXT_DISABLED);
            g.fill(new Ellipse2D.Float(right - 7, y + 14, 7, 7));
        }
    }

    private void paintText(Graphics2D g, float x, float y, float w, float h, String holiday, WorkDay day) {
        g.setFont(Theme.CAPTION);
        var fm = g.getFontMetrics();
        float top = y + 38;
        float bottom = y + h - 30;
        float lineHeight = fm.getHeight();
        float width = w - 2 * PADDING;

        if (holiday != null && top + lineHeight <= bottom + 4) {
            g.setColor(Theme.HOLIDAY_TEXT);
            g.drawString(Theme.fit(holiday, fm, width), x + PADDING, top + fm.getAscent());
            top += lineHeight;
        }
        var detail = detail(day);
        if (!detail.isEmpty() && top + lineHeight <= bottom + 4) {
            g.setColor(Theme.TEXT_SECONDARY);
            g.drawString(Theme.fit(detail, fm, width), x + PADDING, top + fm.getAscent());
        }
    }

    private static String detail(WorkDay day) {
        if (!day.note().isEmpty()) {
            return day.note().replace('\n', ' ');
        }
        return day.entries().stream()
                .map(entry -> entry.project().isEmpty() ? entry.activity() : entry.project())
                .filter(text -> !text.isEmpty())
                .distinct()
                .collect(Collectors.joining(", "));
    }

    private void paintFooter(Graphics2D g, float x, float y, float w, float h, WorkDay day, Duration target) {
        float baseline = y + h - 15;
        var worked = day.worked();
        var typeColor = Theme.color(day.type());
        float hoursLeft = x + w - PADDING;

        if (!worked.isZero()) {
            g.setFont(Theme.BODY_STRONG);
            var fm = g.getFontMetrics();
            var hours = Durations.format(worked);
            hoursLeft -= fm.stringWidth(hours);
            g.setColor(Theme.TEXT);
            g.drawString(hours, hoursLeft, baseline);

            float barY = y + h - 6;
            float left = x + PADDING;
            float right = x + w - PADDING;
            double ratio = target.isZero() ? 1 : Math.min(1, (double) worked.toSeconds() / target.toSeconds());
            g.setStroke(BAR);
            g.setColor(Theme.STROKE);
            g.draw(new Line2D.Float(left, barY, right, barY));
            g.setColor(typeColor);
            g.draw(new Line2D.Float(left, barY, (float) (left + (right - left) * ratio), barY));
        }

        if (day.type() == DayType.WORK) {
            return;
        }
        g.setFont(Theme.CAPTION_STRONG);
        var fm = g.getFontMetrics();
        float room = hoursLeft - (x + PADDING) - (worked.isZero() ? 0 : 8);
        var label = Theme.fit(I18n.label(day.type()), fm, room - 14);
        if (label.length() < 3) {
            g.setColor(typeColor);
            g.fill(new Ellipse2D.Float(x + PADDING, baseline - 8, 8, 8));
            return;
        }
        float pillHeight = fm.getHeight() + 2;
        var pill = new RoundRectangle2D.Float(x + PADDING - 2, baseline - fm.getAscent() - 2,
                fm.stringWidth(label) + 14, pillHeight, pillHeight, pillHeight);
        g.setColor(Theme.alpha(typeColor, 30));
        g.fill(pill);
        g.setColor(typeColor);
        g.drawString(label, x + PADDING + 5, baseline - 1);
    }

    private void paintWeek(Graphics2D g, int row, float ch, long worked, long target, boolean started) {
        float top = HEADER + row * ch;
        float middle = top + ch / 2;
        var first = cells[row * 7];

        g.setFont(Theme.CAPTION);
        var fm = g.getFontMetrics();
        g.setColor(Theme.TEXT_SECONDARY);
        drawCentered(g, Integer.toString(first.get(WeekFields.ISO.weekOfWeekBasedYear())), 0, WEEK_COLUMN,
                middle - fm.getHeight() / 2f + fm.getAscent());

        if (worked == 0 && !started) {
            return;
        }
        int right = getWidth() - 6;
        g.setFont(Theme.BODY_STRONG);
        var strong = g.getFontMetrics();
        var total = Durations.format(Duration.ofSeconds(worked));
        g.setColor(Theme.TEXT);
        g.drawString(total, right - strong.stringWidth(total), middle - 2);

        if (started) {
            var balance = Duration.ofSeconds(worked - target);
            var text = Durations.signed(balance);
            g.setFont(Theme.CAPTION);
            g.setColor(balance.isNegative() ? Theme.NEGATIVE : balance.isZero() ? Theme.TEXT_SECONDARY : Theme.POSITIVE);
            g.drawString(text, right - fm.stringWidth(text), middle + fm.getAscent() + 1);
        }
    }

    private static void drawCentered(Graphics2D g, String text, float x, float width, float baseline) {
        g.drawString(text, x + (width - g.getFontMetrics().stringWidth(text)) / 2f, baseline);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int index = indexAt(e.getPoint());
        if (index < 0) {
            return null;
        }
        var date = cells[index];
        var day = sheet.day(date);
        var html = new StringBuilder(160).append("<html><b>").append(I18n.longDate(date)).append("</b>");
        sheet.holidays().nameOf(date).ifPresent(name -> html.append("<br>").append(escape(name)));
        if (day.type() != DayType.WORK) {
            html.append("<br>").append(I18n.label(day.type()));
        }
        for (var entry : day.entries()) {
            html.append("<br>").append(TIME.format(entry.start())).append(" – ").append(TIME.format(entry.end()));
            if (!entry.project().isEmpty()) {
                html.append(" &nbsp;").append(escape(entry.project()));
            }
            html.append(" &nbsp;<span style='color:").append(Theme.hex(Theme.TEXT_SECONDARY)).append("'>")
                    .append(entry.source() == EntrySource.CLOCK ? I18n.t("source.CLOCK") : I18n.t("source.MANUAL")).append("</span>");
        }
        if (!day.entries().isEmpty()) {
            html.append("<br>").append(I18n.t("calendar.dayTotal", Durations.format(day.worked())));
        }
        if (!day.note().isEmpty()) {
            var note = day.note().length() > 140 ? day.note().substring(0, 140) + "…" : day.note();
            html.append("<br><i>").append(escape(note)).append("</i>");
        }
        return html.append("</html>").toString();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
    }
}
