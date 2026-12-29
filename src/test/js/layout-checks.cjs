const { test } = require('node:test');
const assert = require('node:assert/strict');
const {load, element, fixture} = require('./page-fixture.cjs');

const layout = load('layout.js');
function townFixture() {
    const page = fixture();
    const rows = [];
    page.context.location.pathname = '/town-halls/java/general';
    page.context.document.querySelectorAll = selector => selector.startsWith('[data-mj-channel]')
        ? rows.filter(row => row.hasAttribute('data-mj-channel') || row.hasAttribute('data-mj-nav'))
        : rows;
    page.context.requestAnimationFrame = callback => callback();
    return {...page, rows};
}

test('the website owns the composer, GIF button, send button and all their sizing', () => {
    const page = townFixture();
    const composer = element('Type a message...', null, {role: 'textbox'});
    const gif = element('GIF', null, {role: 'button'});
    const send = element('Send', null, {role: 'button'});
    for (const node of [composer, gif, send]) {
        node.closest = selector => selector.includes('form') ? page.body : null;
        page.rows.push(node);
    }
    page.run(layout);
    page.refresh();
    assert.doesNotMatch(page.styles[0].textContent, /composer|editor-row|--mj-height|block-size/);
    assert.deepEqual(composer.attributes, {role: 'textbox'});
    assert.deepEqual(gif.attributes, {role: 'button'});
    assert.deepEqual(send.attributes, {role: 'button'});
});

test('dashboard navigation gets the channel outlines without touching cards or the profile', () => {
    const page = townFixture();
    page.context.location.pathname = '/dashboard';
    function add(href, left, icon = true) {
        const row = element('Menu item', null, {href});
        row.getBoundingClientRect = () => ({left, right: left + 226, width: 226, height: 40});
        row.querySelector = selector => selector === 'svg' && icon ? {} : null;
        page.rows.push(row);
        return row;
    }
    const dashboard = add('/dashboard', 20);
    const blogs = add('/blogs', 20);
    const profile = add('/profile', 20, false);
    const external = add('https://example.org', 20);
    const main = add('/projects', 304);
    page.run(layout);
    for (const row of [dashboard, blogs]) assert.ok(row.hasAttribute('data-mj-nav'));
    for (const row of [profile, external, main]) assert.ok(!row.hasAttribute('data-mj-nav'));
    assert.match(page.styles[0].textContent, /\[data-mj-channel\], \[data-mj-nav\]/);
    page.context.location.pathname = '/login';
    page.refresh();
    assert.ok(!blogs.hasAttribute('data-mj-nav'));
    assert.ok(!dashboard.hasAttribute('data-mj-nav'));
});

test('dashboard icon rows lose outlines when collapsed and regain them after the sidebar expands', () => {
    const page = townFixture();
    page.context.location.pathname = '/dashboard';
    const listeners = {};
    page.context.window.addEventListener = (name, callback) => { listeners[name] = callback; };
    const sidebar = element('Menu');
    const row = element('Projects', sidebar, {class: 'cursor-pointer'});
    let width = 226;
    row.getBoundingClientRect = () => ({left: 20, right: 20 + width, width, height: 40});
    row.querySelector = selector => selector === 'svg' ? {} : null;
    row.closest = selector => selector.includes('aside') ? sidebar : null;
    row.matches = selector => selector.includes('cursor-pointer');
    page.rows.push(row);
    page.run(layout);
    assert.ok(row.hasAttribute('data-mj-nav'));

    width = 42;
    listeners.transitionend({propertyName: 'width'});
    assert.ok(!row.hasAttribute('data-mj-nav'));
    width = 226;
    listeners.transitionend({propertyName: 'flex-basis'});
    assert.ok(row.hasAttribute('data-mj-nav'));
});

test('moving from the dashboard to Town Halls clears sidebar styling from reused nodes', () => {
    const page = townFixture();
    page.context.location.pathname = '/dashboard';
    const row = element('Town Halls', null, {href: '/town-halls'});
    row.getBoundingClientRect = () => ({left: 20, right: 246, width: 226, height: 40});
    row.querySelector = selector => selector === 'svg' ? {} : null;
    page.rows.push(row);
    page.run(layout);
    assert.ok(row.hasAttribute('data-mj-nav'));

    page.context.location.pathname = '/town-halls/java/general';
    row.setAttribute('href', page.context.location.pathname);
    row.textContent = 'general';
    page.refresh();
    assert.ok(!row.hasAttribute('data-mj-nav'));
    assert.ok(row.hasAttribute('data-mj-channel'));
});

test('channel borders are independent of channel names and leave action buttons alone', () => {
    const page = townFixture();
    function row(name, href, width, expanded) {
        const item = element(name, null, {href});
        if (expanded) item.setAttribute('aria-expanded', 'true');
        item.getBoundingClientRect = () => ({left: 82, width, right: 82 + width, height: 32});
        item.querySelector = () => null;
        page.rows.push(item);
        return item;
    }
    const privateChannel = row('moderators', '/town-halls/java/private', 235);
    const channel = row('general', '/town-halls/java/general', 235);
    const collapse = row('Community', '', 235, true);
    const menu = row('settings', '', 32);
    page.run(layout);
    assert.ok(privateChannel.hasAttribute('data-mj-channel'));
    assert.ok(channel.hasAttribute('data-mj-channel'));
    assert.ok(!collapse.hasAttribute('data-mj-channel'));
    assert.ok(!menu.hasAttribute('data-mj-channel'));
});

