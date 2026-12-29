const { test } = require('node:test');
const assert = require('node:assert/strict');
const {load, element, fixture} = require('./page-fixture.cjs');

require('./layout-checks.cjs');

const script = load('desktop.js');
const spaces = load('spaces.js');

test('compact layout only applies to the MasterJi login card and resets on SPA sign-in', () => {
    const page = fixture();
    const frame = element('', page.body);
    const stage = element('', frame);
    const card = element('MasterJi Welcome back', stage);
    page.nodes.push(frame, stage, card);
    page.controls.push(element('Continue with Github', card), element('Continue with Google', card));
    page.html.scrollHeight = 810;
    page.run(script);
    assert.equal(card.attributes['data-mj-layout'], 'card');
    assert.equal(stage.attributes['data-mj-layout'], 'stage');
    assert.equal(frame.attributes['data-mj-layout'], 'frame');
    assert.equal(page.html.attributes['data-mj-compact'], '');
    assert.doesNotMatch(page.styles[0].textContent, /overflow\s*:\s*hidden/);
    page.controls.length = 0;
    page.refresh();
    assert.equal(page.html.attributes['data-mj-compact'], undefined);
    assert.ok(page.nodes.every(node => !node.attributes['data-mj-layout']));
});

test('identity provider pages get no injected styles or navigation', () => {
    const page = fixture('https://accounts.google.com');
    page.controls.push(element('Spaces'));
    page.run(script);
    page.run(spaces);
    assert.equal(page.styles.length, 0);
    assert.equal(page.controls[0].clicks, 0);
});

test('unread increases notify once and message contents stay inside the page', () => {
    const page = fixture();
    const count = element('2 unread messages');
    page.activity.push(count);
    page.run(script);
    assert.deepEqual(page.messages, []);
    count.textContent = '3 unread messages';
    page.refresh();
    page.refresh();
    count.textContent = '1 unread message';
    page.refresh();
    page.activity.push(element('New notice: private text', null, {role: 'alert'}));
    page.refresh();
    assert.deepEqual(page.messages, ['mj:message', 'mj:notice']);
});

test('live events and approaching deadlines are detected without alerting for expired ones', () => {
    const page = fixture();
    const deadline = element('Submission deadline');
    const due = ms => element('due', deadline, {datetime: new Date(Date.now() + ms).toISOString()});
    page.activity.push(due(-1000), due(7200000));
    page.run(script);
    assert.deepEqual(page.messages, []);
    page.advance(4000);
    page.activity.push(element('Voice Space live', null, {role: 'status'}), element('Class live', null, {role: 'status'}));
    page.refresh();
    assert.deepEqual(page.messages, ['mj:space', 'mj:class']);
    page.activity.push(due(600000));
    page.refresh();
    assert.deepEqual(page.messages, ['mj:space', 'mj:class', 'mj:deadline']);
});

test('Spaces selects a directory, never a join control or external link', () => {
    const page = fixture();
    const external = Object.assign(element('Spaces'), {href: 'https://example.com'});
    const join = element('Join space');
    page.controls.push(external, join);
    page.run(spaces);
    assert.deepEqual(page.messages, ['mj:no-spaces']);
    const town = element('Town Halls BETA');
    page.controls.push(town);
    page.run(spaces);
    const directory = element('Spaces');
    page.controls.push(directory);
    page.run(spaces);
    assert.deepEqual([external.clicks, join.clicks, town.clicks, directory.clicks], [0, 0, 1, 1]);
});

test('Space notification settings and admin commands are not live rooms', () => {
    const page = fixture();
    page.run(script);
    const explanation = 'Get notified on app when a Space goes live.';
    for (const description of ['Space Notifications: ON', 'Space Notifications: OFF',
            'Start live Space', 'End live Space', 'Manage voice room', 'Live',
            'Space is not live', 'Voice Space live settings', 'Notify me when a class goes live']) {
        page.activity.push(element(description, element(explanation), {role: 'button'}));
        page.activity.push(element(description + ' ' + explanation, null, {role: 'button'}));
        page.refresh();
    }
    page.activity.push(element('Voice Space live'), element('Class live'));
    page.refresh();
    assert.deepEqual(page.messages, []);
});

test('switching channels, cohorts and rerendering badges does not replay live Space notifications', () => {
    const page = fixture();
    page.context.location.pathname = '/town-halls/java/general';
    page.run(script);
    page.advance(4000);
    const room = element('Join', null, {'data-live': 'true', 'data-space-id': '1'});
    page.activity.push(room);
    page.refresh();
    assert.deepEqual(page.messages, ['mj:space']);
    for (const route of ['java/memes', 'sd/announcements', 'java/blogs', 'java/general']) {
        page.context.location.pathname = '/town-halls/' + route;
        page.activity.length = 0;
        page.refresh();
        page.activity.push(room);
        page.refresh();
    }
    assert.deepEqual(page.messages, ['mj:space']);
    page.advance(4000);
    room.setAttribute('data-space-id', '2');
    page.refresh();
    assert.deepEqual(page.messages, ['mj:space', 'mj:space']);
});

test('a pre-existing live indicator is initial state, not a new announcement', () => {
    const page = fixture();
    page.activity.push(element('Join live space', null, {role: 'button'}));
    page.run(script);
    page.refresh();
    page.refresh();
    assert.deepEqual(page.messages, []);
});

test('ordinary channel labels, timestamps and unrelated controls do not generate alerts', () => {
    const page = fixture();
    page.run(script);
    page.activity.push(element('Announcements 2027'), element('Messages 2027'), element('Live class recordings'));
    page.activity.push(element('8:00', element('Published'), {datetime: new Date(Date.now() + 10000).toISOString()}));
    page.refresh();
    assert.deepEqual(page.messages, []);
});

