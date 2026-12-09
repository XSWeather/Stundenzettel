package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.AbstractAction;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Quick command search (Ctrl+Shift+P): type a few letters of anything the app can do and press Enter.
 */
final class CommandPalette extends FluentDialog {

    record Command(String title, String category, Glyph.Kind glyph, String hint, Runnable action) {
    }

    private final List<Command> commands;
    private final HintField search = new HintField(I18n.t("palette.hint"), 30);
    private final DefaultListModel<Command> model = new DefaultListModel<>();
    private final JList<Command> list = new JList<>(model);
    private final JLabel empty = new JLabel(I18n.t("palette.empty"));
    private Command chosen;

    CommandPalette(Component parent, List<Command> commands) {
        super(parent, I18n.t("palette.title"));
        this.commands = List.copyOf(commands);

        search.setFont(Theme.BODY.deriveFont(15f));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filter();
            }
        });
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Renderer());
        list.setFixedCellHeight(46);
        list.setFocusable(false);
        list.setOpaque(false);
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (index >= 0 && list.getCellBounds(index, index).contains(e.getPoint())) {
                    list.setSelectedIndex(index);
                    run();
                }
            }
        });
        list.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (index >= 0) {
                    list.setSelectedIndex(index);
                }
            }
        });
        bind(KeyEvent.VK_DOWN, () -> step(1));
        bind(KeyEvent.VK_UP, () -> step(-1));
        bind(KeyEvent.VK_PAGE_DOWN, () -> step(6));
        bind(KeyEvent.VK_PAGE_UP, () -> step(-6));
        bind(KeyEvent.VK_ENTER, this::run);

        var scroll = new JScrollPane(list);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setPreferredSize(new Dimension(560, 360));
        scroll.getVerticalScrollBar().setUnitIncrement(23);

        empty.setFont(Theme.BODY);
        empty.setForeground(Theme.TEXT_SECONDARY);
        empty.setHorizontalAlignment(JLabel.CENTER);
        empty.setVisible(false);

        var footer = new JLabel(I18n.t("palette.footer"));
        footer.setFont(Theme.CAPTION);
        footer.setForeground(Theme.TEXT_SECONDARY);

        var body = Theme.panel(new BorderLayout(0, 10));
        body.add(search, BorderLayout.NORTH);
        var center = Theme.panel(new BorderLayout());
        center.add(scroll, BorderLayout.CENTER);
        center.add(empty, BorderLayout.SOUTH);
        body.add(center, BorderLayout.CENTER);
        body.add(footer, BorderLayout.SOUTH);
        layout(body, null);
        filter();
    }

    /** Opens the palette and runs the chosen command after it has closed. */
    void openAndRun() {
        SwingUtilities.invokeLater(search::requestFocusInWindow);
        showDialog();
        if (chosen != null) {
            SwingUtilities.invokeLater(chosen.action());
        }
    }

    private void bind(int key, Runnable action) {
        var name = "palette-" + key;
        search.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key, 0), name);
        search.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    private void step(int delta) {
        if (model.isEmpty()) {
            return;
        }
        int index = Math.floorMod(Math.max(0, list.getSelectedIndex()) + delta, model.size());
        if (Math.abs(delta) > 1) {
            index = Math.max(0, Math.min(model.size() - 1, list.getSelectedIndex() + delta));
        }
        list.setSelectedIndex(index);
        list.ensureIndexIsVisible(index);
    }

    private void run() {
        var command = list.getSelectedValue();
        if (command != null) {
            chosen = command;
            dispose();
        }
    }

    private void filter() {
        var query = fold(search.getText());
        var tokens = query.isBlank() ? new String[0] : query.strip().split("\\s+");
        var scored = new ArrayList<Scored>();
        for (int i = 0; i < commands.size(); i++) {
            var command = commands.get(i);
            var title = fold(command.title());
            var haystack = title + " " + fold(command.category());
            int score = 0;
            boolean all = true;
            for (var token : tokens) {
                int at = haystack.indexOf(token);
                if (at < 0) {
                    all = false;
                    break;
                }
                score += title.startsWith(token) ? 0 : at == 0 || haystack.charAt(at - 1) == ' ' ? 5 : 20;
            }
            if (all) {
                scored.add(new Scored(command, score, i));
            }
        }
        scored.sort(Comparator.comparingInt(Scored::score).thenComparingInt(Scored::order));
        model.clear();
        scored.forEach(s -> model.addElement(s.command()));
        if (!model.isEmpty()) {
            list.setSelectedIndex(0);
            list.ensureIndexIsVisible(0);
        }
        empty.setVisible(model.isEmpty());
    }

    private record Scored(Command command, int score, int order) {
    }

    private static String fold(String text) {
        var lower = text == null ? "" : text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static final class Renderer extends JPanel implements ListCellRenderer<Command> {
        private final JLabel icon = new JLabel();
        private final JLabel title = new JLabel();
        private final JLabel category = new JLabel();
        private final JLabel hint = new JLabel();
        private boolean selected;

        Renderer() {
            super(new BorderLayout(12, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(4, 12, 4, 12));
            title.setFont(Theme.BODY_STRONG);
            category.setFont(Theme.CAPTION);
            category.setForeground(Theme.TEXT_SECONDARY);
            hint.setFont(Theme.CAPTION);
            hint.setForeground(Theme.TEXT_SECONDARY);
            var texts = Theme.panel(new BorderLayout());
            texts.add(title, BorderLayout.CENTER);
            texts.add(category, BorderLayout.SOUTH);
            add(icon, BorderLayout.WEST);
            add(texts, BorderLayout.CENTER);
            add(hint, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Command> list, Command value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            selected = isSelected;
            icon.setIcon(new Glyph(value.glyph(), 16, isSelected ? Theme.ACCENT_TEXT : Theme.TEXT_SECONDARY));
            title.setText(value.title());
            title.setForeground(Theme.TEXT);
            category.setText(value.category());
            hint.setText(value.hint());
            return this;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (selected) {
                var g = Theme.smooth(graphics);
                try {
                    g.setColor(Theme.ACCENT_SOFT);
                    g.fill(new RoundRectangle2D.Float(2, 2, getWidth() - 4f, getHeight() - 4f, 10, 10));
                } finally {
                    g.dispose();
                }
            }
            super.paintComponent(graphics);
        }
    }
}
