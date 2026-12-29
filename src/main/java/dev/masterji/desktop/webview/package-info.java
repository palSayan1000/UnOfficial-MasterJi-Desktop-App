/**
 * Hosts Microsoft Edge WebView2 through JNA. {@link dev.masterji.desktop.webview.WebView}
 * owns the controller and forwards events through {@link dev.masterji.desktop.webview.BrowserEvents}.
 * Keep native callbacks alive until COM releases them and restrict page scripts to trusted origins.
 */
package dev.masterji.desktop.webview;
