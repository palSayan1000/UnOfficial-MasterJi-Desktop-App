/**
 * Coordinates navigation, startup and failure recovery on the UI thread.
 * {@link dev.masterji.desktop.session.DesktopSession.View} is the boundary between session decisions
 * and native effects. Test doubles implement the same interface without starting WebView2.
 */
package dev.masterji.desktop.session;
