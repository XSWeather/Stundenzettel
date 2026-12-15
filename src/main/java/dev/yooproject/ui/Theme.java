package dev.yooproject.ui;

import dev.yooproject.model.DayType;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.BorderUIResource;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.InsetsUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.KeyboardFocusManager;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.IntStream;

public final class Theme {

    private static final Logger LOG = Logger.getLogger(Theme.class.getName());

    public static final Color BACKGROUND = new Color(0xF4F2EC);
    public static final Color SIDEBAR = new Color(0xEDEAE2);
    public static final Color SURFACE = new Color(0xFFFFFF);
    public static final Color SURFACE_ALT = new Color(0xFAF9F5);
    public static final Color STROKE = new Color(0xE5E1D7);
    public static final Color STROKE_STRONG = new Color(0xCFCABD);
    public static final Color TEXT = new Color(0x1F1E1C);
    public static final Color TEXT_SECONDARY = new Color(0x6B6862);
    public static final Color TEXT_DISABLED = new Color(0xA9A59B);
    public static final Color HOVER = new Color(0xF1EEE6);
    public static final Color PRESSED = new Color(0xE7E3D8);
    public static final Color HOLIDAY = new Color(0xFBF1E4);
    public static final Color HOLIDAY_TEXT = new Color(0x9A5A1A);
    public static final Color POSITIVE = new Color(0x2E7D4F);
    public static final Color NEGATIVE = new Color(0xB3402F);
    public static final Color WARNING = new Color(0xA0670F);
    public static final Color SCRIM = new Color(20, 18, 14);

    public static Color ACCENT;
    public static Color ACCENT_HOVER;
    public static Color ACCENT_PRESSED;
    public static Color ACCENT_DISABLED;
    public static Color ACCENT_SOFT;
    public static Color ACCENT_TEXT;

    private static final Map<DayType, Color> TYPE_COLORS = new EnumMap<>(DayType.class);
    private static final Set<String> FAMILY_NAMES = new HashSet<>();
    public static final String FAMILY;
    private static final boolean SEMIBOLD_FAMILY;

