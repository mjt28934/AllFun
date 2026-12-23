/* Lorebox LNReader plugin host.
 *
 * Runs inside QuickJS (on Android) or Node (in tests). Provides the small slice of
 * the browser + LNReader app runtime that LNReader plugins expect, and bridges
 * network + storage to Kotlin through synchronous global functions:
 *
 *   __lbHttp(method, url, headersJson, body|null, charset|null) -> reply JSON
 *   __lbStore(op, key, value|null) -> string|null
 *   __lbLog(level, message)
 *
 * Every bridge call blocks until done, which lets us ship our own Promise
 * implementation: all plugin code resolves synchronously through it and is
 * flushed by drain() before control returns to the caller. Nothing here depends
 * on the engine's own job queue.
 */
(function (global) {
  'use strict';

  /* ------------------------------------------------------------------ *
   * 1. Microtask queue, fake timers, Promise
   * ------------------------------------------------------------------ */

  var queue = [];
  var timers = [];
  var timerSeq = 1;
  var MAX_STEPS = 4000000;

  function schedule(job) {
    queue.push(job);
  }

  function drain() {
    var steps = 0;
    var ranTimers = 0;
    for (;;) {
      if (queue.length) {
        var job = queue.shift();
        steps++;
        if (steps > MAX_STEPS) throw new Error('The plugin kept running without finishing (too many steps).');
        job();
        continue;
      }
      if (timers.length && ranTimers < 2000) {
        var best = 0;
        for (var i = 1; i < timers.length; i++) {
          if (timers[i].ms < timers[best].ms) best = i;
        }
        var t = timers.splice(best, 1)[0];
        ranTimers++;
        steps++;
        try {
          t.fn.apply(global, t.args);
        } catch (e) {
          logLine('warn', 'timer callback failed: ' + errorText(e));
        }
        continue;
      }
      break;
    }
  }

  function errorText(e) {
    if (e === null || e === undefined) return 'Unknown error';
    if (typeof e === 'string') return e;
    if (typeof e.message === 'string' && e.message) return e.message;
    if (typeof e.name === 'string' && e.name) return e.name;
    try {
      return String(e);
    } catch (_) {
      return 'Unknown error';
    }
  }

  function logLine(level, message) {
    try {
      if (typeof __lbLog === 'function') __lbLog(String(level), String(message));
    } catch (_) {
      /* logging must never break a plugin */
    }
  }

  function setTimeout(fn, ms) {
    var args = Array.prototype.slice.call(arguments, 2);
    var id = timerSeq++;
    timers.push({ id: id, fn: fn, ms: Number(ms) || 0, args: args });
    return id;
  }

  function clearTimeout(id) {
    for (var i = 0; i < timers.length; i++) {
      if (timers[i].id === id) {
        timers.splice(i, 1);
        return;
      }
    }
  }

  function LBPromise(executor) {
    if (!(this instanceof LBPromise)) throw new TypeError("Promise constructor cannot be invoked without 'new'");
    if (typeof executor !== 'function') throw new TypeError('Promise resolver is not a function');
    this._state = 0;
    this._value = undefined;
    this._reactions = [];
    var self = this;
    var done = false;
    function resolve(value) {
      if (done) return;
      done = true;
      resolvePromise(self, value);
    }
    function reject(reason) {
      if (done) return;
      done = true;
      settle(self, 2, reason);
    }
    try {
      executor(resolve, reject);
    } catch (e) {
      reject(e);
    }
  }

  function settle(p, state, value) {
    if (p._state !== 0) return;
    p._state = state;
    p._value = value;
    var list = p._reactions;
    p._reactions = [];
    for (var i = 0; i < list.length; i++) {
      (function (r) {
        schedule(function () {
          runReaction(p, r);
        });
      })(list[i]);
    }
  }

  function resolvePromise(p, value) {
    if (p._state !== 0) return;
    if (value === p) {
      settle(p, 2, new TypeError('Chaining cycle detected for promise'));
      return;
    }
    if (value instanceof LBPromise) {
      value._reactions.push({
        onFulfilled: function (v) {
          return v;
        },
        onRejected: function (e) {
          throw e;
        },
        child: p
      });
      if (value._state !== 0) {
        var list = value._reactions;
        value._reactions = [];
        for (var i = 0; i < list.length; i++) {
          (function (r) {
            schedule(function () {
              runReaction(value, r);
            });
          })(list[i]);
        }
      }
      return;
    }
    if (value !== null && (typeof value === 'object' || typeof value === 'function')) {
      var then;
      try {
        then = value.then;
      } catch (e) {
        settle(p, 2, e);
        return;
      }
      if (typeof then === 'function') {
        /* A foreign thenable (e.g. the engine's native Promise). Its callbacks
         * only run when the engine's own job queue is pumped; if that never
         * happens the invocation reports "did not finish" instead of hanging. */
        var called = false;
        try {
          then.call(
            value,
            function (y) {
              if (called) return;
              called = true;
              resolvePromise(p, y);
            },
            function (r) {
              if (called) return;
              called = true;
              settle(p, 2, r);
            }
          );
        } catch (e) {
          if (!called) {
            called = true;
            settle(p, 2, e);
          }
        }
        return;
      }
    }
    settle(p, 1, value);
  }

  function runReaction(p, r) {
    var cb = p._state === 1 ? r.onFulfilled : r.onRejected;
    if (typeof cb !== 'function') {
      if (r.child) {
        if (p._state === 1) resolvePromise(r.child, p._value);
        else settle(r.child, 2, p._value);
      }
      return;
    }
    var result;
    try {
      result = cb(p._value);
    } catch (e) {
      if (r.child) settle(r.child, 2, e);
      return;
    }
    if (r.child) resolvePromise(r.child, result);
  }

  LBPromise.prototype.then = function (onFulfilled, onRejected) {
    var child = new LBPromise(function () {});
    this._reactions.push({ onFulfilled: onFulfilled, onRejected: onRejected, child: child });
    if (this._state !== 0) {
      var p = this;
      var list = p._reactions;
      p._reactions = [];
      for (var i = 0; i < list.length; i++) {
        (function (r) {
          schedule(function () {
            runReaction(p, r);
          });
        })(list[i]);
      }
    }
    return child;
  };

  LBPromise.prototype['catch'] = function (onRejected) {
    return this.then(undefined, onRejected);
  };

  LBPromise.prototype['finally'] = function (onFinally) {
    if (typeof onFinally !== 'function') return this.then(onFinally, onFinally);
    return this.then(
      function (v) {
        return LBPromise.resolve(onFinally()).then(function () {
          return v;
        });
      },
      function (e) {
        return LBPromise.resolve(onFinally()).then(function () {
          throw e;
        });
      }
    );
  };

  LBPromise.resolve = function (value) {
    if (value instanceof LBPromise) return value;
    return new LBPromise(function (resolve) {
      resolve(value);
    });
  };

  LBPromise.reject = function (reason) {
    return new LBPromise(function (_resolve, reject) {
      reject(reason);
    });
  };

  LBPromise.all = function (items) {
    return new LBPromise(function (resolve, reject) {
      var list;
      try {
        list = Array.prototype.slice.call(items || []);
      } catch (e) {
        reject(e);
        return;
      }
      var n = list.length;
      var out = new Array(n);
      if (!n) {
        resolve(out);
        return;
      }
      var left = n;
      list.forEach(function (item, index) {
        LBPromise.resolve(item).then(function (v) {
          out[index] = v;
          left--;
          if (left === 0) resolve(out);
        }, reject);
      });
    });
  };

  LBPromise.race = function (items) {
    return new LBPromise(function (resolve, reject) {
      var list = Array.prototype.slice.call(items || []);
      if (!list.length) return;
      list.forEach(function (item) {
        LBPromise.resolve(item).then(resolve, reject);
      });
    });
  };

  LBPromise.allSettled = function (items) {
    return LBPromise.all(
      Array.prototype.slice.call(items || []).map(function (item) {
        return LBPromise.resolve(item).then(
          function (value) {
            return { status: 'fulfilled', value: value };
          },
          function (reason) {
            return { status: 'rejected', reason: reason };
          }
        );
      })
    );
  };

  LBPromise.any = function (items) {
    return new LBPromise(function (resolve, reject) {
      var list = Array.prototype.slice.call(items || []);
      if (!list.length) {
        reject(new Error('All promises were rejected'));
        return;
      }
      var left = list.length;
      var errors = [];
      list.forEach(function (item, index) {
        LBPromise.resolve(item).then(resolve, function (e) {
          errors[index] = e;
          left--;
          if (left === 0) reject(new Error('All promises were rejected'));
        });
      });
    });
  };

  global.Promise = LBPromise;
  global.setTimeout = setTimeout;
  global.clearTimeout = clearTimeout;
  global.queueMicrotask = schedule;

  /* ------------------------------------------------------------------ *
   * 2. Small browser helpers: base64, UTF-8, TextEncoder/Decoder
   * ------------------------------------------------------------------ */

  var B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';

  function btoa(input) {
    var s = String(input);
    var out = '';
    for (var i = 0; i < s.length; i += 3) {
      var a = s.charCodeAt(i);
      var b = s.charCodeAt(i + 1);
      var c = s.charCodeAt(i + 2);
      if (a > 255 || b > 255 || c > 255) throw new Error('Invalid character');
      var n = (a << 16) | ((b || 0) << 8) | (c || 0);
      out += B64.charAt((n >> 18) & 63) + B64.charAt((n >> 12) & 63);
      out += i + 1 < s.length ? B64.charAt((n >> 6) & 63) : '=';
      out += i + 2 < s.length ? B64.charAt(n & 63) : '=';
    }
    return out;
  }

  function atob(input) {
    var s = String(input).replace(/[\t\n\f\r ]+/g, '');
    if (s.length % 4 === 0) s = s.replace(/==?$/, '');
    if (s.length % 4 === 1) throw new Error('Invalid character');
    var out = '';
    var buffer = 0;
    var bits = 0;
    for (var i = 0; i < s.length; i++) {
      var idx = B64.indexOf(s.charAt(i));
      if (idx < 0) throw new Error('Invalid character');
      buffer = (buffer << 6) | idx;
      bits += 6;
      if (bits >= 8) {
        bits -= 8;
        out += String.fromCharCode((buffer >> bits) & 255);
      }
    }
    return out;
  }

  function utf8Encode(str) {
    var s = String(str);
    var out = [];
    for (var i = 0; i < s.length; i++) {
      var code = s.charCodeAt(i);
      if (code >= 0xd800 && code <= 0xdbff && i + 1 < s.length) {
        var next = s.charCodeAt(i + 1);
        if (next >= 0xdc00 && next <= 0xdfff) {
          code = 0x10000 + ((code - 0xd800) << 10) + (next - 0xdc00);
          i++;
        }
      }
      if (code < 0x80) out.push(code);
      else if (code < 0x800) out.push(0xc0 | (code >> 6), 0x80 | (code & 63));
      else if (code < 0x10000) out.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 63), 0x80 | (code & 63));
      else out.push(0xf0 | (code >> 18), 0x80 | ((code >> 12) & 63), 0x80 | ((code >> 6) & 63), 0x80 | (code & 63));
    }
    return out;
  }

  function utf8Decode(bytes) {
    var out = '';
    var i = 0;
    var n = bytes.length;
    while (i < n) {
      var b = bytes[i++];
      var code;
      if (b < 0x80) code = b;
      else if (b >= 0xc0 && b < 0xe0 && i < n) code = ((b & 31) << 6) | (bytes[i++] & 63);
      else if (b >= 0xe0 && b < 0xf0 && i + 1 < n) code = ((b & 15) << 12) | ((bytes[i++] & 63) << 6) | (bytes[i++] & 63);
      else if (b >= 0xf0 && b < 0xf8 && i + 2 < n) {
        code = ((b & 7) << 18) | ((bytes[i++] & 63) << 12) | ((bytes[i++] & 63) << 6) | (bytes[i++] & 63);
      } else {
        code = 0xfffd;
      }
      if (code > 0xffff) {
        code -= 0x10000;
        out += String.fromCharCode(0xd800 + (code >> 10), 0xdc00 + (code & 1023));
      } else {
        out += String.fromCharCode(code);
      }
    }
    return out;
  }

  function addGetter(proto, name, fn) {
    Object.defineProperty(proto, name, { get: fn, configurable: true, enumerable: true });
  }

  function TextEncoder() {}
  TextEncoder.prototype.encoding = 'utf-8';
  TextEncoder.prototype.encode = function (str) {
    return new Uint8Array(utf8Encode(str));
  };
  addGetter(TextEncoder.prototype, 'encodeInto', function () {
    return undefined;
  });

  function TextDecoder(label) {
    this.encoding = String(label || 'utf-8').toLowerCase();
  }
  TextDecoder.prototype.decode = function (input) {
    if (input === undefined || input === null) return '';
    if (input instanceof Uint8Array || input instanceof ArrayBuffer || ArrayBuffer.isView(input)) {
      var bytes = input instanceof Uint8Array ? input : new Uint8Array(input.buffer || input);
      return utf8Decode(bytes);
    }
    return '';
  };

  global.TextEncoder = TextEncoder;
  global.TextDecoder = TextDecoder;
  global.btoa = btoa;
  global.atob = atob;

  /* ------------------------------------------------------------------ *
   * 3. URLSearchParams + URL
   * ------------------------------------------------------------------ */

  function formEncode(s) {
    return encodeURIComponent(String(s))
      .replace(/[!'()~]/g, function (c) {
        return '%' + c.charCodeAt(0).toString(16).toUpperCase();
      })
      .replace(/%20/g, '+');
  }

  function formDecode(s) {
    s = String(s).replace(/\+/g, ' ');
    try {
      return decodeURIComponent(s);
    } catch (e) {
      return s;
    }
  }

  function URLSearchParams(init) {
    if (!(this instanceof URLSearchParams)) throw new TypeError("URLSearchParams constructor requires 'new'");
    this._list = [];
    if (init === undefined || init === null) return;
    if (typeof init === 'string') {
      var s = init.charAt(0) === '?' ? init.slice(1) : init;
      if (!s) return;
      var parts = s.split('&');
      for (var i = 0; i < parts.length; i++) {
        if (!parts[i]) continue;
        var eq = parts[i].indexOf('=');
        if (eq < 0) this._list.push([formDecode(parts[i]), '']);
        else this._list.push([formDecode(parts[i].slice(0, eq)), formDecode(parts[i].slice(eq + 1))]);
      }
    } else if (init instanceof URLSearchParams) {
      for (var j = 0; j < init._list.length; j++) this._list.push([init._list[j][0], init._list[j][1]]);
    } else if (typeof init === 'object') {
      if (Object.prototype.toString.call(init) === '[object Array]') {
        for (var k = 0; k < init.length; k++) this.append(init[k][0], init[k][1]);
      } else {
        var keys = Object.keys(init);
        for (var m = 0; m < keys.length; m++) this.append(keys[m], init[keys[m]]);
      }
    }
  }
  URLSearchParams.prototype.append = function (name, value) {
    this._list.push([String(name), String(value)]);
  };
  URLSearchParams.prototype['delete'] = function (name) {
    name = String(name);
    this._list = this._list.filter(function (p) {
      return p[0] !== name;
    });
  };
  URLSearchParams.prototype.get = function (name) {
    name = String(name);
    for (var i = 0; i < this._list.length; i++) if (this._list[i][0] === name) return this._list[i][1];
    return null;
  };
  URLSearchParams.prototype.getAll = function (name) {
    name = String(name);
    return this._list
      .filter(function (p) {
        return p[0] === name;
      })
      .map(function (p) {
        return p[1];
      });
  };
  URLSearchParams.prototype.has = function (name) {
    return this.get(name) !== null;
  };
  URLSearchParams.prototype.set = function (name, value) {
    name = String(name);
    value = String(value);
    var found = false;
    var out = [];
    for (var i = 0; i < this._list.length; i++) {
      if (this._list[i][0] === name) {
        if (!found) {
          out.push([name, value]);
          found = true;
        }
      } else out.push(this._list[i]);
    }
    if (!found) out.push([name, value]);
    this._list = out;
  };
  URLSearchParams.prototype.sort = function () {
    this._list.sort(function (a, b) {
      return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0;
    });
  };
  URLSearchParams.prototype.forEach = function (cb, thisArg) {
    for (var i = 0; i < this._list.length; i++) cb.call(thisArg, this._list[i][1], this._list[i][0], this);
  };
  URLSearchParams.prototype.keys = function () {
    return this._list.map(function (p) {
      return p[0];
    });
  };
  URLSearchParams.prototype.values = function () {
    return this._list.map(function (p) {
      return p[1];
    });
  };
  URLSearchParams.prototype.entries = function () {
    return this._list.map(function (p) {
      return [p[0], p[1]];
    });
  };
  URLSearchParams.prototype.toString = function () {
    var out = [];
    for (var i = 0; i < this._list.length; i++) out.push(formEncode(this._list[i][0]) + '=' + formEncode(this._list[i][1]));
    return out.join('&');
  };
  if (typeof Symbol !== 'undefined' && Symbol.iterator) {
    URLSearchParams.prototype[Symbol.iterator] = function () {
      return this.entries();
    };
  }
  addGetter(URLSearchParams.prototype, 'size', function () {
    return this._list.length;
  });

  var SPECIAL_SCHEMES = { http: 1, https: 1, ws: 1, wss: 1, ftp: 1 };

  function stripC0(s) {
    return String(s).replace(/^[\u0000-\u0020]+|[\u0000-\u0020]+$/g, '');
  }

  function removeDotSegments(path) {
    var input = path;
    var output = [];
    while (input.length) {
      if (input.indexOf('../') === 0) input = input.slice(3);
      else if (input.indexOf('./') === 0) input = input.slice(2);
      else if (input.indexOf('/./') === 0) input = '/' + input.slice(3);
      else if (input === '/.') input = '/';
      else if (input.indexOf('/../') === 0) {
        input = '/' + input.slice(4);
        output.pop();
      } else if (input === '/..') {
        input = '/';
        output.pop();
      } else if (input === '.' || input === '..') input = '';
      else {
        var next = input.indexOf('/', 1);
        var seg;
        if (next < 0) {
          seg = input;
          input = '';
        } else {
          seg = input.slice(0, next);
          input = input.slice(next);
        }
        output.push(seg);
      }
    }
    return output.join('');
  }

  var URL_RE = /^([a-zA-Z][a-zA-Z0-9+.\-]*):(\/\/)?([^\/?#]*)?([^?#]*)(\?[^#]*)?(#[\s\S]*)?$/;

  function splitAuthority(auth, parts) {
    var at = auth.lastIndexOf('@');
    if (at >= 0) {
      var info = auth.slice(0, at);
      auth = auth.slice(at + 1);
      var colon = info.indexOf(':');
      if (colon >= 0) {
        parts.username = info.slice(0, colon);
        parts.password = info.slice(colon + 1);
      } else parts.username = info;
    }
    var host = auth;
    var port = '';
    if (host.charAt(0) === '[') {
      var close = host.indexOf(']');
      if (close >= 0) {
        var rest = host.slice(close + 1);
        host = host.slice(0, close + 1);
        if (rest.charAt(0) === ':') port = rest.slice(1);
      }
    } else {
      var c = host.lastIndexOf(':');
      if (c >= 0) {
        port = host.slice(c + 1);
        host = host.slice(0, c);
      }
    }
    parts.host = host.toLowerCase();
    parts.port = port.replace(/[^0-9]/g, '');
  }

  function parseAbsoluteUrl(text) {
    var m = URL_RE.exec(text);
    if (!m) return null;
    var parts = {
      scheme: m[1].toLowerCase(),
      hasAuth: !!m[2],
      username: '',
      password: '',
      host: '',
      port: '',
      path: m[4] || '',
      query: m[5] ? m[5].slice(1) : '',
      hash: m[6] ? m[6].slice(1) : ''
    };
    if (parts.hasAuth) splitAuthority(m[3] || '', parts);
    if (SPECIAL_SCHEMES[parts.scheme] && parts.hasAuth && parts.path === '') parts.path = '/';
    return parts;
  }

  function resolveParts(base, rel) {
    var text = stripC0(rel);
    var hashAt = text.indexOf('#');
    var hash;
    if (hashAt >= 0) {
      hash = text.slice(hashAt + 1);
      text = text.slice(0, hashAt);
    }
    var queryAt = text.indexOf('?');
    var query;
    if (queryAt >= 0) {
      query = text.slice(queryAt + 1);
      text = text.slice(0, queryAt);
    }
    if (/^[a-zA-Z][a-zA-Z0-9+.\-]*:/.test(text)) {
      var abs = parseAbsoluteUrl(text + (query !== undefined ? '?' + query : '') + (hash !== undefined ? '#' + hash : ''));
      if (abs && !abs.hasAuth && SPECIAL_SCHEMES[abs.scheme]) {
        /* "https:foo" style: treat as relative path on the same host like browsers do */
      } else return abs;
    }
    var out = {
      scheme: base.scheme,
      hasAuth: base.hasAuth || text.slice(0, 2) === '//',
      username: '',
      password: '',
      host: base.host,
      port: base.port,
      path: '',
      query: '',
      hash: hash !== undefined ? hash : ''
    };
    if (text.slice(0, 2) === '//') {
      out.username = '';
      out.password = '';
      var tmp = { username: '', password: '', host: '', port: '' };
      splitAuthority(text.slice(2), tmp);
      out.username = tmp.username;
      out.password = tmp.password;
      out.host = tmp.host;
      out.port = tmp.port;
      out.path = '/';
      out.query = query !== undefined ? query : '';
      return out;
    }
    out.username = base.username;
    out.password = base.password;
    if (text === '') {
      out.path = base.path;
      out.query = query !== undefined ? query : base.query;
      return out;
    }
    if (text.charAt(0) === '/') {
      out.path = removeDotSegments(text);
      out.query = query !== undefined ? query : '';
      return out;
    }
    var basePath = base.path;
    if (base.hasAuth && !basePath) basePath = '/';
    var slash = basePath.lastIndexOf('/');
    out.path = removeDotSegments(basePath.slice(0, slash + 1) + text);
    out.query = query !== undefined ? query : '';
    return out;
  }

  function URL(input, base) {
    if (!(this instanceof URL)) throw new TypeError("URL constructor requires 'new'");
    if (arguments.length > 1 && base !== undefined) {
      var b = typeof base === 'string' || (base && base.href) ? String(base && base.href ? base.href : base) : String(base);
      var bp = parseAbsoluteUrl(stripC0(b));
      if (!bp) throw new TypeError('Invalid base URL');
      this._p = resolveParts(bp, String(input));
    } else {
      this._p = parseAbsoluteUrl(stripC0(String(input)));
    }
    if (!this._p || !this._p.scheme) throw new TypeError('Invalid URL: ' + String(input));
    if (SPECIAL_SCHEMES[this._p.scheme] && this._p.hasAuth && !this._p.path) this._p.path = '/';
    this._sp = null;
  }

  URL.prototype._query = function () {
    return this._sp ? this._sp.toString() : this._p.query;
  };
  addGetter(URL.prototype, 'href', function () {
    var p = this._p;
    var q = this._query();
    var auth = '';
    if (p.hasAuth) {
      auth = '//';
      if (p.username || p.password) auth += (p.username || '') + (p.password ? ':' + p.password : '') + '@';
      auth += p.host + (p.port ? ':' + p.port : '');
    }
    return p.scheme + ':' + auth + p.path + (q ? '?' + q : '') + (p.hash ? '#' + p.hash : '');
  });
  addGetter(URL.prototype, 'origin', function () {
    var p = this._p;
    if (!p.hasAuth || !SPECIAL_SCHEMES[p.scheme]) return 'null';
    return p.scheme + '://' + p.host + (p.port ? ':' + p.port : '');
  });
  addGetter(URL.prototype, 'protocol', function () {
    return this._p.scheme + ':';
  });
  addGetter(URL.prototype, 'host', function () {
    return this._p.host + (this._p.port ? ':' + this._p.port : '');
  });
  addGetter(URL.prototype, 'hostname', function () {
    return this._p.host;
  });
  addGetter(URL.prototype, 'port', function () {
    return this._p.port;
  });
  addGetter(URL.prototype, 'pathname', function () {
    return this._p.path;
  });
  addGetter(URL.prototype, 'search', function () {
    var q = this._query();
    return q ? '?' + q : '';
  });
  addGetter(URL.prototype, 'hash', function () {
    return this._p.hash ? '#' + this._p.hash : '';
  });
  addGetter(URL.prototype, 'searchParams', function () {
    if (!this._sp) this._sp = new URLSearchParams(this._p.query);
    return this._sp;
  });
  addGetter(URL.prototype, 'username', function () {
    return this._p.username;
  });
  addGetter(URL.prototype, 'password', function () {
    return this._p.password;
  });
  URL.prototype.toString = function () {
    return this.href;
  };
  URL.prototype.toJSON = function () {
    return this.href;
  };

  global.URL = URL;
  global.URLSearchParams = URLSearchParams;

  /* ------------------------------------------------------------------ *
   * 4. Headers, FormData, Blob, FileReader, AbortController
   * ------------------------------------------------------------------ */

  function Headers(init) {
    if (!(this instanceof Headers)) throw new TypeError("Headers constructor requires 'new'");
    this._map = {};
    if (!init) return;
    if (init instanceof Headers) {
      var self = this;
      init.forEach(function (value, name) {
        self.append(name, value);
      });
    } else if (Object.prototype.toString.call(init) === '[object Array]') {
      for (var i = 0; i < init.length; i++) this.append(init[i][0], init[i][1]);
    } else if (typeof init === 'object') {
      var keys = Object.keys(init);
      for (var k = 0; k < keys.length; k++) this.append(keys[k], init[keys[k]]);
    }
  }
  Headers.prototype.append = function (name, value) {
    var key = String(name).toLowerCase();
    var v = String(value).replace(/^[\t\n\r ]+|[\t\n\r ]+$/g, '');
    if (this._map[key]) this._map[key].value += ', ' + v;
    else this._map[key] = { name: String(name), value: v };
  };
  Headers.prototype.set = function (name, value) {
    var key = String(name).toLowerCase();
    this._map[key] = { name: String(name), value: String(value).replace(/^[\t\n\r ]+|[\t\n\r ]+$/g, '') };
  };
  Headers.prototype.get = function (name) {
    var e = this._map[String(name).toLowerCase()];
    return e ? e.value : null;
  };
  Headers.prototype.has = function (name) {
    return !!this._map[String(name).toLowerCase()];
  };
  Headers.prototype['delete'] = function (name) {
    delete this._map[String(name).toLowerCase()];
  };
  Headers.prototype.forEach = function (cb, thisArg) {
    for (var key in this._map) cb.call(thisArg, this._map[key].value, key, this);
  };
  Headers.prototype.keys = function () {
    return Object.keys(this._map);
  };
  Headers.prototype.values = function () {
    var self = this;
    return Object.keys(this._map).map(function (k) {
      return self._map[k].value;
    });
  };
  Headers.prototype.entries = function () {
    var self = this;
    return Object.keys(this._map).map(function (k) {
      return [k, self._map[k].value];
    });
  };
  if (typeof Symbol !== 'undefined' && Symbol.iterator) {
    Headers.prototype[Symbol.iterator] = function () {
      return this.entries();
    };
  }

  function toPlainHeaders(headers) {
    var out = {};
    if (!headers) return out;
    if (headers instanceof Headers) {
      headers.forEach(function (value, name) {
        out[name] = value;
      });
    } else if (Object.prototype.toString.call(headers) === '[object Array]') {
      for (var i = 0; i < headers.length; i++) out[headers[i][0]] = headers[i][1];
    } else if (typeof headers === 'object') {
      var keys = Object.keys(headers);
      for (var k = 0; k < keys.length; k++) {
        if (headers[keys[k]] !== undefined && headers[keys[k]] !== null) out[keys[k]] = String(headers[keys[k]]);
      }
    }
    return out;
  }

  function headerValue(headers, name) {
    if (!headers) return undefined;
    if (headers instanceof Headers) {
      var v = headers.get(name);
      return v === null ? undefined : v;
    }
    var wanted = name.toLowerCase();
    var found;
    var keys = Object.keys(headers);
    for (var i = 0; i < keys.length; i++) {
      if (keys[i].toLowerCase() === wanted && headers[keys[i]] !== undefined) found = headers[keys[i]];
    }
    return found;
  }

  function FormData() {
    if (!(this instanceof FormData)) throw new TypeError("FormData constructor requires 'new'");
    this._entries = [];
  }
  FormData.prototype.append = function (name, value, filename) {
    if (value && value._isLBBlob) {
      var copy = new LBBlob([value._text], { type: value.type });
      copy._b64 = value._b64;
      copy.name = filename || value.name || 'blob';
      this._entries.push([String(name), copy]);
    } else this._entries.push([String(name), String(value)]);
  };
  FormData.prototype.set = function (name, value, filename) {
    name = String(name);
    this._entries = this._entries.filter(function (e) {
      return e[0] !== name;
    });
    this.append(name, value, filename);
  };
  FormData.prototype.get = function (name) {
    name = String(name);
    for (var i = 0; i < this._entries.length; i++) if (this._entries[i][0] === name) return this._entries[i][1];
    return null;
  };
  FormData.prototype.getAll = function (name) {
    name = String(name);
    return this._entries
      .filter(function (e) {
        return e[0] === name;
      })
      .map(function (e) {
        return e[1];
      });
  };
  FormData.prototype.has = function (name) {
    return this.get(name) !== null;
  };
  FormData.prototype['delete'] = function (name) {
    name = String(name);
    this._entries = this._entries.filter(function (e) {
      return e[0] !== name;
    });
  };
  FormData.prototype.forEach = function (cb, thisArg) {
    for (var i = 0; i < this._entries.length; i++) cb.call(thisArg, this._entries[i][1], this._entries[i][0], this);
  };
  FormData.prototype._serialize = function () {
    var boundary = '----LoreboxFormBoundary' + Math.random().toString(16).slice(2) + Date.now().toString(16);
    var out = '';
    for (var i = 0; i < this._entries.length; i++) {
      var name = this._entries[i][0].replace(/"/g, '%22').replace(/\r/g, '%0D').replace(/\n/g, '%0A');
      var value = this._entries[i][1];
      out += '--' + boundary + '\r\n';
      if (value && value._isLBBlob) {
        var fname = String(value.name || 'blob').replace(/"/g, '%22').replace(/\r/g, '%0D').replace(/\n/g, '%0A');
        out += 'Content-Disposition: form-data; name="' + name + '"; filename="' + fname + '"\r\n';
        out += 'Content-Type: ' + (value.type || 'application/octet-stream') + '\r\n\r\n';
        out += value._rawString() + '\r\n';
      } else {
        out += 'Content-Disposition: form-data; name="' + name + '"\r\n\r\n' + String(value) + '\r\n';
      }
    }
    out += '--' + boundary + '--\r\n';
    return { body: out, contentType: 'multipart/form-data; boundary=' + boundary };
  };

  function LBBlob(parts, options) {
    this._isLBBlob = true;
    this._text = (parts || []).join('');
    this._b64 = null;
    this.type = (options && options.type) || '';
    this.size = this._text.length;
    this.name = '';
  }
  LBBlob.prototype._rawString = function () {
    return this._b64 !== null ? atob(this._b64) : this._text;
  };
  LBBlob.prototype.text = function () {
    var self = this;
    return LBPromise.resolve(self._text);
  };
  LBBlob.prototype.arrayBuffer = function () {
    var bytes = utf8Encode(this._rawString());
    var buf = new ArrayBuffer(bytes.length);
    var view = new Uint8Array(buf);
    for (var i = 0; i < bytes.length; i++) view[i] = bytes[i];
    return LBPromise.resolve(buf);
  };
  LBBlob.prototype.slice = function (start, end) {
    return new LBBlob([this._text.slice(start, end)], { type: this.type });
  };

  function FileReader() {
    this.result = null;
    this.onloadend = null;
    this.onerror = null;
    this.onabort = null;
    this.onload = null;
    this._finish = function (value) {
      var self = this;
      self.result = value;
      schedule(function () {
        if (typeof self.onload === 'function') self.onload();
        if (typeof self.onloadend === 'function') self.onloadend();
      });
    };
  }
  FileReader.prototype.readAsText = function (blob, encoding) {
    var text = blob && blob._text !== undefined ? blob._text : String(blob);
    this._finish(text);
  };
  FileReader.prototype.readAsDataURL = function (blob) {
    var type = (blob && blob.type) || 'application/octet-stream';
    var data;
    if (blob && blob._b64 !== null && blob._b64 !== undefined) data = blob._b64;
    else data = btoa(blob && blob._rawString ? blob._rawString() : String(blob || ''));
    this._finish('data:' + type + ';base64,' + data);
  };
  FileReader.prototype.readAsArrayBuffer = function (blob) {
    var bytes = utf8Encode(blob && blob._rawString ? blob._rawString() : String(blob || ''));
    var buf = new ArrayBuffer(bytes.length);
    var view = new Uint8Array(buf);
    for (var i = 0; i < bytes.length; i++) view[i] = bytes[i];
    this._finish(buf);
  };

  function AbortController() {
    var listeners = [];
    this.signal = {
      aborted: false,
      reason: undefined,
      addEventListener: function (type, fn) {
        if (type === 'abort' && typeof fn === 'function') listeners.push(fn);
      },
      removeEventListener: function (type, fn) {
        var at = listeners.indexOf(fn);
        if (at >= 0) listeners.splice(at, 1);
      }
    };
    this.abort = function () {
      if (this.signal.aborted) return;
      this.signal.aborted = true;
      var copy = listeners.slice();
      listeners.length = 0;
      for (var i = 0; i < copy.length; i++) {
        try {
          copy[i].call(this.signal, { type: 'abort' });
        } catch (_) {
          /* ignore */
        }
      }
    };
  }

  global.Headers = Headers;
  global.FormData = FormData;
  global.Blob = LBBlob;
  global.FileReader = FileReader;
  global.AbortController = AbortController;

  /* ------------------------------------------------------------------ *
   * 5. Response + fetch + LNReader fetch helpers
   * ------------------------------------------------------------------ */

  var DEFAULT_UA =
    'Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36';

  function LBResponse(info) {
    this._info = info;
    this.status = info.status;
    this.ok = info.status >= 200 && info.status < 300;
    this.statusText = info.statusText || '';
    this.url = info.url || '';
    this.redirected = !!info.redirected;
    this.headers = new Headers(info.headers || {});
    this.type = 'basic';
    this.bodyUsed = false;
    if (info.binary) {
      this._text = null;
      this._b64 = info.body === null || info.body === undefined ? '' : String(info.body);
    } else {
      this._text = info.body === null || info.body === undefined ? '' : String(info.body);
      this._b64 = null;
    }
  }
  LBResponse.prototype._getText = function () {
    if (this._text === null) this._text = this._b64 ? atob(this._b64) : '';
    return this._text;
  };
  LBResponse.prototype.text = function () {
    var self = this;
    this.bodyUsed = true;
    return new LBPromise(function (resolve) {
      resolve(self._getText());
    });
  };
  LBResponse.prototype.json = function () {
    var self = this;
    this.bodyUsed = true;
    return new LBPromise(function (resolve) {
      resolve(JSON.parse(self._getText()));
    });
  };
  LBResponse.prototype.blob = function () {
    var self = this;
    this.bodyUsed = true;
    return new LBPromise(function (resolve) {
      var blob = new LBBlob([self._getText()], { type: self.headers.get('content-type') || '' });
      if (self._b64 !== null) blob._b64 = self._b64;
      resolve(blob);
    });
  };
  LBResponse.prototype.arrayBuffer = function () {
    return this.blob().then(function (blob) {
      return blob.arrayBuffer();
    });
  };
  LBResponse.prototype.clone = function () {
    return new LBResponse(this._info);
  };

  function lbFetch(input, init) {
    return new LBPromise(function (resolve, reject) {
      var url;
      try {
        url = typeof input === 'string' ? input : input && typeof input.href === 'string' ? input.href : String(input);
      } catch (e) {
        reject(new TypeError('Invalid URL'));
        return;
      }
      if (!/^https?:\/\//i.test(url)) {
        reject(new TypeError('URL scheme not supported: ' + url));
        return;
      }
      init = init || {};
      var method = String(init.method || 'GET').toUpperCase();
      var headers = toPlainHeaders(init.headers);
      var body = init.body;
      var payload = null;
      if (body !== undefined && body !== null && method !== 'GET' && method !== 'HEAD') {
        if (body instanceof FormData) {
          var serialized = body._serialize();
          payload = serialized.body;
          headers['Content-Type'] = serialized.contentType;
        } else if (typeof body === 'string') {
          payload = body;
        } else if (body && body._isLBBlob) {
          payload = body._rawString();
        } else if (body instanceof URLSearchParams) {
          payload = body.toString();
          if (!headerValue(headers, 'Content-Type')) headers['Content-Type'] = 'application/x-www-form-urlencoded;charset=UTF-8';
        } else if (body instanceof ArrayBuffer || ArrayBuffer.isView(body)) {
          payload = utf8Decode(body instanceof Uint8Array ? body : new Uint8Array(body.buffer || body));
        } else {
          payload = String(body);
        }
      }
      var raw;
      try {
        raw = __lbHttp(method, url, JSON.stringify(headers), payload, init.__charset ? String(init.__charset) : null);
      } catch (e) {
        reject(new TypeError('Network request failed: ' + errorText(e)));
        return;
      }
      var info;
      try {
        info = JSON.parse(raw);
      } catch (e) {
        reject(new TypeError('Network request failed: invalid bridge reply'));
        return;
      }
      if (!info || !info.ok) {
        reject(new TypeError('Network request failed: ' + ((info && info.error) || 'unknown error')));
        return;
      }
      resolve(new LBResponse(info));
    });
  }

  function makeInit(init) {
    var defaultHeaders = {
      Connection: 'keep-alive',
      Accept: '*/*',
      'Accept-Language': '*',
      'Sec-Fetch-Mode': 'cors',
      'Accept-Encoding': 'gzip, deflate',
      'Cache-Control': 'max-age=0',
      'User-Agent': DEFAULT_UA
    };
    if (init && init.headers) {
      if (init.headers instanceof Headers) {
        if (!init.headers.get('User-Agent')) init.headers.set('User-Agent', DEFAULT_UA);
      } else {
        var merged = {};
        var keys = Object.keys(defaultHeaders);
        for (var i = 0; i < keys.length; i++) merged[keys[i]] = defaultHeaders[keys[i]];
        var given = toPlainHeaders(init.headers);
        var gkeys = Object.keys(given);
        for (var k = 0; k < gkeys.length; k++) merged[gkeys[k]] = given[gkeys[k]];
        init.headers = merged;
      }
    } else {
      var copy = {};
      if (init) {
        var ikeys = Object.keys(init);
        for (var j = 0; j < ikeys.length; j++) copy[ikeys[j]] = init[ikeys[j]];
      }
      copy.headers = defaultHeaders;
      init = copy;
    }
    return init;
  }

  function fetchApi(url, init) {
    return new LBPromise(function (resolve, reject) {
      try {
        lbFetch(url, makeInit(init)).then(resolve, reject);
      } catch (e) {
        reject(e);
      }
    });
  }

  function fetchText(url, init, encoding) {
    return new LBPromise(function (resolve) {
      try {
        var requestInit = makeInit(init);
        if (encoding) requestInit.__charset = encoding;
        lbFetch(url, requestInit).then(
          function (res) {
            if (!res.ok) return '';
            return res.text();
          }
        ).then(
          function (text) {
            resolve(text === undefined || text === null ? '' : text);
          },
          function () {
            resolve('');
          }
        );
      } catch (e) {
        resolve('');
      }
    });
  }

  function fetchProto() {
    return LBPromise.reject(new Error('This source needs protobuf requests, which Lorebox does not support yet.'));
  }

  function fetchViaWebview() {
    return LBPromise.reject(new Error('This source needs an in-app web view to load, which Lorebox does not support yet.'));
  }

  global.fetch = lbFetch;
  global.Response = LBResponse;

  /* ------------------------------------------------------------------ *
   * 6. LNReader shared libraries
   * ------------------------------------------------------------------ */

  var libs = global.__lbLibsRaw || {};
  var cheerioLib = libs.cheerio || {};
  var dayjsLib = libs.dayjs;
  if (dayjsLib && typeof dayjsLib !== 'function' && dayjsLib.default) dayjsLib = dayjsLib.default;

  var NovelStatus = {
    Unknown: 'Unknown',
    Ongoing: 'Ongoing',
    Completed: 'Completed',
    Licensed: 'Licensed',
    PublishingFinished: 'Publishing Finished',
    Cancelled: 'Cancelled',
    OnHiatus: 'On Hiatus',
    STUB: 'STUB',
    Inactive: 'Inactive'
  };

  var FilterTypes = {
    TextInput: 'Text',
    Picker: 'Picker',
    CheckboxGroup: 'Checkbox',
    Switch: 'Switch',
    ExcludableCheckboxGroup: 'XCheckbox',
    MultiText: 'MultiText'
  };

  var DefaultCover = 'https://github.com/lnreader/lnreader-plugins/blob/master/public/static/coverNotAvailable.webp?raw=true';

  var PluginErrorCodes = {
    Captcha: 'Captcha error, please open in webview',
    Cloudflare: 'Cloudflare is blocking requests. Try again later.',
    RateLimited: 'Too many requests (429). Please try again later.',
    NotFound: 'Content not found (404), it may have been removed from this source.',
    NovelNotFound: 'Novel not found (404), it may have been removed from this source.',
    ChapterNotFound: 'Chapter not found (404), it may have been removed from this source.',
    AuthRequired: 'Authentication required. Please log in via WebView.',
    EmptyContent: 'No readable content was found.',
    InvalidResponse: 'Invalid response from source.',
    NetworkError: 'Could not reach site, please try to open in webview.'
  };

  var PLUGIN_ERROR_CODE_LIST = Object.keys(PluginErrorCodes).map(function (k) {
    return PluginErrorCodes[k];
  });

  var STATUS_TO_CODE = {};
  STATUS_TO_CODE[401] = PluginErrorCodes.AuthRequired;
  STATUS_TO_CODE[403] = PluginErrorCodes.Cloudflare;
  STATUS_TO_CODE[404] = PluginErrorCodes.NotFound;
  STATUS_TO_CODE[429] = PluginErrorCodes.RateLimited;
  STATUS_TO_CODE[503] = PluginErrorCodes.Cloudflare;

  var CHALLENGE_TITLES = [
    'bot verification',
    'you are being redirected...',
    'un instant...',
    'one moment...',
    'just a moment...',
    'redirecting...',
    'attention required! | cloudflare'
  ];

  var APP_STORE_URL_RE = /^https?:\/\/(?:play\.google\.com|apps\.apple\.com)(?:[/?#]|$)/i;

  function isAppStoreRedirect(url) {
    return !!(url && APP_STORE_URL_RE.test(url));
  }

  function hostnameBase(url) {
    var m = /^https?:\/\/([^\/?#]+)/i.exec(url || '');
    var host = (m ? m[1] : '').toLowerCase().replace(/^www\./, '');
    if (!host) return '';
    var parts = host.split('.');
    if (parts.length > 1) parts.pop();
    return parts.join('.');
  }

  function createPluginError(code, options) {
    options = options || {};
    var error = new Error(options.message || code);
    error.name = 'PluginError';
    error.code = code;
    if (options.status !== undefined) error.status = options.status;
    if (options.url) error.url = options.url;
    return error;
  }

  function httpError(status, message, url) {
    var code = STATUS_TO_CODE[status] || PluginErrorCodes.NetworkError;
    var fallback = code === PluginErrorCodes.NetworkError && status ? 'Could not reach site (' + status + '), please try to open in webview.' : code;
    return createPluginError(code, { status: status, message: message || fallback, url: url });
  }

  function checkResponse(response, options) {
    options = options || {};
    if (response.ok || (options.search && response.status === 404)) return response;
    if (response.status === 404 && options.notFoundCode) {
      throw createPluginError(options.notFoundCode, { status: 404, message: options.message, url: response.url || undefined });
    }
    throw httpError(response.status, options.message, response.url || undefined);
  }

  function isChallengeHtml(html, requestUrl, responseUrl) {
    if (isAppStoreRedirect(responseUrl)) return false;
    if (requestUrl && responseUrl) {
      var a = hostnameBase(requestUrl);
      var b = hostnameBase(responseUrl);
      if (a && b && a !== b) return true;
    }
    var m = /<title[^>]*>([^<]*)<\/title>/i.exec(html || '');
    var title = m ? m[1].replace(/^\s+|\s+$/g, '').toLowerCase() : '';
    if (!title) return false;
    return CHALLENGE_TITLES.indexOf(title) !== -1 || /\bcloudflare\b/i.test(title);
  }

  function assertNoChallenge(html, requestUrl, responseUrl, message) {
    if (isAppStoreRedirect(responseUrl)) {
      throw createPluginError(PluginErrorCodes.InvalidResponse, {
        message: message || 'Site redirected to an app store; content is unavailable on the web.',
        url: responseUrl
      });
    }
    if (isChallengeHtml(html, requestUrl, responseUrl)) {
      throw createPluginError(PluginErrorCodes.Captcha, { status: 403, message: message, url: responseUrl || requestUrl });
    }
  }

  function isPluginError(error) {
    if (!(error instanceof Error)) return false;
    var code = error.code;
    return typeof code === 'string' && PLUGIN_ERROR_CODE_LIST.indexOf(code) !== -1;
  }

  var pluginErrorLib = {
    PluginError: PluginErrorCodes,
    createPluginError: createPluginError,
    httpError: httpError,
    checkResponse: checkResponse,
    isChallengeHtml: isChallengeHtml,
    assertNoChallenge: assertNoChallenge,
    isPluginError: isPluginError
  };

  /* Storage: one bridge key per (plugin, bucket, key). */

  var DB_MARK = '_DB_';
  var LOCAL_MARK = '_LocalStorage';
  var SESSION_MARK = '_SessionStorage';

  function bridgeStore(op, key, value) {
    var out = __lbStore(op, key, value === undefined ? null : value);
    return out === undefined ? null : out;
  }

  function Storage(pluginID) {
    this._prefix = pluginID + DB_MARK;
  }
  Storage.prototype.set = function (key, value, expires) {
    var item = {
      created: new Date(),
      value: value,
      expires: expires instanceof Date ? expires.getTime() : expires
    };
    bridgeStore('set', this._prefix + key, JSON.stringify(item));
  };
  Storage.prototype.get = function (key, raw) {
    var stored = bridgeStore('get', this._prefix + key, null);
    if (stored === null || stored === undefined || stored === '') return undefined;
    var item;
    try {
      item = JSON.parse(stored);
    } catch (e) {
      return undefined;
    }
    if (item.expires) {
      if (Date.now() > item.expires) {
        this['delete'](key);
        return undefined;
      }
      if (raw) item.expires = new Date(item.expires).getTime();
    }
    return raw ? item : item.value;
  };
  Storage.prototype['delete'] = function (key) {
    bridgeStore('del', this._prefix + key, null);
  };
  Storage.prototype.getAllKeys = function () {
    var all = [];
    try {
      all = JSON.parse(bridgeStore('keys', '', null) || '[]');
    } catch (e) {
      all = [];
    }
    var prefix = this._prefix;
    var out = [];
    for (var i = 0; i < all.length; i++) {
      if (all[i].indexOf(prefix) === 0) out.push(all[i].slice(prefix.length));
    }
    return out;
  };
  Storage.prototype.clearAll = function () {
    var keys = this.getAllKeys();
    for (var i = 0; i < keys.length; i++) this['delete'](keys[i]);
  };

  function readBucket(pluginID, mark) {
    var data = bridgeStore('get', pluginID + mark, null);
    if (data === null || data === undefined || data === '') return undefined;
    try {
      return JSON.parse(data);
    } catch (e) {
      return undefined;
    }
  }
  function LocalStorage(pluginID) {
    this._id = pluginID;
  }
  LocalStorage.prototype.get = function () {
    return readBucket(this._id, LOCAL_MARK);
  };
  function SessionStorage(pluginID) {
    this._id = pluginID;
  }
  SessionStorage.prototype.get = function () {
    return readBucket(this._id, SESSION_MARK);
  };

  function isUrlAbsolute(url) {
    return String(url).indexOf('://') > 0 || String(url).indexOf('//') === 0;
  }

  function gcmStub() {
    throw new Error("This source encrypts its content with AES, which Lorebox doesn't support yet.");
  }

  function utf8ToBytes(str) {
    return new Uint8Array(utf8Encode(str));
  }
  function bytesToUtf8(bytes) {
    return utf8Decode(bytes);
  }

  var urlencodeLib = {
    encode: function (str) {
      return encodeURIComponent(String(str)).replace(/%20/g, '+');
    },
    decode: function (str) {
      return formDecode(str);
    }
  };

  var fetchLib = { fetchApi: fetchApi, fetchText: fetchText, fetchProto: fetchProto, fetchViaWebview: fetchViaWebview };
  var storageConstructors = { Storage: Storage, LocalStorage: LocalStorage, SessionStorage: SessionStorage };

  /* ------------------------------------------------------------------ *
   * 7. require(), plugin registration, invocation
   * ------------------------------------------------------------------ */

  function makeRequire(pluginId) {
    return function require(name) {
      switch (name) {
        case '@libs/fetch':
          return fetchLib;
        case '@libs/storage':
          return {
            storage: new Storage(pluginId),
            localStorage: new LocalStorage(pluginId),
            sessionStorage: new SessionStorage(pluginId)
          };
        case 'cheerio':
          return cheerioLib;
        case 'htmlparser2':
          return { Parser: libs.Parser };
        case 'dayjs':
          return dayjsLib;
        case '@libs/novelStatus':
          return { NovelStatus: NovelStatus };
        case '@libs/filterInputs':
          return { FilterTypes: FilterTypes };
        case '@libs/pluginError':
          return pluginErrorLib;
        case '@libs/isAbsoluteUrl':
          return { isUrlAbsolute: isUrlAbsolute };
        case '@libs/defaultCover':
          return { defaultCover: DefaultCover };
        case '@libs/aes':
          return { gcm: gcmStub };
        case '@libs/utils':
          return { utf8ToBytes: utf8ToBytes, bytesToUtf8: bytesToUtf8 };
        case 'urlencode':
          return urlencodeLib;
        default:
          throw new Error("Cannot find module '" + name + "'");
      }
    };
  }

  var plugins = {};

  function register(pluginId, factory) {
    delete plugins[pluginId];
    var module = { exports: {} };
    factory.call(global, makeRequire(pluginId), module, module.exports);
    var exported = module.exports && module.exports.default !== undefined ? module.exports.default : module.exports;
    if (!exported || typeof exported !== 'object') throw new Error('The plugin file did not export a plugin object.');
    plugins[pluginId] = exported;
    return 'ok';
  }

  function pluginInfo(plugin) {
    return {
      id: plugin.id,
      name: plugin.name,
      site: plugin.site || '',
      lang: plugin.lang || '',
      version: plugin.version || '',
      icon: plugin.icon || '',
      hasFilters: !!(plugin.filters && typeof plugin.filters === 'object'),
      hasSettings: !!plugin.pluginSettings,
      webStorage: !!plugin.webStorageUtilized
    };
  }

  function replyOk(value) {
    try {
      return JSON.stringify({ ok: true, value: value === undefined ? null : value }, function (_key, v) {
        if (typeof v === 'function') return undefined;
        if (typeof v === 'bigint') return String(v);
        return v;
      });
    } catch (e) {
      return JSON.stringify({ ok: false, error: 'The plugin returned data that could not be read: ' + errorText(e), code: null });
    }
  }

  function replyError(e) {
    return JSON.stringify({
      ok: false,
      error: errorText(e),
      code: e && typeof e.code === 'string' ? e.code : null,
      challenge: !!(e && e.code && /Captcha|Cloudflare|AuthRequired/.test(e.code))
    });
  }

  function invoke(pluginId, method, argsJson) {
    var plugin = plugins[pluginId];
    if (!plugin) return JSON.stringify({ ok: false, error: 'This plugin is not loaded.', code: null });
    var args;
    try {
      args = JSON.parse(argsJson || '[]');
    } catch (e) {
      args = [];
    }
    if (method === '__info') return replyOk(pluginInfo(plugin));
    if (method === '__filters') return replyOk(plugin.filters || {});
    if (method === '__settings') return replyOk(plugin.pluginSettings || null);
    if (method === '__imageHeaders') {
      var init = plugin.imageRequestInit;
      return replyOk(init && init.headers ? toPlainHeaders(init.headers) : {});
    }
    if (typeof plugin[method] !== 'function') {
      return JSON.stringify({ ok: false, error: "This source doesn't support " + method + '.', code: null });
    }
    var outcome = { done: false, ok: false, value: undefined, error: null };
    try {
      var result = plugin[method].apply(plugin, args);
      if (result && typeof result.then === 'function') {
        LBPromise.resolve(result).then(
          function (v) {
            outcome.done = true;
            outcome.ok = true;
            outcome.value = v;
          },
          function (e) {
            outcome.done = true;
            outcome.ok = false;
            outcome.error = e;
          }
        );
      } else {
        outcome.done = true;
        outcome.ok = true;
        outcome.value = result;
      }
      drain();
    } catch (e) {
      outcome.done = true;
      outcome.ok = false;
      outcome.error = e;
    }
    if (!outcome.done) {
      return JSON.stringify({
        ok: false,
        error: "The source didn't finish. It may be waiting on something Lorebox doesn't support.",
        code: null
      });
    }
    if (!outcome.ok) return replyError(outcome.error);
    return replyOk(outcome.value);
  }

  global.__lbRegister = register;
  global.__lbInvoke = invoke;
  global.__lbDrain = drain;
  global.__lbInfo = function () {
    return JSON.stringify({ version: 1, plugins: Object.keys(plugins) });
  };
})(typeof globalThis !== 'undefined' ? globalThis : this);
