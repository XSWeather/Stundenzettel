package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.LeaveDecision;
import dev.yooproject.model.Text;
import dev.yooproject.model.User;
import dev.yooproject.service.LeaveService;
import dev.yooproject.service.Timesheet;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.IntConsumer;

/** Administrators: open vacation requests with approve / reject, and the decisions made so far. */
final class LeavePage extends Page {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final AppContext context;
    private final User admin;
    private final Toaster toaster;
    private final Runnable beforeChange;
    private final IntConsumer onCount;
    private final JLabel subtitle = new JLabel(" ");
    private final JPanel list = new JPanel();
    private final JPanel history = new JPanel();
    private final ProgressRing ring = new ProgressRing(20);
    private boolean loading;

    LeavePage(AppContext context, User admin, Toaster toaster, Runnable beforeChange, IntConsumer onCount) {
        super(new BorderLayout(0, 16));
        this.context = context;
        this.admin = admin;
        this.toaster = toaster;
        this.beforeChange = beforeChange;
        this.onCount = onCount;

        var title = new JLabel(I18n.t("leave.title"));
        title.setFont(Theme.TITLE);
        subtitle.setFont(Theme.BODY);
        subtitle.setForeground(Theme.TEXT_SECONDARY);
        var titles = Theme.panel(new BorderLayout(0, 4));
        titles.add(title, BorderLayout.NORTH);
        titles.add(subtitle, BorderLayout.SOUTH);
        var refresh = new FluentButton(I18n.t("common.refresh"), FluentButton.Kind.SUBTLE);
        refresh.addActionListener(e -> reload());
        var right = Box.createHorizontalBox();
        right.add(ring);
        right.add(Box.createHorizontalStrut(8));
        right.add(refresh);
        var header = Theme.panel(new BorderLayout());
        header.add(titles, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        history.setOpaque(false);
        history.setLayout(new BoxLayout(history, BoxLayout.Y_AXIS));
        var content = Theme.panel(null);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        list.setAlignmentX(LEFT_ALIGNMENT);
        history.setAlignmentX(LEFT_ALIGNMENT);
        content.add(list);
        content.add(Box.createVerticalStrut(24));
        var historyTitle = new JLabel(I18n.t("leave.history"));
        historyTitle.setFont(Theme.SUBTITLE);
        content.add(left(historyTitle));
        content.add(Box.createVerticalStrut(8));
        content.add(history);
        var holder = Theme.panel(new BorderLayout());
        holder.add(content, BorderLayout.NORTH);
        var scroll = new JScrollPane(holder);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);
    }

    @Override
    void activated() {
        reload();
    }

    private record Data(List<LeaveService.Request> pending, List<LeaveDecision> decisions) {
    }

    void reload() {
        if (loading) {
            return;
        }
        loading = true;
        ring.spin(true);
        new SwingWorker<Data, Void>() {
            @Override
            protected Data doInBackground() throws Exception {
                return new Data(context.leave().pending(), context.leave().history());
            }

            @Override
            protected void done() {
                loading = false;
                ring.spin(false);
                try {
                    render(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    toaster.show(Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e.getCause()));
                }
            }
        }.execute();
    }

    private void render(Data data) {
        onCount.accept(data.pending().size());
        subtitle.setText(data.pending().isEmpty() ? I18n.t("leave.none") : I18n.t("leave.open", data.pending().size()));
        list.removeAll();
        for (var request : data.pending()) {
            list.add(left(card(request)));
            list.add(Box.createVerticalStrut(10));
        }
        if (data.pending().isEmpty()) {
            var empty = new JLabel(I18n.t("leave.emptyHint"), new Glyph(Glyph.Kind.CHECK, 16, Theme.POSITIVE), JLabel.LEADING);
            empty.setFont(Theme.BODY);
            empty.setForeground(Theme.TEXT_SECONDARY);
            empty.setIconTextGap(10);
            list.add(left(empty));
        }
        history.removeAll();
        var names = new java.util.HashMap<String, String>();
        context.auth().users().forEach(u -> names.put(u.id(), u.displayName()));
        data.decisions().stream().limit(50).forEach(d -> {
            var icon = new Dot(d.approved() ? Theme.POSITIVE : Theme.NEGATIVE, 8);
            var text = I18n.t(d.approved() ? "leave.historyApproved" : "leave.historyRejected",
                    names.getOrDefault(d.userId(), "?"), DATE.format(d.from()), DATE.format(d.to()), d.days(), d.decidedBy(),
                    DATE.format(d.decidedAt().atZone(ZoneId.systemDefault()).toLocalDate()));
            if (!d.comment().isBlank()) {
                text += " — " + d.comment();
            }
            var row = new JLabel(text, icon, JLabel.LEADING);
            row.setFont(Theme.BODY);
            row.setIconTextGap(10);
            row.setBorder(new EmptyBorder(4, 2, 4, 2));
            history.add(left(row));
        });
        if (data.decisions().isEmpty()) {
            var none = new JLabel(I18n.t("leave.historyEmpty"));
            none.setForeground(Theme.TEXT_SECONDARY);
            history.add(left(none));
        }
        revalidate();
        repaint();
    }

