package dev.yooproject.ui;

import javax.swing.JPanel;
import java.awt.LayoutManager;

abstract class Page extends JPanel {

    Page(LayoutManager layout) {
        super(layout);
        setOpaque(false);
    }

    void tick() {
    }

    void activated() {
    }

    void focusDefault() {
    }

    void dispose() {
    }
}
