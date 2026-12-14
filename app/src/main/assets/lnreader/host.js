/*
 * LNReader plugin runtime.
 *
 * LNReader plugins are CommonJS bundles that require a few `@libs/*` modules and
 * `cheerio`. This file provides those modules on top of the bundled libraries and
 * forwards every network call to the Android host, which is not subject to the
 * WebView's CORS rules.
 *
 * The host calls __allfunLoadPlugin(source) once, then __allfunCall(method, args)
 * for each operation and reads the resolved JSON through AllFunBridge.
 */
(function () {
  'use strict';

  var DEFAULT_COVER =
    'https://github.com/lnreader/lnreader-plugins/blob/master/public/static/coverNotAvailable.webp?raw=true';

  var currentPlugin = null;
  var currentPluginId = '';
  var fetchSeq = 0;
  var pendingFetches = {};
  var pluginStorage = {};

  function absUrl(url) {
    if (!url) return url;
    var value = String(url);
    if (/^[a-z][a-z0-9+.-]*:/i.test(value)) return value;
    var site = (currentPlugin && currentPlugin.site) || '';
    if (value.indexOf('//') === 0) return 'https:' + value;
    if (value.charAt(0) === '/') return site.replace(/\/+$/, '') + value;
    return site.replace(/\/+$/, '') + '/' + value.replace(/^\/+/, '');
  }

  function headerObject(headers) {
    var out = {};
    if (!headers) return out;
    if (typeof Headers !== 'undefined' && headers instanceof Headers) {
      headers.forEach(function (value, key) {
        out[key] = value;
      });
      return out;
    }
    Object.keys(headers).forEach(function (key) {
      var value = headers[key];
      if (value !== undefined && value !== null) out[key] = String(value);
    });
    return out;
  }

  function makeResponse(payload) {
    var headers = payload.headers || {};
    return {
      ok: payload.status >= 200 && payload.status < 300,
      status: payload.status,
      statusText: payload.statusText || '',
      url: payload.url || '',
      redirected: !!payload.redirected,
      headers: {
        get: function (name) {
          var key = String(name).toLowerCase();
          return Object.prototype.hasOwnProperty.call(headers, key)
            ? headers[key]
            : null;
        },
      },
      text: function () {
        return Promise.resolve(payload.body || '');
      },
      json: function () {
        return Promise.resolve(JSON.parse(payload.body || 'null'));
      },
      arrayBuffer: function () {
        var base64 = payload.bodyBase64 || '';
        if (!base64) {
          return Promise.resolve(new TextEncoder().encode(payload.body || '').buffer);
        }
        var binary = atob(base64);
        var bytes = new Uint8Array(binary.length);
        for (var i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
        return Promise.resolve(bytes.buffer);
      },
      __payload: payload,
    };
  }

  function bridgeFetch(url, init, binary) {
    return new Promise(function (resolve, reject) {
      var id = 'f' + ++fetchSeq;
      pendingFetches[id] = { resolve: resolve, reject: reject };
      var headers = {
        Connection: 'keep-alive',
        Accept: '*/*',
        'Accept-Language': '*',
        'Sec-Fetch-Mode': 'cors',
        'User-Agent':
          'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36',
      };
      if (init && init.headers) {
        var supplied = headerObject(init.headers);
        Object.keys(supplied).forEach(function (key) {
          headers[key] = supplied[key];
        });
      }
      var options = {
        method: (init && init.method) || 'GET',
        headers: headers,
        body:
          init && init.body !== undefined && init.body !== null
            ? String(init.body)
            : null,
        binary: !!binary,
      };
      try {
        AllFunBridge.fetch(id, absUrl(url), JSON.stringify(options));
      } catch (error) {
        delete pendingFetches[id];
        console.log('[allfun] bridge fetch threw: ' + error);
        reject(error);
      }
    });
  }

  window.__allfunFetchResolve = function (id, payloadJson) {
    var pending = pendingFetches[id];
    if (!pending) return;
    delete pendingFetches[id];
    try {
      var payload =
        typeof payloadJson === 'string' ? JSON.parse(payloadJson) : payloadJson;
      if (payload.error) {
        console.log('[allfun] fetch error: ' + payload.error);
        pending.reject(new Error(payload.error));
      } else pending.resolve(makeResponse(payload));
    } catch (error) {
      pending.reject(error);
    }
  };

  async function fetchApi(url, init) {
    return bridgeFetch(url, init, false);
  }

  async function fetchHtml(url, init) {
    var response = await bridgeFetch(url, init, false);
    return CheerioLib.load(await response.text());
  }

  async function fetchFile(url, init) {
    try {
      var response = await bridgeFetch(url, init, true);
      if (!response.ok) return '';
      var payload = response.__payload;
      return payload && payload.bodyBase64 ? payload.bodyBase64 : '';
    } catch (error) {
      return '';
    }
  }

  async function fetchText(url, init, encoding) {
    try {
      if (!encoding || /^utf-?8$/i.test(encoding)) {
        var response = await bridgeFetch(url, init, false);
        return response.ok ? await response.text() : '';
      }
      var binaryResponse = await bridgeFetch(url, init, true);
      if (!binaryResponse.ok) return '';
      var buffer = await binaryResponse.arrayBuffer();
      return new TextDecoder(encoding).decode(buffer);
    } catch (error) {
      return '';
    }
  }

  var filterTypes = {
    TextInput: 'Text',
    Picker: 'Picker',
    CheckboxGroup: 'Checkbox',
    Switch: 'Switch',
    ExcludableCheckboxGroup: 'XCheckbox',
    MultiText: 'MultiText',
  };

  var novelStatus = {
    Unknown: 'Unknown',
    Ongoing: 'Ongoing',
    Completed: 'Completed',
    Licensed: 'Licensed',
    PublishingFinished: 'Publishing Finished',
    Cancelled: 'Cancelled',
    OnHiatus: 'On Hiatus',
    STUB: 'STUB',
    Inactive: 'Inactive',
  };

  function storageKey(key) {
    return currentPluginId + ':' + key;
  }

  // ---- @libs/pluginError -------------------------------------------------
  // A port of LNReader's helpers/pluginError.ts. Plugins merged after LNReader
  // 2.1.5 require this module just to load, so the codes, the status table and
  // the challenge titles have to match upstream.

  var PLUGIN_ERROR = {
    Captcha: 'Captcha error, please open in webview',
    Cloudflare: 'Cloudflare is blocking requests. Try again later.',
    RateLimited: 'Too many requests (429). Please try again later.',
    NotFound: 'Content not found (404), it may have been removed from this source.',
    NovelNotFound:
      'Novel not found (404), it may have been removed from this source.',
    ChapterNotFound:
      'Chapter not found (404), it may have been removed from this source.',
    AuthRequired: 'Authentication required. Please log in via WebView.',
    EmptyContent: 'No readable content was found.',
    InvalidResponse: 'Invalid response from source.',
    NetworkError: 'Could not reach site, please try to open in webview.',
  };

  var PLUGIN_ERROR_CODES = Object.keys(PLUGIN_ERROR).map(function (key) {
    return PLUGIN_ERROR[key];
  });

  var STATUS_TO_CODE = {
    401: PLUGIN_ERROR.AuthRequired,
    403: PLUGIN_ERROR.Cloudflare,
    404: PLUGIN_ERROR.NotFound,
    429: PLUGIN_ERROR.RateLimited,
    503: PLUGIN_ERROR.Cloudflare,
  };

  var CHALLENGE_TITLES = [
    'bot verification',
    'you are being redirected...',
    'un instant...',
    'one moment...',
    'just a moment...',
    'redirecting...',
    'attention required! | cloudflare',
  ];

  var HOST_PATTERN = new RegExp('^https?://([^/?#]+)', 'i');
  var TITLE_PATTERN = new RegExp('<title[^>]*>([^<]*)</title>', 'i');

  function getHostnameBase(url) {
    var match = String(url).match(HOST_PATTERN);
    var host = (match ? match[1] : '').toLowerCase();
    if (host.indexOf('www.') === 0) host = host.slice(4);
    if (!host) return '';
    var parts = host.split('.');
    if (parts.length > 1) parts.pop();
    return parts.join('.');
  }

  function createPluginError(code, options) {
    var opts = options || {};
    var error = new Error(opts.message || code);
    error.name = 'PluginError';
    error.code = code;
    if (opts.status !== undefined) error.status = opts.status;
    if (opts.url) error.url = opts.url;
    return error;
  }

  function httpError(status, message, url) {
    var code = Object.prototype.hasOwnProperty.call(STATUS_TO_CODE, status)
      ? STATUS_TO_CODE[status]
      : PLUGIN_ERROR.NetworkError;
    var fallback =
      code === PLUGIN_ERROR.NetworkError && status
        ? 'Could not reach site (' + status + '), please try to open in webview.'
        : code;
    return createPluginError(code, {
      status: status,
      message: message || fallback,
      url: url,
    });
  }

  function checkResponse(response, options) {
    var opts = options || {};
    if (response.ok || (opts.search && response.status === 404)) {
      return response;
    }
    if (response.status === 404 && opts.notFoundCode) {
      throw createPluginError(opts.notFoundCode, {
        status: response.status,
        message: opts.message,
        url: response.url || undefined,
      });
    }
    throw httpError(response.status, opts.message, response.url || undefined);
  }

  function isChallengeHtml(html, requestUrl, responseUrl) {
    if (requestUrl && responseUrl) {
      var reqHost = getHostnameBase(requestUrl);
      var resHost = getHostnameBase(responseUrl);
      if (reqHost && resHost && reqHost !== resHost) return true;
    }
    var match = String(html).match(TITLE_PATTERN);
    var title = match ? match[1].trim().toLowerCase() : '';
    if (!title) return false;
    return (
      CHALLENGE_TITLES.indexOf(title) !== -1 ||
      title.indexOf('cloudflare') !== -1
    );
  }

  function assertNoChallenge(html, requestUrl, responseUrl, message) {
    // A redirect to an app store is a takedown, not a bot check, so upstream
    // reports it separately from the challenge list below.
    var resBase = responseUrl ? getHostnameBase(responseUrl) : '';
    if (resBase === 'play.google' || resBase === 'apps.apple') {
      throw createPluginError(PLUGIN_ERROR.InvalidResponse, {
        message: message,
        url: responseUrl,
      });
    }
    if (isChallengeHtml(html, requestUrl, responseUrl)) {
      throw createPluginError(PLUGIN_ERROR.Captcha, {
        status: 403,
        message: message,
        url: responseUrl || requestUrl,
      });
    }
  }

  function isPluginError(error) {
    if (!(error instanceof Error)) return false;
    var code = error.code;
    return typeof code === 'string' && PLUGIN_ERROR_CODES.indexOf(code) !== -1;
  }

  // ---- @libs/utils -------------------------------------------------------
  // The two noble-ciphers helpers the runtime exposes, used by plugins that
  // decode binary payloads with @libs/aes.

  var utf8 = {
    utf8ToBytes: function (value) {
      return new TextEncoder().encode(String(value));
    },
    bytesToUtf8: function (bytes) {
      return new TextDecoder().decode(bytes);
    },
  };

  // ---- urlencode ---------------------------------------------------------
  // LNReader hands plugins the encode/decode pair from the urlencode package, so
  // a plugin can ask for a non-UTF-8 page (e.g. `encode(text, 'gbk')`). Decoding
  // is exact: TextDecoder knows every legacy charset Chromium ships. Encoding is
  // exact for UTF-8 and single-byte charsets, and reverse-maps multi-byte ones
  // (GBK, Big5, Shift_JIS) as far as TextDecoder can produce their characters.

  var charsetByteMaps = {};

  function isUtf8Charset(charset) {
    if (!charset) return true;
    var name = String(charset).toLowerCase();
    return name === 'utf8' || name === 'utf-8';
  }

  function percentBytes(value) {
    var text = String(value);
    var bytes = [];
    for (var i = 0; i < text.length; ) {
      if (text.charAt(i) === '%') {
        var hex = text.substr(i + 1, 2);
        if (!/^[0-9a-fA-F]{2}$/.test(hex)) {
          throw new URIError('URI malformed');
        }
        bytes.push(parseInt(hex, 16));
        i += 3;
      } else {
        bytes.push(text.charCodeAt(i));
        i += 1;
      }
    }
    return bytes;
  }

  function urlDecode(value, charset) {
    if (isUtf8Charset(charset)) return decodeURIComponent(value);
    var bytes = percentBytes(value);
    return new TextDecoder(String(charset)).decode(new Uint8Array(bytes));
  }

  function charsetByteMap(charset) {
    var key = String(charset).toLowerCase();
    if (charsetByteMaps[key]) return charsetByteMaps[key];
    var decoder = new TextDecoder(key);
    var map = {};
    var one = new Uint8Array(1);
    for (var byte = 0; byte < 256; byte += 1) {
      one[0] = byte;
      var single = decoder.decode(one);
      if (single && single.charCodeAt(0) !== 0xfffd && !map[single]) {
        map[single] = [byte];
      }
    }
    var pair = new Uint8Array(2);
    for (var lead = 0x80; lead < 0x100; lead += 1) {
      for (var trail = 0x40; trail < 0x100; trail += 1) {
        pair[0] = lead;
        pair[1] = trail;
        var decoded = decoder.decode(pair);
        if (
          decoded.length === 1 &&
          decoded.charCodeAt(0) !== 0xfffd &&
          !map[decoded]
        ) {
          map[decoded] = [lead, trail];
        }
      }
    }
    charsetByteMaps[key] = map;
    return map;
  }

  function urlEncode(value, charset) {
    if (isUtf8Charset(charset)) return encodeURIComponent(value);
    var map = charsetByteMap(charset);
    var text = String(value);
    var out = '';
    for (var i = 0; i < text.length; i += 1) {
      var bytes = map[text.charAt(i)];
      if (!bytes) {
        throw new Error(
          'urlencode: cannot encode "' +
            text.charAt(i) +
            '" as ' +
            charset +
            ' in this build'
        );
      }
      for (var b = 0; b < bytes.length; b += 1) {
        var hex = bytes[b].toString(16);
        if (hex.length === 1) hex = '0' + hex;
        out += '%' + hex;
      }
    }
    return out.toUpperCase();
  }

  // ---- @libs/fetch extras ------------------------------------------------
  // LNReader decodes protobuf responses with a bundled protobufjs runtime. AllFun
  // does not ship one, so a plugin using it gets a clear error instead of
  // "fetchProto is not a function". fetchViaWebview is deliberately absent: the
  // plugin docs tell authors to guard it with typeof and fall back to fetchApi.

  function fetchProto(protoInit, url) {
    return Promise.reject(
      new Error(
        'fetchProto is not supported in this build of AllFun (url: ' + url + ')'
      )
    );
  }

  // LNReader's `storage` is synchronous, so keep the values in memory and mirror
  // writes to the Android side for the next launch.
  var storage = {
    set: function (key, value, expires) {
      pluginStorage[key] = {
        created: Date.now(),
        value: value,
        expires:
          expires instanceof Date ? expires.getTime() : expires || undefined,
      };
      try {
        AllFunBridge.storageSet(
          storageKey(key),
          JSON.stringify(pluginStorage[key])
        );
      } catch (error) {
        /* storage is best-effort */
      }
    },
    get: function (key, raw) {
      var item = pluginStorage[key];
      if (item && item.expires && Date.now() > item.expires) {
        storage.delete(key);
        return undefined;
      }
      return raw ? item : item && item.value;
    },
    getAllKeys: function () {
      return Object.keys(pluginStorage);
    },
    delete: function (key) {
      delete pluginStorage[key];
      try {
        AllFunBridge.storageSet(storageKey(key), null);
      } catch (error) {
        /* storage is best-effort */
      }
    },
    clearAll: function () {
      Object.keys(pluginStorage).forEach(function (key) {
        storage.delete(key);
      });
    },
  };

  var localStorageShim = {
    get: function () {
      return {};
    },
  };
  var sessionStorageShim = {
    get: function () {
      return {};
    },
  };

  var shims = {
    '@libs/fetch': {
      fetchApi: fetchApi,
      fetchHtml: fetchHtml,
      fetchText: fetchText,
      fetchFile: fetchFile,
      fetchProto: fetchProto,
    },
    '@libs/filterInputs': { FilterTypes: filterTypes },
    '@libs/novelStatus': { NovelStatus: novelStatus },
    '@libs/pluginError': {
      PluginError: PLUGIN_ERROR,
      createPluginError: createPluginError,
      httpError: httpError,
      checkResponse: checkResponse,
      isChallengeHtml: isChallengeHtml,
      assertNoChallenge: assertNoChallenge,
      isPluginError: isPluginError,
    },
    '@libs/utils': utf8,
    urlencode: { encode: urlEncode, decode: urlDecode },
    '@libs/storage': {
      storage: storage,
      localStorage: localStorageShim,
      sessionStorage: sessionStorageShim,
    },
    '@libs/defaultCover': { defaultCover: DEFAULT_COVER },
    '@libs/aes': { gcm: globalThis.NobleGcm },
    '@libs/isAbsoluteUrl': {
      isUrlAbsolute: function (url) {
        return /^[a-z][a-z0-9+.-]*:\/\//i.test(String(url));
      },
    },
  };

  function requireModule(name) {
    if (name === 'cheerio') return CheerioLib;
    if (name === 'dayjs') return DayjsLib;
    if (name === 'htmlparser2') return Htmlparser2Lib;
    if (Object.prototype.hasOwnProperty.call(shims, name)) return shims[name];
    // A plugin built against a newer LNReader can require a module this build does not
    // provide. Naming the module turns "install failed" into something a report can act
    // on, and keeps it distinct from a plugin that is simply broken.
    throw new Error(
      'This plugin requires ' + name + ', which this version of AllFun does not provide.'
    );
  }

  window.__allfunLoadPlugin = function (source) {
    var module = { exports: {} };
    var factory = new Function(
      'require',
      'module',
      'exports',
      source + '\n//# sourceURL=lnreader-plugin.js'
    );
    factory(requireModule, module, module.exports);
    var exported = module.exports;
    var plugin = exported && exported.default ? exported.default : exported;
    if (!plugin || typeof plugin !== 'object') {
      throw new Error('Plugin did not export a plugin object');
    }
    currentPlugin = plugin;
    currentPluginId = String(plugin.id || '');
    pluginStorage = {};
    console.log('[allfun] loaded plugin ' + currentPluginId + ' v' + plugin.version);
    return {
      id: plugin.id || '',
      name: plugin.name || '',
      site: plugin.site || '',
      version: plugin.version || '',
      lang: plugin.lang || '',
      hasFilters: !!plugin.filters,
    };
  };

  function callMethod(method, args) {
    var plugin = currentPlugin;
    if (!plugin) throw new Error('No plugin loaded');
    var page = args[0] || 1;

    switch (method) {
      case 'info':
        return Promise.resolve({
          id: plugin.id || '',
          name: plugin.name || '',
          site: plugin.site || '',
          version: plugin.version || '',
          lang: plugin.lang || '',
          hasFilters: !!plugin.filters,
        });
      case 'popular': {
        if (typeof plugin.popularNovels !== 'function') return Promise.resolve([]);
        return Promise.resolve(
          plugin.popularNovels(page, { filters: plugin.filters || {} })
        ).then(function (items) {
          return items || [];
        });
      }
      case 'latest': {
        // Not every plugin implements a latest feed. Answering with nothing keeps the
        // shelf absent instead of silently repeating Popular under a second name.
        if (typeof plugin.latestNovels !== 'function') return Promise.resolve([]);
        return Promise.resolve(
          plugin.latestNovels(page, { filters: plugin.filters || {} })
        ).then(function (items) {
          return items || [];
        });
      }
      case 'search': {
        var query = args[0] || '';
        var searchPage = args[1] || 1;
        if (typeof plugin.searchNovels !== 'function') return Promise.resolve([]);
        return Promise.resolve(
          plugin.searchNovels(query, searchPage, plugin.filters || {})
        ).then(function (items) {
          return items || [];
        });
      }
      case 'novel': {
        var novelPath = args[0] || '';
        var parser =
          typeof plugin.parseNovel === 'function'
            ? plugin.parseNovel
            : plugin.parseNovelAndChapters;
        if (typeof parser !== 'function') {
          throw new Error('Plugin cannot parse novels');
        }
        return Promise.resolve(parser.call(plugin, novelPath)).then(function (novel) {
          var result = novel || {};
          var chapters = Array.isArray(result.chapters) ? result.chapters : [];
          return {
            name: result.name || 'Untitled',
            path: result.path || novelPath,
            cover: result.cover || null,
            summary: result.summary || null,
            author: result.author || null,
            artist: result.artist || null,
            status: result.status || null,
            genres: result.genres || null,
            chapters: chapters.map(function (chapter) {
              return {
                name: chapter.name || '',
                path: chapter.path || '',
                releaseTime: chapter.releaseTime || null,
                chapterNumber:
                  chapter.chapterNumber === undefined
                    ? null
                    : chapter.chapterNumber,
              };
            }),
          };
        });
      }
      case 'chapter': {
        if (typeof plugin.parseChapter !== 'function') {
          throw new Error('Plugin cannot parse chapters');
        }
        return Promise.resolve(plugin.parseChapter(args[0] || '')).then(
          function (html) {
            return html || '';
          }
        );
      }
      case 'filters':
        return Promise.resolve(plugin.filters || {});
      default:
        throw new Error('Unknown method: ' + method);
    }
  }

  window.__allfunCall = function (method, args) {
    try {
      console.log('[allfun] call ' + method);
      return callMethod(method, args || []);
    } catch (error) {
      console.log('[allfun] call ' + method + ' threw: ' + (error && error.message));
      return Promise.reject(error);
    }
  };

  if (window.AllFunBridge && AllFunBridge.onReady) {
    AllFunBridge.onReady();
  }
})();
