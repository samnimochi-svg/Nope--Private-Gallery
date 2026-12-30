// 条件付き書式の数式を評価する（eval は使わない）。
// 対応していない関数や構文は例外にし、呼び出し側はその条件を適用しない。
(function (global) {
  const ERR = code => ({ err: code });
  const isErr = v => v !== null && typeof v === 'object' && 'err' in v;
  const isRange = v => v !== null && typeof v === 'object' && 'r1' in v;
  class Unsupported extends Error {}

  const TOKEN = /\s*(?:("(?:[^"]|"")*")|(#(?:N\/A|REF!|VALUE!|DIV\/0!|NAME\?|NUM!|NULL!))|((?:(?:'(?:[^']|'')+'|[A-Za-z_\u0080-\uffff][\w.\u0080-\uffff]*)!)?(?:\$?[A-Za-z]{1,3}\$?\d+(?::\$?[A-Za-z]{1,3}\$?\d+)?|\$?[A-Za-z]{1,3}:\$?[A-Za-z]{1,3}|\$?\d+:\$?\d+)(?![\w(]))|(\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)|([A-Za-z_\\\u0080-\uffff][\w.\u0080-\uffff]*)|(<>|<=|>=|[-+*\/^&=<>(),%]))/y;

  function tokenize(source) {
    const tokens = [];
    const text = source.replace(/^=/, '').replace(/_xlfn\.|_xlws\./g, '').trim();
    TOKEN.lastIndex = 0;
    while (TOKEN.lastIndex < text.length) {
      const at = TOKEN.lastIndex;
      const m = TOKEN.exec(text);
      if (!m) throw new Unsupported('token at ' + at);
      if (m[1]) tokens.push({ t: 'str', v: m[1].slice(1, -1).replace(/""/g, '"') });
      else if (m[2]) tokens.push({ t: 'err', v: m[2] });
      else if (m[3]) tokens.push({ t: 'ref', v: m[3] });
      else if (m[4]) tokens.push({ t: 'num', v: +m[4] });
      else if (m[5]) tokens.push({ t: 'name', v: m[5] });
      else tokens.push({ t: 'op', v: m[6] });
    }
    return tokens;
  }

  const columnIndex = s => s.toUpperCase().split('').reduce((n, c) => n * 26 + c.charCodeAt(0) - 64, 0) - 1;

  function parseRef(text) {
    const bang = text.lastIndexOf('!');
    let sheet = null;
    if (bang >= 0) sheet = text.slice(0, bang).replace(/^'|'$/g, '').replace(/''/g, "'");
    const points = text.slice(bang + 1).split(':').map(part => {
      const m = /^(\$?)([A-Za-z]*)(\$?)(\d*)$/.exec(part);
      // 行だけの指定（$3:$5）では、先頭の $ は行の固定を表す
      const rowOnly = !m[2];
      return {
        c: m[2] ? columnIndex(m[2]) : null, absC: !!m[1] && !rowOnly,
        r: m[4] ? +m[4] - 1 : null, absR: !!(rowOnly ? m[1] || m[3] : m[3])
      };
    });
    return { k: 'ref', sheet: sheet, a: points[0], b: points[1] || points[0] };
  }

  const PRECEDENCE = { '=': 1, '<>': 1, '<': 1, '>': 1, '<=': 1, '>=': 1, '&': 2, '+': 3, '-': 3, '*': 4, '/': 4, '^': 5 };

  function parse(source) {
    const tokens = tokenize(source);
    let i = 0, depth = 0;
    const peek = () => tokens[i];
    const take = v => {
      const t = tokens[i++];
      if (!t || (v && t.v !== v)) throw new Unsupported('syntax');
      return t;
    };
    function primary() {
      const t = take();
      if (t.t === 'num' || t.t === 'str') return { k: 'val', v: t.v };
      if (t.t === 'err') return { k: 'val', v: ERR(t.v) };
      if (t.t === 'ref') return parseRef(t.v);
      if (t.t === 'name') {
        const upper = t.v.toUpperCase();
        if (peek() && peek().v === '(') {
          take('(');
          const args = [];
          if (peek() && peek().v !== ')') {
            for (;;) {
              args.push(peek() && (peek().v === ',' || peek().v === ')') ? { k: 'val', v: null } : expression(0));
              if (peek() && peek().v === ',') take(','); else break;
            }
          }
          take(')');
          return { k: 'call', name: upper, args: args };
        }
        if (upper === 'TRUE' || upper === 'FALSE') return { k: 'val', v: upper === 'TRUE' };
        return { k: 'name', name: t.v };
      }
      if (t.v === '(') { const e = expression(0); take(')'); return e; }
      if (t.v === '-' || t.v === '+') return { k: 'unary', op: t.v, x: operand() };
      throw new Unsupported('syntax');
    }
    function operand() {
      let node = primary();
      while (peek() && peek().v === '%') { i++; node = { k: 'bin', op: '/', a: node, b: { k: 'val', v: 100 } }; }
      return node;
    }
    function expression(min) {
      if (++depth > 64) throw new Unsupported('too deep');
      let left = operand();
      while (peek() && peek().t === 'op' && PRECEDENCE[peek().v] > min) {
        const op = take().v;
        left = { k: 'bin', op: op, a: left, b: expression(PRECEDENCE[op]) };
      }
      depth--;
      return left;
    }
    const tree = expression(0);
    if (i !== tokens.length) throw new Unsupported('trailing');
    return tree;
  }

  // Excel の日付シリアル値
  const DAY = 86400000, EPOCH = 25569;
  const toDate = serial => new Date(Math.round((serial - EPOCH) * DAY));
  const toSerial = (y, m, d) => Date.UTC(y, m, d) / DAY + EPOCH;
  function todaySerial(now) {
    const d = now || new Date();
    return toSerial(d.getFullYear(), d.getMonth(), d.getDate());
  }

  /**
   * host: { value(sheet, r, c), lastRow(sheet), lastCol(sheet), name(name), today }
   * 戻り値の関数は (tree, {sheet, r, c, dr, dc}) を評価する。
   */
  function evaluator(host) {
    const LIMIT = 2e7; // 1回の描画で参照できるセル数の上限（固まらないようにする）
    let budget = LIMIT;
    const tallies = new Map(); // COUNTIF の範囲ごとの集計（行数が多くても数え直さない）
    function tally(range) {
      const key = [range.sheet, range.r1, range.c1, range.r2, range.c2].join('|');
      let counts = tallies.get(key);
      if (!counts) {
        counts = new Map();
        values(range).forEach(v => {
          const k = typeof v + ':' + String(v).toLowerCase();
          counts.set(k, (counts.get(k) || 0) + 1);
        });
        tallies.set(key, counts);
      }
      return counts;
    }
    function countIf(args, ctx) {
      const range = run(args[0], ctx), wanted = scalar(run(args[1], ctx), ctx);
      // 単純な一致は集計表から数える。比較やワイルドカードは1件ずつ調べる
      if (isRange(range) && (typeof wanted === 'number' ||
          (typeof wanted === 'string' && wanted !== '' && !/^[<>=]|[*?~]/.test(wanted) && isNaN(+wanted)))) {
        return tally(range).get(typeof wanted + ':' + String(wanted).toLowerCase()) || 0;
      }
      return conditional([[args[0], args[1]]], ctx).length;
    }

    function resolve(node, ctx) {
      const shift = (v, abs, d, size) => v === null || abs ? v : ((v + d) % size + size) % size;
      const sheet = node.sheet === null ? ctx.sheet : node.sheet;
      const point = p => ({ r: shift(p.r, p.absR, ctx.dr, 1048576), c: shift(p.c, p.absC, ctx.dc, 16384) });
      const a = point(node.a), b = point(node.b);
      const r1 = a.r === null ? 0 : a.r, r2 = b.r === null ? host.lastRow(sheet) : b.r;
      const c1 = a.c === null ? 0 : a.c, c2 = b.c === null ? host.lastCol(sheet) : b.c;
      return { sheet: sheet, r1: Math.min(r1, r2), c1: Math.min(c1, c2), r2: Math.max(r1, r2), c2: Math.max(c1, c2) };
    }
    function read(sheet, r, c) {
      if (--budget < 0) throw new Unsupported('budget');
      return host.value(sheet, r, c);
    }
    // 単一の値にする（範囲は、評価中のセルと同じ行・列の交点を使う）
    function scalar(v, ctx) {
      if (!isRange(v)) return v;
      if (v.r1 === v.r2 && v.c1 === v.c2) return read(v.sheet, v.r1, v.c1);
      if (v.c1 === v.c2 && ctx.r >= v.r1 && ctx.r <= v.r2) return read(v.sheet, ctx.r, v.c1);
      if (v.r1 === v.r2 && ctx.c >= v.c1 && ctx.c <= v.c2) return read(v.sheet, v.r1, ctx.c);
      return ERR('#VALUE!');
    }
    function values(v) {
      if (!isRange(v)) return [v];
      const out = [];
      const r2 = Math.min(v.r2, host.lastRow(v.sheet)), c2 = Math.min(v.c2, host.lastCol(v.sheet));
      for (let r = v.r1; r <= r2; r++) for (let c = v.c1; c <= c2; c++) out.push(read(v.sheet, r, c));
      return out;
    }
    const num = v => {
      if (isErr(v)) return v;
      if (v === null) return 0;
      if (typeof v === 'number') return v;
      if (typeof v === 'boolean') return v ? 1 : 0;
      const t = v.replace(/,/g, '').trim();
      return t !== '' && !isNaN(+t) ? +t : ERR('#VALUE!');
    };
    const str = v => v === null ? '' : typeof v === 'boolean' ? (v ? 'TRUE' : 'FALSE') : String(v);
    const bool = v => {
      if (isErr(v)) return v;
      if (typeof v === 'string') return /^true$/i.test(v) ? true : /^false$/i.test(v) ? false : ERR('#VALUE!');
      return !!v;
    };
    function compare(a, b) {
      if (a === null) a = typeof b === 'string' ? '' : typeof b === 'boolean' ? false : 0;
      if (b === null) b = typeof a === 'string' ? '' : typeof a === 'boolean' ? false : 0;
      const rank = v => typeof v === 'number' ? 0 : typeof v === 'string' ? 1 : 2;
      if (rank(a) !== rank(b)) return rank(a) - rank(b);
      if (typeof a === 'string') { a = a.toLowerCase(); b = b.toLowerCase(); }
      return a < b ? -1 : a > b ? 1 : 0;
    }
    const wildcard = (pattern, whole) => {
      let out = '';
      for (let i = 0; i < pattern.length; i++) {
        const ch = pattern[i];
        if (ch === '~' && i + 1 < pattern.length) out += pattern[++i].replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
        else if (ch === '*') out += '[\\s\\S]*?';
        else if (ch === '?') out += '[\\s\\S]';
        else out += ch.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      }
      // * の多いパターンは照合に時間がかかりすぎるため扱わない
      if (pattern.length > 255 || (pattern.match(/\*/g) || []).length > 4) throw new Unsupported('pattern');
      return new RegExp(whole ? '^' + out + '$' : out, 'i');
    };
    // COUNTIF などの条件
    function criterion(raw) {
      if (typeof raw !== 'string') return v => v !== null && compare(v, raw) === 0;
      const m = /^(<>|<=|>=|=|<|>)?([\s\S]*)$/.exec(raw);
      const op = m[1] || '=', text = m[2];
      const number = text.trim() !== '' && !isNaN(+text) ? +text : null;
      const pattern = number === null ? wildcard(text, true) : null;
      return v => {
        if (isErr(v)) return false;
        if (op === '=' || op === '<>') {
          const same = text === '' ? v === null || v === ''
            : number !== null ? v !== null && v !== '' && +v === number : typeof v === 'string' && pattern.test(v);
          return op === '=' ? same : !same;
        }
        if (number !== null ? typeof v !== 'number' : typeof v !== 'string') return false;
        const d = compare(v, number !== null ? number : text);
        return op === '<' ? d < 0 : op === '>' ? d > 0 : op === '<=' ? d <= 0 : d >= 0;
      };
    }
    function conditional(pairs, ctx) {
      // [範囲, 条件] の組をすべて満たす位置を返す
      const tests = pairs.map(p => {
        const range = run(p[0], ctx);
        if (!isRange(range)) throw new Unsupported('range');
        return { range: range, ok: criterion(scalar(run(p[1], ctx), ctx)) };
      });
      const first = tests[0].range, out = [];
      const h = Math.min(first.r2, Math.max(...tests.map(t => host.lastRow(t.range.sheet) - t.range.r1 + first.r1))) - first.r1;
      const w = first.c2 - first.c1;
      for (let y = 0; y <= h; y++) for (let x = 0; x <= w; x++) {
        if (tests.every(t => t.ok(read(t.range.sheet, t.range.r1 + y, t.range.c1 + x)))) out.push([y, x]);
      }
      return out;
    }
    const numbers = (args, ctx) => {
      const out = [];
      for (const a of args) {
        const v = run(a, ctx);
        if (isRange(v)) values(v).forEach(x => { if (typeof x === 'number' || isErr(x)) out.push(x); });
        else out.push(num(v));
      }
      return out;
    };
    const aggregate = fn => (args, ctx) => {
      const list = numbers(args, ctx);
      return list.find(isErr) || fn(list);
    };
    const sum = list => list.reduce((s, x) => s + x, 0);
    const round = (v, d, fn) => {
      const k = Math.pow(10, Math.trunc(d));
      return Math.sign(v) * fn(Math.abs(v) * k + (fn === Math.floor ? 1e-9 : 0)) / k;
    };

    // 引数を単一の値にしてから使う関数。kinds: n=数値, s=文字列, v=値
    const simple = (kinds, fn) => (args, ctx) => {
      const list = [];
      for (let i = 0; i < args.length; i++) {
        let v = scalar(run(args[i], ctx), ctx);
        const kind = kinds[Math.min(i, kinds.length - 1)];
        if (isErr(v)) return v;
        v = kind === 'n' ? num(v) : kind === 's' ? str(v) : v;
        if (isErr(v)) return v;
        list.push(v);
      }
      return fn(...list);
    };
    const type = test => (args, ctx) => test(scalar(run(args[0], ctx), ctx));
    const datePart = fn => simple('n', (s, extra) => fn(toDate(s), extra));

    const FUNCTIONS = {
      AND: (a, c) => logical(a, c, list => list.every(Boolean)),
      OR: (a, c) => logical(a, c, list => list.some(Boolean)),
      XOR: (a, c) => logical(a, c, list => list.filter(Boolean).length % 2 === 1),
      NOT: simple('v', v => { const b = bool(v); return isErr(b) ? b : !b; }),
      IF: (a, c) => {
        const test = bool(scalar(run(a[0], c), c));
        if (isErr(test)) return test;
        return test ? (a[1] ? run(a[1], c) : true) : (a[2] ? run(a[2], c) : false);
      },
      IFS: (a, c) => {
        for (let i = 0; i + 1 < a.length; i += 2) if (bool(scalar(run(a[i], c), c)) === true) return run(a[i + 1], c);
        return ERR('#N/A');
      },
      IFERROR: (a, c) => { const v = scalar(run(a[0], c), c); return isErr(v) ? run(a[1], c) : v; },
      IFNA: (a, c) => { const v = scalar(run(a[0], c), c); return isErr(v) && v.err === '#N/A' ? run(a[1], c) : v; },
      TRUE: () => true,
      FALSE: () => false,
      ISBLANK: type(v => v === null),
      ISNUMBER: type(v => typeof v === 'number'),
      ISTEXT: type(v => typeof v === 'string'),
      ISNONTEXT: type(v => typeof v !== 'string'),
      ISLOGICAL: type(v => typeof v === 'boolean'),
      ISERROR: type(isErr),
      ISERR: type(v => isErr(v) && v.err !== '#N/A'),
      ISNA: type(v => isErr(v) && v.err === '#N/A'),
      ISEVEN: simple('n', v => Math.trunc(v) % 2 === 0),
      ISODD: simple('n', v => Math.abs(Math.trunc(v) % 2) === 1),
      ABS: simple('n', Math.abs),
      INT: simple('n', Math.floor),
      SIGN: simple('n', Math.sign),
      SQRT: simple('n', v => v < 0 ? ERR('#NUM!') : Math.sqrt(v)),
      POWER: simple('n', Math.pow),
      MOD: simple('n', (a, b) => b === 0 ? ERR('#DIV/0!') : a - b * Math.floor(a / b)),
      ROUND: simple('n', (v, d) => round(v, d || 0, Math.round)),
      ROUNDUP: simple('n', (v, d) => round(v, d || 0, Math.ceil)),
      ROUNDDOWN: simple('n', (v, d) => round(v, d || 0, Math.floor)),
      TRUNC: simple('n', (v, d) => round(v, d || 0, Math.floor)),
      CEILING: simple('n', (v, s) => s ? Math.ceil(v / s) * s : 0),
      FLOOR: simple('n', (v, s) => s ? Math.floor(v / s) * s : 0),
      LEN: simple('s', s => s.length),
      LEFT: simple('sn', (s, n) => s.slice(0, n === undefined ? 1 : n)),
      RIGHT: simple('sn', (s, n) => n === 0 ? '' : s.slice(-(n === undefined ? 1 : n))),
      MID: simple('snn', (s, a, n) => s.substr(a - 1, n)),
      UPPER: simple('s', s => s.toUpperCase()),
      LOWER: simple('s', s => s.toLowerCase()),
      TRIM: simple('s', s => s.replace(/ +/g, ' ').replace(/^ | $/g, '')),
      EXACT: simple('s', (a, b) => a === b),
      CONCATENATE: simple('s', (...list) => list.join('')),
      CONCAT: (a, c) => a.map(x => values(run(x, c)).map(str).join('')).join(''),
      SUBSTITUTE: simple('sss', (s, a, b) => a ? s.split(a).join(b) : s),
      VALUE: simple('v', num),
      SEARCH: simple('ssn', (find, s, from) => {
        const m = wildcard(find, false).exec(s.slice((from || 1) - 1));
        return m ? m.index + (from || 1) : ERR('#VALUE!');
      }),
      FIND: simple('ssn', (find, s, from) => {
        const i = s.indexOf(find, (from || 1) - 1);
        return i < 0 ? ERR('#VALUE!') : i + 1;
      }),
      SUM: aggregate(sum),
      AVERAGE: aggregate(l => l.length ? sum(l) / l.length : ERR('#DIV/0!')),
      MIN: aggregate(l => l.length ? l.reduce((a, b) => Math.min(a, b)) : 0),
      MAX: aggregate(l => l.length ? l.reduce((a, b) => Math.max(a, b)) : 0),
      MEDIAN: aggregate(l => {
        const s = l.slice().sort((a, b) => a - b), m = s.length >> 1;
        return !s.length ? ERR('#NUM!') : s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
      }),
      LARGE: (a, c) => nth(a, c, (x, y) => y - x),
      SMALL: (a, c) => nth(a, c, (x, y) => x - y),
      RANK: (a, c) => rank(a, c),
      'RANK.EQ': (a, c) => rank(a, c),
      COUNT: (a, c) => a.reduce((n, x) => n + values(run(x, c)).filter(v => typeof v === 'number').length, 0),
      COUNTA: (a, c) => a.reduce((n, x) => n + values(run(x, c)).filter(v => v !== null).length, 0),
      COUNTBLANK: (a, c) => {
        const r = run(a[0], c);
        if (!isRange(r)) return ERR('#VALUE!');
        const filled = values(r).filter(v => v !== null && v !== '').length;
        return (r.r2 - r.r1 + 1) * (r.c2 - r.c1 + 1) - filled;
      },
      COUNTIF: countIf,
      COUNTIFS: (a, c) => conditional(pairs(a, 0), c).length,
      SUMIF: (a, c) => pick(a[2] || a[0], conditional([[a[0], a[1]]], c), c).reduce((s, v) => s + v, 0),
      SUMIFS: (a, c) => pick(a[0], conditional(pairs(a, 1), c), c).reduce((s, v) => s + v, 0),
      AVERAGEIF: (a, c) => mean(pick(a[2] || a[0], conditional([[a[0], a[1]]], c), c)),
      AVERAGEIFS: (a, c) => mean(pick(a[0], conditional(pairs(a, 1), c), c)),
      SUMPRODUCT: (a, c) => {
        const lists = a.map(x => values(run(x, c)));
        return lists[0].reduce((s, _, i) => s + lists.reduce((p, l) => p * (typeof l[i] === 'number' ? l[i] : 0), 1), 0);
      },
      ROW: (a, c) => { const r = a.length ? run(a[0], c) : null; return (r ? r.r1 : c.r) + 1; },
      COLUMN: (a, c) => { const r = a.length ? run(a[0], c) : null; return (r ? r.c1 : c.c) + 1; },
      INDIRECT: () => { throw new Unsupported('INDIRECT'); },
      INDEX: (a, c) => {
        const range = run(a[0], c);
        if (!isRange(range)) return ERR('#VALUE!');
        let row = a[1] ? num(scalar(run(a[1], c), c)) : 0, col = a[2] ? num(scalar(run(a[2], c), c)) : 0;
        if (range.r1 === range.r2 && a.length < 3) { col = row; row = 1; }
        const r = range.r1 + (row || 1) - 1, k = range.c1 + (col || 1) - 1;
        return r > range.r2 || k > range.c2 ? ERR('#REF!') : { sheet: range.sheet, r1: r, r2: r, c1: k, c2: k };
      },
      MATCH: (a, c) => {
        const key = scalar(run(a[0], c), c), list = values(run(a[1], c));
        const mode = a[2] ? num(scalar(run(a[2], c), c)) : 1;
        if (mode === 0) {
          const test = criterion(typeof key === 'string' ? '=' + key : key);
          const i = list.findIndex(test);
          return i < 0 ? ERR('#N/A') : i + 1;
        }
        let found = -1;
        list.forEach((v, i) => { if (v !== null && typeof v === typeof key && compare(v, key) * mode <= 0) found = i; });
        return found < 0 ? ERR('#N/A') : found + 1;
      },
      VLOOKUP: (a, c) => {
        const key = scalar(run(a[0], c), c), table = run(a[1], c), col = num(scalar(run(a[2], c), c));
        if (!isRange(table)) return ERR('#VALUE!');
        const approximate = a[3] ? bool(scalar(run(a[3], c), c)) : true;
        let found = null;
        for (let r = table.r1; r <= Math.min(table.r2, host.lastRow(table.sheet)); r++) {
          const v = read(table.sheet, r, table.c1);
          if (v === null || typeof v !== typeof key) continue;
          const d = compare(v, key);
          if (d === 0) { found = r; if (!approximate) break; }
          else if (approximate && d < 0) found = r;
        }
        return found === null ? ERR('#N/A') : read(table.sheet, found, table.c1 + col - 1);
      },
      TODAY: () => host.today,
      NOW: () => {
        const d = new Date();
        return host.today + (d.getHours() * 3600 + d.getMinutes() * 60 + d.getSeconds()) / 86400;
      },
      DATE: simple('n', (y, m, d) => toSerial(y < 1900 ? y + 1900 : y, m - 1, d)),
      YEAR: datePart(d => d.getUTCFullYear()),
      MONTH: datePart(d => d.getUTCMonth() + 1),
      DAY: datePart(d => d.getUTCDate()),
      HOUR: datePart(d => d.getUTCHours()),
      MINUTE: datePart(d => d.getUTCMinutes()),
      WEEKDAY: datePart((d, mode) => {
        const w = d.getUTCDay();
        return mode === 2 ? (w + 6) % 7 + 1 : mode === 3 ? (w + 6) % 7 : w + 1;
      }),
      WEEKNUM: datePart((d, mode) => {
        const first = new Date(Date.UTC(d.getUTCFullYear(), 0, 1));
        const start = mode === 2 ? (first.getUTCDay() + 6) % 7 : first.getUTCDay();
        return Math.floor(((d - first) / DAY + start) / 7) + 1;
      }),
      EDATE: simple('n', (s, m) => {
        const d = toDate(s), y = d.getUTCFullYear(), k = d.getUTCMonth() + Math.trunc(m);
        return toSerial(y, k, Math.min(d.getUTCDate(), new Date(Date.UTC(y, k + 1, 0)).getUTCDate()));
      }),
      EOMONTH: simple('n', (s, m) => {
        const d = toDate(s);
        return toSerial(d.getUTCFullYear(), d.getUTCMonth() + Math.trunc(m) + 1, 0);
      })
    };

    function logical(args, ctx, fn) {
      const list = [];
      for (const a of args) {
        const v = run(a, ctx);
        if (isRange(v)) {
          values(v).forEach(x => { if (typeof x === 'number' || typeof x === 'boolean' || isErr(x)) list.push(x); });
        } else list.push(bool(v));
      }
      return list.find(isErr) || (list.length ? fn(list) : ERR('#VALUE!'));
    }
    function nth(args, ctx, order) {
      const list = values(run(args[0], ctx)).filter(v => typeof v === 'number').sort(order);
      const k = num(scalar(run(args[1], ctx), ctx));
      return k >= 1 && k <= list.length ? list[Math.ceil(k) - 1] : ERR('#NUM!');
    }
    function rank(args, ctx) {
      const v = num(scalar(run(args[0], ctx), ctx));
      const list = values(run(args[1], ctx)).filter(x => typeof x === 'number');
      const ascending = args[2] && num(scalar(run(args[2], ctx), ctx)) !== 0;
      if (!list.includes(v)) return ERR('#N/A');
      return list.filter(x => ascending ? x < v : x > v).length + 1;
    }
    function pairs(args, from) {
      const out = [];
      for (let i = from; i + 1 < args.length; i += 2) out.push([args[i], args[i + 1]]);
      return out;
    }
    function pick(node, positions, ctx) {
      const range = run(node, ctx);
      return positions.map(p => read(range.sheet, range.r1 + p[0], range.c1 + p[1])).filter(v => typeof v === 'number');
    }
    const mean = list => list.length ? list.reduce((s, v) => s + v, 0) / list.length : ERR('#DIV/0!');

    function run(node, ctx) {
      switch (node.k) {
        case 'val': return node.v;
        case 'ref': return resolve(node, ctx);
        case 'name': {
          const tree = host.name(node.name, ctx.sheet);
          if (!tree || (ctx.names || 0) > 8) throw new Unsupported('name ' + node.name);
          // 名前の定義は絶対参照が基本
          return run(tree, Object.assign({}, ctx, { names: (ctx.names || 0) + 1 }));
        }
        case 'call': {
          if (!Object.prototype.hasOwnProperty.call(FUNCTIONS, node.name)) throw new Unsupported(node.name);
          return FUNCTIONS[node.name](node.args, ctx);
        }
        case 'unary': {
          const v = num(scalar(run(node.x, ctx), ctx));
          return isErr(v) || node.op === '+' ? v : -v;
        }
        case 'bin': {
          const a = scalar(run(node.a, ctx), ctx), b = scalar(run(node.b, ctx), ctx);
          if (isErr(a)) return a;
          if (isErr(b)) return b;
          switch (node.op) {
            case '=': return compare(a, b) === 0;
            case '<>': return compare(a, b) !== 0;
            case '<': return compare(a, b) < 0;
            case '>': return compare(a, b) > 0;
            case '<=': return compare(a, b) <= 0;
            case '>=': return compare(a, b) >= 0;
            case '&': return (str(a) + str(b)).slice(0, 32767);
          }
          const x = num(a), y = num(b);
          if (isErr(x)) return x;
          if (isErr(y)) return y;
          if (node.op === '+') return x + y;
          if (node.op === '-') return x - y;
          if (node.op === '*') return x * y;
          if (node.op === '/') return y === 0 ? ERR('#DIV/0!') : x / y;
          return Math.pow(x, y);
        }
      }
      throw new Unsupported(node.k);
    }

    const evaluate = function (tree, ctx) { return scalar(run(tree, ctx), ctx); };
    evaluate.reset = function () { budget = LIMIT; };
    return evaluate;
  }

  global.NopeFormula = { parse: parse, evaluator: evaluator, isErr: isErr, toDate: toDate, todaySerial: todaySerial };
})(typeof window === 'undefined' ? globalThis : window);
