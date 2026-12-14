/*
 * Tests for the LNReader plugin runtime in app/src/main/assets/lnreader/host.js.
 *
 * The host script runs inside a WebView, so the JVM unit tests cannot load it.
 * This suite evaluates it in a Node vm sandbox with the same globals the WebView
 * provides, then drives it through the two functions the Android host calls.
 *
 * Run with: node --test app/src/test/js
 */
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const HOST = new URL('../../main/assets/lnreader/host.js', import.meta.url);

function loadHost() {
  const source = readFileSync(HOST, 'utf8');
  const sandbox = {
    console,
    TextEncoder,
    TextDecoder,
    Uint8Array,
    Promise,
  };
  sandbox.window = sandbox;
  // The bundled libraries the host looks for on window/globalThis.
  sandbox.CheerioLib = { load: () => ({}) };
  sandbox.DayjsLib = function dayjs() {};
  sandbox.Htmlparser2Lib = { Parser: function Parser() {} };
  sandbox.NobleGcm = function gcm() {};
  vm.createContext(sandbox);
  vm.runInContext(source, sandbox, { filename: 'host.js' });
  return sandbox;
}

function probePlugin(body) {
  return `
module.exports = { default: {
  id: 'probe', name: 'Probe', site: 'https://probe.example', version: '9.9.9', lang: 'en',
  popularNovels: function () { ${body} }
} };`;
}

// Loads the plugin, runs the probe as the plugin's popularNovels implementation
// and returns the first item, normalised to plain JSON so cross-realm objects
// compare like ordinary ones.
async function probe(body) {
  const sandbox = loadHost();
  sandbox.window.__allfunLoadPlugin(probePlugin(body));
  const items = await sandbox.window.__allfunCall('popular', [1]);
  return JSON.parse(JSON.stringify(items[0]));
}

test('every module the LNReader 3.0.0 loader exposes can be required', async () => {
  const result = await probe(`
    var fetch = require('@libs/fetch');
    var pluginError = require('@libs/pluginError');
    var utils = require('@libs/utils');
    var urlencode = require('urlencode');
    return [{
      fetchKeys: Object.keys(fetch).sort(),
      hasProto: typeof fetch.fetchProto === 'function',
      hasViaWebview: typeof fetch.fetchViaWebview === 'function',
      errorKeys: Object.keys(pluginError).sort(),
      utilsKeys: Object.keys(utils).sort(),
      urlencodeKeys: Object.keys(urlencode).sort(),
      aes: typeof require('@libs/aes').gcm,
      isAbsolute: require('@libs/isAbsoluteUrl').isUrlAbsolute('https://x.example/a'),
      cheerio: typeof require('cheerio').load,
      htmlparser2: typeof require('htmlparser2').Parser,
      dayjs: typeof require('dayjs'),
    }];
  `);

  assert.deepEqual(result.errorKeys, [
    'PluginError',
    'assertNoChallenge',
    'checkResponse',
    'createPluginError',
    'httpError',
    'isChallengeHtml',
    'isPluginError',
  ]);
  assert.deepEqual(result.utilsKeys, ['bytesToUtf8', 'utf8ToBytes']);
  assert.deepEqual(result.urlencodeKeys, ['decode', 'encode']);
  assert.ok(result.fetchKeys.includes('fetchApi'));
  assert.ok(result.fetchKeys.includes('fetchText'));
  assert.ok(result.hasProto);
  // Plugins guard fetchViaWebview with typeof and fall back to fetchApi, so the
  // absence must be a real absence rather than a function that throws.
  assert.equal(result.hasViaWebview, false);
  assert.equal(result.aes, 'function');
  assert.equal(result.isAbsolute, true);
  assert.equal(result.cheerio, 'function');
  assert.equal(result.htmlparser2, 'function');
  assert.equal(result.dayjs, 'function');
});

test('FilterTypes carries every value a 3.0.0 plugin can use', async () => {
  const result = await probe(`
    return [require('@libs/filterInputs').FilterTypes];
  `);
  assert.deepEqual(result, {
    TextInput: 'Text',
    Picker: 'Picker',
    CheckboxGroup: 'Checkbox',
    Switch: 'Switch',
    ExcludableCheckboxGroup: 'XCheckbox',
    MultiText: 'MultiText',
  });
});

