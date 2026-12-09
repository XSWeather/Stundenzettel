package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;

abstract class FluentDialog extends JDialog {

    private static final int ARC = 16;
    private static final GraphicsDevice SCREEN = GraphicsEnvironment.isHeadless()
            ? null : GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
    private static final boolean SHAPED = SCREEN != null
            && SCREEN.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT);
    private static final boolean FADING = SCREEN != null
            && SCREEN.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.TRANSLUCENT);

    private final Scrim scrim = new Scrim();
    private final JLabel title = new JLabel();
    private final JPanel frame = new JPanel(new BorderLayout()) {
        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                var shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, ARC, ARC);
                g.setColor(Theme.SURFACE);
                g.fill(shape);
                g.setColor(Theme.STROKE_STRONG);
                g.draw(shape);
            } finally {
                g.dispose();
            }
        }
    };
    private Scrim ownerScrim;

    protected FluentDialog(Component parent, String heading) {
        super(windowOf(parent), heading, ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setOpaque(false);
        setContentPane(frame);
        setGlassPane(scrim);
        if (getOwner() instanceof RootPaneContainer container && container.getGlassPane() instanceof Scrim s) {
            ownerScrim = s;
        }

        title.setText(heading);
        title.setFont(Theme.SUBTITLE);
        title.setForeground(Theme.TEXT);
        var header = Theme.panel(new BorderLayout());
        header.setBorder(new EmptyBorder(20, 24, 6, 16));
        header.add(title, BorderLayout.CENTER);
        var close = FluentButton.icon(new Glyph(Glyph.Kind.ERROR, 14, Theme.TEXT_SECONDARY), I18n.t("common.close"));
        close.addActionListener(e -> dispose());
        close.setFocusable(false);
        header.add(close, BorderLayout.EAST);
        frame.add(header, BorderLayout.NORTH);
        enableDragging(header);

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        if (SHAPED) {
            addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    setShape(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), ARC, ARC));
                }
            });
        } else {
            frame.setBorder(BorderFactory.createLineBorder(Theme.STROKE_STRONG));
        }
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                if (FADING) {
                    Animator.run(170, Animator.DECELERATE, t -> setOpacity((float) Math.max(0.01, t)), null);
                }
            }
        });
    }

    protected final void layout(JComponent body, JComponent footer) {
        body.setBorder(BorderFactory.createCompoundBorder(body.getBorder(), new EmptyBorder(8, 24, 16, 24)));
        frame.add(body, BorderLayout.CENTER);
        if (footer != null) {
            var bar = new JPanel(new BorderLayout()) {
                @Override
                protected void paintComponent(Graphics graphics) {
                    var g = Theme.smooth(graphics);
                    try {
                        g.setColor(Theme.SURFACE_ALT);
                        g.fill(new RoundRectangle2D.Float(1, -ARC, getWidth() - 2f, getHeight() + ARC - 1f, ARC, ARC));
                        g.setColor(Theme.STROKE);
                        g.drawLine(1, 0, getWidth() - 2, 0);
                    } finally {
                        g.dispose();
                    }
                }
            };
            bar.setOpaque(false);
            bar.setBorder(new EmptyBorder(14, 24, 16, 24));
            bar.add(footer, BorderLayout.CENTER);
            frame.add(bar, BorderLayout.SOUTH);
        }
        pack();
        setLocationRelativeTo(getOwner());
    }

    protected void setHeading(String text) {
        title.setText(text);
    }

    protected Scrim scrim() {
        return scrim;
    }

    void showDialog() {
        if (FADING) {
            setOpacity(0.01f);
        }
        if (ownerScrim != null) {
            ownerScrim.dim(true);
        }
        try {
            setVisible(true);
        } finally {
            if (ownerScrim != null) {
                ownerScrim.dim(false);
            }
        }
    }

    private void enableDragging(JComponent handle) {
        var drag = new MouseAdapter() {
            private Point origin;

            @Override
            public void mousePressed(MouseEvent e) {
                origin = e.getPoint();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (origin != null) {
                    var location = getLocation();
                    setLocation(location.x + e.getX() - origin.x, location.y + e.getY() - origin.y);
                }
            }
        };
        handle.addMouseListener(drag);
        handle.addMouseMotionListener(drag);
    }

    static Window windowOf(Component parent) {
        if (parent == null) {
            return null;
        }
        return parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
    }
}
