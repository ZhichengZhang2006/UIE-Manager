/* ============================================================
 * 轻量 Markdown 渲染器
 * 支持：标题 / 粗斜体 / 行内代码 / 代码块 / 链接 / 图片 /
 *       无序列表 / 有序列表 / 引用 / 表格 / 分割线 / 公式 / 高亮
 * ============================================================ */
(function (global) {
  'use strict';

  function esc(s) {
    return String(s)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function slugify(text) {
    return String(text)
      .toLowerCase()
      .replace(/<[^>]+>/g, '')
      .replace(/[^\w\u4e00-\u9fa5]+/g, '-')
      .replace(/^-+|-+$/g, '')
      .slice(0, 60) || 'sec';
  }

  /* ---------- 公式美化（把常见 LaTeX 换成可直接阅读的符号） ---------- */
  function prettyMath(src) {
    // 旧示例把部分 LaTeX 的反斜杠保存成了控制字符，只修正文档显示。
    let s = String(src).replace(/\x07lpha/g, '\\alpha').replace(/\x08ar/g, '\\bar')
      .replace(/\x0crac/g, '\\frac').replace(/[\r\n]ight\b/g, '\\right');
    s = s.replace(/\\frac\{((?:[^{}]|\{[^{}]*\})*)\}\{((?:[^{}]|\{[^{}]*\})*)\}/g, '($1) / ($2)');

    // 先处理带参数的装饰命令（需要在通用替换之前）
    s = s.replace(/\\bar\s*\{?([A-Za-z])\}?/g, (m, c) => c + '\u0304');   // N̄
    s = s.replace(/\\hat\s*\{?([A-Za-z])\}?/g, (m, c) => c + '\u0302');   // d̂
    s = s.replace(/\\tilde\s*\{?([A-Za-z])\}?/g, (m, c) => c + '\u0303');
    s = s.replace(/\\vec\s*\{?([A-Za-z])\}?/g, (m, c) => c + '\u20D7');

    // 希腊字母
    const GREEK = {
      alpha: 'α', beta: 'β', gamma: 'γ', delta: 'δ', epsilon: 'ε', varepsilon: 'ε',
      zeta: 'ζ', eta: 'η', theta: 'θ', lambda: 'λ', mu: 'μ', nu: 'ν', xi: 'ξ',
      pi: 'π', rho: 'ρ', sigma: 'σ', tau: 'τ', phi: 'φ', chi: 'χ', psi: 'ψ', omega: 'ω',
      Delta: 'Δ', Sigma: 'Σ', Omega: 'Ω', Lambda: 'Λ', Phi: 'Φ', Psi: 'Ψ',
    };
    s = s.replace(/\\[a-zA-Z]+/g, (m) => {
      const name = m.slice(1);
      if (GREEK[name]) return GREEK[name];
      const SYM = {
        odot: '⊙', oplus: '⊕', otimes: '⊗', top: 'ᵀ', 'top ': 'ᵀ',
        cdot: '·', times: '×', div: '÷', pm: '±', leq: '≤', geq: '≥', neq: '≠',
        approx: '≈', sim: '∼', propto: '∝', infty: '∞', partial: '∂', nabla: '∇',
        sum: '∑', prod: '∏', int: '∫', sqrt: '√', quad: '  ', qquad: '    ',
        left: '', right: '', big: '', Big: '', text: '', mathrm: '', mathbf: '', mathcal: '',
        operatorname: '', hat: '', bar: '', tilde: '', vec: '',
        ldots: '…', cdots: '⋯', to: '→', rightarrow: '→', leftarrow: '←',
        in: '∈', notin: '∉', subset: '⊂', cup: '∪', cap: '∩', forall: '∀', exists: '∃',
        max: 'max', min: 'min', log: 'log', exp: 'exp', argmax: 'arg max', argmin: 'arg min',
      };
      if (SYM[name] !== undefined) return SYM[name];
      return name;
    });
    // 分隔符：\; \, \: \! 和小间距
    s = s.replace(/\\[,;:!]/g, ' ');
    // 上标下标
    const SUP = { '0':'⁰','1':'¹','2':'²','3':'³','4':'⁴','5':'⁵','6':'⁶','7':'⁷','8':'⁸','9':'⁹','-':'⁻','+':'⁺','n':'ⁿ','i':'ⁱ','T':'ᵀ' };
    const SUB = { '0':'₀','1':'₁','2':'₂','3':'₃','4':'₄','5':'₅','6':'₆','7':'₇','8':'₈','9':'₉','i':'ᵢ','j':'ⱼ','n':'ₙ','k':'ₖ','t':'ₜ' };
    const toSup = (t) => (t.length <= 6 && [...t].every((c) => SUP[c])) ? [...t].map((c) => SUP[c]).join('') : '^' + t;
    const toSub = (t) => (t.length <= 6 && [...t].every((c) => SUB[c])) ? [...t].map((c) => SUB[c]).join('') : '_' + t;
    s = s.replace(/\^\{([^}]*)\}/g, (m, t) => toSup(t));
    s = s.replace(/\^(\w)/g, (m, t) => toSup(t));
    s = s.replace(/_\{([^}]*)\}/g, (m, t) => toSub(t));
    s = s.replace(/_(\w)/g, (m, t) => toSub(t));
    // 花括号
    s = s.replace(/[{}]/g, '');
    return s.replace(/\s{3,}/g, '  ').trim();
  }

  /* ---------- 行内 ---------- */
  function inline(src) {
    let s = esc(src);

    // 先保护代码和公式，避免其中的星号和下划线再次被识别为强调。
    const codes = [];
    s = s.replace(/`([^`\n]+)`/g, (m, c) => {
      codes.push(c);
      return `\u0000CODE${codes.length - 1}\u0000`;
    });
    const math = [];
    s = s.replace(/\$([^$\n]+?)\$/g, (m, e) => {
      math.push(prettyMath(e));
      return `\u0000MATH${math.length - 1}\u0000`;
    });
    s = s.replace(/==([^=\n]+?)==/g, '<mark>$1</mark>');
    // 图片
    s = s.replace(/!\[([^\]]*)\]\(([^)\s]+)(?:\s+"([^"]*)")?\)/g,
      (m, alt, href, title) => `<img class="md-img" src="${href}" alt="${alt}" title="${title || alt}" loading="lazy">`);
    // 链接
    s = s.replace(/\[([^\]]+)\]\(([^)\s]+)(?:\s+"([^"]*)")?\)/g,
      (m, text, href, title) => {
        const ext = /^https?:\/\//i.test(href);
        return `<a href="${href}" ${ext ? 'target="_blank" rel="noopener noreferrer"' : ''} title="${title || ''}">${text}</a>`;
      });
    // 自动链接
    s = s.replace(/(^|[\s(])(https?:\/\/[^\s<)"]+)/g,
      (m, pre, href) => `${pre}<a href="${href}" target="_blank" rel="noopener noreferrer">${href}</a>`);
    // 粗体 / 斜体 / 删除线
    s = s.replace(/\*\*\*([^*]+)\*\*\*/g, '<strong><em>$1</em></strong>');
    s = s.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
    s = s.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>');
    s = s.replace(/~~([^~]+)~~/g, '<del>$1</del>');
    // 还原行内代码
    s = s.replace(/\u0000CODE(\d+)\u0000/g, (m, i) => `<code>${codes[Number(i)]}</code>`);
    return s.replace(/\u0000MATH(\d+)\u0000/g, (m, i) => '<span class="math-inline">' + (math[i] ?? '') + '</span>');
  }

  /* ---------- 表格 ---------- */
  function splitRow(line) {
    let s = line.trim();
    if (s.startsWith('|')) s = s.slice(1);
    if (s.endsWith('|')) s = s.slice(0, -1);
    const out = [];
    let cur = '';
    let inCode = false;
    for (let i = 0; i < s.length; i++) {
      const ch = s[i];
      if (ch === '\\' && s[i + 1] === '|') { cur += '|'; i++; continue; }
      if (ch === '`') inCode = !inCode;
      if (ch === '|' && !inCode) { out.push(cur.trim()); cur = ''; continue; }
      cur += ch;
    }
    out.push(cur.trim());
    return out;
  }

  function isTableSep(line) {
    return /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$/.test(line);
  }

  /* ---------- 主渲染 ---------- */
  function render(src) {
    const text = String(src || '').replace(/\r\n/g, '\n').replace(/^\uFEFF/, '');
    const lines = text.split('\n');
    const out = [];
    let i = 0;

    const flushPara = (buf) => {
      if (!buf.length) return;
      out.push(`<p>${buf.map(inline).join('<br>')}</p>`);
      buf.length = 0;
    };
    let para = [];

    while (i < lines.length) {
      const line = lines[i];

      // 空行
      if (!line.trim()) { flushPara(para); i++; continue; }

      // 代码块
      if (/^\s*```/.test(line)) {
        flushPara(para);
        const lang = (line.match(/^\s*```\s*([\w+-]*)/) || [])[1] || '';
        const buf = [];
        i++;
        while (i < lines.length && !/^\s*```/.test(lines[i])) { buf.push(lines[i]); i++; }
        i++;
        out.push(`<pre class="code-block"${lang ? ` data-lang="${esc(lang)}"` : ''}><code>${esc(buf.join('\n'))}</code></pre>`);
        continue;
      }

      // 单行公式块 $$...$$
      const singleDd = /^\s*\$\$([^\n]+?)\$\$\s*$/.exec(line);
      if (singleDd) {
        flushPara(para);
        out.push(`<div class="math-block">${esc(prettyMath(singleDd[1]))}</div>`);
        i++;
        continue;
      }

      // 多行公式块
      if (/^\s*\$\$\s*$/.test(line)) {
        flushPara(para);
        const buf = [];
        i++;
        while (i < lines.length && !/^\s*\$\$\s*$/.test(lines[i])) { buf.push(lines[i]); i++; }
        i++;
        out.push(`<div class="math-block">${esc(prettyMath(buf.join('\n')))}</div>`);
        continue;
      }

      // 标题
      const h = /^(#{1,6})\s+(.*)$/.exec(line);
      if (h) {
        flushPara(para);
        const lv = h[1].length;
        const raw = h[2].replace(/\s*#+\s*$/, '');
        const id = slugify(raw);
        out.push(`<h${lv} id="${id}"><span class="h-anchor"></span>${inline(raw)}</h${lv}>`);
        i++;
        continue;
      }

      // 分割线
      if (/^\s*([-*_])\s*\1\s*\1[\s\-*_]*$/.test(line)) {
        flushPara(para);
        out.push('<hr>');
        i++;
        continue;
      }

      // 表格
      if (line.includes('|') && i + 1 < lines.length && isTableSep(lines[i + 1])) {
        flushPara(para);
        const head = splitRow(line);
        const aligns = splitRow(lines[i + 1]).map((c) => {
          const l = c.startsWith(':');
          const r = c.endsWith(':');
          if (l && r) return 'center';
          if (r) return 'right';
          if (l) return 'left';
          return '';
        });
        i += 2;
        const rows = [];
        while (i < lines.length && lines[i].includes('|') && lines[i].trim()) {
          rows.push(splitRow(lines[i]));
          i++;
        }
        let t = '<div class="table-wrap"><table class="md-table"><thead><tr>';
        head.forEach((c, k) => { t += `<th${aligns[k] ? ` style="text-align:${aligns[k]}"` : ''}>${inline(c)}</th>`; });
        t += '</tr></thead><tbody>';
        rows.forEach((r) => {
          t += '<tr>';
          head.forEach((_, k) => {
            t += `<td${aligns[k] ? ` style="text-align:${aligns[k]}"` : ''}>${inline(r[k] === undefined ? '' : r[k])}</td>`;
          });
          t += '</tr>';
        });
        t += '</tbody></table></div>';
        out.push(t);
        continue;
      }

      // 引用
      if (/^\s*>/.test(line)) {
        flushPara(para);
        const buf = [];
        while (i < lines.length && /^\s*>/.test(lines[i])) {
          buf.push(lines[i].replace(/^\s*>\s?/, ''));
          i++;
        }
        out.push(`<blockquote>${render(buf.join('\n'))}</blockquote>`);
        continue;
      }

      // 列表
      if (/^\s*([-*+]|\d+\.)\s+/.test(line)) {
        flushPara(para);
        const ordered = /^\s*\d+\./.test(line);
        const items = [];
        while (i < lines.length) {
          const m = /^(\s*)([-*+]|\d+\.)\s+(.*)$/.exec(lines[i]);
          if (!m) {
            if (lines[i].trim() && /^\s{2,}/.test(lines[i])) { items[items.length - 1].text += '\n' + lines[i].trim(); i++; continue; }
            break;
          }
          items.push({ indent: m[1].length, text: m[3] });
          i++;
        }
        const build = (arr, depth, baseIndent) => {
          let html = `<${ordered ? 'ol' : 'ul'}>`;
          let k = 0;
          while (k < arr.length) {
            const it = arr[k];
            if (it.indent > baseIndent + 1) {
              const sub = [];
              const ind = it.indent;
              while (k < arr.length && arr[k].indent >= ind) { sub.push(arr[k]); k++; }
              html = html.replace(/<\/li>$/, build(sub, depth + 1, ind) + '</li>');
              continue;
            }
            html += `<li>${it.text.split('\n').map(inline).join('<br>')}</li>`;
            k++;
          }
          return html + `</${ordered ? 'ol' : 'ul'}>`;
        };
        out.push(build(items, 0, items.length ? items[0].indent : 0));
        continue;
      }

      // 普通段落
      para.push(line);
      i++;
    }
    flushPara(para);
    return out.join('\n');
  }

  /* ---------- 提取标题结构 ---------- */
  function extractSections(src) {
    const text = String(src || '').replace(/\r\n/g, '\n');
    const lines = text.split('\n');
    const heads = [];
    let fence = false;
    lines.forEach((l) => {
      if (/^\s*```/.test(l)) fence = !fence;
      if (fence) return;
      const m = /^(#{1,4})\s+(.*)$/.exec(l);
      if (m) heads.push({ level: m[1].length, text: m[2].trim(), id: slugify(m[2].trim()) });
    });
    return heads;
  }

  /* ---------- 纯文本摘要 ---------- */
  function toPlain(src, max) {
    let s = String(src || '')
      .replace(/```[\s\S]*?```/g, ' ')
      .replace(/!\[[^\]]*\]\([^)]*\)/g, ' ')
      .replace(/\[([^\]]*)\]\([^)]*\)/g, '$1')
      .replace(/[#>*_`~|]/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
    if (max && s.length > max) s = s.slice(0, max) + '…';
    return s;
  }

  global.MD = { render, inline, esc, extractSections, toPlain, slugify };
})(window);