test('PluginError codes match the released strings', async () => {
  const result = await probe(`
    return [require('@libs/pluginError').PluginError];
  `);
  assert.deepEqual(result, {
    Captcha: 'Captcha error, please open in webview',
    Cloudflare: 'Cloudflare is blocking requests. Try again later.',
    RateLimited: 'Too many requests (429). Please try again later.',
    NotFound:
      'Content not found (404), it may have been removed from this source.',
    NovelNotFound:
      'Novel not found (404), it may have been removed from this source.',
    ChapterNotFound:
      'Chapter not found (404), it may have been removed from this source.',
    AuthRequired: 'Authentication required. Please log in via WebView.',
    EmptyContent: 'No readable content was found.',
    InvalidResponse: 'Invalid response from source.',
    NetworkError: 'Could not reach site, please try to open in webview.',
  });
});

test('httpError maps the documented statuses and falls back for the rest', async () => {
  const result = await probe(`
    var pe = require('@libs/pluginError');
    return [{
      auth: pe.httpError(401).code,
      forbidden: pe.httpError(403).code,
      missing: pe.httpError(404).code,
      limited: pe.httpError(429).code,
      unavailable: pe.httpError(503).code,
      other: pe.httpError(500).code,
      otherMessage: pe.httpError(500).message,
      otherStatus: pe.httpError(500).status,
    }];
  `);
  assert.deepEqual(result, {
    auth: 'Authentication required. Please log in via WebView.',
    forbidden: 'Cloudflare is blocking requests. Try again later.',
    missing:
      'Content not found (404), it may have been removed from this source.',
    limited: 'Too many requests (429). Please try again later.',
    unavailable: 'Cloudflare is blocking requests. Try again later.',
    other: 'Could not reach site, please try to open in webview.',
    otherMessage: 'Could not reach site (500), please try to open in webview.',
    otherStatus: 500,
  });
});

test('checkResponse passes ok, skips 404 while searching and throws otherwise', async () => {
  const result = await probe(`
    var pe = require('@libs/pluginError');
    function res(status) {
      return { ok: status >= 200 && status < 300, status: status, url: 'https://probe.example/x' };
    }
    var out = { returned: 0 };
    pe.checkResponse(res(200));
    out.returned += 1;
    pe.checkResponse(res(404), { search: true });
    out.returned += 1;
    try { pe.checkResponse(res(404)); } catch (e) { out.plain404 = e.code; }
    try { pe.checkResponse(res(404), { notFoundCode: pe.PluginError.ChapterNotFound }); }
    catch (e) { out.chapter404 = e.code; }
    try { pe.checkResponse(res(500)); } catch (e) { out.server = e.code; out.serverStatus = e.status; }
    return [out];
  `);
  assert.deepEqual(result, {
    returned: 2,
    plain404:
      'Content not found (404), it may have been removed from this source.',
    chapter404:
      'Chapter not found (404), it may have been removed from this source.',
    server: 'Could not reach site, please try to open in webview.',
    serverStatus: 500,
  });
});

test('isChallengeHtml sees challenge titles, cloudflare titles and off-domain redirects', async () => {
  const result = await probe(`
    var pe = require('@libs/pluginError');
    var page = '<html><head><title>Just a moment...</title></head></html>';
    var normal = '<html><head><title>Chapter 12 - Example</title></head></html>';
    return [{
      challenge: pe.isChallengeHtml(page),
      normal: pe.isChallengeHtml(normal),
      cloudflare: pe.isChallengeHtml('<title>Attention Required! | Cloudflare</title>'),
      emptyTitle: pe.isChallengeHtml('<html><body>hi</body></html>'),
      sameSite: pe.isChallengeHtml(normal, 'https://www.example.com/a', 'https://example.com/a'),
      otherSite: pe.isChallengeHtml(normal, 'https://example.com/a', 'https://other.example/a'),
    }];
  `);
  assert.deepEqual(result, {
    challenge: true,
    normal: false,
    cloudflare: true,
    emptyTitle: false,
    sameSite: false,
    otherSite: true,
  });
});

