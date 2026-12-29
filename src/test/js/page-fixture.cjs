const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { runInNewContext } = require('node:vm');

const load = file => readFileSync(join(__dirname, '../../main/resources/webview', file), 'utf8');

function element(textContent, parentElement = null, attributes = {}) {
    return {
        textContent, parentElement, attributes, clicks: 0,
        hasAttribute: name => name in attributes,
        getAttribute: name => attributes[name] ?? null,
        setAttribute: (name, value) => { attributes[name] = value; },
        removeAttribute: name => { delete attributes[name]; },
        getClientRects: () => [1],
        closest: () => null,
        matches: selector => selector.includes('[role="alert"]') && attributes.role === 'alert'
            || selector.includes('[role="status"]') && attributes.role === 'status'
            || selector.includes('[data-live="true"]') && attributes['data-live'] === 'true'
            || selector.includes('[data-status="live"]') && attributes['data-status'] === 'live'
            || selector.includes('[data-state="live"]') && attributes['data-state'] === 'live'
            || selector.includes('button') && attributes.role === 'button'
            || selector.includes('time[datetime]') && !!attributes.datetime,
        contains(node) {
            while (node && node !== this) node = node.parentElement;
            return node === this;
        },
        click() { this.clicks++; }
    };
}

function fixture(origin = 'https://www.masterji.co') {
    const controls = [], activity = [], nodes = [], messages = [], styles = [];
    const html = element('');
    const body = element('', html);
    const document = {
        body, documentElement: html,
        head: {appendChild: node => styles.push(node)},
        createElement: () => element(''),
        querySelectorAll(selector) {
            if (selector === '[data-mj-layout]') return nodes.filter(n => n.attributes['data-mj-layout']);
            if (selector.startsWith('footer')) return [];
            if (selector.startsWith('[role="alert"]')) return activity;
            return controls;
        }
    };
    const window = {chrome: {webview: {postMessage: msg => messages.push(msg)}}, addEventListener() {}};
    window.top = window;
    let refresh;
    let now = Date.now();
    const context = {
        Date: class extends Date { static now() { return now; } },
        window, document, URL, innerHeight: 713, location: {origin, pathname: '/dashboard', href: origin},
        MutationObserver: class { constructor(fn) { refresh = fn; } observe() {} },
        setTimeout: fn => fn(), setInterval() {}
    };
    return {controls, activity, nodes, messages, styles, html, body, context, run: js => runInNewContext(js, context),
        advance: ms => { now += ms; }, refresh: () => refresh()};
}

module.exports = {load, element, fixture};
