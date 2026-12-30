import JSZip from 'jszip';
import { PptxViewer, RECOMMENDED_ZIP_LIMITS } from '@aiden0z/pptx-renderer';

const SLIDE_WIDTH = 960;
const REL_NS = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships';

const A_NS = 'http://schemas.openxmlformats.org/drawingml/2006/main';

// 数式（OMML）を1行の文字列にする。表示エンジンは数式を描けないため、内容が消えないようにする
function linearMath(node) {
  const name = node.localName;
  const child = (n) => Array.from(node.children).find((c) => c.localName === n);
  const part = (n) => (child(n) ? linearMath(child(n)) : '');
  const group = (text) => (Array.from(text).length > 1 ? '(' + text + ')' : text);
  const setting = (n, fallback) => {
    const found = node.getElementsByTagNameNS('*', n)[0];
    if (!found) return fallback;
    const value = Array.from(found.attributes).find((a) => a.localName === 'val');
    return value ? value.value : fallback;
  };
  if (name === 't') return node.textContent;
  if (/Pr$/.test(name)) return '';
  if (name === 'f') return group(part('num')) + '/' + group(part('den'));
  if (name === 'sSup') return part('e') + '^' + group(part('sup'));
  if (name === 'sSub') return part('e') + '_' + group(part('sub'));
  if (name === 'sSubSup') return part('e') + '_' + group(part('sub')) + '^' + group(part('sup'));
  if (name === 'rad') return (part('deg') ? group(part('deg')) : '') + '√' + group(part('e'));
  if (name === 'nary') {
    const sub = part('sub');
    const sup = part('sup');
    return setting('chr', '∫') + (sub ? '_' + group(sub) : '') + (sup ? '^' + group(sup) : '') + ' ' + part('e');
  }
  if (name === 'd') {
    const inner = Array.from(node.children).filter((c) => c.localName === 'e').map(linearMath);
    return setting('begChr', '(') + inner.join(setting('sepChr', '|')) + setting('endChr', ')');
  }
  if (name === 'm') {
    const rows = Array.from(node.children).filter((c) => c.localName === 'mr');
    if (rows.length) {
      return '[' + rows.map((r) => Array.from(r.children).map(linearMath).join(', ')).join('; ') + ']';
    }
  }
  return Array.from(node.children).map(linearMath).join('');
}

function replaceMath(doc) {
  const list = Array.from(doc.getElementsByTagNameNS('*', 'm'))
    .filter((m) => m.namespaceURI === 'http://schemas.microsoft.com/office/drawing/2010/main');
  list.forEach((math) => {
    let target = math;
    const alternate = math.parentNode.parentNode;
    if (math.parentNode.localName === 'Choice' && alternate.parentNode.localName === 'p') target = alternate;
    if (target.parentNode.localName !== 'p') return;
    const run = doc.createElementNS(A_NS, 'a:r');
    const text = doc.createElementNS(A_NS, 'a:t');
    text.textContent = linearMath(math);
    run.appendChild(text);
    target.parentNode.replaceChild(run, target);
  });
  return list.length > 0;
}

// 非表示のスライドを描画前にファイル（メモリ上）から取り除き、数式を文字に置き換える
async function prepare(data) {
  const zip = await JSZip.loadAsync(data);
  const parse = async (path) =>
    new DOMParser().parseFromString(await zip.file(path).async('string'), 'application/xml');

  const presentation = await parse('ppt/presentation.xml');
  const rels = await parse('ppt/_rels/presentation.xml.rels');
  const targets = {};
  Array.from(rels.getElementsByTagNameNS('*', 'Relationship')).forEach((r) => {
    const target = r.getAttribute('Target');
    targets[r.getAttribute('Id')] = target.startsWith('/') ? target.slice(1) : 'ppt/' + target;
  });

  const ids = Array.from(presentation.getElementsByTagNameNS('*', 'sldId'));
  let removed = 0;
  let replaced = false;
  for (const id of ids) {
    const path = targets[id.getAttributeNS(REL_NS, 'id')];
    // 判定できないスライドは表示せず、エラーにする
    if (!path || !zip.file(path)) throw new Error('slide not found');
    const slide = await parse(path);
    const show = slide.documentElement.getAttribute('show');
    if (show === '0' || show === 'false') {
      id.parentNode.removeChild(id);
      zip.remove(path);
      removed++;
    } else if (replaceMath(slide)) {
      zip.file(path, new XMLSerializer().serializeToString(slide));
      replaced = true;
    }
  }
  if (removed === ids.length) throw new Error('no visible slide');
  if (removed === 0 && !replaced) return data;
  zip.file('ppt/presentation.xml', new XMLSerializer().serializeToString(presentation));
  return zip.generateAsync({ type: 'arraybuffer' });
}

// 結果は document.title で Android 側へ通知する（JavaScript ブリッジは使わない）
(async function () {
  try {
    const response = await fetch('document.pptx');
    if (!response.ok) throw new Error('load failed');
    const data = await prepare(await response.arrayBuffer());
    await PptxViewer.open(data, document.getElementById('container'), {
      width: SLIDE_WIDTH,
      zipLimits: RECOMMENDED_ZIP_LIMITS,
      listOptions: { showSlideLabels: false }
    });
    document.title = 'done';
  } catch (e) {
    document.title = 'error';
  }
})();
