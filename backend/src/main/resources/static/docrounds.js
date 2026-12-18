/* ============================================================
 *  中转站 · 文档页内嵌版
 *
 *  设计原则：回合是「分支」的属性，不是独立系统。
 *  选中某条分支 → 文档正文下面就是它的回合链。
 *  不点按钮、不弹窗、不跳转。
 * ============================================================ */
(function () {
  'use strict';

  const $ = (id) => document.getElementById(id);

  const SLOT_DEF = [
    { key: 'plan', label: '方案', hint: '网页端给 → 桌面端', icon: '📋' },
    { key: 'report', label: '报告', hint: '桌面端交 → 网页端', icon: '📊' },
    { key: 'review', label: '分析', hint: '网页端给 → 下一轮', icon: '🔍' },
  ];

  const SHORT_ST = {
    TO_DESKTOP: '桌面端', DESKTOP_DONE: '待搬', TO_WEB: '网页端', ARCHIVED: '已档',
  };
  const ST_CLS = {
    TO_DESKTOP: 'st-desktop', DESKTOP_DONE: 'st-pending',
    TO_WEB: 'st-web', ARCHIVED: 'st-archived',
  };

  const H = {
    model: '',      // 当前课题 slug
    branch: '',     // 当前分支 slug
    branchPath: '', // 分支 md 的 data 相对路径
    tickets: [],
    cur: null,      // 当前选中的回合 ticket
    data: null,     // 当前回合详情
  };

  function esc(s) {
    return String(s == null ? '' : s)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function toast(msg, kind) {
    const wrap = $('toastWrap');
    if (!wrap) return;
    const t = document.createElement('div');
    t.className = 'toast ' + (kind || '');
    t.textContent = msg;
    wrap.appendChild(t);
    setTimeout(() => {
      t.style.opacity = '0'; t.style.transition = '.3s';
      setTimeout(() => t.remove(), 320);
    }, 2300);
  }

  async function apiGet(p, asUserId) {
    if (asUserId) p += (p.includes('?') ? '&' : '?') + 'asUserId=' + encodeURIComponent(asUserId);
    const r = await fetch(p);
    if (!r.ok) throw new Error((await r.json().catch(() => ({}))).message || r.statusText);
    return r.json();
  }
  async function apiPost(p, body) {
    if (H.asUserId) throw new Error('只读模式下无法修改回合');
    const r = await fetch(p, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body || {}),
    });
    if (!r.ok) {
      let m = r.statusText;
      try { const j = await r.json(); m = j.message || j.error || m; } catch { /* ignore */ }
      throw new Error(m);
    }
    return r.json();
  }

  /* ------------------------------------------------------------ */
  /* 由 app.js 调用：切分支时更新上下文并重挂                       */
  /* ------------------------------------------------------------ */

  let revision = 0;
  function unmount() {
    revision++;
    H.cur = H.data = null;
    H.tickets = [];
    $('docRounds').replaceChildren();
    $('docRounds').classList.add('hidden');
  }

  async function mount(ctx) {
    const request = ++revision;
    H.asUserId = ctx.asUserId;
    H.model = ctx.model || '';
    H.branch = ctx.branch || '';
    H.branchPath = ctx.branchPath || '';

    const box = $('docRounds');
    if (!box) return;
    box.innerHTML = '<div class="hr-note">读取回合…</div>';

    try {
      const r = await apiGet('/api/handoff/by-branch?path=' + encodeURIComponent(H.branchPath), H.asUserId);
      if (revision !== request) return;
      H.tickets = r.tickets || [];
    } catch (e) {
      if (revision !== request) return;
      box.innerHTML = `<div class="hr-note err">读取失败：${esc(e.message)}</div>`;
      return;
    }

    /* 默认选最新一个有内容的回合 */
    if (!H.cur || !H.tickets.some((t) => t.ticket === H.cur)) {
      const withContent = H.tickets.filter((t) => t.has.plan || t.has.report || t.has.review);
      const pick = withContent[withContent.length - 1] || H.tickets[H.tickets.length - 1];
      H.cur = pick ? pick.ticket : null;
    }

    draw();
    if (H.cur) await loadDetail(H.cur);
  }

  /* ------------------------------------------------------------ */
  /* 渲染                                                          */
  /* ------------------------------------------------------------ */

  function draw() {
    const box = $('docRounds');
    if (!box) return;

    const n = H.tickets.length;
    const pieces = [];

    pieces.push(`<div class="hr-head">
      <span class="hr-h-title">回合</span>
      <span class="hr-h-count">${n}</span>
      <div class="hr-h-gap"></div>
      ${H.asUserId ? '' : '<button class="btn ghost sm" data-act="new">＋ 新建回合</button>'}
    </div>`);

    if (!n) {
      pieces.push(`<div class="hr-empty">
        <div class="hr-empty-t">这条分支还没有回合</div>
        ${H.asUserId ? '' : '<div class="hr-empty-s">先新建回合，再粘贴实验方案。</div>'}
      </div>`);
      box.innerHTML = pieces.join('');
      bind(box);
      return;
    }

    /* 回合链：横排小标签 */
    const tabs = H.tickets.map((t) => {
      const active = t.ticket === H.cur ? ' active' : '';
      const warn = t.verifyState === 'mismatch' ? '<i class="hr-warn-dot" title="验身不符"></i>' : '';
      const cls = ST_CLS[t.status] || '';
      return `<button class="hr-tab${active} ${cls}" data-round="${esc(t.ticket)}">
        <span class="hr-tab-seq">${String(t.seq).padStart(3, '0')}</span>
        <span class="hr-tab-st">${esc(SHORT_ST[t.status] || t.status)}</span>${warn}
      </button>`;
    }).join('');

    pieces.push(`<div class="hr-tabs">${tabs}<div class="hr-tabs-gap"></div></div>`);
    pieces.push(`<div class="hr-detail" id="hrDetail"><div class="hr-note">读取回合…</div></div>`);

    box.innerHTML = pieces.join('');
    bind(box);
  }

  function sizeLabel(text) {
    const bytes = new Blob([text]).size;
    return bytes < 1024 ? bytes + ' B' : (bytes / 1024).toFixed(1) + ' KB';
  }

  function roundHtml(t) {
    const slots = SLOT_DEF.map((d) => {
      const s = t.slots[d.key];
      if (!s?.text?.trim()) {
        if (H.asUserId) return `<div class="hr-slot empty"><div class="hr-slot-head">${esc(d.label)}</div><div class="hr-note">暂无内容</div></div>`;
        return `<div class="hr-slot empty" data-slot="${d.key}">
          <div class="hr-slot-head">
            <span class="hr-slot-label">${d.icon} ${esc(d.label)}</span>
            <span class="hr-slot-hint">${esc(d.hint)}</span>
          </div>
          <div class="hr-drop" data-slot="${d.key}">
            <div class="hr-drop-t">拖 .md 进来</div>
            <div class="hr-drop-s">或点这里粘贴</div>
          </div>
        </div>`;
      }
      const firstLine = (s.text.split('\n').find((l) => l.trim() && !/^---/.test(l)) || '')
        .replace(/^(?:#+\s*|title:\s*)/, '');
      return `<div class="hr-slot filled" data-slot="${d.key}">
        <div class="hr-slot-head">
          <span class="hr-slot-label">${d.icon} ${esc(d.label)}</span>
          <span class="hr-slot-hint">${esc(d.hint)}</span>
        </div>
        <div class="hr-slot-body">
          <div class="hr-slot-title">${esc(firstLine.slice(0, 46) || '（无标题）')}</div>
          <pre class="hr-slot-pre">${esc(s.text.slice(0, 560))}${s.text.length > 560 ? '\n…' : ''}</pre>
        </div>
        <div class="hr-slot-foot">
          <span class="hr-slot-info">${sizeLabel(s.text)}</span>
          <button class="btn ghost sm" data-copy="${d.key}">复制</button>
          ${H.asUserId ? '' : `<button class="btn ghost sm" data-replace="${d.key}">替换</button>`}
        </div>
      </div>`;
    }).join('');

    let verify = '';
    if (t.verify && t.verify.state === 'mismatch') {
      verify = `<div class="hr-verify bad">⚠ ${esc(t.verify.message)}</div>`;
    } else if (t.verify && t.verify.state === 'ok') {
      verify = `<div class="hr-verify good">✓ ${esc(t.verify.message)}</div>`;
    }

    const moves = [];
    if (t.status === 'TO_DESKTOP') moves.push(['DESKTOP_DONE', '已交报告']);
    if (t.status === 'DESKTOP_DONE') moves.push(['TO_WEB', '已给网页端'], ['TO_DESKTOP', '退回']);
    if (t.status === 'TO_WEB') moves.push(['TO_DESKTOP', '开始下一轮']);
    if (t.status !== 'ARCHIVED') moves.push(['ARCHIVED', '收档']);
    else moves.push(['TO_DESKTOP', '取出']);

    return `<div class="hr-round-head">
        <span class="hr-round-seq">第 ${t.seq} 回合</span>
        <span class="hr-round-st ${ST_CLS[t.status] || ''}">${esc(t.statusLabel)}</span>
      </div>
      ${verify}
      <div class="hr-slots">${slots}</div>
      <div class="hr-moves">
        ${H.asUserId ? '' : moves.map(([to, label]) => `<button class="btn ghost sm" data-move="${to}">${esc(label)}</button>`).join('')}
        <div class="hr-moves-gap"></div>
        <button class="btn ghost sm" data-act="export">导出合并 md</button>
      </div>`;
  }

  async function loadDetail(ticket) {
    const d = $('hrDetail');
    if (!d) return;
    try {
      const t = await apiGet('/api/handoff/get?ticket=' + encodeURIComponent(ticket), H.asUserId);
      if (!d.isConnected || H.cur !== ticket) return;
      H.data = t;
      H.cur = ticket;
      d.innerHTML = roundHtml(t);
      bind(d);
    } catch (e) {
      d.innerHTML = `<div class="hr-note err">读取失败：${esc(e.message)}</div>`;
    }
  }

  /* ------------------------------------------------------------ */
  /* 事件绑定                                                      */
  /* ------------------------------------------------------------ */

  function bind(root) {
    if (!root) return;

    root.querySelectorAll('[data-round]').forEach((n) => {
      n.onclick = () => {
        const id = n.dataset.round;
        if (id === H.cur) return;
        H.cur = id;
        draw();
        loadDetail(id);
      };
    });

    root.querySelectorAll('[data-act]').forEach((n) => {
      n.onclick = () => {
        if (n.dataset.act === 'new') return createRound();
        if (n.dataset.act === 'export') return exportRound();
      };
    });

    root.querySelectorAll('[data-copy]').forEach((n) => {
      n.onclick = () => copySlot(n.dataset.copy);
    });

    root.querySelectorAll('[data-replace]').forEach((n) => {
      n.onclick = () => pickFile(n.dataset.replace);
    });

    root.querySelectorAll('[data-move]').forEach((n) => {
      n.onclick = () => doMove(n.dataset.move);
    });

    if (H.asUserId) return;
    /* 拖放 + 点击粘贴 */
    root.querySelectorAll('.hr-slot').forEach((slotEl) => {
      const key = slotEl.dataset.slot;
      const dropEl = slotEl.querySelector('.hr-drop') || slotEl.querySelector('.hr-slot-body');
      if (!dropEl) return;

      slotEl.addEventListener('dragover', (e) => {
        e.preventDefault(); e.stopPropagation();
        dropEl.classList.add('dragging');
      });
      slotEl.addEventListener('dragleave', (e) => {
        e.stopPropagation();
        dropEl.classList.remove('dragging');
      });
      slotEl.addEventListener('drop', async (e) => {
        e.preventDefault(); e.stopPropagation();
        dropEl.classList.remove('dragging');
        const f = e.dataTransfer.files && e.dataTransfer.files[0];
        if (f) await receiveFile(key, f);
      });

      const drop = slotEl.querySelector('.hr-drop');
      if (drop) {
        drop.tabIndex = 0;
        drop.setAttribute('role', 'button');
        drop.onclick = () => pasteFor(key);
        drop.onkeydown = e => {
          if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); drop.click(); }
        };
      }
    });
  }

  /* ------------------------------------------------------------ */
  /* 槽位操作                                                      */
  /* ------------------------------------------------------------ */

  function fileInput() {
    let inp = $('hrFileInput');
    if (!inp) {
      inp = document.createElement('input');
      inp.type = 'file';
      inp.id = 'hrFileInput';
      inp.accept = '.md,.markdown,.txt,text/markdown,text/plain';
      inp.style.display = 'none';
      document.body.appendChild(inp);
    }
    return inp;
  }

  function pickFile(slot) {
    const inp = fileInput();
    inp.value = '';
    inp.onchange = async () => {
      const f = inp.files && inp.files[0];
      if (f) await receiveFile(slot, f);
    };
    inp.click();
  }

  async function receiveFile(slot, file) {
    if (!H.cur) return toast('先选一个回合', 'err');
    if (file.size > 8 * 1024 * 1024) return toast('文件太大（>8MB）', 'err');
    try {
      const ticket = H.cur;
      const request = revision;
      const text = await file.text();
      if (revision !== request || H.cur !== ticket) return;
      if (!text.trim()) return toast('文件是空的', 'err');
      await apiPost('/api/handoff/intake', { ticket: H.cur, slot, text, name: file.name });
      toast('已收下 ' + file.name, 'ok');
      await refreshAfterChange();
    } catch (e) {
      toast('收件失败：' + e.message, 'err');
    }
  }

  function pasteFor(slot) {
    if (!H.cur) return toast('先选一个回合', 'err');
    const def = SLOT_DEF.find((d) => d.key === slot);
    const mask = document.createElement('div');
    mask.className = 'hr-paste-mask';
    mask.innerHTML = `<div class="hr-paste-box">
      <div class="hr-paste-title">粘贴「${esc(def ? def.label : slot)}」</div>
      <textarea class="hr-paste-area" placeholder="Ctrl+V 粘贴全文…"></textarea>
      <div class="hr-paste-foot">
        <button class="btn ghost sm" data-cancel>取消</button>
        <button class="btn primary sm" data-ok>收下</button>
      </div>
    </div>`;
    document.body.appendChild(mask);
    const ta = mask.querySelector('textarea');
    ta.focus();
    mask.querySelector('[data-cancel]').onclick = () => mask.remove();
    mask.querySelector('[data-ok]').onclick = async () => {
      const text = ta.value;
      if (!text.trim()) return toast('内容是空的', 'err');
      const button = mask.querySelector('[data-ok]');
      button.disabled = true;
      try {
        await apiPost('/api/handoff/intake', { ticket: H.cur, slot, text, name: '' });
        mask.remove();
        toast('已收下', 'ok');
        await refreshAfterChange();
      } catch (e) {
        button.disabled = false;
        toast('收件失败：' + e.message, 'err');
      }
    };
  }

  async function copySlot(slot) {
    const s = H.data && H.data.slots[slot];
    if (!s) return;
    const def = SLOT_DEF.find((d) => d.key === slot);
    try {
      await navigator.clipboard.writeText(s.text);
      toast(`已复制${def ? def.label : ''}，去粘给 Codex`, 'ok');
    } catch {
      const ta = document.createElement('textarea');
      ta.value = s.text;
      document.body.appendChild(ta);
      ta.select();
      try { document.execCommand('copy'); toast('已复制', 'ok'); }
      catch { toast('复制失败，请手动选中', 'err'); }
      ta.remove();
    }
  }

  async function doMove(to) {
    if (!H.cur) return;
    try {
      await apiPost('/api/handoff/move', { ticket: H.cur, to });
      toast('已更新', 'ok');
      await refreshAfterChange();
    } catch (e) {
      toast('失败：' + e.message, 'err');
    }
  }

  async function exportRound() {
    if (!H.cur) return;
    try {
      const r = await apiGet('/api/handoff/export?ticket=' + encodeURIComponent(H.cur), H.asUserId);
      const blob = new Blob([r.markdown], { type: 'text/markdown' });
      const a = document.createElement('a');
      a.href = URL.createObjectURL(blob);
      a.download = H.cur + '.md';
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 2000);
      toast('已导出', 'ok');
    } catch (e) {
      toast('导出失败：' + e.message, 'err');
    }
  }

  async function refreshAfterChange() {
    if (H.asUserId || $('docRounds').classList.contains('hidden')) return;
    await mount({ model: H.model, branch: H.branch, branchPath: H.branchPath });
    /* 让左侧分支列表的角标也更新 */
    if (window.__uiRefreshHandoffBadges) window.__uiRefreshHandoffBadges();
  }

  /* ------------------------------------------------------------ */
  /* 新建回合                                                      */
  /* ------------------------------------------------------------ */

  async function createRound() {
    const model = H.model;
    const branch = H.branch;
    if (!model || !branch) return toast('先选一条分支', 'err');

    const mask = document.createElement('div');
    mask.className = 'hr-paste-mask';
    mask.innerHTML = `<div class="hr-paste-box hr-create-box">
      <div class="hr-paste-title">新建回合 · ${esc(branch)}</div>
      <div class="hr-field">
        <label>回合号</label>
        <input id="hrNewSeq" type="number" min="1" placeholder="留空自动排下一个">
      </div>
      <div class="hr-field">
        <label>方案（可选，也可以建好再拖）</label>
        <textarea id="hrNewPlan" placeholder="粘贴网页端给的方案全文，或先留空"></textarea>
      </div>
      <div class="hr-paste-foot">
        <button class="btn ghost sm" data-cancel>取消</button>
        <button class="btn primary sm" data-ok>建好</button>
      </div>
    </div>`;
    document.body.appendChild(mask);
    mask.querySelector('textarea').focus();

    mask.querySelector('[data-cancel]').onclick = () => mask.remove();
    mask.querySelector('[data-ok]').onclick = async () => {
      const seqEl = mask.querySelector('#hrNewSeq');
      const planEl = mask.querySelector('#hrNewPlan');
      const seq = seqEl.value ? Number(seqEl.value) : undefined;
      if (!seqEl.reportValidity()) return;
      const request = revision;
      const plan = planEl.value;
      mask.querySelector('[data-ok]').disabled = true;
      try {
        const r = await apiPost('/api/handoff/create', {
          model, branch, seq, plan,
          branchPath: H.branchPath,
        });
        if (request !== revision) return;
        mask.remove();
        toast('已建 ' + r.ticket, 'ok');
        H.cur = r.ticket;
        await refreshAfterChange();
      } catch (e) {
        mask.querySelector('[data-ok]').disabled = false;
        toast('建档失败：' + e.message, 'err');
      }
    };
  }

  /* ------------------------------------------------------------ */
  /* 供 app.js 挂钩                                                */
  /* ------------------------------------------------------------ */

  window.DocRounds = {
    mount, unmount,
    /* 给分支列表用的角标：返回 { branchPath: 状态 } */
    async badgeMap(asUserId) {
      try {
        const r = await apiGet('/api/handoff/list', asUserId);
        const map = {};
        for (const t of [...(r.tickets || []), ...(r.archived || [])]) {
          if (!t.branchPath) continue;
          const cur = map[t.branchPath];
          const latest = !cur || t.seq > cur.seq
            ? { seq: t.seq, status: t.status, mism: t.verifyState === 'mismatch' } : cur;
          map[t.branchPath] = { ...latest, count: (cur?.count || 0) + 1 };
        }
        return map;
      } catch { return {}; }
    },
  };
})();