    static {
        FAMILY_NAMES.addAll(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        if (windows && FAMILY_NAMES.contains("Segoe UI")) {
            FAMILY = "Segoe UI";
            SEMIBOLD_FAMILY = FAMILY_NAMES.contains("Segoe UI Semibold");
        } else if (registerBundled()) {
            FAMILY = "Inter";
            SEMIBOLD_FAMILY = FAMILY_NAMES.contains("Inter SemiBold");
        } else {
            FAMILY = Font.SANS_SERIF;
            SEMIBOLD_FAMILY = false;
        }
        apply(Accent.CLAY);
    }

    public static final Font BODY = new Font(FAMILY, Font.PLAIN, 13);
    public static final Font BODY_STRONG = strong(13f);
    public static final Font CAPTION = BODY.deriveFont(11.5f);
    public static final Font CAPTION_STRONG = strong(11.5f);
    public static final Font SUBTITLE = strong(16f);
    public static final Font TITLE = strong(22f);
    public static final Font DISPLAY = strong(30f);
    public static final Font VALUE = strong(20f);
    public static final Font CLOCK = strong(38f);

    private static boolean focusTracking;
    private static final Map<?, ?> DESKTOP_HINTS =
            (Map<?, ?>) Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");

    private Theme() {
    }

    public static void apply(Accent accent) {
        var base = accent.color();
        ACCENT = base;
        ACCENT_HOVER = mix(base, Color.BLACK, 0.10);
        ACCENT_PRESSED = mix(base, Color.BLACK, 0.20);
        ACCENT_DISABLED = mix(base, Color.WHITE, 0.55);
        ACCENT_SOFT = mix(base, Color.WHITE, 0.88);
        ACCENT_TEXT = mix(base, Color.BLACK, 0.15);
        TYPE_COLORS.put(DayType.WORK, base);
        TYPE_COLORS.put(DayType.HOME_OFFICE, new Color(0x2C7F86));
        TYPE_COLORS.put(DayType.BUSINESS_TRIP, new Color(0x7A5BA8));
        TYPE_COLORS.put(DayType.VACATION, new Color(0x3C8250));
        TYPE_COLORS.put(DayType.SICK, new Color(0xB3402F));
        TYPE_COLORS.put(DayType.FLEX_DAY, new Color(0xB57A1E));
        TYPE_COLORS.put(DayType.VACATION_PENDING, new Color(0x9A968C));
        if (accent == Accent.FOREST) {
            TYPE_COLORS.put(DayType.VACATION, new Color(0x6F8F2E));
        }
        if (accent == Accent.PLUM) {
            TYPE_COLORS.put(DayType.BUSINESS_TRIP, new Color(0x4B6FA8));
        }
    }

    public static void install() {
        try {
            MetalLookAndFeel.setCurrentTheme(new DefaultMetalTheme());
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (UnsupportedLookAndFeelException e) {
            LOG.warning(() -> "Metal look and feel unavailable: " + e.getMessage());
        }
        var font = new FontUIResource(BODY);
        for (var key : new ArrayList<>(UIManager.getLookAndFeelDefaults().keySet())) {
            if (UIManager.get(key) instanceof FontUIResource) {
                UIManager.put(key, font);
            }
        }
        var text = new ColorUIResource(TEXT);
        var surface = new ColorUIResource(SURFACE);
        var selection = new ColorUIResource(ACCENT_SOFT);
        var field = new BorderUIResource(new FieldBorder());

        UIManager.put("ScrollBarUI", FluentScrollBarUI.class.getName());
        UIManager.put("ComboBoxUI", FluentComboBoxUI.class.getName());
        UIManager.put("SpinnerUI", FluentSpinnerUI.class.getName());
        UIManager.put("CheckBox.icon", new CheckIcon());
        UIManager.put("CheckBox.foreground", text);
        UIManager.put("Panel.background", new ColorUIResource(BACKGROUND));
        UIManager.put("Label.foreground", text);
        UIManager.put("Viewport.background", surface);
        UIManager.put("ScrollPane.background", surface);
        UIManager.put("ScrollPane.border", new BorderUIResource(BorderFactory.createLineBorder(STROKE)));

        for (var prefix : List.of("TextField", "PasswordField", "FormattedTextField", "TextArea")) {
            UIManager.put(prefix + ".background", surface);
            UIManager.put(prefix + ".foreground", text);
            UIManager.put(prefix + ".caretForeground", text);
            UIManager.put(prefix + ".selectionBackground", selection);
            UIManager.put(prefix + ".selectionForeground", text);
            UIManager.put(prefix + ".inactiveForeground", new ColorUIResource(TEXT_DISABLED));
            UIManager.put(prefix + ".inactiveBackground", new ColorUIResource(SURFACE_ALT));
            if (!prefix.equals("TextArea")) {
                UIManager.put(prefix + ".border", field);
            }
        }
        UIManager.put("TextArea.margin", new InsetsUIResource(6, 8, 6, 8));
        UIManager.put("Spinner.border", field);
        UIManager.put("Spinner.background", surface);
        UIManager.put("ComboBox.border", field);
        UIManager.put("ComboBox.background", surface);
        UIManager.put("ComboBox.foreground", text);
        UIManager.put("ComboBox.selectionBackground", selection);
        UIManager.put("ComboBox.selectionForeground", text);
        UIManager.put("ComboBox.disabledBackground", new ColorUIResource(SURFACE_ALT));
        UIManager.put("List.selectionBackground", selection);
        UIManager.put("List.selectionForeground", text);
        UIManager.put("Table.background", surface);
        UIManager.put("Table.foreground", text);
        UIManager.put("Table.selectionBackground", selection);
        UIManager.put("Table.selectionForeground", text);
        UIManager.put("Table.focusCellHighlightBorder", new BorderUIResource(new EmptyBorder(0, 0, 0, 0)));

        var menuBorder = new BorderUIResource(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(STROKE_STRONG), new EmptyBorder(4, 0, 4, 0)));
        UIManager.put("PopupMenu.border", menuBorder);
        UIManager.put("PopupMenu.background", surface);
        UIManager.put("MenuBar.gradient", null);
        UIManager.put("MenuBar.background", new ColorUIResource(BACKGROUND));
        UIManager.put("MenuBar.border", new BorderUIResource(BorderFactory.createMatteBorder(0, 0, 1, 0, STROKE)));
        for (var prefix : List.of("Menu", "MenuItem", "CheckBoxMenuItem", "RadioButtonMenuItem")) {
            UIManager.put(prefix + ".background", prefix.equals("Menu") ? new ColorUIResource(BACKGROUND) : surface);
            UIManager.put(prefix + ".foreground", text);
            UIManager.put(prefix + ".selectionBackground", new ColorUIResource(HOVER));
            UIManager.put(prefix + ".selectionForeground", text);
            UIManager.put(prefix + ".acceleratorForeground", new ColorUIResource(TEXT_SECONDARY));
            UIManager.put(prefix + ".acceleratorSelectionForeground", new ColorUIResource(TEXT_SECONDARY));
            UIManager.put(prefix + ".disabledForeground", new ColorUIResource(TEXT_DISABLED));
            UIManager.put(prefix + ".border", new BorderUIResource(new EmptyBorder(6, 10, 6, 14)));
            UIManager.put(prefix + ".acceleratorFont", new FontUIResource(CAPTION));
        }
        UIManager.put("Separator.foreground", new ColorUIResource(STROKE));
        UIManager.put("Separator.background", surface);
        UIManager.put("PopupMenuSeparator.foreground", new ColorUIResource(STROKE));
        UIManager.put("PopupMenuSeparator.background", surface);
        UIManager.put("ToolTip.background", surface);
        UIManager.put("ToolTip.foreground", text);
        UIManager.put("ToolTip.border", new BorderUIResource(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(STROKE_STRONG), new EmptyBorder(6, 9, 6, 9))));
        UIManager.put("OptionPane.background", surface);
        UIManager.put("Button.background", surface);

        if (focusTracking) {
            return;
        }
        focusTracking = true;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("permanentFocusOwner", e -> {
            if (e.getOldValue() instanceof JComponent old) {
                repaintField(old);
            }
            if (e.getNewValue() instanceof JComponent current) {
                repaintField(current);
            }
        });
    }

