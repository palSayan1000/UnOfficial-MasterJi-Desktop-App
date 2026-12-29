(() => {
    'use strict';
    if (window !== window.top || !['https://www.masterji.co', 'https://masterji.co'].includes(location.origin)) return;
    if (window.__masterJiLayout) return;
    window.__masterJiLayout = true;

    const style = document.createElement('style');
    style.textContent = `
        html, body { overscroll-behavior: none !important; }
        html[data-mj-page="dashboard"] { overflow-x: clip !important; }
        html[data-mj-page] :where(main, aside, nav, [class*="overflow-y"], [data-radix-scroll-area-viewport]) {
            overscroll-behavior: none !important;
        }
        [data-mj-channel], [data-mj-nav] {
            border-radius: 999px;
            box-shadow: inset 0 0 0 1px color-mix(in srgb, currentColor 13%, transparent);
            transition: box-shadow 140ms ease, background-color 140ms ease;
        }
        :is([data-mj-channel], [data-mj-nav]):is(:hover, :focus-visible, [aria-current="page"], [aria-selected="true"]) {
            box-shadow: inset 0 0 0 1px color-mix(in srgb, #df8338 60%, transparent);
        }
`;
    document.head.appendChild(style);

    const candidates = 'a[href], button, [role="tab"], [role="link"], [role="button"], [class*="cursor-pointer"]';
    const sidebar = 'aside, nav, [role="navigation"], [class*="overflow-y"], [data-radix-scroll-area-viewport]';
    const excluded = '[role="dialog"], [role="log"], [data-message-id], form, footer, [contenteditable]';

    // A missing href is valid for a button. An invalid or external link must
    // never fall back to the button checks, even if it contains a matching icon.
    function localPath(row) {
        const href = row.getAttribute('href');
        if (!href) return null;
        if (href.startsWith('#') || href.startsWith('?')) return '';
        try {
            const url = new URL(href, location.href);
            return url.origin === location.origin ? url.pathname : '';
        } catch {
            return '';
        }
    }

    function sidebarRow(row, town) {
        if (row.closest(excluded) || row.hasAttribute('aria-expanded')) return;
        if (row.querySelector('input, textarea, [contenteditable]')) return;

        const icon = row.querySelector('svg');
        if (!town && (!icon || !row.textContent.trim())) return;
        const path = localPath(row);
        if (path === '' || path === '/') return;
        const menu = row.closest(sidebar);
        if (town) {
            if (/space notifications|notify|goes live/i.test(row.textContent)) return;
            if (!/^\/town-halls\/[^/]+\/[^/]+/.test(path || '') && !(menu && icon)) return;
        } else if (!path && !(menu && row.matches('button, [role="link"], [role="button"], [class*="cursor-pointer"]'))) {
            return;
        }

        const box = row.getBoundingClientRect();
        if (box.left < 0 || box.right > (town ? 420 : 325) || box.width < 125 || box.width > 350
                || box.height < 25 || box.height > 49) return;
        return {row, menu, path, box};
    }

    function currentRows(town, dashboard) {
        if (/^\/(?:login|sign-in|signin|auth|logout)(?:\/|$)/i.test(location.pathname)) return [];
        const rows = [];
        for (const node of document.querySelectorAll(candidates)) {
            const candidate = sidebarRow(node, town);
            if (candidate) rows.push(candidate);
        }
        if (town) return rows;

        // Identify the shared navigation by its Dashboard destination. This also
        // works on a direct visit to a new section without a list of page URLs.
        // A separate brand link can point to the same destination above the menu.
        const isHome = path => /^\/dashboard\/?$/.test(path);
        const home = rows.find(({row, path}) => (!path || isHome(path))
            && /^dashboard$/i.test(row.textContent.trim())) || rows.find(({path}) => isHome(path));
        if (!home) return dashboard ? rows : [];

        // Some versions use a plain div as the sidebar. In that case only keep
        // rows aligned with the Dashboard link, excluding content and filters.
        if (home.menu) return rows.filter(({row}) => home.menu.contains(row));
        return rows.filter(({box}) => Math.abs(box.left - home.box.left) <= 8
            && Math.abs(box.right - home.box.right) <= 8);
    }

    function update() {
        const html = document.documentElement;
        const town = /^\/town-halls(?:\/|$)/.test(location.pathname);
        const dashboard = /^\/dashboard(?:\/|$)/.test(location.pathname);
        const attribute = town ? 'data-mj-channel' : 'data-mj-nav';
        const rows = currentRows(town, dashboard);

        // The dashboard's overflow fix stays local to that page. Other sections
        // can have horizontal carousels or wide tables next to the same sidebar.
        if (town || dashboard) html.setAttribute('data-mj-page', town ? 'town' : 'dashboard');
        else html.removeAttribute('data-mj-page');

        const active = new Set();
        for (const {row} of rows) {
            if (active.has(row.parentElement?.closest('[' + attribute + ']'))) continue;
            active.add(row);
            if (!row.hasAttribute(attribute)) row.setAttribute(attribute, '');
        }
        for (const row of document.querySelectorAll('[data-mj-channel], [data-mj-nav]')) {
            if (!town || !active.has(row)) row.removeAttribute('data-mj-channel');
            if (town || !active.has(row)) row.removeAttribute('data-mj-nav');
        }
    }

    let pending = false;
    function schedule() {
        if (pending) return;
        pending = true;
        requestAnimationFrame(() => { pending = false; update(); });
    }

    new MutationObserver(schedule).observe(document.body, {
        childList: true, subtree: true, attributes: true,
        attributeFilter: ['href', 'aria-expanded', 'aria-current', 'hidden', 'aria-hidden']
    });
    window.navigation?.addEventListener('currententrychange', schedule);
    // A collapsed sidebar can change width without a DOM change or window resize.
    window.addEventListener('transitionend', event => {
        if (['width', 'max-width', 'flex-basis'].includes(event.propertyName)) schedule();
    });
    window.addEventListener('resize', schedule);
    window.addEventListener('popstate', schedule);
    window.addEventListener('pageshow', schedule);
    update();
})();
