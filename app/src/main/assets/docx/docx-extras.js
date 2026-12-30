// docx-preview が表示できない要素（ルビ・テキストボックス・図形・グラフ・SmartArt・傍点・
// ページ番号・縦書き）を補う。描画前に目印の文字へ置き換え、描画後に目印の位置へ組み立てた要素を入れる。
// 文書内の文字列は textContent だけで画面に入れる。
(function (global) {
  const W = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main';
  const R = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships';
  const OPEN = '\uE000', CLOSE = '\uE001', TOKEN = /\uE000(\d+)\uE001/;
  const all = (node, name) => node ? Array.from(node.getElementsByTagNameNS('*', name)) : [];
  const one = (node, name) => all(node, name)[0];
  const kid = (node, name) => node && Array.from(node.children).find(c => c.localName === name);
  const kids = (node, name) => node ? Array.from(node.children).filter(c => c.localName === name) : [];
  const attr = (node, name, fallback) => {
    if (!node) return fallback;
    const found = node.getAttributeNodeNS(W, name) || node.getAttributeNode(name);
    return found ? found.value : fallback;
  };
  const on = node => !!node && !/^(0|false|off|none)$/.test(attr(node, 'val', 'true'));
  const EMU = 9525;
  function el(tag, text) {
    const node = document.createElement(tag);
    if (text !== undefined) node.textContent = text;
    return node;
  }

  async function prepare(data) {
    const zip = await JSZip.loadAsync(data);
    const builders = []; // 目印の番号 → 描画後に呼ぶ関数(テキストノード)。続きを調べるノードを返す
    let changed = false;
    const xml = async path => {
      const file = zip.file(path);
      return file ? new DOMParser().parseFromString(await file.async('string'), 'application/xml') : null;
    };
    const themeDoc = await xml('word/theme/theme1.xml');
    const scheme = one(themeDoc, 'clrScheme');
    const theme = ['lt1', 'dk1', 'lt2', 'dk2', 'accent1', 'accent2', 'accent3', 'accent4', 'accent5', 'accent6']
      .map(n => { const c = kid(scheme, n); const v = c && c.firstElementChild; return v && (v.getAttribute('lastClr') || v.getAttribute('val')); });

    const token = build => OPEN + (builders.push(build) - 1) + CLOSE;
    // 目印を指定の要素に置き換える
    const insert = make => token(node => {
      const element = make();
      const at = node.data.search(TOKEN), rest = node.splitText(at);
      rest.data = rest.data.replace(TOKEN, '');
      if (element) node.parentNode.insertBefore(element, rest);
      return rest;
    });
    // 目印を消して、その文字を含む span に書式を足す
    const decorate = apply => token(node => {
      node.data = node.data.replace(TOKEN, '');
      if (node.parentElement) apply(node.parentElement);
      return node;
    });

    function textElement(doc, text) {
      const t = doc.createElementNS(W, 'w:t');
      t.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve');
      t.textContent = text;
      return t;
    }
    // run の中身を目印だけにする（文字の書式は残す）
    function placeholder(run, make, properties) {
      const doc = run.ownerDocument;
      Array.from(run.children).forEach(c => { if (c.localName !== 'rPr') c.remove(); });
      if (properties) {
        const old = kid(run, 'rPr');
        if (old) old.remove();
        run.appendChild(properties.cloneNode(true));
      }
      run.appendChild(textElement(doc, insert(make)));
      changed = true;
    }

    // ---- テキストボックス内の簡易な段落 ----
    function runSpan(run) {
      const span = el('span'), props = kid(run, 'rPr');
      const ruby = kid(run, 'ruby');
      if (ruby) span.appendChild(rubyElement(ruby));
      else {
        Array.from(run.children).forEach(c => {
          if (c.localName === 't') span.append(c.textContent);
          else if (c.localName === 'br') span.appendChild(el('br'));
          else if (c.localName === 'tab') span.append('\u3000');
        });
      }
      if (on(kid(props, 'b'))) span.style.fontWeight = 'bold';
      if (on(kid(props, 'i'))) span.style.fontStyle = 'italic';
      const size = attr(kid(props, 'sz'), 'val');
      if (size) span.style.fontSize = (size / 2) + 'pt';
      const color = attr(kid(props, 'color'), 'val');
      if (/^[0-9a-f]{6}$/i.test(color || '')) span.style.color = '#' + color;
      return span;
    }
    function rubyElement(ruby) {
      const node = el('ruby');
      all(kid(ruby, 'rubyBase'), 'r').forEach(r => node.append(all(r, 't').map(t => t.textContent).join('')));
      const rt = el('rt', all(kid(ruby, 'rt'), 't').map(t => t.textContent).join(''));
      const size = attr(kid(kid(ruby, 'rubyPr'), 'hps'), 'val');
      if (size) rt.style.fontSize = (size / 2) + 'pt';
      node.appendChild(rt);
      return node;
    }
    function paragraphs(content) {
      return all(content, 'p').map(p => {
        const line = el('div');
        const align = attr(kid(kid(p, 'pPr'), 'jc'), 'val');
        line.style.textAlign = { center: 'center', right: 'right', end: 'right', both: 'justify' }[align] || 'left';
        all(p, 'r').forEach(r => line.appendChild(runSpan(r)));
        if (!line.textContent) line.appendChild(el('br'));
        return line;
      });
    }

    // ---- 図形・テキストボックス ----
    function fillColor(node, fallback) {
      const color = node && node.firstElementChild;
      if (!color) return fallback;
      const map = { bg1: 0, lt1: 0, tx1: 1, dk1: 1, bg2: 2, tx2: 3, accent1: 4, accent2: 5, accent3: 6, accent4: 7, accent5: 8, accent6: 9 };
      const hex = color.localName === 'srgbClr' ? color.getAttribute('val') : theme[map[color.getAttribute('val')]];
      return /^[0-9a-f]{6}$/i.test(hex || '') ? '#' + hex : fallback;
    }
    function styleShape(box, props) {
      box.style.background = fillColor(kid(props, 'solidFill'), 'transparent');
      const line = kid(props, 'ln');
      if (line && !kid(line, 'noFill')) {
        box.style.border = Math.max(1, (+line.getAttribute('w') || EMU) / EMU) + 'px solid ' + fillColor(kid(line, 'solidFill'), '#000');
      }
      const geometry = one(props, 'prstGeom');
      const preset = geometry && geometry.getAttribute('prst');
      if (preset === 'ellipse') box.style.borderRadius = '50%';
      if (preset === 'roundRect') box.style.borderRadius = '12px';
    }
    function shapeBox(shape, width) {
      const box = el('div'), props = kid(shape, 'spPr');
      box.className = 'nope-shape';
      if (width) box.style.width = width + 'px';
      styleShape(box, props);
      const content = one(kid(shape, 'txbx'), 'txbxContent');
      paragraphs(content).forEach(p => box.appendChild(p));
      const body = kid(shape, 'bodyPr');
      const direction = body && body.getAttribute('vert');
      if (/vert/i.test(direction || '')) box.style.writingMode = 'vertical-rl';
      const anchor = body && body.getAttribute('anchor');
      box.style.justifyContent = anchor === 'ctr' ? 'center' : anchor === 'b' ? 'flex-end' : 'flex-start';
      return box;
    }
    function drawingShapes(drawing) {
      const frame = kid(drawing, 'inline') || kid(drawing, 'anchor');
      const extent = kid(frame, 'extent');
      const width = +(extent && extent.getAttribute('cx')) / EMU || 0;
      const height = +(extent && extent.getAttribute('cy')) / EMU || 0;
      const shapes = all(drawing, 'wsp');
      return () => {
        const holder = el('span');
        holder.className = 'nope-object';
        if (frame.localName === 'anchor') holder.classList.add('nope-float');
        shapes.forEach(shape => {
          const box = shapeBox(shape, shapes.length === 1 ? width : 0);
          if (shapes.length === 1) box.style.minHeight = height + 'px';
          holder.appendChild(box);
        });
        return holder;
      };
    }

    // ---- SmartArt（保存されている描画結果を使う） ----
    async function diagram(drawing, rels) {
      const ids = one(drawing, 'relIds'), extent = one(drawing, 'extent');
      const dataPath = ids && rels[ids.getAttributeNS(R, 'dm')];
      const ext = one(await xml(dataPath || ''), 'dataModelExt');
      const shapes = await xml((ext && rels[ext.getAttribute('relId')]) || '');
      if (!shapes) return null;
      const width = +extent.getAttribute('cx') / EMU, height = +extent.getAttribute('cy') / EMU;
      return () => {
        const holder = el('span');
        holder.className = 'nope-diagram';
        holder.style.width = width + 'px';
        holder.style.height = height + 'px';
        all(shapes, 'sp').forEach(shape => {
          const props = kid(shape, 'spPr'), transform = kid(props, 'xfrm');
          const off = kid(transform, 'off'), size = kid(transform, 'ext');
          if (!off || !size) return;
          const box = el('div');
          styleShape(box, props);
          Object.assign(box.style, { left: off.getAttribute('x') / EMU + 'px', top: off.getAttribute('y') / EMU + 'px',
            width: size.getAttribute('cx') / EMU + 'px', height: size.getAttribute('cy') / EMU + 'px' });
          all(kid(shape, 'txBody'), 'p').forEach(p => {
            const line = el('div', all(p, 't').map(t => t.textContent).join(''));
            const run = one(p, 'rPr');
            if (run && run.getAttribute('sz')) line.style.fontSize = run.getAttribute('sz') / 100 + 'pt';
            box.appendChild(line);
          });
          holder.appendChild(box);
        });
        return holder;
      };
    }

    // ---- ページ番号 ----
    const pageField = instruction => {
      const m = /^\s*(PAGE|NUMPAGES)\b/i.exec(instruction || '');
      return m && m[1].toUpperCase();
    };
    const pageHolder = kind => () => {
      const span = el('span');
      span.dataset.nopeField = kind;
      return span;
    };
    function fields(doc) {
      all(doc, 'fldSimple').forEach(field => {
        const kind = pageField(attr(field, 'instr'));
        const run = kid(field, 'r');
        if (!kind || !run) return;
        kids(field, 'r').slice(1).forEach(r => r.remove());
        placeholder(run, pageHolder(kind));
      });
      let current = null;
      all(doc, 'r').forEach(run => {
        const mark = kid(run, 'fldChar'), type = attr(mark, 'fldCharType');
        if (type === 'begin') current = { instruction: '', result: false, done: false };
        else if (!current) return;
        else if (type === 'separate') current.result = true;
        else if (type === 'end') current = null;
        else if (!current.result) current.instruction += all(run, 'instrText').map(t => t.textContent).join('');
        else {
          const kind = pageField(current.instruction);
          if (!kind) return;
          if (current.done) all(run, 't').forEach(t => { t.textContent = ''; });
          else placeholder(run, pageHolder(kind));
          current.done = true;
        }
      });
    }

    const paths = Object.keys(zip.files).filter(p => /^word\/(document|header\d*|footer\d*|footnotes|endnotes)\.xml$/.test(p));
    for (const path of paths) {
      const doc = await xml(path);
      if (!doc || doc.getElementsByTagName('parsererror').length) continue;
      const before = changed;
      changed = false;
      const slash = path.lastIndexOf('/');
      const relDoc = await xml(path.slice(0, slash) + '/_rels' + path.slice(slash) + '.rels');
      const rels = {};
      all(relDoc, 'Relationship').forEach(r => {
        if (r.getAttribute('TargetMode') === 'External') return;
        const target = r.getAttribute('Target');
        const parts = target.startsWith('/') ? [] : ['word'];
        target.split('/').filter(Boolean).forEach(x => x === '..' ? parts.pop() : parts.push(x));
        rels[r.getAttribute('Id')] = parts.join('/');
      });

      fields(doc);

      for (const run of all(doc, 'r')) {
        if (run.namespaceURI !== W || !run.parentNode) continue;
        // ルビ
        const ruby = kid(run, 'ruby');
        if (ruby) {
          const base = one(kid(ruby, 'rubyBase'), 'r');
          const element = rubyElement(ruby);
          placeholder(run, () => element.cloneNode(true), kid(base, 'rPr'));
          continue;
        }
        // 図形・グラフ（新しい形式がある場合はそちらを使う）
        const alternate = kid(run, 'AlternateContent');
        const drawing = kid(run, 'drawing') || kid(kid(alternate, 'Choice'), 'drawing');
        if (drawing && !one(drawing, 'blip')) {
          const chart = all(drawing, 'chart')[0];
          if (chart) {
            const chartDoc = await xml(rels[chart.getAttributeNS(R, 'id')] || '');
            const extent = one(drawing, 'extent');
            const width = +extent.getAttribute('cx') / EMU, height = +extent.getAttribute('cy') / EMU;
            if (chartDoc) {
              placeholder(run, () => {
                const holder = el('span');
                holder.className = 'nope-chart';
                holder.style.width = width + 'px';
                holder.style.height = height + 'px';
                const picture = NopeChart.render(chartDoc, width, height, theme);
                if (picture) holder.appendChild(picture);
                return holder;
              });
            }
          } else if (one(drawing, 'relIds')) {
            const make = await diagram(drawing, rels);
            if (make) placeholder(run, make);
          } else if (one(drawing, 'wsp')) {
            placeholder(run, drawingShapes(drawing));
          }
          continue;
        }
        // 古い形式（VML）のテキストボックス
        const legacy = one(kid(run, 'pict'), 'txbxContent');
        if (legacy) {
          const lines = paragraphs(legacy);
          placeholder(run, () => {
            const box = el('span');
            box.className = 'nope-shape nope-legacy';
            lines.forEach(line => box.appendChild(line));
            return box;
          });
          continue;
        }
        // 傍点・二重取消線・影・中抜き
        const props = kid(run, 'rPr'), text = kid(run, 't');
        if (!props || !text) continue;
        const emphasis = attr(kid(props, 'em'), 'val');
        const double = on(kid(props, 'dstrike')), shadow = on(kid(props, 'shadow')), outline = on(kid(props, 'outline'));
        if ((emphasis && emphasis !== 'none') || double || shadow || outline) {
          text.textContent = decorate(span => {
            if (emphasis && emphasis !== 'none') {
              span.style.webkitTextEmphasis = { comma: 'filled sesame', circle: 'open circle' }[emphasis] || 'filled dot';
              if (emphasis === 'underDot') span.style.webkitTextEmphasisPosition = 'under right';
            }
            if (double) span.style.textDecoration = 'line-through double';
            if (shadow) span.style.textShadow = '1px 1px 2px rgba(0,0,0,.5)';
            if (outline) { span.style.webkitTextStroke = '0.6px currentColor'; span.style.webkitTextFillColor = '#fff'; }
          }) + text.textContent;
          text.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve');
          changed = true;
        }
      }

      // 縦書きのセクションは、段落の先頭に目印を付ける
      if (path === 'word/document.xml') {
        let section = [];
        const body = one(doc, 'body');
        Array.from(body ? body.children : []).forEach(block => {
          if (block.localName === 'p') section.push(block);
          const properties = block.localName === 'sectPr' ? block : kid(kid(block, 'pPr'), 'sectPr');
          if (!properties) return;
          if (/^tbRl/.test(attr(kid(properties, 'textDirection'), 'val', ''))) {
            section.forEach(p => {
              const text = one(p, 't');
              if (!text) return;
              text.textContent = decorate(span => { span.closest('p').dataset.nopeVertical = '1'; }) + text.textContent;
              changed = true;
            });
          }
          section = [];
        });
      }

      if (changed) zip.file(path, new XMLSerializer().serializeToString(doc));
      changed = changed || before;
    }

    function apply(root) {
      const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
      const found = [];
      while (walker.nextNode()) if (TOKEN.test(walker.currentNode.data)) found.push(walker.currentNode);
      found.forEach(node => {
        // 1つの文字列に目印が複数あることもある
        for (let m = TOKEN.exec(node.data); m; m = TOKEN.exec(node.data)) {
          const build = builders[+m[1]];
          if (build) node = build(node);
          else node.data = node.data.replace(TOKEN, '');
        }
      });
      const pages = Array.from(root.querySelectorAll('section.docx'));
      pages.forEach((page, i) => {
        page.querySelectorAll('[data-nope-field]').forEach(field => {
          field.textContent = field.dataset.nopeField === 'PAGE' ? i + 1 : pages.length;
        });
        page.querySelectorAll(':scope > article').forEach(article => {
          const lines = Array.from(article.children);
          if (lines.length && lines.every(line => line.dataset.nopeVertical)) {
            const style = getComputedStyle(page);
            article.style.writingMode = 'vertical-rl';
            article.style.height = (parseFloat(style.minHeight) - parseFloat(style.paddingTop) - parseFloat(style.paddingBottom)) + 'px';
          }
        });
      });
    }

    return {
      data: builders.length ? await zip.generateAsync({ type: 'arraybuffer' }) : data,
      apply: apply
    };
  }

  global.NopeDocx = { prepare: prepare };
})(window);