    private static void repaintField(Component c) {
        for (var target = c; target != null; target = target.getParent()) {
            if (target instanceof JComponent j && j.getBorder() instanceof FieldBorder) {
                j.repaint();
            }
            if (target instanceof javax.swing.JRootPane) {
                break;
            }
        }
    }

    public static Color color(DayType type) {
        return TYPE_COLORS.get(type);
    }

    public static Color alpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    public static Color mix(Color a, Color b, double t) {
        double k = Math.max(0, Math.min(1, t));
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * k),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * k),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * k),
                (int) Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * k));
    }

    public static String hex(Color color) {
        return String.format("#%06x", color.getRGB() & 0xFFFFFF);
    }

    public static JPanel panel(LayoutManager layout) {
        var panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    public static Graphics2D smooth(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        if (DESKTOP_HINTS != null) {
            g.addRenderingHints(DESKTOP_HINTS);
        } else {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
        return g;
    }

    public static String fit(String text, FontMetrics metrics, float width) {
        if (text.isEmpty() || metrics.stringWidth(text) <= width) {
            return text;
        }
        int ellipsis = metrics.stringWidth("…");
        int low = 0;
        int high = text.length();
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (metrics.stringWidth(text.substring(0, mid)) + ellipsis <= width) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        return low == 0 ? "" : text.substring(0, low).stripTrailing() + "…";
    }

    public static List<Image> appIcons() {
        return IntStream.of(16, 20, 24, 32, 48, 64, 128, 256).mapToObj(Theme::icon).map(Image.class::cast).toList();
    }

    public static BufferedImage icon(int size) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float s = size;
        var brand = Accent.CLAY.color();
        g.setColor(brand);
        g.fill(new RoundRectangle2D.Float(s * 0.04f, s * 0.04f, s * 0.92f, s * 0.92f, s * 0.30f, s * 0.30f));
        g.setColor(new Color(0xFFF8F1));
        g.fill(new RoundRectangle2D.Float(s * 0.18f, s * 0.24f, s * 0.64f, s * 0.58f, s * 0.12f, s * 0.12f));
        g.setColor(mix(brand, Color.BLACK, 0.25));
        g.fill(new RoundRectangle2D.Float(s * 0.18f, s * 0.24f, s * 0.64f, s * 0.14f, s * 0.12f, s * 0.12f));
        g.fill(new java.awt.geom.Rectangle2D.Float(s * 0.18f, s * 0.31f, s * 0.64f, s * 0.07f));
        g.setColor(brand);
        float dot = s * 0.10f;
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 3; col++) {
                if (row == 1 && col == 2) {
                    continue;
                }
                g.fill(new Ellipse2D.Float(s * 0.26f + col * s * 0.17f, s * 0.46f + row * s * 0.17f, dot, dot));
            }
        }
        g.setColor(mix(brand, Color.BLACK, 0.25));
        g.fill(new Ellipse2D.Float(s * 0.60f, s * 0.61f, dot * 1.3f, dot * 1.3f));
        g.dispose();
        return image;
    }

    private static Font strong(float size) {
        if (SEMIBOLD_FAMILY) {
            return new Font(FAMILY + (FAMILY.equals("Inter") ? " SemiBold" : " Semibold"), Font.PLAIN, 12).deriveFont(size);
        }
        return new Font(FAMILY, Font.BOLD, 12).deriveFont(size);
    }

    private static boolean registerBundled() {
        boolean ok = true;
        var environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        for (var file : List.of("/fonts/Inter-Regular.otf", "/fonts/Inter-SemiBold.otf")) {
            try (var in = Theme.class.getResourceAsStream(file)) {
                if (in == null) {
                    ok = false;
                    continue;
                }
                var font = Font.createFont(Font.TRUETYPE_FONT, in);
                environment.registerFont(font);
                FAMILY_NAMES.add(font.getFamily());
            } catch (IOException | FontFormatException e) {
                LOG.warning(() -> "Font " + file + " not loaded: " + e.getMessage());
                ok = false;
            }
        }
        return ok && FAMILY_NAMES.contains("Inter");
    }
}