    private JComponent card(LeaveService.Request request) {
        var user = request.user();
        var card = new Card(new BorderLayout(16, 0));
        var avatar = new JLabel(Avatar.of(user.initials(), user.id(), 40));
        var name = new JLabel(user.displayName());
        name.setFont(Theme.BODY_STRONG);
        int workDays = request.days().size();
        var range = new JLabel(I18n.t("leave.range", DATE.format(request.from()), DATE.format(request.to()), workDays));
        range.setFont(Theme.BODY);
        var balance = new JLabel(balanceText(request));
        balance.setFont(Theme.CAPTION);
        balance.setForeground(Theme.TEXT_SECONDARY);
        var texts = Theme.panel(null);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        for (Component c : new Component[]{name, Box.createVerticalStrut(2), range, Box.createVerticalStrut(2), balance}) {
            texts.add(c);
        }
        if (!request.note().isBlank()) {
            var note = new JLabel("<html><i>„" + Text.html(request.note()) + "“</i></html>");
            note.setFont(Theme.CAPTION);
            texts.add(Box.createVerticalStrut(4));
            texts.add(note);
        }
        var approve = new FluentButton(I18n.t("leave.approve"), new Glyph(Glyph.Kind.CHECK, 14), FluentButton.Kind.PRIMARY);
        var reject = new FluentButton(I18n.t("leave.reject"), FluentButton.Kind.DANGER);
        boolean own = user.id().equals(admin.id());
        approve.setEnabled(!own);
        reject.setEnabled(!own);
        if (own) {
            approve.setToolTipText(I18n.t("error.leave.own"));
        }
        approve.addActionListener(e -> decide(request, true));
        reject.addActionListener(e -> decide(request, false));
        var buttons = Theme.panel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        buttons.add(reject);
        buttons.add(approve);
        card.add(avatar, BorderLayout.WEST);
        card.add(texts, BorderLayout.CENTER);
        card.add(buttons, BorderLayout.EAST);
        return card;
    }

    /** "12 of 30 days left this year, 4 after approval". */
    private String balanceText(LeaveService.Request request) {
        try {
            var data = context.repository().loadAccount(request.user().id());
            var sheet = new Timesheet(data, "system", true, context.clock());
            int year = request.from().getYear();
            int used = sheet.summarize(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).vacationDays();
            int entitlement = data.contract().vacationDays();
            int after = entitlement - used - request.days().size();
            var text = I18n.t("leave.balance", year, entitlement - used, entitlement, after);
            return after < 0 ? text + "  ·  " + I18n.t("leave.overEntitlement") : text;
        } catch (Exception e) {
            return " ";
        }
    }

    private void decide(LeaveService.Request request, boolean approve) {
        String comment = "";
        if (!approve) {
            var field = new JTextField(28);
            var form = new FormDialog<String>(this, I18n.t("leave.rejectTitle"), I18n.t("leave.reject")) {
                {
                    build(new Form().note(I18n.t("leave.rejectHint", request.user().displayName()))
                            .row(I18n.t("leave.reason"), field));
                }

                @Override
                protected String collect() {
                    return field.getText();
                }
            };
            var result = form.open();
            if (result.isEmpty()) {
                return;
            }
            comment = result.get();
        }
        beforeChange.run();
        var text = comment;
        try {
            if (approve) {
                context.leave().approve(request, admin, text);
                toaster.show(Dialogs.Tone.SUCCESS, I18n.t("leave.approvedTitle"),
                        I18n.t("leave.approvedText", request.user().displayName(), request.days().size()));
            } else {
                context.leave().reject(request, admin, text);
                toaster.show(Dialogs.Tone.INFO, I18n.t("leave.rejectedTitle"),
                        I18n.t("leave.rejectedText", request.user().displayName()));
            }
        } catch (Exception e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        }
        reload();
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }
}