function activeTownHall() {
    const page = fixture();
    page.context.location.pathname = '/town-halls/java/general';
    page.run(script);
    page.advance(4000);
    return page;
}

test('the visible text can veto a misleading accessibility label on admin and student controls', () => {
    for (const text of ['Space Notifications: ON', 'Space has ended', 'No active Spaces',
            'Get notified on app when a Space goes live.', 'Stop Space', 'Schedule a Space']) {
        const page = activeTownHall();
        page.activity.push(element(text, null, {role: 'button', 'aria-label': 'Join live Space',
            'data-live': 'true', 'data-space-id': 'java'}));
        page.refresh();
        assert.deepEqual(page.messages, [], text);
    }
});

test('a join label on its own, including a chat link, cannot announce a live room', () => {
    const page = activeTownHall();
    page.activity.push(element('Join live space', null, {role: 'button'}),
        element('Space is live', null, {role: 'button', href: 'https://example.com'}));
    page.refresh();
    assert.deepEqual(page.messages, []);
});

test('disabled, hidden, ended and contradictory room states stay silent', () => {
    for (const extra of [{'aria-disabled': 'true'}, {disabled: ''}, {'aria-hidden': 'true'},
            {'data-status': 'ended'}, {'data-state': 'scheduled'}, {'data-live': 'false', 'data-state': 'live'}]) {
        const page = activeTownHall();
        page.activity.push(element('Join live space', null, {role: 'button', 'data-live': 'true',
            'data-space-id': '1', ...extra}));
        page.refresh();
        assert.deepEqual(page.messages, [], JSON.stringify(extra));
    }
});

test('late population of a channel after navigation is a baseline even with a new room ID', () => {
    const page = activeTownHall();
    for (const path of ['sd/memes', 'java/blogs', 'sd/announcements']) {
        page.activity.length = 0;
        page.context.location.pathname = '/town-halls/' + path;
        page.refresh();
        page.advance(600);
        page.activity.push(element('Join', null, {'data-live': 'true', 'data-space-id': path}));
        page.refresh();
        page.advance(20000);
        page.refresh();
    }
    assert.deepEqual(page.messages, []);
});

test('a real transition to live alerts once across rerenders, then a different room can alert', () => {
    const page = activeTownHall();
    const room = element('Java', null, {'data-status': 'offline', 'data-space-id': 'session-1'});
    page.activity.push(room);
    page.refresh();
    room.setAttribute('data-status', 'live');
    page.refresh();
    page.advance(700000);
    page.refresh();
    page.activity.length = 0;
    page.refresh();
    page.activity.push(room);
    page.refresh();
    assert.deepEqual(page.messages, ['mj:space']);
    room.setAttribute('data-space-id', 'session-2');
    page.refresh();
    assert.deepEqual(page.messages, ['mj:space', 'mj:space']);
});

test('hidden panels and message content never become announcement sources', () => {
    const page = activeTownHall();
    const inside = element('Voice Space live', null, {role: 'status'});
    inside.closest = selector => selector.includes('[role="log"]') ? page.body : null;
    const hidden = element('New notice', null, {role: 'alert'});
    hidden.getClientRects = () => [];
    const transparent = element('Join', null, {'data-live': 'true', 'data-space-id': 'hidden'});
    transparent.checkVisibility = options => !(options.visibilityProperty && options.opacityProperty);
    page.activity.push(inside, hidden, transparent);
    page.refresh();
    assert.deepEqual(page.messages, []);
});

test('the same deadline is not announced again after a long idle interval', () => {
    const page = activeTownHall();
    const due = new Date(Date.now() + 3500000).toISOString();
    page.activity.push(element('due', element('Submission deadline'), {datetime: due}));
    page.refresh();
    page.advance(1000000);
    page.refresh();
    assert.deepEqual(page.messages, ['mj:deadline']);
});

test('a subframe on the correct host cannot send its own notifications', () => {
    const page = fixture();
    page.context.window.top = {};
    page.run(script);
    assert.equal(page.styles.length, 0);
    assert.deepEqual(page.messages, []);
});

test('Spaces skips hidden and disabled controls, chat links and invalid destinations', () => {
    const page = fixture();
    const hidden = element('Spaces', null, {'aria-hidden': 'true'});
    const disabled = element('Spaces', null, {'aria-disabled': 'true'});
    const message = element('Spaces');
    message.closest = selector => selector.includes('data-message-id') ? page.body : null;
    const invalid = Object.assign(element('Spaces'), {href: 'https://['});
    const town = element('Town Halls');
    page.controls.push(hidden, disabled, message, invalid, town);
    page.run(spaces);
    assert.deepEqual(page.controls.map(control => control.clicks), [0, 0, 0, 0, 1]);
});

test('a stale live label cannot announce a Space that is no longer live', () => {
    const page = activeTownHall();
    page.activity.push(element('This Space is no longer live', null, {
        role: 'status', 'aria-label': 'Space live', 'data-space-id': 'old', 'data-live': 'true'
    }));
    page.refresh();
    assert.deepEqual(page.messages, []);
});

test('a stale directory label cannot turn the menu command into a request to join a Space', () => {
    const page = fixture();
    const join = element('Join Space', null, {'aria-label': 'Spaces'});
    page.controls.push(join);
    page.run(spaces);
    assert.equal(join.clicks, 0);
    assert.deepEqual(page.messages, ['mj:no-spaces']);
});
