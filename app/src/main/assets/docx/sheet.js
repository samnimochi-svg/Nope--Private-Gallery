// 結果は document.title で Android 側へ通知する（JavaScript ブリッジは使わない）
// 値は textContent だけで画面に入れる（文書内の文字列を HTML として解釈しない）
(async function () {
  const MAX_ROWS = 2000, MAX_COLS = 100;
  const screenWidth = window.innerWidth;
  const INDEXED = ('000000 FFFFFF FF0000 00FF00 0000FF FFFF00 FF00FF 00FFFF 000000 FFFFFF FF0000 00FF00 0000FF FFFF00 FF00FF 00FFFF ' +
    '800000 008000 000080 808000 800080 008080 C0C0C0 808080 9999FF 993366 FFFFCC CCFFFF 660066 FF8080 0066CC CCCCFF ' +
    '000080 FF00FF FFFF00 00FFFF 800080 800000 008080 0000FF 00CCFF CCFFFF CCFFCC FFFF99 99CCFF FF99CC CC99FF FFCC99 ' +
    '3366FF 33CCCC 99CC00 FFCC00 FF9900 FF6600 666699 969696 003366 339966 003300 333300 993300 993366 333399 333333').split(' ');
  const LINE = { thin: '1px solid', hair: '1px dotted', dotted: '1px dotted', dashed: '1px dashed', dashDot: '1px dashed',
    dashDotDot: '1px dotted', medium: '2px solid', mediumDashed: '2px dashed', mediumDashDot: '2px dashed',
    mediumDashDotDot: '2px dotted', slantDashDot: '2px dashed', thick: '3px solid', double: '3px double' };
  const SIDES = ['top', 'right', 'bottom', 'left'];
  // 日本語版 Excel の組み込み日付・時刻書式（SheetJS は中国語の書式として扱うため置き換える）
  const YMD = 'yyyy/m/d', YMDJ = 'yyyy"年"m"月"d"日"', YMJ = 'yyyy"年"m"月"', MDJ = 'm"月"d"日"';
  const JA_FORMATS = { 27: YMD, 28: YMDJ, 29: YMDJ, 30: 'm/d/yy', 31: YMDJ, 32: 'h"時"mm"分"', 33: 'h"時"mm"分"ss"秒"',
    34: YMJ, 35: MDJ, 36: YMD, 50: YMD, 51: YMDJ, 52: YMJ, 53: MDJ, 54: YMDJ, 55: YMJ, 56: MDJ, 57: YMD, 58: YMDJ };

  const all = (node, name) => node ? Array.from(node.getElementsByTagNameNS('*', name)) : [];
  const one = (node, name) => all(node, name)[0];
  const kid = (node, name) => node && Array.from(node.children).find(c => c.localName === name);
  const kids = (node, name) => node ? Array.from(node.children).filter(c => c.localName === name) : [];
  const attr = (node, name, fallback) => node && node.hasAttribute(name) ? node.getAttribute(name) : fallback;
  const rid = (node, name) => node && (node.getAttribute('r:' + name) || node.getAttributeNS(
    'http://schemas.openxmlformats.org/officeDocument/2006/relationships', name));
  function el(tag, text) {
    const node = document.createElement(tag);
    if (text !== undefined) node.textContent = text;
    return node;
  }

  let zip = null, theme = [], styles = null, richImages = {}, shared = [], formats = {}, tableStyles = {};
  async function xml(path) {
    const file = zip && zip.file(path);
    return file ? new DOMParser().parseFromString(await file.async('string'), 'application/xml') : null;
  }
  async function image(path) {
    const file = zip.file(path);
    if (!file || !/\.(png|jpe?g|gif|bmp)$/i.test(path)) return null;
    return 'data:image/' + path.split('.').pop().toLowerCase().replace('jpg', 'jpeg') + ';base64,' + await file.async('base64');
  }
  function resolve(base, target) {
    if (target.startsWith('/')) return target.slice(1);
    const parts = base.split('/').slice(0, -1);
    target.split('/').forEach(p => p === '..' ? parts.pop() : parts.push(p));
    return parts.join('/');
  }
  async function rels(path) {
    const i = path.lastIndexOf('/');
    const doc = await xml(path.slice(0, i) + '/_rels' + path.slice(i) + '.rels');
    const map = {};
    all(doc, 'Relationship').forEach(r => {
      if (attr(r, 'TargetMode') !== 'External') map[attr(r, 'Id')] = resolve(path, attr(r, 'Target'));
    });
    return map;
  }

  async function typedRels(path, type) {
    const i = path.lastIndexOf('/');
    const doc = await xml(path.slice(0, i) + '/_rels' + path.slice(i) + '.rels');
    return all(doc, 'Relationship').filter(r => attr(r, 'Type', '').endsWith('/' + type) && attr(r, 'TargetMode') !== 'External')
      .map(r => resolve(path, attr(r, 'Target')));
  }

  // テーマ色・インデックス色・濃淡（tint）を CSS の色にする
  function tinted(hex, tint) {
    let rgb = [0, 2, 4].map(i => parseInt(hex.substr(i, 2), 16));
    if (tint) {
      // HSL の明度を変える
      const [r, g, b] = rgb.map(v => v / 255);
      const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min;
      let l = (max + min) / 2;
      const s = d ? d / (1 - Math.abs(2 * l - 1)) : 0;
      const h = !d ? 0 : max === r ? ((g - b) / d + 6) % 6 : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
      l = tint < 0 ? l * (1 + tint) : l * (1 - tint) + tint;
      return 'hsl(' + h * 60 + ',' + s * 100 + '%,' + l * 100 + '%)';
    }
    return '#' + hex;
  }
  function color(node, fallback) {
    if (!node) return fallback;
    let hex = null;
    if (node.hasAttribute('rgb')) hex = node.getAttribute('rgb').slice(-6);
    else if (node.hasAttribute('theme')) hex = theme[+node.getAttribute('theme')];
    else if (node.hasAttribute('indexed')) hex = INDEXED[+node.getAttribute('indexed')];
    return hex ? tinted(hex, +attr(node, 'tint', 0)) : fallback;
  }

  // font / fill / border の定義を CSS にする（通常の書式と条件付き書式で共用）
  function fontFamily(name) {
    const clean = String(name).replace(/["'\\;{}]/g, '');
    const generic = /明朝|Mincho|Times|Cambria|Georgia/i.test(clean) ? 'serif'
      : /Courier|Consolas|Mono/i.test(clean) ? 'monospace' : 'sans-serif';
    return '"' + clean + '", ' + generic;
  }
  function fontCss(font, css) {
    if (!font) return;
    const flag = n => { const k = kid(font, n); return k ? attr(k, 'val', '1') !== '0' && attr(k, 'val') !== 'false' : null; };
    const size = kid(font, 'sz'), name = kid(font, 'name') || kid(font, 'rFont');
    if (size) css.fontSize = (+attr(size, 'val') * 4 / 3) + 'px';
    if (name) css.fontFamily = fontFamily(attr(name, 'val'));
    if (flag('b') !== null) css.fontWeight = flag('b') ? 'bold' : 'normal';
    if (flag('i') !== null) css.fontStyle = flag('i') ? 'italic' : 'normal';
    const underline = kid(font, 'u'), strike = flag('strike');
    if (underline || strike !== null) {
      const style = attr(underline, 'val', 'single');
      const lines = [underline && style !== 'none' ? 'underline' : '', strike ? 'line-through' : ''].filter(Boolean);
      css.textDecorationLine = lines.join(' ') || 'none';
      if (/double/.test(style) && underline) css.textDecorationStyle = 'double';
    }
    if (kid(font, 'color')) css.color = color(kid(font, 'color'), '#000');
  }

  function patternImage(type, fg) {
    const stripe = (angle, gap, width) => 'repeating-linear-gradient(' + angle + 'deg,' + fg + ' 0 ' + width +
      'px,transparent ' + width + 'px ' + gap + 'px)';
    const thick = /^dark/.test(type) ? 2 : 1;
    const kind = type.replace(/^(dark|light)/, '');
    if (kind === 'Horizontal') return stripe(0, 4, thick);
    if (kind === 'Vertical') return stripe(90, 4, thick);
    if (kind === 'Down') return stripe(45, 5, thick);
    if (kind === 'Up') return stripe(135, 5, thick);
    if (kind === 'Grid') return stripe(0, 4, thick) + ',' + stripe(90, 4, thick);
    if (kind === 'Trellis') return stripe(45, 5, thick) + ',' + stripe(135, 5, thick);
    return null;
  }
  // 灰色の網掛けは、前景色と背景色を混ぜた単色で表す
  const DENSITY = { gray0625: 0.0625, gray125: 0.125, lightGray: 0.25, mediumGray: 0.5, darkGray: 0.75 };

  function fillCss(fill, css, conditional) {
    const gradient = kid(fill, 'gradientFill');
    if (gradient) {
      const stops = kids(gradient, 'stop').map(n => color(kid(n, 'color'), '#fff') + ' ' + (+attr(n, 'position', 0) * 100) + '%');
      if (stops.length > 1) {
        css.backgroundImage = attr(gradient, 'type') === 'path'
          ? 'radial-gradient(' + stops.join(',') + ')'
          : 'linear-gradient(' + (+attr(gradient, 'degree', 0) + 90) + 'deg,' + stops.join(',') + ')';
      }
      return;
    }
    const p = kid(fill, 'patternFill');
    if (!p) return;
    const type = attr(p, 'patternType', conditional ? 'solid' : 'none');
    if (type === 'none') {
      if (conditional) { css.backgroundColor = 'transparent'; css.backgroundImage = 'none'; }
      return;
    }
    if (type === 'solid') {
      const value = conditional ? color(kid(p, 'bgColor'), color(kid(p, 'fgColor'))) : color(kid(p, 'fgColor'));
      if (value) { css.backgroundColor = value; css.backgroundImage = 'none'; }
      return;
    }
    const fg = color(kid(p, 'fgColor'), '#000'), bg = color(kid(p, 'bgColor'), '#fff');
    if (type in DENSITY) css.backgroundColor = 'color-mix(in srgb, ' + fg + ' ' + DENSITY[type] * 100 + '%, ' + bg + ')';
    else {
      css.backgroundColor = bg;
      const image = patternImage(type, fg);
      if (image) css.backgroundImage = image;
    }
  }
  function borderCss(border, css) {
    SIDES.forEach(side => {
      // 新しい形式のファイルは left / right の代わりに start / end を使う
      const node = kid(border, side) || kid(border, side === 'left' ? 'start' : side === 'right' ? 'end' : side);
      const style = attr(node, 'style');
      if (style) css['border' + side[0].toUpperCase() + side.slice(1)] = (LINE[style] || '1px solid') + ' ' + color(kid(node, 'color'), '#000');
    });
  }
  // 斜めの罫線は背景の上に細い帯として描く
  function diagonalCss(border, css) {
    const node = kid(border, 'diagonal');
    if (!attr(node, 'style')) return;
    const line = color(kid(node, 'color'), '#000');
    const draw = to => 'linear-gradient(to ' + to + ', transparent calc(50% - 0.6px), ' + line + ' calc(50% - 0.6px), ' +
      line + ' calc(50% + 0.6px), transparent calc(50% + 0.6px))';
    const images = [];
    if (attr(border, 'diagonalDown') === '1') images.push(draw('top right'));
    if (attr(border, 'diagonalUp') === '1') images.push(draw('bottom right'));
    if (images.length) css.backgroundImage = images.concat(css.backgroundImage && css.backgroundImage !== 'none' ? css.backgroundImage : []).join(',');
  }
  function cellStyle(index) {
    const css = {};
    if (!styles) return { css: css, align: null };
    const xf = styles.xfs[index] || styles.xfs[0];
    const font = styles.fonts[+attr(xf, 'fontId', 0)], border = styles.borders[+attr(xf, 'borderId', 0)];
    fontCss(font, css);
    fillCss(styles.fills[+attr(xf, 'fillId', 0)], css);
    borderCss(border, css);
    diagonalCss(border, css);
    const colorNode = kid(font, 'color');
    // 文字色が既定のままかどうか（テーブルの見出し色を優先するために使う）
    const plain = !colorNode || colorNode.getAttribute('theme') === '1' || colorNode.getAttribute('auto') === '1';
    return { css: css, align: kid(xf, 'alignment'), plain: plain, formatId: +attr(xf, 'numFmtId', 0) };
  }

  // 表示形式の [赤] や条件付きの色指定を調べる
  const NAMED = { black: '#000', blue: '#0000ff', cyan: '#00ffff', green: '#008000', magenta: '#ff00ff', red: '#ff0000', white: '#fff', yellow: '#ffff00',
    '黒': '#000', '青': '#0000ff', '水': '#00ffff', '緑': '#008000', '紫': '#ff00ff', '赤': '#ff0000', '白': '#fff', '黄': '#ffff00' };
  function formatColor(code, value) {
    if (!code || code.indexOf('[') < 0 || typeof value !== 'number') return null;
    const sections = code.match(/(?:"[^"]*"|\\.|\[[^\]]*\]|[^;])*(?:;|$)/g).map(x => x.replace(/;$/, ''));
    const conditions = sections.map(x => /\[(<=|>=|<>|<|>|=)(-?[\d.]+)\]/.exec(x));
    let section;
    if (conditions.some(Boolean)) {
      const test = (c) => ({ '<': value < +c[2], '>': value > +c[2], '<=': value <= +c[2], '>=': value >= +c[2],
        '=': value === +c[2], '<>': value !== +c[2] })[c[1]];
      section = sections.find((x, i) => i < 3 && (conditions[i] ? test(conditions[i]) : i > 0));
    } else {
      section = sections[value < 0 && sections.length > 1 ? 1 : value === 0 && sections.length > 2 ? 2 : 0];
    }
    const m = /\[(black|blue|cyan|green|magenta|red|white|yellow|黒|青|水|緑|紫|赤|白|黄|(?:color|色)\s*(\d+))\]/i.exec(section || '');
    if (!m) return null;
    return m[2] ? '#' + (INDEXED[+m[2] + 7] || '000000') : NAMED[m[1].toLowerCase()];
  }

  // 組み込みのテーブルスタイル（淡色・中間・濃色）を近い見た目で再現する
  function builtinTable(name) {
    const m = /^TableStyle(Light|Medium|Dark)(\d+)$/.exec(name || '');
    if (!m) return null;
    const number = +m[2] - 1, group = Math.floor(number / 7), accent = number % 7;
    const hex = accent ? theme[3 + accent] || '4472C4' : '000000';
    const base = '#' + hex;
    const shade = t => accent ? tinted(hex, t) : tinted('000000', t);
    const line = c => '1px solid ' + c;
    const boxed = c => ({ borderTop: line(c), borderBottom: line(c) });
    const header = { fontWeight: 'bold' }, filled = { fontWeight: 'bold', color: '#fff', backgroundColor: base };
    const total = { fontWeight: 'bold', borderTop: '3px double ' + base };
    if (m[1] === 'Light') {
      if (group === 0) return { whole: {}, header: Object.assign({ borderBottom: line(base) }, header), stripe: { backgroundColor: shade(0.8) }, total: total };
      if (group === 1) return { whole: boxed(base), header: filled, stripe: boxed(base), total: total };
      return { whole: Object.assign({ borderLeft: line(base), borderRight: line(base) }, boxed(base)),
        header: Object.assign({ borderBottom: '2px solid ' + base }, header), stripe: { backgroundColor: shade(0.8) }, total: total };
    }
    if (m[1] === 'Medium') {
      const white = { border: line('#fff') };
      if (group === 0) return { whole: boxed(shade(0.4)), header: filled, stripe: { backgroundColor: shade(0.8) }, total: total };
      if (group === 1) return { whole: Object.assign({ backgroundColor: shade(0.8) }, white), header: filled,
        stripe: { backgroundColor: shade(0.6) }, total: filled };
      if (group === 2) return { whole: boxed('#d9d9d9'), header: filled, stripe: { backgroundColor: '#d9d9d9' }, total: total };
      return { whole: Object.assign({ backgroundColor: shade(0.8), borderLeft: line(shade(0.4)), borderRight: line(shade(0.4)) }, boxed(shade(0.4))),
        header: header, stripe: { backgroundColor: shade(0.6) }, total: total };
    }
    const dark = accent ? base : '#737373';
    return { whole: { backgroundColor: dark, color: '#fff' }, header: { fontWeight: 'bold', color: '#fff', backgroundColor: '#000' },
      stripe: { backgroundColor: accent ? tinted(hex, -0.25) : '#404040' }, total: { fontWeight: 'bold', borderTop: '2px solid #fff' } };
  }
  // ユーザー定義のテーブルスタイル
  function customTable(name) {
    const style = tableStyles[name];
    if (!style) return null;
    const css = type => {
      const element = style[type], out = {};
      if (element) {
        const dxf = styles.dxfs[+attr(element, 'dxfId', -1)];
        fontCss(kid(dxf, 'font'), out);
        fillCss(kid(dxf, 'fill'), out, true);
        borderCss(kid(dxf, 'border'), out);
      }
      return out;
    };
    return { whole: css('wholeTable'), header: css('headerRow'), stripe: css('firstRowStripe'), total: css('totalRow'),
      column: css('firstColumnStripe'), first: css('firstColumn'), last: css('lastColumn') };
  }
  function tableCss(tables, r, c) {
    const table = tables.find(t => r >= t.range.s.r && r <= t.range.e.r && c >= t.range.s.c && c <= t.range.e.c);
    if (!table) return null;
    const s = table.style, css = Object.assign({}, s.whole);
    const header = r < table.range.s.r + table.headers;
    const total = r > table.range.e.r - table.totals;
    if (!header && !total) {
      if (table.rowStripes && (r - table.range.s.r - table.headers) % 2 === 0) Object.assign(css, s.stripe);
      if (table.columnStripes && (c - table.range.s.c) % 2 === 0) Object.assign(css, s.column || s.stripe);
      if (table.first && c === table.range.s.c) Object.assign(css, { fontWeight: 'bold' }, s.first);
      if (table.last && c === table.range.e.c) Object.assign(css, { fontWeight: 'bold' }, s.last);
    }
    if (header) Object.assign(css, s.header);
    if (total) Object.assign(css, s.total);
    return css;
  }

  // 1つの欄の中で書式が混ざる文字列
  function richText(item, baseSize) {
    const holder = el('span');
    kids(item, 'r').forEach(run => {
      const span = el('span', (kid(run, 't') || {}).textContent || ''), props = kid(run, 'rPr'), css = {};
      fontCss(props, css);
      // 欄を縮小した時に一緒に小さくなるよう、相対指定にする
      if (css.fontSize) css.fontSize = (parseFloat(css.fontSize) / baseSize) + 'em';
      Object.assign(span.style, css);
      const position = attr(kid(props, 'vertAlign'), 'val');
      if (position === 'superscript' || position === 'subscript') {
        span.style.verticalAlign = position === 'superscript' ? 'super' : 'sub';
        span.style.fontSize = (parseFloat(span.style.fontSize || '1') * 0.7) + 'em';
      }
      holder.appendChild(span);
    });
    return holder;
  }

  async function loadParts(data) {
    zip = await JSZip.loadAsync(data);
    const themeDoc = await xml('xl/theme/theme1.xml');
    const scheme = one(themeDoc, 'clrScheme');
    theme = ['lt1', 'dk1', 'lt2', 'dk2', 'accent1', 'accent2', 'accent3', 'accent4', 'accent5', 'accent6', 'hlink', 'folHlink']
      .map(n => { const c = kid(scheme, n); const v = c && c.firstElementChild; return v && attr(v, 'lastClr', attr(v, 'val')); });
    const doc = await xml('xl/styles.xml');
    const list = (parent, child) => kids(kid(doc.documentElement, parent), child);
    styles = { fonts: list('fonts', 'font'), fills: list('fills', 'fill'), borders: list('borders', 'border'),
      xfs: list('cellXfs', 'xf'), dxfs: list('dxfs', 'dxf') };
    list('numFmts', 'numFmt').forEach(n => { formats[attr(n, 'numFmtId')] = attr(n, 'formatCode'); });
    all(doc, 'tableStyle').forEach(t => {
      const elements = tableStyles[attr(t, 'name')] = {};
      kids(t, 'tableStyleElement').forEach(e => { elements[attr(e, 'type')] = e; });
    });
    shared = kids((await xml('xl/sharedStrings.xml') || {}).documentElement, 'si');

    // IMAGE 関数（QRコードなど）は、ファイルに保存されている画像を使う（通信しない）
    const rich = await xml('xl/richData/rdrichvalue.xml');
    const web = await xml('xl/richData/rdRichValueWebImage.xml');
    const meta = await xml('xl/metadata.xml');
    if (rich && web && meta) {
      const map = await rels('xl/richData/rdRichValueWebImage.xml');
      const values = all(rich, 'rv'), sources = all(web, 'webImageSrd');
      const blocks = all(one(meta, 'futureMetadata'), 'rvb');
      const records = all(one(meta, 'valueMetadata'), 'rc');
      for (let i = 0; i < records.length; i++) {
        const block = blocks[+attr(records[i], 'v')];
        const value = block && values[+attr(block, 'i')];
        const source = value && sources[+kids(value, 'v')[0].textContent];
        const blip = source && one(source, 'blip');
        if (blip) richImages[i + 1] = await image(map[rid(blip, 'id')] || '');
      }
    }
  }

  // シートの XML から、列幅・行の高さ・書式番号・条件付き書式・図形を読む
  async function sheetParts(path) {
    const doc = await xml(path);
    if (!doc) return null;
    const format = one(doc, 'sheetFormatPr');
    const digit = /Ｐゴシック|P Gothic/.test(attr(kid(styles.fonts[0], 'name'), 'val', '')) ? 8 : 7;
    const parts = { cells: {}, rowHeights: {}, rowStyles: {}, cols: [], shapes: [], tables: [], notes: new Set(), sparklines: {},
      defaultWidth: Math.round(+attr(format, 'defaultColWidth', 8.43) * digit),
      defaultHeight: +attr(format, 'defaultRowHeight', 15) * 4 / 3 };
    all(one(doc, 'cols'), 'col').forEach(c => {
      for (let i = +attr(c, 'min') - 1; i < Math.min(+attr(c, 'max'), MAX_COLS); i++) {
        parts.cols[i] = { width: attr(c, 'hidden') === '1' ? 0 : Math.round(+attr(c, 'width', 8.43) * digit), style: +attr(c, 'style', 0) };
      }
    });
    all(one(doc, 'sheetData'), 'row').forEach(row => {
      const r = +attr(row, 'r') - 1;
      if (attr(row, 'hidden') === '1') parts.rowHeights[r] = 0;
      else if (row.hasAttribute('ht')) parts.rowHeights[r] = +attr(row, 'ht') * 4 / 3;
      if (attr(row, 'customFormat') === '1') parts.rowStyles[r] = +attr(row, 's', 0);
      kids(row, 'c').forEach(c => { parts.cells[attr(c, 'r')] = c; });
    });
    parts.rules = NopeConditional.readRules(doc, styles.dxfs);

    for (const tablePath of await typedRels(path, 'table')) {
      const table = (await xml(tablePath) || {}).documentElement;
      const info = kid(table, 'tableStyleInfo');
      const style = info && (builtinTable(attr(info, 'name')) || customTable(attr(info, 'name')));
      if (!style) continue;
      parts.tables.push({ style: style, range: XLSX.utils.decode_range(attr(table, 'ref')),
        headers: +attr(table, 'headerRowCount', 1), totals: +attr(table, 'totalsRowCount', 0),
        rowStripes: attr(info, 'showRowStripes') === '1', columnStripes: attr(info, 'showColumnStripes') === '1',
        first: attr(info, 'showFirstColumn') === '1', last: attr(info, 'showLastColumn') === '1' });
    }
    for (const notePath of await typedRels(path, 'comments')) {
      all(await xml(notePath), 'comment').forEach(c => parts.notes.add(attr(c, 'ref')));
    }
    all(doc, 'sparklineGroup').forEach(group => all(group, 'sparkline').forEach(line => {
      const source = (kid(line, 'f') || {}).textContent, target = (kid(line, 'sqref') || {}).textContent;
      if (source && target) parts.sparklines[target] = { source: source, group: group };
    }));

    const drawing = one(doc, 'drawing');
    if (drawing) {
      const drawingPath = (await rels(path))[rid(drawing, 'id')];
      const drawingDoc = await xml(drawingPath);
      const map = drawingDoc ? await rels(drawingPath) : {};
      // 画像とグラフは先に読み込んでおく
      const resources = new Map();
      for (const node of all(drawingDoc, 'blip')) resources.set(node, await image(map[rid(node, 'embed')] || ''));
      for (const node of all(drawingDoc, 'graphicData')) {
        const chart = kid(node, 'chart');
        if (chart) resources.set(chart, await xml(map[rid(chart, 'id')] || ''));
      }
      for (const anchor of drawingDoc ? Array.from(drawingDoc.documentElement.children) : []) {
        const shape = kid(anchor, 'sp') || kid(anchor, 'pic') || kid(anchor, 'cxnSp') || kid(anchor, 'grpSp') || kid(anchor, 'graphicFrame');
        if (!shape || !kid(anchor, 'from')) continue;
        const point = n => {
          const p = kid(anchor, n);
          if (!p) return null;
          const v = k => +kid(p, k).textContent;
          return { c: v('col'), x: v('colOff') / 9525, r: v('row'), y: v('rowOff') / 9525 };
        };
        parts.shapes.push({ node: shape, from: point('from'), to: point('to'), ext: kid(anchor, 'ext'), resources: resources });
      }
    }
    return parts;
  }

  function drawingColor(fill, fallback) {
    const value = fill && fill.firstElementChild;
    if (!value) return fallback;
    const scheme = { bg1: 0, lt1: 0, tx1: 1, dk1: 1, bg2: 2, tx2: 3, accent1: 4, accent2: 5, accent3: 6, accent4: 7, accent5: 8, accent6: 9 };
    if (value.localName === 'srgbClr') return '#' + attr(value, 'val');
    if (value.localName === 'sysClr') return '#' + attr(value, 'lastClr', '000000');
    const hex = theme[scheme[attr(value, 'val')]];
    return hex ? '#' + hex : fallback;
  }
  // テキストボックス・図形・画像
  function shapeElement(node, resources, width, height) {
    if (node.localName === 'graphicFrame') {
      const reference = one(node, 'chart'), holder = el('div');
      const chart = reference && resources.get(reference);
      const picture = chart && NopeChart.render(chart, width, height, theme);
      if (picture) holder.appendChild(picture);
      return holder;
    }
    if (node.localName === 'grpSp') return groupElement(node, resources, width, height);
    if (node.localName === 'cxnSp') return lineElement(node, width, height);
    const src = resources.get(one(node, 'blip'));
    if (src) {
      const img = el('img');
      img.src = src;
      const crop = one(node, 'srcRect');
      const [l, t, r, b] = ['l', 't', 'r', 'b'].map(k => +attr(crop, k, 0) / 100000);
      if (!(l || t || r || b) || l + r >= 1 || t + b >= 1) return img;
      // Excel で切り抜いた画像は、指定の範囲だけを表示する
      const frame = el('div');
      frame.style.overflow = 'hidden';
      Object.assign(img.style, { position: 'absolute', width: 100 / (1 - l - r) + '%', height: 100 / (1 - t - b) + '%',
        left: -100 * l / (1 - l - r) + '%', top: -100 * t / (1 - t - b) + '%' });
      frame.appendChild(img);
      return frame;
    }
    const box = el('div'), props = kid(node, 'spPr'), line = kid(props, 'ln');
    const body = one(node, 'bodyPr');
    box.className = 'shape';
    box.style.background = drawingColor(kid(props, 'solidFill'), 'transparent');
    if (line && !kid(line, 'noFill')) {
      box.style.border = Math.max(1, +attr(line, 'w', 9525) / 9525) + 'px solid ' + drawingColor(kid(line, 'solidFill'), '#000');
    }
    if (attr(one(props, 'prstGeom'), 'prst') === 'ellipse') box.style.borderRadius = '50%';
    if (/vert/i.test(attr(body, 'vert', ''))) box.style.writingMode = 'vertical-rl';
    box.style.justifyContent = { ctr: 'center', b: 'flex-end' }[attr(body, 'anchor')] || 'flex-start';
    const geometry = attr(one(props, 'prstGeom'), 'prst', 'rect');
    if (geometry === 'roundRect') box.style.borderRadius = Math.min(width, height) * 0.16 + 'px';
    const clips = { triangle: '50% 0,100% 100%,0 100%', diamond: '50% 0,100% 50%,50% 100%,0 50%',
      rightArrow: '0 25%,65% 25%,65% 0,100% 50%,65% 100%,65% 75%,0 75%', leftArrow: '100% 25%,35% 25%,35% 0,0 50%,35% 100%,35% 75%,100% 75%',
      downArrow: '25% 0,75% 0,75% 65%,100% 65%,50% 100%,0 65%,25% 65%', upArrow: '25% 100%,75% 100%,75% 35%,100% 35%,50% 0,0 35%,25% 35%',
      chevron: '0 0,70% 0,100% 50%,70% 100%,0 100%,30% 50%', pentagon: '50% 0,100% 38%,82% 100%,18% 100%,0 38%',
      homePlate: '0 0,70% 0,100% 50%,70% 100%,0 100%', hexagon: '25% 0,75% 0,100% 50%,75% 100%,25% 100%,0 50%' };
    if (clips[geometry]) {
      // 多角形は枠線も残るように SVG で描く
      const NS = 'http://www.w3.org/2000/svg';
      const svg = document.createElementNS(NS, 'svg'), polygon = document.createElementNS(NS, 'polygon');
      svg.setAttribute('viewBox', '0 0 100 100');
      svg.setAttribute('preserveAspectRatio', 'none');
      svg.setAttribute('class', 'outline');
      polygon.setAttribute('points', clips[geometry].replace(/%/g, ''));
      polygon.setAttribute('vector-effect', 'non-scaling-stroke');
      polygon.style.fill = box.style.background || 'transparent';
      if (line && !kid(line, 'noFill')) {
        polygon.style.stroke = drawingColor(kid(line, 'solidFill'), '#000');
        polygon.style.strokeWidth = Math.max(1, +attr(line, 'w', 9525) / 9525) + 'px';
      }
      svg.appendChild(polygon);
      box.style.background = 'transparent';
      box.style.border = 'none';
      box.appendChild(svg);
    }
    const rotation = +attr(kid(props, 'xfrm'), 'rot', 0) / 60000;
    if (rotation) box.style.transform = 'rotate(' + rotation + 'deg)';
    all(kid(node, 'txBody'), 'p').forEach(p => {
      const para = el('div');
      para.style.textAlign = { ctr: 'center', r: 'right' }[attr(kid(p, 'pPr'), 'algn')] || 'left';
      kids(p, 'r').forEach(run => {
        const span = el('span', (kid(run, 't') || {}).textContent || ''), rp = kid(run, 'rPr');
        span.style.fontSize = (+attr(rp, 'sz', 1100) / 75) + 'px';
        span.style.color = drawingColor(kid(rp, 'solidFill'), '#000');
        if (attr(rp, 'b') === '1') span.style.fontWeight = 'bold';
        para.appendChild(span);
      });
      box.appendChild(para);
    });
    return box;
  }

  // 直線・矢印
  function lineElement(node, width, height) {
    const props = kid(node, 'spPr'), line = kid(props, 'ln'), transform = kid(props, 'xfrm');
    const NS = 'http://www.w3.org/2000/svg';
    const make = (tag, values) => {
      const item = document.createElementNS(NS, tag);
      Object.keys(values).forEach(k => item.setAttribute(k, values[k]));
      return item;
    };
    const holder = el('div'), w = Math.max(width, 1), h = Math.max(height, 1);
    const flipH = attr(transform, 'flipH') === '1', flipV = attr(transform, 'flipV') === '1';
    const x1 = flipH ? w : 0, x2 = flipH ? 0 : w, y1 = flipV ? h : 0, y2 = flipV ? 0 : h;
    const stroke = drawingColor(kid(line, 'solidFill'), '#000');
    const thick = Math.max(1, +attr(line, 'w', 9525) / 9525);
    const svg = make('svg', { width: w, height: h, overflow: 'visible' });
    svg.appendChild(make('line', { x1: x1, y1: y1, x2: x2, y2: y2, stroke: stroke, 'stroke-width': thick }));
    [['tailEnd', x2, y2, x1, y1], ['headEnd', x1, y1, x2, y2]].forEach(end => {
      const type = attr(kid(line, end[0]), 'type', 'none');
      if (type === 'none') return;
      const angle = Math.atan2(end[2] - end[4], end[1] - end[3]), size = 6 + thick * 1.5;
      const point = a => (end[1] - size * Math.cos(angle + a)) + ',' + (end[2] - size * Math.sin(angle + a));
      svg.appendChild(make('polygon', { points: end[1] + ',' + end[2] + ' ' + point(0.45) + ' ' + point(-0.45), fill: stroke }));
    });
    holder.appendChild(svg);
    return holder;
  }

  // グループ化された図形は、グループ内の座標を割合にして配置する
  function groupElement(node, resources, width, height) {
    const holder = el('div'), transform = kid(kid(node, 'grpSpPr'), 'xfrm');
    const offset = kid(transform, 'chOff'), extent = kid(transform, 'chExt');
    const cw = +attr(extent, 'cx', 1) || 1, ch = +attr(extent, 'cy', 1) || 1;
    Array.from(node.children).forEach(child => {
      const xfrm = kid(child, 'xfrm') || kid(kid(child, 'spPr') || kid(child, 'grpSpPr'), 'xfrm');
      const off = kid(xfrm, 'off'), ext = kid(xfrm, 'ext');
      if (!off || !ext) return;
      const w = width * +attr(ext, 'cx', 0) / cw, h = height * +attr(ext, 'cy', 0) / ch;
      const item = shapeElement(child, resources, w, h);
      Object.assign(item.style, { position: 'absolute', width: w + 'px', height: h + 'px',
        left: width * (+attr(off, 'x', 0) - +attr(offset, 'x', 0)) / cw + 'px',
        top: height * (+attr(off, 'y', 0) - +attr(offset, 'y', 0)) / ch + 'px' });
      holder.appendChild(item);
    });
    return holder;
  }

  // スパークライン（欄の中の小さなグラフ）
  function sparklineElement(spark, values) {
    const NS = 'http://www.w3.org/2000/svg';
    const make = (tag, attrs) => {
      const item = document.createElementNS(NS, tag);
      Object.keys(attrs).forEach(k => item.setAttribute(k, attrs[k]));
      return item;
    };
    const group = spark.group, type = attr(group, 'type', 'line');
    const main = color(kid(group, 'colorSeries'), '#376092'), negative = color(kid(group, 'colorNegative'), '#d00000');
    const numbers = values.filter(v => typeof v === 'number');
    if (!numbers.length) return null;
    const stacked = type === 'stacked';
    const min = Math.min(...numbers, type === 'column' ? 0 : Infinity), max = Math.max(...numbers, type === 'column' ? 0 : -Infinity);
    const span = max - min || 1, n = values.length;
    const svg = make('svg', { viewBox: '0 0 100 100', preserveAspectRatio: 'none', class: 'sparkline' });
    const y = v => 95 - (v - min) / span * 90;
    if (type === 'line') {
      let d = '', pen = false;
      values.forEach((v, i) => {
        if (typeof v !== 'number') { pen = false; return; }
        d += (pen ? 'L' : 'M') + (n > 1 ? 2 + i / (n - 1) * 96 : 50) + ' ' + y(v);
        pen = true;
      });
      svg.appendChild(make('path', { d: d, fill: 'none', stroke: main, 'stroke-width': 1.3, 'vector-effect': 'non-scaling-stroke' }));
    } else {
      values.forEach((v, i) => {
        if (typeof v !== 'number') return;
        const zero = stacked ? 50 : y(0);
        const top = stacked ? (v > 0 ? 10 : 50) : Math.min(y(v), zero);
        const tall = stacked ? (v ? 40 : 0) : Math.max(1, Math.abs(y(v) - zero));
        svg.appendChild(make('rect', { x: i / n * 100 + 1, y: top, width: Math.max(1, 100 / n - 2), height: tall,
          fill: v < 0 && (stacked || attr(group, 'negative') === '1') ? negative : main }));
      });
    }
    return svg;
  }

  try {
    const response = await fetch('document.xlsx');
    if (!response.ok) throw new Error('load failed');
    const data = new Uint8Array(await response.arrayBuffer());
    const book = XLSX.read(data, { type: 'array', cellStyles: true, sheetRows: MAX_ROWS, dateNF: 'yyyy/mm/dd' });
    // 旧形式（.xls）は zip ではないため、値と列幅のみの表示になる
    if (data[0] === 0x50 && data[1] === 0x4b) await loadParts(data);

    // 条件付き書式の数式が参照する値
    const date1904 = !!(book.Workbook && book.Workbook.WBProps && book.Workbook.WBProps.date1904);
    const sheetNamed = name => book.Sheets[name] ||
      book.Sheets[book.SheetNames.find(n => n.toLowerCase() === String(name).toLowerCase())];
    const extents = new Map();
    const extent = name => {
      const sheet = sheetNamed(name);
      if (!extents.has(sheet)) {
        extents.set(sheet, sheet && sheet['!ref'] ? XLSX.utils.decode_range(sheet['!ref']).e : { r: 0, c: 0 });
      }
      return extents.get(sheet);
    };
    const valueOf = cell => !cell || cell.t === 'z' || cell.v === undefined ? null
      : cell.t === 'e' ? { err: cell.w || '#VALUE!' } : cell.v;
    const names = (book.Workbook && book.Workbook.Names) || [];
    const today = NopeFormula.todaySerial() - (date1904 ? 1462 : 0);
    const evaluate = NopeFormula.evaluator({
      today: today,
      value: (name, r, c) => valueOf((sheetNamed(name) || {})[XLSX.utils.encode_cell({ r: r, c: c })]),
      lastRow: name => extent(name).r,
      lastCol: name => extent(name).c,
      name: (name, sheet) => {
        const wanted = name.toLowerCase(), local = book.SheetNames.indexOf(sheet);
        const list = names.filter(n => n.Name.toLowerCase() === wanted);
        const found = list.find(n => n.Sheet === local) || list.find(n => n.Sheet === undefined || n.Sheet === null);
        return found ? NopeFormula.parse(found.Ref) : null;
      }
    });

    const info = (book.Workbook && book.Workbook.Sheets) || [];
    const indexes = book.SheetNames.map((_, i) => i).filter(i => !(info[i] && info[i].Hidden));
    if (!indexes.length) throw new Error('no sheet');

    const paths = [];
    if (zip) {
      const map = await rels('xl/workbook.xml');
      all(await xml('xl/workbook.xml'), 'sheet').forEach(s => paths.push(map[rid(s, 'id')]));
    }

    const tabs = document.getElementById('tabs');
    const table = document.getElementById('sheet');
    const layer = document.getElementById('shapes');
    const notice = document.getElementById('notice');
    const canvas = document.getElementById('canvas');
    let tabCount = 0, latest = 0;
    indexes.forEach((sheetIndex, index) => {
      const button = el('button', book.SheetNames[sheetIndex]);
      button.addEventListener('click', () => {
        show(index);
        document.title = 'tab:' + (++tabCount) + ':' + index;
      });
      tabs.appendChild(button);
    });

    async function show(index) {
      const request = ++latest;
      Array.from(tabs.children).forEach((b, i) => { b.className = i === index ? 'active' : ''; });
      const sheetIndex = indexes[index];
      const sheet = book.Sheets[book.SheetNames[sheetIndex]];
      const parts = zip ? await sheetParts(paths[sheetIndex]) : null;
      if (request !== latest) return;
      table.textContent = '';
      layer.textContent = '';
      canvas.style.width = '';
      notice.hidden = true;
      window.scrollTo(0, 0);
      if (!sheet || !sheet['!ref']) return;

      // 印刷範囲があればその範囲を表示する（Excel の帳票と同じ見た目にする）
      let range = XLSX.utils.decode_range(sheet['!ref']);
      const area = ((book.Workbook && book.Workbook.Names) || [])
        .find(n => n.Name === '_xlnm.Print_Area' && n.Sheet === sheetIndex);
      if (area && area.Ref.indexOf(',') < 0) {
        const printed = XLSX.utils.decode_range(area.Ref.split('!').pop().replace(/\$/g, ''));
        if (printed.e.r >= 0 && printed.e.c >= 0) range = printed;
      }
      else if (parts) {
        // データより右や下に置かれたグラフ・図形も表示する
        range = { s: range.s, e: { r: range.e.r, c: range.e.c } };
        Object.keys(parts.sparklines).forEach(address => {
          const at = XLSX.utils.decode_cell(address);
          range.e.r = Math.max(range.e.r, at.r);
          range.e.c = Math.max(range.e.c, at.c);
        });
        parts.shapes.forEach(shape => {
          if (!shape.to) return;
          range.e.r = Math.max(range.e.r, shape.to.r);
          range.e.c = Math.max(range.e.c, shape.to.c);
        });
      }
      const lastRow = Math.min(range.e.r, range.s.r + MAX_ROWS - 1);
      const lastCol = Math.min(range.e.c, range.s.c + MAX_COLS - 1);
      const widthOf = c => {
        if (parts) return parts.cols[c] ? parts.cols[c].width : parts.defaultWidth;
        const i = (sheet['!cols'] || [])[c] || {};
        return i.hidden ? 0 : i.wpx || 72;
      };
      const heightOf = r => {
        if (parts) return r in parts.rowHeights ? parts.rowHeights[r] : parts.defaultHeight;
        const i = (sheet['!rows'] || [])[r] || {};
        return i.hidden ? 0 : i.hpx || 20;
      };
      const rows = [], cols = [];
      for (let r = range.s.r; r <= lastRow; r++) if (heightOf(r) > 0) rows.push(r);
      for (let c = range.s.c; c <= lastCol; c++) if (widthOf(c) > 0) cols.push(c);

      const spans = {}, covered = {};
      // 「選択範囲内で中央」は、右側の空欄とまとめて1つの欄として扱う
      const merges = (sheet['!merges'] || []).slice();
      const continuous = (r, c) => {
        const cell = parts && parts.cells[XLSX.utils.encode_cell({ r: r, c: c })];
        return !!cell && attr(cellStyle(+attr(cell, 's', 0)).align, 'horizontal') === 'centerContinuous';
      };
      const empty = (r, c) => !(sheet[XLSX.utils.encode_cell({ r: r, c: c })] || {}).v;
      rows.forEach(r => cols.forEach(c => {
        if (empty(r, c) || !continuous(r, c)) return;
        let end = c;
        while (end < lastCol && continuous(r, end + 1) && empty(r, end + 1)) end++;
        if (end > c) merges.push({ s: { r: r, c: c }, e: { r: r, c: end } });
      }));
      merges.forEach(m => {
        const mr = rows.filter(r => r >= m.s.r && r <= m.e.r), mc = cols.filter(c => c >= m.s.c && c <= m.e.c);
        if (!mr.length || !mc.length) return;
        mr.forEach(r => mc.forEach(c => { covered[r + ',' + c] = true; }));
        const anchor = mr[0] + ',' + mc[0];
        delete covered[anchor];
        spans[anchor] = { rows: mr, cols: mc, range: m };
      });

      const styleIndex = (r, c) => {
        const cell = parts && parts.cells[XLSX.utils.encode_cell({ r: r, c: c })];
        if (cell) return +attr(cell, 's', 0);
        if (!parts) return 0;
        return r in parts.rowStyles ? parts.rowStyles[r] : (parts.cols[c] ? parts.cols[c].style : 0);
      };
      const name = book.SheetNames[sheetIndex];
      evaluate.reset();
      const conditionalAt = NopeConditional.engine({
        rules: parts ? parts.rules : [], sheet: name, evaluate: evaluate, today: today, color: color,
        value: (r, c) => valueOf(sheet[XLSX.utils.encode_cell({ r: r, c: c })]),
        lastRow: extent(name).r, lastCol: extent(name).c
      });
      const styleAt = (r, c) => {
        const style = cellStyle(styleIndex(r, c));
        const table = parts && tableCss(parts.tables, r, c);
        if (table) {
          const own = Object.assign({}, style.css);
          if (style.plain && table.color) delete own.color;
          style.css = Object.assign({}, table, own);
        }
        const result = conditionalAt(r, c);
        // 優先順位の高いルールが後から上書きする
        result.dxfs.slice().reverse().forEach(dxf => {
          fontCss(kid(dxf, 'font'), style.css);
          fillCss(kid(dxf, 'fill'), style.css, true);
          borderCss(kid(dxf, 'border'), style.css);
          if (kid(dxf, 'numFmt')) style.format = attr(kid(dxf, 'numFmt'), 'formatCode');
        });
        if (result.fill) { style.css.backgroundColor = result.fill; style.css.backgroundImage = 'none'; }
        style.conditional = result;
        return style;
      };
      const textAt = (r, c) => {
        const cell = sheet[XLSX.utils.encode_cell({ r: r, c: c })];
        if (!cell || cell.t === 'z') return '';
        const source = parts && parts.cells[XLSX.utils.encode_cell({ r: r, c: c })];
        const xf = source && styles.xfs[+attr(source, 's', 0)];
        const japanese = xf && JA_FORMATS[+attr(xf, 'numFmtId', 0)];
        return japanese && cell.t === 'n' ? XLSX.SSF.format(japanese, cell.v) : XLSX.utils.format_cell(cell);
      };

      const group = el('colgroup');
      let total = 0;
      cols.forEach(c => {
        const col = el('col');
        col.style.width = widthOf(c) + 'px';
        total += widthOf(c);
        group.appendChild(col);
      });
      table.style.width = total + 'px';
      table.appendChild(group);
      const body = el('tbody');
      rows.forEach(r => {
        const tr = el('tr');
        tr.style.height = heightOf(r) + 'px';
        cols.forEach((c, position) => {
          const key = r + ',' + c;
          if (covered[key]) return;
          const span = spans[key];
          const origin = span ? span.range.s : { r: r, c: c };
          const style = styleAt(origin.r, origin.c);
          const td = el('td');
          if (span) {
            td.rowSpan = span.rows.length;
            td.colSpan = span.cols.length;
            // 結合範囲の右端・下端の罫線を反映する
            const right = styleAt(r, span.cols[span.cols.length - 1]).css.borderRight;
            const bottom = styleAt(span.rows[span.rows.length - 1], c).css.borderBottom;
            if (right) style.css.borderRight = right;
            if (bottom) style.css.borderBottom = bottom;
          }
          Object.assign(td.style, style.css);
          const data = sheet[XLSX.utils.encode_cell(origin)];
          const address = XLSX.utils.encode_cell(origin);
          let text = textAt(origin.r, origin.c);
          const code = style.format || formats[style.formatId] || XLSX.SSF.get_table()[style.formatId];
          if (style.format && data && data.t === 'n') {
            try { text = XLSX.SSF.format(style.format, data.v); } catch (e) { /* 元の表示のまま */ }
          }
          const content = el('div', text);
          content.className = 'cell';
          content.style.height = ((span ? span.rows : [r]).reduce((sum, i) => sum + heightOf(i), 0) - 1) + 'px';
          const source = parts && parts.cells[XLSX.utils.encode_cell(origin)];
          const storage = attr(source, 't');
          if (storage === 's' || storage === 'inlineStr') {
            const item = storage === 's' ? shared[+(kid(source, 'v') || {}).textContent] : kid(source, 'is');
            if (kid(item, 'r')) {
              content.textContent = '';
              content.appendChild(richText(item, parseFloat(style.css.fontSize) || 14.67));
            }
          }
          const tone = data && data.t === 'n' && formatColor(code, data.v);
          if (tone) content.style.color = tone;
          const picture = source && richImages[attr(source, 'vm')];
          if (picture) {
            content.textContent = '';
            const img = el('img');
            img.src = picture;
            content.appendChild(img);
          }
          const align = style.align;
          const horizontal = attr(align, 'horizontal', data && data.t === 'n' ? 'right' : data && data.t === 'b' ? 'center' : 'left');
          content.style.alignItems = /center|distributed/i.test(horizontal) ? 'center' : horizontal === 'right' ? 'flex-end' : 'flex-start';
          content.style.textAlign = content.style.alignItems === 'center' ? 'center' : horizontal === 'right' ? 'right' : 'left';
          content.style.justifyContent = { top: 'flex-start', center: 'center' }[attr(align, 'vertical', 'bottom')] || 'flex-end';
          const rotation = +attr(align, 'textRotation', 0);
          if (rotation === 255) content.classList.add('vertical');
          else if (rotation > 0 && rotation <= 180 && content.textContent) {
            const turned = el('span');
            turned.className = 'turned';
            turned.append(...content.childNodes);
            turned.style.transform = 'rotate(' + (rotation <= 90 ? -rotation : rotation - 90) + 'deg)';
            content.appendChild(turned);
            content.classList.add('rotated');
          }
          const indent = +attr(align, 'indent', 0) * 9;
          if (indent) content.style[content.style.textAlign === 'right' ? 'paddingRight' : 'paddingLeft'] = (indent + 2) + 'px';
          // 数値と日付は Excel と同じく折り返さず、入らなければ縮小する
          const numeric = data && data.t === 'n';
          if (numeric) content.classList.add('fit');
          else if (attr(align, 'wrapText') === '1') content.classList.add('wrap');
          else if (!span && horizontal === 'left' && cols[position + 1] !== undefined && textAt(r, cols[position + 1]) !== '') {
            content.style.overflow = 'hidden';
            content.classList.add('fit');
          }
          else if (!span && horizontal === 'left') {
            // 離れた右の欄に文字がある場合は、その手前までを表示できる幅にする
            const next = cols.findIndex((n, i) => i > position && textAt(r, n) !== '');
            if (next > 0) content.dataset.room = cols.slice(position, next).reduce((sum, n) => sum + widthOf(n), 0);
          }
          if (span || attr(align, 'shrinkToFit') === '1') content.classList.add('fit');

          // データバー・アイコン・スパークライン・コメント印
          const extra = style.conditional;
          if (extra.bar) {
            const bar = el('div');
            bar.className = 'databar';
            bar.style.left = 'calc(' + extra.bar.start + '% + 1px)';
            bar.style.width = 'max(0px, calc(' + extra.bar.length + '% - 2px))';
            bar.style.background = extra.bar.gradient
              ? 'linear-gradient(to ' + (extra.bar.negative ? 'left' : 'right') + ', ' + extra.bar.color +
                ', color-mix(in srgb, ' + extra.bar.color + ' 15%, transparent))'
              : extra.bar.color;
            td.appendChild(bar);
            if (extra.bar.axis !== null) {
              const axis = el('div');
              axis.className = 'axis';
              axis.style.left = extra.bar.axis + '%';
              td.appendChild(axis);
            }
            if (!extra.bar.showValue) content.textContent = '';
          }
          if (extra.icon) {
            const icon = NopeConditional.iconElement(extra.icon);
            if (icon) {
              td.appendChild(icon);
              content.style.paddingLeft = '18px';
              if (!extra.icon.showValue) content.textContent = '';
            }
          }
          const spark = parts && parts.sparklines[address];
          if (spark) {
            try {
              const list = [];
              const bang = spark.source.lastIndexOf('!');
              const from = bang < 0 ? sheet : sheetNamed(spark.source.slice(0, bang).replace(/^'|'$/g, '').replace(/''/g, "'"));
              const area = XLSX.utils.decode_range(spark.source.slice(bang + 1).replace(/\$/g, ''));
              for (let y = area.s.r; y <= area.e.r && list.length < 1000; y++) {
                for (let x = area.s.c; x <= area.e.c && list.length < 1000; x++) {
                  list.push(valueOf((from || {})[XLSX.utils.encode_cell({ r: y, c: x })]));
                }
              }
              const picture = sparklineElement(spark, list);
              if (picture) td.appendChild(picture);
            } catch (e) { /* 参照できない範囲は描かない */ }
          }
          if (parts && parts.notes.has(address)) td.classList.add('note');
          td.appendChild(content);
          tr.appendChild(td);
        });
        body.appendChild(tr);
      });
      table.appendChild(body);
      // 端末のフォントは Excel より幅が広いことがあるため、はみ出す文字は縮小して収める
      const measure = document.createRange();
      const textRect = cell => { measure.selectNodeContents(cell); return measure.getBoundingClientRect(); };
      const shrink = (cell, ratio) => {
        cell.style.fontSize = parseFloat(getComputedStyle(cell).fontSize) * ratio + 'px';
      };
      const hasText = cell => cell.textContent !== '' && !cell.classList.contains('rotated');
      // 折り返し指定でも、短い語や英数字が途中で切れる場合は1行にする
      table.querySelectorAll('.cell.wrap:not(.vertical)').forEach(cell => {
        const text = cell.textContent;
        if (!hasText(cell) || text.indexOf('\n') >= 0) return;
        cell.classList.remove('wrap');
        const ratio = (cell.clientWidth - 4) / textRect(cell).width;
        const code = /^[\x21-\x7e]+$/.test(text);
        if (ratio >= 1 || (code && ratio >= 0.5) || (text.length <= 4 && ratio >= 0.7)) cell.classList.add('fit');
        else cell.classList.add('wrap');
      });
      // 折り返しても高さに収まらない文章は、収まるまで少しずつ縮小する
      table.querySelectorAll('.cell.wrap:not(.vertical)').forEach(cell => {
        if (!hasText(cell)) return;
        for (let i = 0; i < 6 && textRect(cell).height > cell.clientHeight + 1; i++) shrink(cell, 0.92);
      });
      table.querySelectorAll('.cell.fit:not(.wrap):not(.vertical)').forEach(cell => {
        if (!hasText(cell)) return;
        const used = textRect(cell).width, room = cell.clientWidth - 4;
        if (used > room && room > 0) shrink(cell, Math.max(0.5, room / used));
      });

      // 図形はセルの位置を基準に重ねる
      const offset = (size, start, index) => {
        let sum = 0;
        for (let i = start; i < index; i++) sum += size(i);
        return sum;
      };
      (parts ? parts.shapes : []).forEach(shape => {
        if (shape.from.r < range.s.r || shape.from.c < range.s.c || shape.from.r > lastRow || shape.from.c > lastCol) return;
        const x = p => offset(widthOf, range.s.c, p.c) + p.x, y = p => offset(heightOf, range.s.r, p.r) + p.y;
        const width = shape.to ? x(shape.to) - x(shape.from) : +attr(shape.ext, 'cx', 0) / 9525;
        const height = shape.to ? y(shape.to) - y(shape.from) : +attr(shape.ext, 'cy', 0) / 9525;
        const node = shapeElement(shape.node, shape.resources, width, height);
        node.style.position = 'absolute';
        node.style.left = x(shape.from) + 'px';
        node.style.top = y(shape.from) + 'px';
        node.style.width = width + 'px';
        node.style.height = height + 'px';
        layer.appendChild(node);
      });

      // 右の欄へはみ出して表示する文字が、テキストボックスに重ならないようにする
      const boxes = Array.from(layer.children).filter(n => n.textContent.trim()).map(n => n.getBoundingClientRect());
      const tableLeft = table.getBoundingClientRect().left;
      let needed = total;
      table.querySelectorAll('.cell:not(.wrap):not(.vertical)').forEach(cell => {
        if (!hasText(cell) || cell.style.overflow === 'hidden') return;
        let rect = textRect(cell);
        if (rect.width <= cell.clientWidth) return;
        const room = +cell.dataset.room;
        if (room && rect.width > room - 4) {
          shrink(cell, Math.max(0.6, (room - 4) / rect.width));
          rect = textRect(cell);
          if (rect.width > room) {
            cell.style.width = room + 'px';
            cell.style.overflow = 'hidden';
            return;
          }
        }
        const box = boxes.find(b => rect.left < b.left && rect.right > b.left && rect.top < b.bottom - 2 && rect.bottom > b.top + 2);
        if (box) {
          shrink(cell, Math.max(0.6, (box.left - rect.left - 2) / rect.width));
          rect = textRect(cell);
        }
        needed = Math.max(needed, rect.right - tableLeft);
      });
      // 表の右端より長い注意書きは、切れないように用紙を広げる
      canvas.style.width = Math.ceil(needed) + 'px';

      // 表全体が画面の横幅に収まる倍率にする。シートのタブは読める大きさに保つ
      const width = Math.max(Math.ceil(needed) + 16, screenWidth);
      document.getElementById('viewport').setAttribute('content', 'width=' + width);
      tabs.style.zoom = width / screenWidth;

      if (range.e.r > lastRow || range.e.c > lastCol) {
        notice.textContent = '… ' + rows.length + ' × ' + cols.length;
        notice.hidden = false;
      }
    }

    await show(0);
    document.title = 'done';
  } catch (e) {
    document.title = 'error';
  }
})();