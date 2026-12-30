// Excel の条件付き書式。シートの XML からルールを読み、セルごとの結果を返す。
(function (global) {
  const F = global.NopeFormula;
  const all = (node, name) => node ? Array.from(node.getElementsByTagNameNS('*', name)) : [];
  const kid = (node, name) => node && Array.from(node.children).find(c => c.localName === name);
  const kids = (node, name) => node ? Array.from(node.children).filter(c => c.localName === name) : [];
  const attr = (node, name, fallback) => node && node.hasAttribute(name) ? node.getAttribute(name) : fallback;
  const on = (node, name, fallback) => {
    const v = attr(node, name, null);
    return v === null ? fallback : v !== '0' && v !== 'false';
  };

  function decodeRanges(text) {
    return (text || '').trim().split(/\s+/).filter(Boolean).map(XLSX.utils.decode_range);
  }

  // 通常のルールと、Excel 2010 以降の拡張ルール（x14）をまとめて読む
  function readRules(doc, dxfs) {
    const extensions = {}, rules = [];
    const x14 = [];
    all(doc, 'conditionalFormatting').forEach(block => {
      const extended = !block.hasAttribute('sqref');
      const sqref = extended ? (kid(block, 'sqref') || {}).textContent : block.getAttribute('sqref');
      kids(block, 'cfRule').forEach(node => {
        if (extended) x14.push({ node: node, sqref: sqref });
        else rules.push({ node: node, sqref: sqref, ext: null });
      });
    });
    x14.forEach(item => {
      const id = attr(item.node, 'id', null);
      if (id) extensions[id] = item;
    });
    const linked = new Set();
    rules.forEach(rule => {
      const id = (all(rule.node, 'id')[0] || {}).textContent;
      if (id && extensions[id]) { rule.ext = extensions[id].node; linked.add(id); }
    });
    x14.forEach(item => {
      if (!linked.has(attr(item.node, 'id', ''))) rules.push({ node: item.node, sqref: item.sqref, ext: null });
    });

    return rules.map(rule => {
      const node = rule.node;
      const inline = kid(node, 'dxf');
      const formulas = kids(node, 'formula').concat(kids(node, 'f')).map(f => {
        try { return F.parse(f.textContent); } catch (e) { return null; }
      });
      const ranges = decodeRanges(rule.sqref);
      return {
        node: node, ext: rule.ext, ranges: ranges,
        origin: ranges.length ? {
          r: Math.min(...ranges.map(a => a.s.r)), c: Math.min(...ranges.map(a => a.s.c))
        } : { r: 0, c: 0 },
        type: attr(node, 'type', ''),
        priority: +attr(node, 'priority', 1e9),
        stop: on(node, 'stopIfTrue', false),
        dxf: inline || (node.hasAttribute('dxfId') ? dxfs[+attr(node, 'dxfId')] : null),
        formulas: formulas,
        cache: null
      };
    }).filter(r => r.ranges.length).sort((a, b) => a.priority - b.priority);
  }

  /**
   * options: { rules, sheet, evaluate, value(r, c), lastRow, lastCol, color(node, fallback), today }
   * 戻り値 at(r, c): { dxfs: [...], fill, bar, icon, hideText }
   */
  function engine(options) {
    const rules = options.rules;
    const inside = (rule, r, c) => rule.ranges.some(a => r >= a.s.r && r <= a.e.r && c >= a.s.c && c <= a.e.c);

    // ルールの範囲にある値（統計を使うルール用。一度だけ集める）
    function collect(rule) {
      if (rule.cache) return rule.cache;
      const list = [], counts = new Map();
      let budget = 200000;
      rule.ranges.forEach(a => {
        for (let r = a.s.r; r <= Math.min(a.e.r, options.lastRow); r++) {
          for (let c = a.s.c; c <= Math.min(a.e.c, options.lastCol); c++) {
            if (--budget < 0) return;
            const v = options.value(r, c);
            if (v === null || v === '' || F.isErr(v)) continue;
            const key = typeof v + ':' + String(v).toLowerCase();
            counts.set(key, (counts.get(key) || 0) + 1);
            if (typeof v === 'number') list.push(v);
          }
        }
      });
      list.sort((a, b) => a - b);
      const mean = list.length ? list.reduce((s, v) => s + v, 0) / list.length : 0;
      const deviation = list.length
        ? Math.sqrt(list.reduce((s, v) => s + (v - mean) * (v - mean), 0) / list.length) : 0;
      rule.cache = { numbers: list, counts: counts, mean: mean, deviation: deviation };
      return rule.cache;
    }

    function evaluate(rule, index, r, c) {
      const tree = rule.formulas[index];
      if (!tree) throw new Error('unsupported');
      return options.evaluate(tree, {
        sheet: options.sheet, r: r, c: c, dr: r - rule.origin.r, dc: c - rule.origin.c
      });
    }

    function period(name, v) {
      if (typeof v !== 'number') return false;
      const day = Math.floor(v), today = options.today;
      const date = F.toDate(day), now = F.toDate(today);
      const week = today - now.getUTCDay();
      const month = d => d.getUTCFullYear() * 12 + d.getUTCMonth();
      switch (name) {
        case 'today': return day === today;
        case 'yesterday': return day === today - 1;
        case 'tomorrow': return day === today + 1;
        case 'last7Days': return day <= today && day > today - 7;
        case 'thisWeek': return day >= week && day < week + 7;
        case 'lastWeek': return day >= week - 7 && day < week;
        case 'nextWeek': return day >= week + 7 && day < week + 14;
        case 'thisMonth': return month(date) === month(now);
        case 'lastMonth': return month(date) === month(now) - 1;
        case 'nextMonth': return month(date) === month(now) + 1;
      }
      return false;
    }

    function matches(rule, r, c) {
      const v = options.value(r, c);
      const text = v === null || F.isErr(v) ? '' : String(v).toLowerCase();
      const needle = attr(rule.node, 'text', '').toLowerCase();
      switch (rule.type) {
        case 'expression': {
          const result = evaluate(rule, 0, r, c);
          return result === true || (typeof result === 'number' && result !== 0);
        }
        case 'cellIs': {
          const operator = attr(rule.node, 'operator', 'equal');
          if (F.isErr(v)) return false;
          const first = evaluate(rule, 0, r, c);
          if (F.isErr(first)) return false;
          const compare = b => {
            const a = v === null ? (typeof b === 'string' ? '' : 0) : v;
            if (typeof a !== typeof b) return typeof a === 'number' ? -1 : 1;
            const x = typeof a === 'string' ? a.toLowerCase() : a, y = typeof b === 'string' ? b.toLowerCase() : b;
            return x < y ? -1 : x > y ? 1 : 0;
          };
          // Excel は空白のセルを 0 として比較する
          const d = compare(first);
          if (operator === 'equal') return d === 0;
          if (operator === 'notEqual') return d !== 0;
          if (operator === 'greaterThan') return d > 0;
          if (operator === 'greaterThanOrEqual') return d >= 0;
          if (operator === 'lessThan') return d < 0;
          if (operator === 'lessThanOrEqual') return d <= 0;
          const second = evaluate(rule, 1, r, c);
          if (F.isErr(second)) return false;
          const e = compare(second);
          const between = (d >= 0 && e <= 0) || (d <= 0 && e >= 0);
          return operator === 'between' ? between : operator === 'notBetween' ? !between : false;
        }
        case 'containsText': return !!needle && text.includes(needle);
        case 'notContainsText': return !!needle && !text.includes(needle);
        case 'beginsWith': return !!needle && text.startsWith(needle);
        case 'endsWith': return !!needle && text.endsWith(needle);
        case 'containsBlanks': return !F.isErr(v) && text.trim() === '';
        case 'notContainsBlanks': return F.isErr(v) || text.trim() !== '';
        case 'containsErrors': return F.isErr(v);
        case 'notContainsErrors': return !F.isErr(v);
        case 'timePeriod': return period(attr(rule.node, 'timePeriod', ''), v);
        case 'duplicateValues':
        case 'uniqueValues': {
          if (v === null || v === '' || F.isErr(v)) return false;
          const n = collect(rule).counts.get(typeof v + ':' + String(v).toLowerCase()) || 0;
          return rule.type === 'duplicateValues' ? n > 1 : n === 1;
        }
        case 'top10': {
          if (typeof v !== 'number') return false;
          const list = collect(rule).numbers;
          if (!list.length) return false;
          let rank = +attr(rule.node, 'rank', 10);
          if (on(rule.node, 'percent', false)) rank = Math.floor(list.length * rank / 100);
          rank = Math.max(1, Math.min(rank, list.length));
          return on(rule.node, 'bottom', false) ? v <= list[rank - 1] : v >= list[list.length - rank];
        }
        case 'aboveAverage': {
          if (typeof v !== 'number') return false;
          const stats = collect(rule);
          const above = on(rule.node, 'aboveAverage', true);
          const spread = +attr(rule.node, 'stdDev', 0) * stats.deviation;
          if (on(rule.node, 'equalAverage', false) && v === stats.mean) return true;
          return above ? v > stats.mean + spread : v < stats.mean - spread;
        }
      }
      return false;
    }

    // cfvo（最小・最大・パーセントなどの指定）を数値にする
    function threshold(rule, cfvo, r, c) {
      const list = collect(rule).numbers;
      const type = attr(cfvo, 'type', 'num');
      const raw = attr(cfvo, 'val', (kid(cfvo, 'f') || {}).textContent);
      const min = list[0], max = list[list.length - 1];
      let value = 0;
      if (raw !== undefined) {
        value = +raw;
        if (isNaN(value)) {
          value = options.evaluate(F.parse(raw), {
            sheet: options.sheet, r: r, c: c, dr: r - rule.origin.r, dc: c - rule.origin.c
          });
        }
      }
      if (type === 'min') return min;
      if (type === 'max') return max;
      if (type === 'autoMin') return Math.min(0, min);
      if (type === 'autoMax') return Math.max(0, max);
      if (type === 'percent') return min + (max - min) * value / 100;
      if (type === 'percentile') {
        const k = Math.max(0, Math.min(1, value / 100)) * (list.length - 1), i = Math.floor(k);
        return list[i] + ((list[Math.min(i + 1, list.length - 1)] - list[i]) * (k - i));
      }
      return +value;
    }

    function rgb(css) {
      const probe = document.createElement('span');
      probe.style.color = css;
      document.body.appendChild(probe);
      const parts = getComputedStyle(probe).color.match(/[\d.]+/g).slice(0, 3).map(Number);
      probe.remove();
      return parts;
    }

    function colorScale(rule, r, c, v) {
      const scale = kid(rule.node, 'colorScale');
      const stops = kids(scale, 'cfvo').map((cfvo, i) => ({ at: threshold(rule, cfvo, r, c), node: kids(scale, 'color')[i] }));
      if (stops.length < 2) return null;
      let low = stops[0], high = stops[stops.length - 1];
      for (let i = 0; i < stops.length - 1; i++) {
        if (v <= stops[i + 1].at) { low = stops[i]; high = stops[i + 1]; break; }
        low = stops[i]; high = stops[i + 1];
      }
      const t = high.at === low.at ? (v >= high.at ? 1 : 0) : Math.max(0, Math.min(1, (v - low.at) / (high.at - low.at)));
      if (!low.rgb) low.rgb = rgb(options.color(low.node, '#fff'));
      if (!high.rgb) high.rgb = rgb(options.color(high.node, '#fff'));
      return 'rgb(' + low.rgb.map((x, i) => Math.round(x + (high.rgb[i] - x) * t)).join(',') + ')';
    }

    function dataBar(rule, r, c, v) {
      const bar = kid(rule.node, 'dataBar');
      const extra = rule.ext ? kid(rule.ext, 'dataBar') : (kid(bar, 'negativeFillColor') || kid(bar, 'axisColor') ? bar : null);
      const cfvos = kids(extra && kids(extra, 'cfvo').length === 2 ? extra : bar, 'cfvo');
      const min = threshold(rule, cfvos[0], r, c), max = threshold(rule, cfvos[1], r, c);
      const positive = options.color(kid(bar, 'color') || kid(extra, 'fillColor'), '#638ec6');
      const negative = on(extra, 'negativeBarColorSameAsPositive', false)
        ? positive : options.color(kid(extra, 'negativeFillColor'), '#ff0000');
      const low = Math.min(min, 0), high = Math.max(max, 0);
      let start, length, axis = null;
      if (extra && min < 0 && attr(extra, 'axisPosition', 'automatic') !== 'none') {
        const span = high - low || 1;
        const zero = attr(extra, 'axisPosition') === 'middle' ? 0.5 : -low / span;
        const value = Math.max(low, Math.min(v, high));
        const size = attr(extra, 'axisPosition') === 'middle'
          ? Math.abs(value) / (Math.max(-low, high) || 1) * 0.5 : Math.abs(value) / span;
        start = value < 0 ? zero - size : zero;
        length = size;
        axis = zero;
      } else {
        // 拡張指定が無い古い形式は、最小値でも短い棒を表示する
        const shortest = +attr(bar, 'minLength', extra ? 0 : 10) / 100;
        const longest = +attr(bar, 'maxLength', extra ? 100 : 90) / 100;
        const t = max === min ? 1 : Math.max(0, Math.min(1, (v - min) / (max - min)));
        start = 0;
        length = shortest + (longest - shortest) * t;
      }
      if (attr(extra, 'direction') === 'rightToLeft') {
        start = 1 - start - length;
        if (axis !== null) axis = 1 - axis;
      }
      return {
        start: start * 100, length: length * 100, axis: axis === null ? null : axis * 100,
        color: v < 0 ? negative : positive,
        gradient: on(extra, 'gradient', true),
        negative: v < 0,
        showValue: on(bar, 'showValue', true) && on(extra, 'showValue', true)
      };
    }

    function icon(rule, r, c, v) {
      const set = kid(rule.node, 'iconSet') || (rule.ext && kid(rule.ext, 'iconSet'));
      const cfvos = kids(set, 'cfvo');
      let index = 0;
      for (let i = 1; i < cfvos.length; i++) {
        const limit = threshold(rule, cfvos[i], r, c);
        if (on(cfvos[i], 'gte', true) ? v >= limit : v > limit) index = i;
      }
      let name = attr(set, 'iconSet', '3TrafficLights1');
      if (on(set, 'reverse', false)) index = cfvos.length - 1 - index;
      const custom = kids(set, 'cfIcon')[index];
      if (custom) { name = attr(custom, 'iconSet', name); index = +attr(custom, 'iconId', 0); }
      return { set: name, index: index, showValue: on(set, 'showValue', true) };
    }

    return function at(r, c) {
      const result = { dxfs: [], fill: null, bar: null, icon: null };
      for (const rule of rules) {
        if (!inside(rule, r, c)) continue;
        try {
          if (rule.type === 'colorScale' || rule.type === 'dataBar' || rule.type === 'iconSet') {
            const v = options.value(r, c);
            if (typeof v !== 'number') continue;
            if (rule.type === 'colorScale') result.fill = result.fill || colorScale(rule, r, c, v);
            else if (rule.type === 'dataBar') result.bar = result.bar || dataBar(rule, r, c, v);
            else result.icon = result.icon || icon(rule, r, c, v);
          } else if (matches(rule, r, c)) {
            if (rule.dxf) result.dxfs.push(rule.dxf);
            if (rule.stop) break;
          }
        } catch (e) {
          // 対応していない条件は適用しない（誤った色を付けない）
        }
      }
      return result;
    };
  }

  // ---- アイコンセット（SVG で描く） ----
  const RED = '#d9432f', YELLOW = '#f2b200', GREEN = '#3f9b46', GRAY = '#7f7f7f', BLACK = '#333', PINK = '#f08a80', BLUE = '#4472c4';
  const NS = 'http://www.w3.org/2000/svg';
  function svg(tag, attributes) {
    const node = document.createElementNS(NS, tag);
    Object.keys(attributes).forEach(k => node.setAttribute(k, attributes[k]));
    return node;
  }
  const path = (d, fill) => svg('path', { d: d, fill: fill });
  const circle = (fill, r) => svg('circle', { cx: 8, cy: 8, r: r || 7, fill: fill });
  const ARROW = 'M8 1L15 8H11V15H5V8H1Z';
  const arrow = (angle, fill) => {
    const p = path(ARROW, fill);
    p.setAttribute('transform', 'rotate(' + angle + ' 8 8)');
    return p;
  };
  const line = (d, color) => svg('path', { d: d, fill: 'none', stroke: color, 'stroke-width': 2.4, 'stroke-linecap': 'round' });
  const mark = (kind, color) => line(kind === 'check' ? 'M3 8.5L6.5 12L13 4.5' : kind === 'bang' ? 'M8 3V9M8 12.8V13' : 'M4 4L12 12M12 4L4 12', color);
  const rating = (filled, total) => Array.from({ length: total }, (_, i) =>
    svg('rect', { x: 1 + i * (14 / total), y: 12 - (i + 1) * (10 / total), width: 14 / total - 1,
      height: (i + 1) * (10 / total) + 2, fill: i < filled ? BLUE : '#d0d0d0' }));
  const quarter = n => {
    const parts = [svg('circle', { cx: 8, cy: 8, r: 6.5, fill: '#fff', stroke: BLACK, 'stroke-width': 1 })];
    if (n === 4) parts.push(circle(BLACK, 6.5));
    else if (n) {
      const end = [[14.5, 8], [8, 14.5], [1.5, 8]][n - 1];
      parts.push(path('M8 8V1.5A6.5 6.5 0 ' + (n > 2 ? 1 : 0) + ' 1 ' + end[0] + ' ' + end[1] + 'Z', BLACK));
    }
    return parts;
  };
  const star = fill => {
    const node = path('M8 1L10 6H15L11 9.5L12.5 15L8 11.8L3.5 15L5 9.5L1 6H6Z', fill === 2 ? YELLOW : '#fff');
    node.setAttribute('stroke', '#b98900');
    if (fill !== 1) return [node];
    return [node, path('M8 1L6 6H1L5 9.5L3.5 15L8 11.8Z', YELLOW)];
  };
  const boxes = n => [[2, 9], [9, 9], [2, 2], [9, 2]].map((p, i) =>
    svg('rect', { x: p[0], y: p[1], width: 5, height: 5, fill: i < n ? BLUE : '#d0d0d0' }));
  const flag = fill => [line('M3 2V15', GRAY), path('M4 2H14L11 5.5L14 9H4Z', fill)];

  const ICONS = {
    '3Arrows': [[arrow(180, RED)], [arrow(90, YELLOW)], [arrow(0, GREEN)]],
    '3ArrowsGray': [[arrow(180, GRAY)], [arrow(90, GRAY)], [arrow(0, GRAY)]],
    '4Arrows': [[arrow(180, RED)], [arrow(135, YELLOW)], [arrow(45, YELLOW)], [arrow(0, GREEN)]],
    '4ArrowsGray': [[arrow(180, GRAY)], [arrow(135, GRAY)], [arrow(45, GRAY)], [arrow(0, GRAY)]],
    '5Arrows': [[arrow(180, RED)], [arrow(135, YELLOW)], [arrow(90, YELLOW)], [arrow(45, YELLOW)], [arrow(0, GREEN)]],
    '5ArrowsGray': [[arrow(180, GRAY)], [arrow(135, GRAY)], [arrow(90, GRAY)], [arrow(45, GRAY)], [arrow(0, GRAY)]],
    '3Flags': [flag(RED), flag(YELLOW), flag(GREEN)],
    '3TrafficLights1': [[circle(RED)], [circle(YELLOW)], [circle(GREEN)]],
    '3TrafficLights2': [RED, YELLOW, GREEN].map(c => [svg('rect', { x: 0, y: 0, width: 16, height: 16, rx: 3, fill: BLACK }), circle(c, 5.5)]),
    '4TrafficLights': [[circle(BLACK)], [circle(RED)], [circle(YELLOW)], [circle(GREEN)]],
    '4RedToBlack': [[circle(BLACK)], [circle(GRAY)], [circle(PINK)], [circle(RED)]],
    '3Signs': [[path('M8 1L15 8L8 15L1 8Z', RED)], [path('M8 1L15 14H1Z', YELLOW)], [circle(GREEN)]],
    '3Symbols': [[circle(RED), mark('x', '#fff')], [circle(YELLOW), mark('bang', '#fff')], [circle(GREEN), mark('check', '#fff')]],
    '3Symbols2': [[mark('x', RED)], [mark('bang', YELLOW)], [mark('check', GREEN)]],
    '3Stars': [star(0), star(1), star(2)],
    '3Triangles': [[path('M2 5H14L8 13Z', RED)], [path('M2 5H14V7H2ZM2 9H14V11H2Z', YELLOW)], [path('M2 12H14L8 4Z', GREEN)]],
    '4Rating': [rating(1, 4), rating(2, 4), rating(3, 4), rating(4, 4)],
    '5Rating': [rating(0, 4), rating(1, 4), rating(2, 4), rating(3, 4), rating(4, 4)],
    '5Quarters': [quarter(0), quarter(1), quarter(2), quarter(3), quarter(4)],
    '5Boxes': [boxes(0), boxes(1), boxes(2), boxes(3), boxes(4)]
  };

  function iconElement(icon) {
    const set = ICONS[icon.set];
    if (!set || !set[icon.index]) return null;
    const root = svg('svg', { viewBox: '0 0 16 16', class: 'cf-icon' });
    set[icon.index].forEach(node => root.appendChild(node.cloneNode(true)));
    return root;
  }

  global.NopeConditional = { readRules: readRules, engine: engine, iconElement: iconElement };
})(window);