test('assertNoChallenge maps a challenge to Captcha and an app store redirect to InvalidResponse', async () => {
  const result = await probe(`
    var pe = require('@libs/pluginError');
    var out = {};
    var page = '<html><head><title>Just a moment...</title></head></html>';
    try { pe.assertNoChallenge(page, 'https://probe.example/a', 'https://probe.example/a'); }
    catch (e) { out.challenge = { code: e.code, status: e.status, name: e.name }; }
    try { pe.assertNoChallenge('<title>App</title>', 'https://probe.example/a', 'https://play.google.com/store/apps/details?id=x'); }
    catch (e) { out.store = { code: e.code, url: e.url }; }
    var clean = '<html><head><title>Chapter 1</title></head></html>';
    pe.assertNoChallenge(clean, 'https://probe.example/a', 'https://www.probe.example/a');
    out.clean = 'no throw';
    return [out];
  `);
  assert.deepEqual(result, {
    challenge: {
      code: 'Captcha error, please open in webview',
      status: 403,
      name: 'PluginError',
    },
    store: {
      code: 'Invalid response from source.',
      url: 'https://play.google.com/store/apps/details?id=x',
    },
    clean: 'no throw',
  });
});

test('isPluginError recognises created errors only', async () => {
  const result = await probe(`
    var pe = require('@libs/pluginError');
    return [{
      created: pe.isPluginError(pe.createPluginError(pe.PluginError.EmptyContent)),
      plain: pe.isPluginError(new Error('boom')),
      notAnError: pe.isPluginError({ code: pe.PluginError.EmptyContent }),
    }];
  `);
  assert.deepEqual(result, {
    created: true,
    plain: false,
    notAnError: false,
  });
});

test('urlencode round-trips UTF-8 and legacy charsets', async () => {
  const result = await probe(`
    var urlencode = require('urlencode');
    return [{
      utf8: urlencode.encode('a b&c'),
      utf8Decoded: urlencode.decode('a%20b%26c'),
      gbk: urlencode.encode('中文', 'gbk'),
      gbkDecoded: urlencode.decode('%D6%D0%CE%C4', 'gbk'),
      sjis: urlencode.encode('あ', 'shift_jis'),
      sjisDecoded: urlencode.decode('%82%A0', 'shift_jis'),
      asciiNotPassedThrough: urlencode.encode('AB', 'gbk'),
    }];
  `);
  assert.deepEqual(result, {
    utf8: 'a%20b%26c',
    utf8Decoded: 'a b&c',
    gbk: '%D6%D0%CE%C4',
    gbkDecoded: '中文',
    sjis: '%82%A0',
    sjisDecoded: 'あ',
    asciiNotPassedThrough: '%41%42',
  });
});

test('@libs/utils converts between text and UTF-8 bytes', async () => {
  const result = await probe(`
    var utils = require('@libs/utils');
    var bytes = utils.utf8ToBytes('héllo');
    return [{
      isBytes: bytes instanceof Uint8Array,
      values: Array.prototype.slice.call(bytes),
      text: utils.bytesToUtf8(bytes),
    }];
  `);
  assert.deepEqual(result, {
    isBytes: true,
    values: [104, 195, 169, 108, 108, 111],
    text: 'héllo',
  });
});

test('fetchProto rejects with a reason instead of being undefined', async () => {
  const result = await probe(`
    var fetch = require('@libs/fetch');
    return fetch.fetchProto({}, 'https://probe.example/proto')
      .then(function () { return [{ resolved: true }]; })
      .catch(function (error) { return [{ message: error.message }]; });
  `);
  assert.match(result.message, /fetchProto is not supported/);
  assert.match(result.message, /https:\/\/probe\.example\/proto/);
});

// AllNovel (and every other plugin from the readnovelfull generator) requires
// @libs/pluginError. Before this module existed, installing it failed with
// "Unknown module in plugin: @libs/pluginError", which named neither the plugin
// nor the reason.
test('a plugin that requires @libs/pluginError loads and runs', async () => {
  const result = await probe(`
    var pe = require('@libs/pluginError');
    return [{ code: pe.PluginError.NetworkError }];
  `);
  assert.equal(
    result.code,
    'Could not reach site, please try to open in webview.'
  );
});

test('an unknown module names itself instead of failing anonymously', () => {
  const sandbox = loadHost();
  const source = `
module.exports = {
  id: 'needs-newer', name: 'Needs newer', site: 'https://x.example', version: '1.0.0',
  popularNovels: function () { return require('@libs/futureThing'); }
};`;
  sandbox.window.__allfunLoadPlugin(source);
  const call = sandbox.window.__allfunCall('popular', [1]);
  return assert.rejects(call, error => {
    assert.match(error.message, /@libs\/futureThing/);
    return true;
  });
});