test('dashboard constrains edge motion without disabling vertical scrolling', () => {
    const page = townFixture();
    page.context.location.pathname = '/dashboard';
    page.run(layout);
    assert.equal(page.html.attributes['data-mj-page'], 'dashboard');
    assert.match(page.styles[0].textContent, /overscroll-behavior: none/);
    assert.match(page.styles[0].textContent, /overflow-x: clip/);
    assert.doesNotMatch(page.styles[0].textContent, /overflow-y: hidden/);
});

// The dashboard, events, blogs and problems pages share one menu. The site may
// retain that menu across navigation or build it from scratch on a direct visit.
function appSidebar(path) {
    const page = townFixture();
    page.context.location.pathname = path;
    const menu = element('Main navigation', page.body);
    const add = (text, href, parent = menu, left = 20) => {
        const row = element(text, parent, {href});
        row.closest = selector => selector.includes('aside') && parent === menu ? menu : null;
        row.querySelector = selector => selector === 'svg' ? {} : null;
        row.getBoundingClientRect = () => ({left, right: left + 226, width: 226, height: 40});
        page.rows.push(row);
        return row;
    };
    const links = [
        add('Dashboard', '/dashboard'),
        add('Events', '/events'),
        add('Blogs', '/blogs'),
        add('DSA Problems', '/problems'),
        add('Town Halls', '/town-halls')
    ];
    return {...page, add, links, menu};
}

test('outlines survive page changes in the shared sidebar, including nested and previously unknown routes', () => {
    const page = appSidebar('/dashboard');
    page.run(layout);
    for (const path of ['/events', '/blogs', '/problems', '/problems/two-sum', '/admin/cohorts', '/dashboard']) {
        page.context.location.pathname = path;
        page.refresh();
        for (const link of page.links) assert.ok(link.hasAttribute('data-mj-nav'), path + ' ' + link.textContent);
    }
});

test('direct visits and delayed sidebar rendering work without styling page content or external links', () => {
    const page = appSidebar('/events');
    const content = page.add('All categories', '/events/filter', page.body);
    const external = page.add('External', 'https://example.org/dashboard');
    const unrelated = page.add('Find', '/search', page.body, 304);
    const home = page.links[0];
    page.rows.splice(page.rows.indexOf(home), 1);
    page.run(layout);
    assert.ok(!content.hasAttribute('data-mj-nav'));

    home.setAttribute('href', 'https://www.masterji.co/dashboard/?from=events');
    page.rows.push(home);
    page.refresh();
    for (const link of page.links) assert.ok(link.hasAttribute('data-mj-nav'));
    for (const node of [content, external, unrelated]) assert.ok(!node.hasAttribute('data-mj-nav'));
    assert.notEqual(page.html.attributes['data-mj-page'], 'dashboard');
});

test('URL-only navigation and attribute changes reconcile previously styled links', () => {
    const page = appSidebar('/blogs');
    let onRoute, observed;
    page.context.window.navigation = {addEventListener(name, fn) { if (name === 'currententrychange') onRoute = fn; }};
    page.context.MutationObserver = class {
        constructor(callback) { this.callback = callback; }
        observe(node, options) { observed = {options, callback: this.callback}; }
    };
    page.run(layout);
    assert.ok(page.links[1].hasAttribute('data-mj-nav'));
    assert.ok(observed.options.attributeFilter.includes('href'));
    page.links[1].setAttribute('href', 'https://example.org');
    observed.callback();
    assert.ok(!page.links[1].hasAttribute('data-mj-nav'));

    page.context.location.pathname = '/login';
    onRoute();
    for (const row of page.links) assert.ok(!row.hasAttribute('data-mj-nav'));
});

test('Town Halls ignores external channel lookalikes, including a visible sidebar icon', () => {
    const page = townFixture();
    const row = element('other', page.body, {href: 'https://example.org/town-halls/java/other'});
    row.closest = selector => selector.includes('aside') ? page.body : null;
    row.getBoundingClientRect = () => ({left: 82, width: 235, right: 317, height: 32});
    row.querySelector = selector => selector === 'svg' ? {} : null;
    page.rows.push(row);
    page.run(layout);
    assert.ok(!row.hasAttribute('data-mj-channel'));
});

test('the logo link does not replace the actual Dashboard navigation anchor', () => {
    const page = appSidebar('/problems');
    const logo = page.add('MasterJi', '/dashboard', page.body, 32);
    logo.getBoundingClientRect = () => ({left: 32, right: 165, width: 133, height: 30});
    page.rows.unshift(page.rows.pop());
    page.run(layout);
    assert.ok(!logo.hasAttribute('data-mj-nav'));
    for (const row of page.links) assert.ok(row.hasAttribute('data-mj-nav'));
});

test('a sidebar made of plain containers keeps outlines on aligned links alone', () => {
    const page = appSidebar('/blogs');
    for (const row of page.links) row.closest = () => null;
    const card = page.add('Blog post', '/blogs/23', page.body, 70);
    page.run(layout);
    for (const row of page.links) assert.ok(row.hasAttribute('data-mj-nav'));
    assert.ok(!card.hasAttribute('data-mj-nav'));
});
