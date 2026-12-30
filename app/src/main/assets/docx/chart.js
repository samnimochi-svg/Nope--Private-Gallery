// Excel・Word のグラフ（DrawingML chart）を SVG で描く。値はファイルに保存されたキャッシュを使う。
(function (global) {
  const NS = 'http://www.w3.org/2000/svg';
  const MAX_POINTS = 500, MAX_SERIES = 40;
  const all = (node, name) => node ? Array.from(node.getElementsByTagNameNS('*', name)) : [];
  const kid = (node, name) => node && Array.from(node.children).find(c => c.localName === name);
  const kids = (node, name) => node ? Array.from(node.children).filter(c => c.localName === name) : [];
  const val = (node, name, fallback) => {
    const k = kid(node, name);
    return k && k.hasAttribute('val') ? k.getAttribute('val') : fallback;
  };
  function svg(tag, attributes, text) {
    const node = document.createElementNS(NS, tag);
    Object.keys(attributes || {}).forEach(k => node.setAttribute(k, attributes[k]));
    if (text !== undefined) node.textContent = text;
    // 表示先の CSS（docx-preview は svg の塗りを透明にする）に左右されないようにする
    if (tag === 'text') node.style.fill = (attributes && attributes.fill) || '#444';
    return node;
  }
  const DEFAULTS = ['4472C4', 'ED7D31', 'A5A5A5', 'FFC000', '5B9BD5', '70AD47'];
  const TYPES = ['barChart', 'bar3DChart', 'lineChart', 'line3DChart', 'pieChart', 'pie3DChart', 'ofPieChart',
    'doughnutChart', 'areaChart', 'area3DChart', 'scatterChart', 'bubbleChart', 'radarChart'];

  // theme: テーマ色の 16 進表記 [lt1, dk1, lt2, dk2, accent1..6]
  function colorOf(spPr, theme, fallback) {
    const fill = kid(spPr, 'solidFill') || kid(kid(spPr, 'ln'), 'solidFill') ||
      (kid(spPr, 'gradFill') && all(kid(spPr, 'gradFill'), 'gs')[0]);
    const color = fill && fill.firstElementChild;
    if (!color) return fallback;
    const scheme = { bg1: 0, lt1: 0, tx1: 1, dk1: 1, bg2: 2, tx2: 3, lt2: 2, dk2: 3,
      accent1: 4, accent2: 5, accent3: 6, accent4: 7, accent5: 8, accent6: 9 };
    const hex = color.localName === 'srgbClr' ? color.getAttribute('val') : theme[scheme[color.getAttribute('val')]];
    if (!/^[0-9a-f]{6}$/i.test(hex || '')) return fallback;
    let rgb = [0, 2, 4].map(i => parseInt(hex.substr(i, 2), 16));
    const mod = kid(color, 'lumMod'), off = kid(color, 'lumOff');
    if (mod) rgb = rgb.map(v => v * mod.getAttribute('val') / 100000);
    if (off) rgb = rgb.map(v => v + 255 * off.getAttribute('val') / 100000);
    return 'rgb(' + rgb.map(v => Math.round(Math.min(255, v))).join(',') + ')';
  }

  function points(node) {
    const cache = node && (all(node, 'numCache')[0] || all(node, 'strCache')[0] ||
      all(node, 'numLit')[0] || all(node, 'strLit')[0] || all(node, 'lvl')[0]);
    const out = [];
    kids(cache, 'pt').forEach(pt => {
      const i = +pt.getAttribute('idx');
      if (i >= 0 && i < MAX_POINTS) out[i] = (kid(pt, 'v') || {}).textContent;
    });
    const count = Math.min(MAX_POINTS, +val(cache, 'ptCount', out.length) || out.length);
    return Array.from({ length: count }, (_, i) => out[i]);
  }

  function parse(doc, theme) {
    const chart = all(doc, 'chart')[0];
    const plot = kid(chart, 'plotArea');
    if (!plot) return null;
    const groups = [];
    let n = 0;
    Array.from(plot.children).filter(c => TYPES.includes(c.localName)).forEach(node => {
      const type = node.localName.replace('3D', '').replace('Chart', '').replace('ofPie', 'pie').replace('bubble', 'scatter');
      const series = kids(node, 'ser').slice(0, MAX_SERIES).map(ser => {
        const index = +val(ser, 'idx', n++);
        const fallback = '#' + (theme[4 + index % 6] || DEFAULTS[index % 6]);
        const tx = kid(ser, 'tx');
        const values = points(kid(ser, 'val') || kid(ser, 'yVal')).map(v => v === undefined || isNaN(+v) ? null : +v);
        const pointColors = {};
        kids(ser, 'dPt').forEach(p => { pointColors[val(p, 'idx')] = colorOf(kid(p, 'spPr'), theme, null); });
        const labels = kid(ser, 'dLbls') || kid(node, 'dLbls');
        return {
          name: points(tx)[0] || (kid(tx, 'v') || {}).textContent || '系列' + (index + 1),
          values: values,
          categories: points(kid(ser, 'cat') || kid(ser, 'xVal')),
          color: colorOf(kid(ser, 'spPr'), theme, fallback),
          pointColors: pointColors,
          marker: val(kid(ser, 'marker'), 'symbol', '') !== 'none',
          noLine: !!kid(kid(kid(ser, 'spPr'), 'ln'), 'noFill'),
          showValue: val(labels, 'showVal', '0') === '1',
          showPercent: val(labels, 'showPercent', '0') === '1'
        };
      });
      if (series.length) {
        groups.push({ type: type, series: series,
          horizontal: val(node, 'barDir', 'col') === 'bar',
          grouping: val(node, 'grouping', 'clustered'),
          vary: val(node, 'varyColors', '0') === '1',
          hole: +val(node, 'holeSize', 50) / 100,
          style: val(node, 'scatterStyle', 'marker') });
      }
    });
    if (!groups.length) return null;
    const title = kid(chart, 'title');
    let text = all(title, 't').map(t => t.textContent).join('') || points(kid(title, 'tx'))[0] || '';
    if (title && !text && groups.length === 1 && groups[0].series.length === 1) text = groups[0].series[0].name;
    const legend = kid(chart, 'legend');
    const axes = kids(plot, 'valAx').map(a => ({
      min: val(kid(a, 'scaling'), 'min', null), max: val(kid(a, 'scaling'), 'max', null)
    }));
    return { title: text, groups: groups, legend: legend ? val(legend, 'legendPos', 'r') : null, axis: axes[0] || {} };
  }

  function ticks(min, max) {
    const span = max - min || Math.abs(max) || 1;
    const rough = span / 5, base = Math.pow(10, Math.floor(Math.log10(rough)));
    const step = [1, 2, 2.5, 5, 10].map(k => k * base).find(k => k >= rough);
    const from = Math.floor(min / step + 1e-9) * step, to = Math.ceil(max / step - 1e-9) * step;
    const out = [];
    for (let i = 0; i <= 50 && from + step * i <= to + step / 1000; i++) out.push(+(from + step * i).toPrecision(12));
    return out;
  }
  const format = v => Math.abs(v) >= 1000 ? v.toLocaleString('en-US') : String(+v.toFixed(4));

  function draw(model, width, height) {
    const root = svg('svg', { viewBox: '0 0 ' + width + ' ' + height, width: '100%', height: '100%',
      'font-family': 'sans-serif', 'font-size': 11, fill: '#444' });
    root.appendChild(svg('rect', { x: 0.5, y: 0.5, width: width - 1, height: height - 1, fill: '#fff', stroke: '#ccc' }));
    let top = 8, bottom = 8, left = 8, right = 12;
    if (model.title) {
      root.appendChild(svg('text', { x: width / 2, y: top + 13, 'text-anchor': 'middle', 'font-size': 14 }, model.title));
      top += 24;
    }
    const pie = model.groups[0].type === 'pie' || model.groups[0].type === 'doughnut';
    const first = model.groups[0].series[0];
    const count = Math.max(...model.groups.map(g => Math.max(...g.series.map(s => s.values.length))), 1);
    const categories = Array.from({ length: count }, (_, i) => first.categories[i] !== undefined ? first.categories[i] : String(i + 1));
    const slice = i => first.pointColors[i] || '#' + DEFAULTS[i % 6];

    // 凡例
    if (model.legend) {
      const items = pie ? categories.map((c, i) => ({ name: c, color: slice(i) }))
        : [].concat(...model.groups.map(g => g.series));
      const size = s => 18 + String(s).length * 9;
      if (model.legend === 'r' || model.legend === 'l' || model.legend === 'tr') {
        const w = Math.min(width * 0.35, Math.max(...items.map(i => size(i.name))) + 8);
        const x = model.legend === 'l' ? left : width - w - 4;
        items.slice(0, Math.floor((height - top - 8) / 16)).forEach((item, i) => legendItem(item, x, top + 8 + i * 16));
        if (model.legend === 'l') left += w; else right = w + 8;
      } else {
        const rows = [[]];
        let used = 0;
        items.forEach(item => {
          if (used + size(item.name) > width - 16 && used) { rows.push([]); used = 0; }
          rows[rows.length - 1].push(item);
          used += size(item.name) + 10;
        });
        const shown = rows.slice(0, 3), block = shown.length * 16;
        const start = model.legend === 't' ? top + 8 : height - block - 2;
        shown.forEach((row, y) => {
          let x = (width - row.reduce((s, i) => s + size(i.name) + 10, -10)) / 2;
          row.forEach(item => { legendItem(item, x, start + y * 16); x += size(item.name) + 10; });
        });
        if (model.legend === 't') top += block + 6; else bottom += block + 4;
      }
    }
    function legendItem(item, x, y) {
      root.appendChild(svg('rect', { x: x, y: y - 4, width: 9, height: 9, fill: item.color }));
      root.appendChild(svg('text', { x: x + 13, y: y + 4 }, item.name));
    }

    if (pie) drawPie(); else if (model.groups[0].type === 'radar') drawRadar(); else drawAxes();
    return root;

    function drawPie() {
      const group = model.groups[0];
      const rings = group.type === 'doughnut' ? group.series : group.series.slice(0, 1);
      const cx = left + (width - left - right) / 2, cy = top + (height - top - bottom) / 2;
      const radius = Math.max(10, Math.min(width - left - right, height - top - bottom) / 2 - 4);
      const inner = group.type === 'doughnut' ? radius * group.hole : 0;
      rings.forEach((series, ring) => {
        const thickness = (radius - inner) / rings.length;
        const r2 = group.type === 'doughnut' ? inner + thickness * (ring + 1) : radius;
        const r1 = group.type === 'doughnut' ? inner + thickness * ring : 0;
        const total = series.values.reduce((s, v) => s + Math.abs(v || 0), 0);
        if (!total) return;
        let angle = -Math.PI / 2;
        series.values.forEach((v, i) => {
          const sweep = Math.min(Math.abs(v || 0) / total * Math.PI * 2, Math.PI * 2 - 1e-4);
          if (!sweep) return;
          const at = (r, a) => (cx + r * Math.cos(a)) + ' ' + (cy + r * Math.sin(a));
          const large = sweep > Math.PI ? 1 : 0, end = angle + sweep;
          const d = 'M' + at(r2, angle) + 'A' + r2 + ' ' + r2 + ' 0 ' + large + ' 1 ' + at(r2, end) +
            (r1 ? 'L' + at(r1, end) + 'A' + r1 + ' ' + r1 + ' 0 ' + large + ' 0 ' + at(r1, angle) : 'L' + cx + ' ' + cy) + 'Z';
          root.appendChild(svg('path', { d: d, fill: series.pointColors[i] || '#' + DEFAULTS[i % 6], stroke: '#fff' }));
          const label = series.showPercent ? Math.round(Math.abs(v) / total * 100) + '%' : series.showValue ? format(v) : '';
          if (label) {
            const middle = angle + sweep / 2, r = (r1 + r2) / 2 + (r1 ? 0 : radius * 0.15);
            root.appendChild(svg('text', { x: cx + r * Math.cos(middle), y: cy + r * Math.sin(middle) + 4,
              'text-anchor': 'middle', fill: '#fff', 'font-weight': 'bold' }, label));
          }
          angle = end;
        });
      });
    }

    function drawRadar() {
      const series = model.groups[0].series;
      const cx = left + (width - left - right) / 2, cy = top + (height - top - bottom) / 2;
      const radius = Math.max(10, Math.min(width - left - right, height - top - bottom) / 2 - 16);
      const steps = ticks(0, Math.max(...series.map(s => Math.max(...s.values.map(v => v || 0))), 1));
      const max = steps[steps.length - 1] || 1;
      const at = (i, v) => {
        const a = -Math.PI / 2 + i / count * Math.PI * 2;
        return (cx + radius * v / max * Math.cos(a)) + ',' + (cy + radius * v / max * Math.sin(a));
      };
      steps.slice(1).forEach(t => root.appendChild(svg('polygon', {
        points: categories.map((_, i) => at(i, t)).join(' '), fill: 'none', stroke: '#ddd' })));
      categories.forEach((c, i) => {
        const p = at(i, max * (radius + 10) / radius).split(',');
        root.appendChild(svg('text', { x: p[0], y: +p[1] + 4, 'text-anchor': 'middle' }, c));
      });
      series.forEach(s => root.appendChild(svg('polygon', {
        points: categories.map((_, i) => at(i, Math.max(0, s.values[i] || 0))).join(' '),
        fill: 'none', stroke: s.color, 'stroke-width': 2 })));
    }

    function drawAxes() {
      const horizontal = model.groups[0].type === 'bar' && model.groups[0].horizontal;
      const scatter = model.groups[0].type === 'scatter';
      const percent = model.groups.some(g => g.grouping === 'percentStacked');
      let low = 0, high = 0;
      model.groups.forEach(g => {
        const stacked = g.grouping === 'stacked' || g.grouping === 'percentStacked';
        if (stacked) {
          for (let i = 0; i < count; i++) {
            let up = 0, down = 0;
            g.series.forEach(s => { const v = s.values[i] || 0; if (v > 0) up += v; else down += v; });
            high = Math.max(high, up); low = Math.min(low, down);
          }
        } else {
          g.series.forEach(s => s.values.forEach(v => {
            if (v !== null) { high = Math.max(high, v); low = Math.min(low, v); }
          }));
        }
      });
      if (percent) { low = low < 0 ? -100 : 0; high = 100; }
      const axis = model.axis;
      const scale = ticks(axis.min !== null && axis.min !== undefined ? +axis.min : low,
        axis.max !== null && axis.max !== undefined ? +axis.max : high);
      const min = scale[0], max = scale[scale.length - 1];
      const labelWidth = horizontal
        ? Math.min(width * 0.3, Math.max(...categories.map(c => String(c).length * 9))) + 6
        : Math.max(...scale.map(t => format(t).length)) * 6.5 + 6;
      const x0 = left + labelWidth, x1 = width - right, y0 = top + 6, y1 = height - bottom - 18;
      const span = max - min || 1;
      const along = v => {
        const t = (Math.max(min, Math.min(max, v)) - min) / span;
        return horizontal ? x0 + t * (x1 - x0) : y1 - t * (y1 - y0);
      };
      scale.forEach(t => {
        const p = along(t);
        root.appendChild(svg('line', horizontal
          ? { x1: p, x2: p, y1: y0, y2: y1, stroke: '#ddd' } : { x1: x0, x2: x1, y1: p, y2: p, stroke: '#ddd' }));
        root.appendChild(svg('text', horizontal
          ? { x: p, y: y1 + 14, 'text-anchor': 'middle' } : { x: x0 - 4, y: p + 4, 'text-anchor': 'end' },
          format(t) + (percent ? '%' : '')));
      });
      const size = (horizontal ? y1 - y0 : x1 - x0) / count;
      const every = Math.ceil(count / Math.max(1, (horizontal ? y1 - y0 : x1 - x0) / (horizontal ? 14 : 40)));
      // 散布図の横軸は数値
      let xAt = i => x0 + size * (i + 0.5);
      if (scatter) {
        const xs = [].concat(...model.groups[0].series.map(s => s.values.map((_, i) => +s.categories[i] || i + 1)));
        const xScale = ticks(Math.min(0, ...xs), Math.max(...xs, 1));
        const xSpan = xScale[xScale.length - 1] - xScale[0] || 1;
        xAt = v => x0 + (v - xScale[0]) / xSpan * (x1 - x0);
        xScale.forEach(t => root.appendChild(svg('text', { x: xAt(t), y: y1 + 14, 'text-anchor': 'middle' }, format(t))));
      } else {
        categories.forEach((c, i) => {
          if (i % every) return;
          root.appendChild(svg('text', horizontal
            ? { x: x0 - 4, y: y0 + size * (i + 0.5) + 4, 'text-anchor': 'end' }
            : { x: xAt(i), y: y1 + 14, 'text-anchor': 'middle' }, String(c).slice(0, 12)));
        });
      }
      model.groups.forEach(g => {
        const stacked = g.grouping === 'stacked' || g.grouping === 'percentStacked';
        const totals = Array.from({ length: count }, (_, i) => g.series.reduce((s, x) => s + Math.abs(x.values[i] || 0), 0) || 1);
        const positive = Array(count).fill(0), negative = Array(count).fill(0);
        const stackedValue = (v, i) => {
          if (g.grouping === 'percentStacked') v = v / totals[i] * 100;
          const sums = v >= 0 ? positive : negative;
          const from = sums[i];
          sums[i] += v;
          return [from, sums[i]];
        };
        g.series.forEach((s, k) => {
          if (g.type === 'bar') {
            const band = size * 0.7, thickness = stacked ? band : band / g.series.length;
            s.values.forEach((v, i) => {
              if (v === null) return;
              const range = stacked ? stackedValue(v, i) : [0, v];
              const a = along(range[0]), b = along(range[1]);
              const offset = size * i + size * 0.15 + (stacked ? 0 : thickness * k);
              const color = s.pointColors[i] || (g.vary && g.series.length === 1 ? '#' + DEFAULTS[i % 6] : s.color);
              root.appendChild(svg('rect', horizontal
                ? { x: Math.min(a, b), y: y0 + offset, width: Math.abs(b - a), height: thickness, fill: color }
                : { x: x0 + offset, y: Math.min(a, b), width: thickness, height: Math.abs(b - a), fill: color }));
              if (s.showValue) {
                root.appendChild(svg('text', horizontal
                  ? { x: Math.max(a, b) + 3, y: y0 + offset + thickness / 2 + 4 }
                  : { x: x0 + offset + thickness / 2, y: Math.min(a, b) - 3, 'text-anchor': 'middle' }, format(v)));
              }
            });
            return;
          }
          const pts = [], base = [];
          s.values.forEach((v, i) => {
            if (v === null) { pts.push(null); return; }
            const range = stacked ? stackedValue(v, i) : [0, v];
            const x = scatter ? xAt(+s.categories[i] || i + 1) : xAt(i);
            pts.push([x, along(range[1]), v]);
            base.push([x, along(range[0])]);
          });
          const solid = pts.filter(Boolean);
          if (!solid.length) return;
          if (g.type === 'area') {
            root.appendChild(svg('polygon', { points: solid.concat(base.reverse()).map(p => p[0] + ',' + p[1]).join(' '),
              fill: s.color, 'fill-opacity': 0.75 }));
          } else {
            if (!s.noLine && !(scatter && g.style === 'marker')) {
              let d = '', pen = false;
              pts.forEach(p => { if (p) { d += (pen ? 'L' : 'M') + p[0] + ' ' + p[1]; pen = true; } else pen = false; });
              root.appendChild(svg('path', { d: d, fill: 'none', stroke: s.color, 'stroke-width': 2 }));
            }
            if (scatter || (s.marker && count <= 60)) {
              solid.forEach(p => root.appendChild(svg('circle', { cx: p[0], cy: p[1], r: 2.8, fill: s.color })));
            }
          }
          if (s.showValue) {
            solid.forEach(p => root.appendChild(svg('text', { x: p[0], y: p[1] - 6, 'text-anchor': 'middle' }, format(p[2]))));
          }
        });
      });
      const zero = along(0);
      root.appendChild(svg('line', horizontal
        ? { x1: zero, x2: zero, y1: y0, y2: y1, stroke: '#888' } : { x1: x0, x2: x1, y1: zero, y2: zero, stroke: '#888' }));
    }
  }

  // グラフの XML 文書から SVG を作る。対応していない種類は null
  function render(doc, width, height, theme) {
    try {
      const model = parse(doc, theme || []);
      return model ? draw(model, Math.max(80, width), Math.max(60, height)) : null;
    } catch (e) {
      return null;
    }
  }

  global.NopeChart = { render: render };
})(window);
