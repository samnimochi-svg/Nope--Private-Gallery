// 結果は document.title で Android 側へ通知する（JavaScript ブリッジは使わない）
// Symbol / Wingdings フォント専用の箇条書き記号は Android で表示できないため置き換える
function fixBullets() {
  const symbols = { '\uf0b7': '•', '\uf0a7': '▪', '\uf0d8': '➢', '\uf0fc': '✓', '\uf076': '❖', '\uf0e0': '→' };
  document.querySelectorAll('style').forEach(function (style) {
    const before = style.textContent;
    const after = before.replace(/[^{}]*\{[^}]*\}/g, function (rule) {
      if (!/[\uf000-\uf0ff]/.test(rule)) return rule;
      return rule
        .replace(/[\uf000-\uf0ff]/g, function (c) { return symbols[c] || '•'; })
        .replace(/font-family:\s*["']?(Symbol|Wingdings)[^;}]*;?/gi, '');
    });
    if (after !== before) style.textContent = after;
  });
}

(async function () {
  try {
    const response = await fetch('document.docx');
    if (!response.ok) throw new Error('load failed');
    const data = await response.arrayBuffer();
    const container = document.getElementById('container');
    // 補えない形式の場合は、元のファイルをそのまま表示する
    let extras = null;
    try { extras = await NopeDocx.prepare(data); } catch (e) { extras = null; }
    await docx.renderAsync(extras ? extras.data : data, container, null, {
      inWrapper: true,
      breakPages: true,
      ignoreLastRenderedPageBreak: false,
      useBase64URL: true,
      renderAltChunks: false, // 埋め込みHTMLは表示しない
      experimental: true
    });
    fixBullets();
    if (extras) extras.apply(container);
    // ページの実寸に合わせ、横幅いっぱいに収める
    let width = 0;
    container.querySelectorAll('section.docx').forEach(function (page) {
      width = Math.max(width, page.offsetWidth);
    });
    if (width > 0) {
      document.getElementById('viewport').setAttribute('content', 'width=' + Math.ceil(width + 16));
    }
    document.title = 'done';
  } catch (e) {
    document.title = 'error';
  }
})();
