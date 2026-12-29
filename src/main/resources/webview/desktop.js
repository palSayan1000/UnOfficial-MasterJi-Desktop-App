(() => {
    'use strict';
    if (window !== window.top || !['https://www.masterji.co', 'https://masterji.co'].includes(location.origin)) return;
    if (window.__masterJiDesktop) return;
    window.__masterJiDesktop = true;

    const all = selector => [...document.querySelectorAll(selector)];
    const clean = text => (text || '').replace(/\s+/g, ' ').trim();
    const label = node => clean(node.getAttribute('aria-label') || node.textContent);
    // A visibility:hidden element still occupies layout space, including during panel transitions.
    const visible = node => node.getClientRects().length > 0
        && (node.checkVisibility?.({visibilityProperty: true, opacityProperty: true}) ?? true);
    const send = type => window.chrome?.webview?.postMessage('mj:' + type);

    // Mark only the ancestors containing the sign-in methods. Removing the markers
    // restores the site's own layout on client-side navigation, including OAuth return.
    const style = document.createElement('style');
    style.textContent = `
        [data-mj-layout="frame"] {
            min-block-size: 0 !important;
            block-size: auto !important;
            padding-block: min(2vh, 14px) !important;
            margin-block: 0 !important;
            row-gap: min(2vh, 14px) !important;
        }
        [data-mj-layout="stage"] {
            min-block-size: 0 !important;
            block-size: auto !important;
            padding-block: clamp(12px, 4vh, 40px) !important;
            margin-block: 0 !important;
            row-gap: clamp(12px, 3vh, 28px) !important;
        }
        [data-mj-layout="stage"] > * {
            margin-block: 0 !important;
        }
        [data-mj-layout="card"] {
            padding-block: clamp(12px, 2.6vh, 24px) !important;
            min-block-size: 0 !important;
            row-gap: clamp(10px, 2vh, 20px) !important;
        }
        [data-mj-layout="card"] > * {
            margin-block: 0 !important;
            padding-block: min(1vh, 8px) !important;
        }
        [data-mj-layout="footer"] {
            padding-block: min(1.5vh, 12px) !important;
            margin-block: 0 !important;
        }
        [data-mj-layout="footer"] img, [data-mj-layout="footer"] svg {
            max-height: clamp(24px, 5vh, 48px) !important;
            width: auto !important;
        }
        html[data-mj-compact] [data-mj-layout] {
            padding-block: 5px !important;
            row-gap: 8px !important;
        }
        html[data-mj-compact] [data-mj-layout="card"] > * { padding-block: 4px !important; }
`;
    document.head.appendChild(style);
    let activeCard = null;
    function resetLayout() {
        all('[data-mj-layout]').forEach(node => node.removeAttribute('data-mj-layout'));
        document.documentElement.removeAttribute('data-mj-compact');
        activeCard = null;
    }

    function fit() {
        if (!activeCard) return;
        document.documentElement.removeAttribute('data-mj-compact');
        if (document.documentElement.scrollHeight > innerHeight + 1) {
            document.documentElement.setAttribute('data-mj-compact', '');
        }
    }

    function loginLayout() {
        const controls = all('button, a, [role="button"]');
        const github = controls.find(node => /^continue with github$/i.test(label(node)) && visible(node));
        const google = controls.find(node => /^continue with google$/i.test(label(node)) && visible(node));
        let card = github?.parentElement;
        while (card && google && !(card.contains(google) && /welcome back/i.test(card.textContent))) {
            card = card.parentElement;
        }
        if (!google || !card || card === document.body || card === document.documentElement) {
            if (activeCard) resetLayout();
            return false;
        }
        if (activeCard === card) return true;
        resetLayout();
        activeCard = card;
        card.setAttribute('data-mj-layout', 'card');
        let stage = card.parentElement;
        for (let node = stage; node && node !== document.body; node = node.parentElement) {
            node.setAttribute('data-mj-layout', node === stage ? 'stage' : 'frame');
        }
        const footer = all('footer, p, span, div').find(node => /^brought to you by$/i.test(clean(node.textContent)));
        if (footer) {
            const block = footer.closest('footer') || footer.parentElement;
            if (block && !block.contains(card)) block.setAttribute('data-mj-layout', 'footer');
        }
        fit();
        return true;
    }

    // Compare only explicit activity indicators. Text from a parent, channel,
    // settings row or message body is never evidence that a room is running.
    const seen = new Map();
    let page;
    let baseline;
    let settleUntil;
    const routeGrace = 3000;
    const forgottenAfter = 10 * 60000;
    const liveStatus = '[data-live="true"], [data-state="live"], [data-status="live"]';
    const announcements = '[role="alert"], [role="status"], [data-sonner-toast]';

    function liveCategory(node, text) {
        const explicit = node.matches(liveStatus);
        // A link in chat, a moderator action or a notification switch is not a status announcement.
        if (!explicit && !node.matches(announcements)) return;
        if (node.disabled || node.hasAttribute('disabled') || node.getAttribute('aria-disabled') === 'true'
                || node.closest('[role="switch"], [aria-checked], [aria-pressed], [role="menuitem"], [aria-disabled="true"]')) return;
        // Consider both labels. A stale aria-label must never override an ended or disabled room.
        const description = clean(text + ' ' + node.textContent);
        const state = [node.getAttribute('data-status'), node.getAttribute('data-state')].join(' ');
        if (node.getAttribute('data-live') === 'false'
                || /\b(?:inactive|scheduled|upcoming|offline|ended|closed|cancelled|disabled)\b/i.test(state)
                || /\b(?:notifications?|notify|goes live|scheduled?|upcoming|offline|ended|closed|cancelled|not live|no longer (?:live|active)|no (?:active |live )?spaces?|start|create|manage|end|stop|settings|recordings?)\b/i.test(description)) return;
        const kind = node.getAttribute('data-kind') || node.getAttribute('data-type');
        if (explicit && (node.getAttribute('data-space-id') || kind === 'space')) return 'space';
        if (explicit && (node.getAttribute('data-class-id') || kind === 'class')) return 'class';
        if (/^(?:(?:voice )?space (?:is )?(?:now )?live|join (?:a |the )?live (?:voice )?space)[.!]?$/i.test(text)) return 'space';
        if (/^(?:(?:class|event|session) (?:is )?(?:now )?live|join (?:a |the )?live (?:class|event|session))[.!]?$/i.test(text)) return 'class';
    }

    function scan() {
        if (loginLayout()) {
            baseline = null;
            return;
        }
        const now = Date.now();
        const samePage = baseline && page === location.pathname;
        // A client-side navigation often changes the URL before its channel data has loaded.
        if (!samePage) settleUntil = now + routeGrace;
        const counts = new Map();
        const events = new Map();
        const candidates = all('[role="alert"], [role="status"], [data-sonner-toast], [data-unread-count], ' +
            '[aria-label*="unread" i], time[datetime], a, button, [role="button"], ' + liveStatus);
        for (const node of candidates) {
            if (!visible(node) || node.getAttribute('aria-hidden') === 'true'
                    || node.closest('[hidden], [inert], [aria-hidden="true"], [contenteditable="true"], [role="log"], [data-message-id]')) continue;
            const text = label(node);
            if (text.length > 350) continue;
            const live = liveCategory(node, text);
            if (live) {
                const id = node.getAttribute('data-space-id') || node.getAttribute('data-class-id')
                    || node.getAttribute('href') || 'active';
                events.set(live + ':' + id, live);
                continue;
            }
            if (node.matches('time[datetime]')) {
                const card = node.closest('article, li, [role="listitem"], [data-slot="card"]') || node.parentElement;
                const due = Date.parse(node.getAttribute('datetime'));
                const left = due - Date.now();
                if (left > 0 && left <= 3600000 && /\b(?:deadline|due|submission)\b/i.test(card?.textContent || '')) {
                    events.set('deadline:' + due, 'deadline');
                }
                continue;
            }

            const notice = /\b(?:notices?|notice board|announcements?)\b/i.test(text);
            const message = /\b(?:unread|mention(?:ed|s)?|repl(?:y|ied|ies)|messages?)\b/i.test(text);
            if (!notice && !message) continue;
            const type = notice ? 'notice' : 'message';
            const badge = node.getAttribute('data-unread-count')
                ?? (/\bunread\b/i.test(text) ? text.match(/\d+/)?.[0] : undefined);
            if (badge != null && /^\d+$/.test(badge)) {
                counts.set(type, Math.max(Number(badge), counts.get(type) || 0));
            } else if (node.matches(announcements) && /\b(?:new|replied|mentioned)\b/i.test(text)) {
                events.set(type + ':' + text, type);
            }
        }

        // Establish a baseline on each route. Switching between channels or
        // cohorts must not replay existing events. Remember disappearing badges.
        const changes = new Set();
        for (const [id, type] of events) {
            const live = type === 'space' || type === 'class';
            if (!seen.has(id) && (type === 'deadline' || (samePage && (!live || now >= settleUntil)))) {
                changes.add(type);
            }
            // A sleeping laptop can miss timer ticks. Start expiry only after observing absence.
            seen.set(id, null);
        }
        for (const [id, absentSince] of seen) {
            if (events.has(id)) continue;
            if (absentSince == null) seen.set(id, now);
            else if (now - absentSince > forgottenAfter) seen.delete(id);
        }
        if (samePage) {
            for (const [type, value] of counts) {
                if (baseline.has(type) && value > baseline.get(type)) changes.add(type);
            }
        }
        for (const type of changes) send(type);
        baseline = counts;
        page = location.pathname;
    }

    let pending = false;
    function schedule() {
        if (pending) return;
        pending = true;
        setTimeout(() => { pending = false; scan(); }, 250);
    }
    new MutationObserver(schedule).observe(document.body, {
        subtree: true, childList: true, characterData: true, attributes: true,
        attributeFilter: ['aria-label', 'data-unread-count', 'data-state', 'data-status', 'data-live', 'datetime',
            'data-space-id', 'data-class-id', 'hidden', 'aria-hidden', 'disabled', 'aria-disabled']
    });
    window.addEventListener('resize', fit);
    window.addEventListener('load', fit);
    window.addEventListener('pageshow', schedule);
    setInterval(schedule, 30000);
    scan();
})();
