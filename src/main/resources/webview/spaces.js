(() => {
    if (window !== window.top || !['https://www.masterji.co', 'https://masterji.co'].includes(location.origin)) return;
    const excluded = '[hidden], [inert], [aria-hidden="true"], [aria-disabled="true"], [role="log"], ' +
        '[data-message-id], [contenteditable], [role="dialog"], form';
    const controls = [...document.querySelectorAll('a[href], button, [role="tab"], [role="link"]')]
        .filter(node => !node.disabled && node.getAttribute('aria-disabled') !== 'true'
            && node.getAttribute('aria-hidden') !== 'true' && !node.closest(excluded)
            && node.getClientRects().length
            && (node.checkVisibility?.({visibilityProperty: true, opacityProperty: true}) ?? true));
    const find = pattern => controls.find(node => {
        const text = (node.getAttribute('aria-label') || node.textContent).replace(/\s+/g, ' ').trim();
        if (!pattern.test(text) || /\b(?:join|start|create|leave|end|manage)\b/i.test(node.textContent)) return false;
        if (!node.href) return true;
        try {
            const url = new URL(node.href, location.href);
            return url.origin === location.origin && !url.username && !url.password;
        } catch {
            return false;
        }
    });
    // Open the site's directory only. Joining a room always requires a separate user action.
    const directory = find(/^(?:voice )?spaces(?: beta)?$/i) || find(/^town halls?(?:\s*beta)?$/i);
    if (directory) directory.click();
    else window.chrome.webview.postMessage('mj:no-spaces');
})();
