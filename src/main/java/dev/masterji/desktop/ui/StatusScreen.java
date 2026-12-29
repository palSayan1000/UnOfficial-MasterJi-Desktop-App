package dev.masterji.desktop.ui;

import dev.masterji.desktop.session.DesktopSession.State;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** A local startup and error screen. This remains usable even if the browser process fails. */
public final class StatusScreen {
    /** Commands offered by both the mouse and keyboard recovery controls. */
    public enum Action {
        /** Retry the failed page or controller inside the app. */
        RETRY,

        /** Open the dashboard using the system browser. */
        BROWSER
    }

    /** Windows interface font for the local screens. */
    private static final String FONT_FAMILY = "Segoe UI";

    /** Brand accent for the logo and primary action. */
    private static final Color ORANGE = new Color(0xdc8035);

    /** High-contrast heading and button color. */
    private static final Color TEXT = new Color(0xf4f4f5);

    /** Secondary color for explanatory text. */
    private static final Color MUTED = new Color(0xb3b3bd);

    /** Retry hit area from the latest paint, in client pixels. */
    private final Rectangle retry = new Rectangle();

    /** Browser fallback hit area at the current display scale. */
    private final Rectangle browser = new Rectangle();

    /** Recovery action activated by Enter or Space. */
    private Action focus = Action.RETRY;

    /** Session state represented by the current frame. */
    private State state = State.STARTING;

    /** Returns the state currently represented by the local screen. */
    public @NotNull State state() {
        return state;
    }

    /** Begins a new screen state with keyboard focus on Retry. */
    public void show(@NotNull State state) {
        this.state = state;
        focus = Action.RETRY;
    }

    /** Whether recovery controls are active. */
    public boolean error() {
        return state.isError();
    }

    /** Returns the action under the client pixel coordinates, or null outside an active button. */
    public @Nullable Action hit(int x, int y) {
        if (!error()) return null;
        if (retry.contains(x, y)) return Action.RETRY;
        if (browser.contains(x, y)) return Action.BROWSER;
        return null;
    }

    /** Returns the action that Enter or Space would activate. */
    public @NotNull Action focus() {
        return focus;
    }

    /** Cycles keyboard focus between Retry and Open in browser. */
    public void toggleFocus() {
        focus = focus == Action.RETRY ? Action.BROWSER : Action.RETRY;
    }

    /** Paints an RGB frame at the current DPI and updates button hit areas for the same scale. */
    public @NotNull BufferedImage render(int width, int height, int dpi) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(new Color(0x111112));
            g.fillRect(0, 0, width, height);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double scale = Math.min(dpi / 96.0, Math.min(width / 465.0, height / 280.0));
            int cx = width / 2;
            int cy = height / 2;
            g.translate(cx, cy);
            g.scale(scale, scale);
            g.setFont(new Font(FONT_FAMILY, Font.BOLD, 35));
            int left = -g.getFontMetrics().stringWidth("MasterJi") / 2;
            int baseline = error() ? -78 : -7;
            g.setColor(TEXT);
            g.drawString("Master", left, baseline);
            g.setColor(ORANGE);
            g.drawString("Ji", left + g.getFontMetrics().stringWidth("Master"), baseline);
            if (!error()) {
                centered(g, state == State.STARTING ? "Starting up…" : "Connecting to MasterJi…", 30, 15, MUTED);
                return image;
            }
            boolean network = state == State.NETWORK_ERROR;
            centered(g, network ? "Couldn’t connect to MasterJi" : "Couldn’t open the desktop view", -21, 21, TEXT);
            centered(g, network ? "Check your connection and try again." : "Check that Microsoft Edge WebView2 is installed.",
                    10, 15, MUTED);
            button(g, Action.RETRY, "Try again", -155, 131);
            button(g, Action.BROWSER, "Open in browser", -10, 165);
            retry.setBounds(bounds(cx, cy, scale, -155, 131));
            browser.setBounds(bounds(cx, cy, scale, -10, 165));
        } finally {
            g.dispose();
        }
        return image;
    }

    /** Transforms a button rectangle from design coordinates to client pixels. */
    private static @NotNull Rectangle bounds(int cx, int cy, double scale, int x, int width) {
        return new Rectangle(cx + (int) (scale * x), cy + (int) (scale * 47),
                (int) (width * scale), (int) (44 * scale));
    }

    /** Draws a recovery button and its keyboard focus ring. */
    private void button(@NotNull Graphics2D g, @NotNull Action action, @NotNull String label, int x, int width) {
        g.setColor(action == Action.RETRY ? ORANGE : new Color(0x2a2a2e));
        g.fillRoundRect(x, 47, width, 44, 44, 44);
        if (focus == action) {
            g.setColor(TEXT);
            g.drawRoundRect(x - 3, 44, width + 6, 50, 50, 50);
        }
        g.setFont(new Font(FONT_FAMILY, Font.BOLD, 14));
        g.setColor(action == Action.RETRY ? new Color(0x191919) : TEXT);
        g.drawString(label, x + (width - g.getFontMetrics().stringWidth(label)) / 2, 74);
    }

    /** Centers a line of text on the supplied baseline using the selected font metrics. */
    private void centered(@NotNull Graphics2D g, @NotNull String text, int baseline, int size, @NotNull Color color) {
        g.setFont(new Font(FONT_FAMILY, Font.PLAIN, size));
        g.setColor(color);
        g.drawString(text, -g.getFontMetrics().stringWidth(text) / 2, baseline);
    }
}
