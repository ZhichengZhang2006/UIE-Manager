/* ============================================================
 *  UIE 实验管理器 — 主逻辑
 * ============================================================ */
(function () {
  'use strict';

  const API = {
    async get(p) {
      const r = await fetch(p);
      if (r.status === 401 && !p.startsWith('/api/auth/')) { onAuthLost(); throw Object.assign(new Error('请先登录'), { status: 401 }); }
      if (!r.ok) throw new Error((await r.json().catch(() => ({}))).message || r.statusText);
      return r.json();
    },
    async post(p, body) {
      const r = await fetch(p, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body || {}),
      });
      if (r.status === 401 && !p.startsWith('/api/auth/')) { onAuthLost(); const e = new Error('请先登录'); e.status = 401; throw e; }
      if (!r.ok) {
        let msg = r.statusText;
        try { const j = await r.json(); msg = j.message || j.error || msg; } catch { /* ignore */ }
        const err = new Error(msg); err.status = r.status; throw err;
      }
      return r.json();
    },
    async del(p) {
      const r = await fetch(p, { method: 'DELETE' });
      if (r.status === 401 && !p.startsWith('/api/auth/')) { onAuthLost(); const e = new Error('请先登录'); e.status = 401; throw e; }
      if (!r.ok) {
        let msg = r.statusText;
        try { const j = await r.json(); msg = j.message || j.error || msg; } catch { /* ignore */ }
        const err = new Error(msg); err.status = r.status; throw err;
      }
      return r.json();
    },
  };

  /* ------------------------------------------------------------ */
  /* 状态                                                          */
  /* ------------------------------------------------------------ */
  const S = {
    user: null,          // 当前登录用户
    viewAs: null,        // 非空时表示导师/管理员正在只读查看某位学生的数据
    tree: { projects: [] },
    sel: { project: null, version: null, branch: null },
    doc: { path: null, content: '', mtime: 0, dirty: false },
    editing: false,
    ai: {
      tab: 'organize', streaming: false, controller: null,
      output: '', reasoning: '', configured: false,
      model: 'deepseek-flash', thinking: true, effort: 'high',
      models: [], showReasoning: false,
    },
    theme: localStorage.getItem('uie-theme') || 'light',
  };

  const $ = (id) => document.getElementById(id);

  function isAdmin() { return !!(S.user && S.user.role === 'ADMIN'); }
  function isMentor() { return !!(S.user && S.user.role === 'MENTOR'); }
  function readOnly() { return !!S.viewAs; }
  /** 只读查看时，给请求附上 asUserId */
  function withView(url) {
    if (!S.viewAs) return url;
    return url + (url.includes('?') ? '&' : '?') + 'asUserId=' + S.viewAs.id;
  }

  const el = (tag, cls, html) => {
    const n = document.createElement(tag);
    if (cls) n.className = cls;
    if (html !== undefined) n.innerHTML = html;
    return n;
  };

  /* ------------------------------------------------------------ */
  /* 工具                                                          */
  /* ------------------------------------------------------------ */
  function toast(msg, kind) {
    const t = el('div', 'toast ' + (kind || ''), MD.esc(msg));
    $('toastWrap').appendChild(t);
    setTimeout(() => { t.style.opacity = '0'; t.style.transition = '.3s'; setTimeout(() => t.remove(), 320); }, 2400);
  }

  const STATUS_LABEL = {
    active: '进行中', paused: '暂停', done: '已完成', archived: '归档', failed: '失败',
    planned: '计划中', running: '运行中', parked: '搁置', blocked: '受阻',
  };
  const STATUS_CLASS = {
    active: 'ok', planned: 'info', running: 'ok', paused: 'warn', done: 'info',
    archived: 'plain', failed: 'danger', parked: 'warn', blocked: 'danger',
  };

  function statusBadge(st) {
    if (!st) return '';
    const cls = STATUS_CLASS[st] || 'plain';
    return `<span class="badge ${cls}">${MD.esc(STATUS_LABEL[st] || st)}</span>`;
  }

  /* ------------------------------------------------------------ */
  /* 回合角标：分支列表上显示这条分支有几个回合、卡在谁手里         */
  /* ------------------------------------------------------------ */
  let ROUND_BADGES = {};

  function roundBadge(branchPath) {
    const r = ROUND_BADGES[branchPath];
    if (!r) return '';
    const st = {
      TO_DESKTOP: '桌面端', DESKTOP_DONE: '待搬', TO_WEB: '网页端', ARCHIVED: '已档',
    }[r.status] || '';
    const cls = r.mism ? ' warn' : '';
    return `<span class="item-rounds${cls}" title="最新为第 ${r.seq} 回合 · ${st}">
      ${r.count} 回合${r.mism ? ' ⚠' : ''}</span>`;
  }

  let badgesRequest = 0;
  async function refreshRoundBadges() {
    const request = ++badgesRequest;
    const scope = workspace;
    if (!window.DocRounds) return;
    try {
      const map = await window.DocRounds.badgeMap(S.viewAs?.id);
      if (!map || scope !== workspace || request !== badgesRequest) return;
      ROUND_BADGES = map;
      renderBranches();
    } catch { /* 角标不是关键路径，失败就算了 */ }
  }
  window.__uiRefreshHandoffBadges = refreshRoundBadges;

  function fmtDate(d) {
    if (!d) return '';
    const s = String(d);
    if (/^\d{4}-\d{2}-\d{2}/.test(s)) return s.slice(0, 10);
    return s;
  }

  function metricList(metrics) {
    if (!metrics) return '';
    const keys = Object.keys(metrics).slice(0, 3);
    if (!keys.length) return '';
    return `<div class="metric-mini">${keys
      .map((k) => `<span>${MD.esc(k)} <b>${MD.esc(String(metrics[k]))}</b></span>`)
      .join('')}</div>`;
  }

  /* ------------------------------------------------------------ */
  /* 主题                                                          */
  /* ------------------------------------------------------------ */
  function applyTheme() {
    document.documentElement.setAttribute('data-theme', S.theme);
    localStorage.setItem('uie-theme', S.theme);
    const btn = $('btnTheme');
    if (btn) btn.title = S.theme === 'dark' ? '切换到浅色' : '切换到深色';
  }

  /* ------------------------------------------------------------ */
  /* 加载目录树                                                     */
  /* ------------------------------------------------------------ */
  let treeRequest = 0;
  let docRequest = 0;
  let workspace = 0;

  function showPane(n) {
    const available = [false, true, !!currentProject(), !!currentVersion(), !!S.doc.path];
    if (!available[n]) n = available[3] ? 3 : available[2] ? 2 : 1;
    $('cascade').dataset.pane = n;
    for (const btn of $('paneTabs').children) {
      const id = Number(btn.dataset.pane);
      btn.disabled = !available[id];
      btn.setAttribute('aria-pressed', String(n === id));
    }
    if (n !== 4) $('outlinePanel').classList.add('hidden');
  }

  function setMenu(open) {
    $('topActions').classList.toggle('open', open);
    $('menuToggle').setAttribute('aria-expanded', String(open));
  }

  async function loadTree() {
    const request = ++treeRequest;
    try {
      const tree = await API.get(withView('/api/tree'));
      if (request !== treeRequest) return;
      S.tree = tree;
    } catch (e) {
      if (e.status !== 401) toast('无法加载数据目录：' + e.message, 'err');
      return;
    }
    // 保持选中项
    if (S.sel.project) {
      const p = S.tree.projects.find((x) => x.slug === S.sel.project);
      if (!p) { S.sel = { project: null, version: null, branch: null }; }
      else if (S.sel.version && !p.versions.find((v) => v.slug === S.sel.version)) {
        S.sel.version = null; S.sel.branch = null;
      }
    }
    if (S.sel.branch && !currentBranch()) S.sel.branch = null;
    renderAll();
    return true;
  }

  /* ------------------------------------------------------------ */
  /* 渲染 L1 课题                                                   */
  /* ------------------------------------------------------------ */
  function renderProjects() {
    const box = $('listProjects');
    box.innerHTML = '';
    const ps = S.tree.projects;
    if (!ps.length) {
      box.innerHTML = `<div class="list-empty">
        <svg class="ico" viewBox="0 0 24 24"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>
        <div>还没有课题</div>${readOnly() ? "" : '<div class="muted">点击上方 ＋ 新建</div>'}</div>`;
    }
    ps.forEach((p) => {
      const item = el('div', 'item' + (S.sel.project === p.slug ? ' active' : ''));
      const nv = p.versions.length;
      const nb = p.versions.reduce((a, v) => a + v.branches.length, 0);
      item.innerHTML = `
        <div class="item-title">
          ${MD.esc(p.title)}
          ${statusBadge(p.status)}
          <svg class="ico go" viewBox="0 0 24 24"><path d="M9 6l6 6-6 6"/></svg>
        </div>
        ${p.summary ? `<div class="item-sub">${MD.esc(MD.toPlain(p.summary, 70))}</div>` : ''}
        <div class="item-tags">
          <span class="badge plain">${nv} 版本</span>
          <span class="badge plain">${nb} 分支</span>
          ${p.tags.map((t) => `<span class="badge">${MD.esc(t)}</span>`).join('')}
        </div>`;
      item.onclick = () => selectProject(p.slug);
      bindItemCtx(item, 'project', p);
      box.appendChild(item);
    });
    $('footProjects').textContent = `${ps.length} 个课题`;
  }

  /* ------------------------------------------------------------ */
  /* 渲染 L2 版本                                                   */
  /* ------------------------------------------------------------ */
  function renderVersions() {
    const col = $('col2');
    const box = $('listVersions');
    const p = currentProject();
    if (!p) { col.classList.add('collapsed'); box.innerHTML = ''; $('subVersion').innerHTML = ''; return; }
    col.classList.remove('collapsed');
    col.classList.toggle('active', !!S.sel.project);
    $('subVersion').innerHTML = `<b>${MD.esc(p.title)}</b> · ${p.versions.length} 个版本`;

    box.innerHTML = '';
    if (!p.versions.length) {
      box.innerHTML = `<div class="list-empty">还没有版本${readOnly() ? "" : '<div class="muted">点击上方 ＋ 新建</div>'}</div>`;
    }
    p.versions.forEach((v, idx) => {
      const item = el('div', 'item' + (S.sel.version === v.slug ? ' active' : ''));
      const nb = v.branches.length;
      const done = v.branches.filter((b) => b.status === 'done').length;
      item.innerHTML = `
        <span class="muted version-id">${MD.esc(v.slug)}</span>
        <div class="item-title">
          ${MD.esc(v.title)}
          ${statusBadge(v.status)}
          <svg class="ico go" viewBox="0 0 24 24"><path d="M9 6l6 6-6 6"/></svg>
        </div>
        ${v.summary ? `<div class="item-sub">${MD.esc(MD.toPlain(v.summary, 64))}</div>` : ''}
        <div class="item-tags">
          <span class="badge plain">${nb} 条分支${done ? ` · ${done} 已完成` : ''}</span>
          ${v.date ? `<span class="badge plain">${fmtDate(v.date)}</span>` : ''}
        </div>`;
      item.onclick = () => selectVersion(v.slug);
      bindItemCtx(item, 'version', v);
      box.appendChild(item);
    });
    $('footVersions').textContent = `${p.versions.length} 个版本`;
  }

  /* ------------------------------------------------------------ */
  /* 渲染 L3 分支                                                   */
  /* ------------------------------------------------------------ */
  function renderBranches() {
    const col = $('col3');
    const box = $('listBranches');
    const v = currentVersion();
    if (!v) { col.classList.add('collapsed'); box.innerHTML = ''; $('subBranch').innerHTML = ''; return; }
    col.classList.remove('collapsed');
    col.classList.toggle('active', !!S.sel.version);
    $('subBranch').innerHTML = `<b>${MD.esc(v.title)}</b> · ${v.branches.length} 条分支`;

    box.innerHTML = '';
    if (!v.branches.length) {
      box.innerHTML = `<div class="list-empty">这个版本还没有分支${readOnly() ? "" : '<div class="muted">点击上方 ＋ 新建</div>'}</div>`;
    }
    v.branches.forEach((b) => {
      const item = el('div', 'item' + (S.sel.branch === b.slug ? ' active' : ''));
      const dot = { active: 'green', running: 'green', done: 'blue', paused: 'amber', parked: 'amber', failed: 'red', blocked: 'red', planned: '' }[b.status] || '';
      item.innerHTML = `
        <div class="item-title">
          <span class="branch-dot ${dot}"></span>
          ${MD.esc(b.title)}
          <svg class="ico go" viewBox="0 0 24 24"><path d="M9 6l6 6-6 6"/></svg>
        </div>
        ${b.summary ? `<div class="item-sub">${MD.esc(MD.toPlain(b.summary, 72))}</div>` : ''}
        ${metricList(b.metrics)}
        <div class="item-tags">
          ${statusBadge(b.status)}
          ${b.dataset ? `<span class="badge plain">${MD.esc(b.dataset)}</span>` : ''}
          ${b.date ? `<span class="badge plain">${fmtDate(b.date)}</span>` : ''}
          ${roundBadge(b.path)}
        </div>`;
      item.onclick = () => selectBranch(b);
      bindItemCtx(item, 'branch', b);
      box.appendChild(item);
    });
    $('footBranches').textContent = `${v.branches.length} 条分支`;
  }

  function renderAll() {
    renderProjects();
    renderVersions();
    renderBranches();
    showPane(Number($('cascade').dataset.pane));
    if (S.doc.path && !S.editing) renderDocMetaOnly();
    if (!S.doc.path) updateEmptyState();
  }

  function currentProject() {
    return S.tree.projects.find((p) => p.slug === S.sel.project) || null;
  }
  function currentVersion() {
    const p = currentProject();
    if (!p) return null;
    return p.versions.find((v) => v.slug === S.sel.version) || null;
  }
  function currentBranch() {
    const v = currentVersion();
    if (!v) return null;
    return v.branches.find((b) => b.slug === S.sel.branch) || null;
  }

  /* 按当前所处层级，给空状态页设置合适的引导文案与按钮 */
  function updateEmptyState() {
    const p = currentProject();
    const v = currentVersion();
    const t = $('emptyTitle');
    const d = $('emptyDesc');
    const a = $('emptyActions');
    const h = $('emptyHint');
    if (!t) return;
    if (!p) {
      const hasProjects = S.tree && S.tree.projects && S.tree.projects.length > 0;
      if (readOnly()) {
        t.textContent = hasProjects ? '选择一个课题' : `${S.viewAs.displayName} 还没有课题`;
        d.textContent = hasProjects
          ? `当前共有 ${S.tree.projects.length} 个课题。点击课题即可只读查看该用户的实验进展。`
          : '该用户尚未创建任何课题。';
        a.innerHTML = '';
        h.textContent = '只读查看模式（不会修改对方的数据）';
      } else if (hasProjects) {
        // 已有课题但未选中：引导选择，而不是宣称“还没有课题”
        t.textContent = '选择一个课题';
        d.textContent = `当前共有 ${S.tree.projects.length} 个课题。点击任一课题展开它的版本，再点版本展开分支，最后点击分支查看文档。`;
        a.innerHTML = '';
        h.textContent = '内容以 Markdown 存于数据库，可直接在页面内编辑并保存。';
      } else {
        t.textContent = '还没有课题';
        d.textContent = '新建一个课题开始记录你的实验。课题下可以有多个版本，每个版本下可以有多个并行分支。';
        a.innerHTML = '<button class="btn primary" id="btnEmptyNewProject">＋ 新建课题</button>';
        h.textContent = '内容以 Markdown 存于数据库，可直接在页面内编辑并保存。';
      }
    } else {
      const count = v ? v.branches.length : p.versions.length;
      const label = v ? '分支' : '版本';
      t.textContent = count ? '请选择' + label : '还没有' + label;
      d.textContent = (v || p).title;
      a.innerHTML = count || readOnly() ? '' : (v
        ? '<button class="btn primary" id="btnEmptyNewBranch">＋ 新建分支</button>'
        : '<button class="btn primary" id="btnEmptyNewVersion">＋ 新建版本</button>');
      h.textContent = '';
    }

    const nb = $('btnEmptyNewProject');
    if (nb) nb.onclick = newProject;
    const nv = $('btnEmptyNewVersion');
    if (nv) nv.onclick = () => newVersion();
    const nbr = $('btnEmptyNewBranch');
    if (nbr) nbr.onclick = () => newBranch();
  }

  /* ------------------------------------------------------------ */
  /* 选择逻辑                                                       */
  /* ------------------------------------------------------------ */
  function canLeave() {
    if (S.doc.saving) { toast('正在保存，请稍候'); return false; }
    return !S.doc.dirty || confirm('当前文档有未保存的修改，确定离开吗？');
  }

  function navigateTo(p, v, b, direct = false) {
    if (!p || !canLeave()) return;
    S.sel = { project: p.slug, version: v?.slug || null, branch: b?.slug || null };
    closeDoc();
    renderAll();
    // 窄屏依次进入下一级列表；搜索、直接链接和末级记录打开正文。
    const hasNext = !b && (v ? v.branches.length : p.versions.length);
    const pane = v ? 3 : 2;
    showPane(pane);
    const path = b?.path || (v ? v.path : p.path);
    $('aiDrawer').classList.add('hidden');
    return openDoc(path, !b, !!b || direct || !hasNext);
  }

  function selectProject(slug) {
    return navigateTo(S.tree.projects.find(p => p.slug === slug));
  }

  function selectVersion(slug) {
    return navigateTo(currentProject(), currentProject()?.versions.find(v => v.slug === slug));
  }

  function selectBranch(b) {
    return navigateTo(currentProject(), currentVersion(), b);
  }

  function closeDoc() {
    docRequest++;
    S.ai.selection = '';
    S.editing = false;
    S.doc = { path: null, content: '', mtime: 0, dirty: false };
    $('docView').classList.add('hidden');
    $('editorView').classList.add('hidden');
    $('emptyState').classList.remove('hidden');
    $('outlinePanel').classList.add('hidden');
    window.DocRounds?.unmount();
    updateEmptyState();
  }

  function docDir(p) {
    const parts = String(p || '').split('/');
    parts.pop();
    return parts.join('/');
  }

  function normalizePath(base, rel) {
    const stack = base ? base.split('/') : [];
    rel.split('/').forEach((seg) => {
      if (seg === '' || seg === '.') return;
      if (seg === '..') stack.pop();
      else stack.push(seg);
    });
    return stack.join('/');
  }

  /** 把文档里的相对图片路径改写为 /files/... 绝对路径 */
  function resolveAssets(container, docPath) {
    if (!container) return;
    const dir = docDir(docPath);
    const owner = S.viewAs || S.user;
    const assetUrl = rel => '/files/u' + owner.id + '/' + normalizePath(dir, rel);
    container.querySelectorAll('img.md-img').forEach((img) => {
      const src = img.getAttribute('src') || '';
      if (/^(https?:|data:|\/files\/|\/\/)/i.test(src)) return;
      img.setAttribute('src', assetUrl(src));
    });
    // 相对链接也改写，点击后在新标签打开文件
    container.querySelectorAll('a[href]').forEach((a) => {
      const href = a.getAttribute('href') || '';
      if (/^(https?:|mailto:|#|data:|\/)/i.test(href)) return;
      if (/\.md$/i.test(href)) {
        const path = /^(data\/)?projects\//.test(href) ? href.replace(/^data\//, '') : normalizePath(dir, href);
        a.onclick = (e) => {
          e.preventDefault();
          if (!$('modalMask').classList.contains('hidden')) closeModal();
          openByPath(path);
        };
        return;
      }
      a.setAttribute('href', assetUrl(href));
    });
  }

  function assetDirFor(docPath) {
    return docDir(docPath) + '/assets';
  }

  /* ------------------------------------------------------------ */
  /* 课题总览（自动生成，不写进 md 文件）                            */
  /* ------------------------------------------------------------ */
  function buildOverview(p) {
    if (!p) return '';
    const totalBranches = p.versions.reduce((a, v) => a + v.branches.length, 0);
    const doneCount = p.versions.reduce((a, v) => a + v.branches.filter((b) => b.status === 'done').length, 0);
    const runningCount = p.versions.reduce((a, v) => a + v.branches.filter((b) => b.status === 'running' || b.status === 'active').length, 0);

    // 收集所有出现过的指标名，做成列
    const metricKeys = [];
    p.versions.forEach((v) => v.branches.forEach((b) => {
      Object.keys(b.metrics || {}).forEach((k) => { if (!metricKeys.includes(k)) metricKeys.push(k); });
    }));

    let html = `<div class="overview">
      <div class="ov-stats">
        <div class="ov-stat"><b>${p.versions.length}</b><span>版本</span></div>
        <div class="ov-stat"><b>${totalBranches}</b><span>分支</span></div>
        <div class="ov-stat ok"><b>${doneCount}</b><span>已完成</span></div>
        <div class="ov-stat run"><b>${runningCount}</b><span>进行中</span></div>
      </div>`;

    // 版本 → 分支 的紧凑矩阵
    html += `<h2 class="ov-h2">版本与分支一览</h2>
      <div class="table-wrap"><table class="md-table ov-table">
      <thead><tr>
        <th style="width:150px">版本</th>
        <th style="width:230px">分支</th>
        <th style="width:70px">状态</th>
        ${metricKeys.slice(0, 4).map((k) => `<th style="text-align:right">${MD.esc(k)}</th>`).join('')}
      </tr></thead><tbody>`;

    p.versions.forEach((v, vi) => {
      const n = v.branches.length || 1;
      if (!v.branches.length) {
        html += `<tr>
          <td rowspan="1"><a class="ov-vlink" data-v="${MD.esc(v.slug)}"><b>${MD.esc(v.title)}</b></a></td>
          <td class="muted">（暂无分支）</td><td>${statusBadge(v.status)}</td>
          ${metricKeys.slice(0, 4).map(() => '<td></td>').join('')}
        </tr>`;
        return;
      }
      v.branches.forEach((b, bi) => {
        html += '<tr>';
        if (bi === 0) {
          html += `<td rowspan="${n}" class="ov-vcell">
            <a class="ov-vlink" data-v="${MD.esc(v.slug)}"><b>${MD.esc(v.title)}</b></a>
            <div class="ov-vsub">${v.branches.length} 条分支${v.date ? ' · ' + fmtDate(v.date) : ''}</div>
          </td>`;
        }
        html += `<td><a class="ov-blink" data-v="${MD.esc(v.slug)}" data-b="${MD.esc(b.slug)}">${MD.esc(b.title)}</a></td>
          <td>${statusBadge(b.status)}</td>`;
        metricKeys.slice(0, 4).forEach((k) => {
          const val = (b.metrics || {})[k];
          html += `<td style="text-align:right" class="${val ? '' : 'muted'}">${val ? MD.esc(String(val)) : '—'}</td>`;
        });
        html += '</tr>';
      });
    });
    html += '</tbody></table></div></div>';

    return html;
  }

  function bindOverview(p) {
    $('docBody').querySelectorAll('.ov-vlink').forEach((a) => {
      a.onclick = () => selectVersion(a.dataset.v);
    });
    $('docBody').querySelectorAll('.ov-blink').forEach((a) => {
      a.onclick = () => {
        const v = p.versions.find(x => x.slug === a.dataset.v);
        const b = v?.branches.find(x => x.slug === a.dataset.b);
        if (b) navigateTo(p, v, b);
      };
    });
  }

  /* ------------------------------------------------------------ */
  /* 文档显示                                                       */
  /* ------------------------------------------------------------ */
  async function openDoc(path, isMeta, direct = false) {
    const request = ++docRequest;
    if (!S.doc.path) {
      $('emptyTitle').textContent = '正在加载文档…';
      for (const id of ['emptyDesc','emptyActions','emptyHint']) $(id).replaceChildren();
    }
    try {
      const r = await API.get(withView('/api/doc?path=' + encodeURIComponent(path)));
      if (request !== docRequest || S.editing) return;
      S.doc = { path: r.path, content: r.content, mtime: r.mtime, dirty: false, isMeta: !!isMeta };
      $('emptyState').classList.add('hidden');
      $('editorView').classList.add('hidden');
      $('docView').classList.remove('hidden');
      renderDocView();
      $('docScroll').scrollTop = 0;
      const compact = matchMedia('(max-width: 800px)').matches;
      showPane(direct && compact ? 4 : Number($('cascade').dataset.pane));
      mountDocRounds(path, isMeta);
    } catch (e) {
      if (request !== docRequest) return;
      if (!S.doc.path) {
        $('emptyTitle').textContent = '无法打开文档';
        $('emptyDesc').textContent = e.message;
        $('emptyActions').innerHTML = '<button class="btn" id="retryDoc">重新加载</button>';
        $('retryDoc').onclick = () => openDoc(path, isMeta, direct);
      }
      toast('打开失败：' + e.message, 'err');
    }
  }

  /* 分支文档下方挂它自己的回合链；课题/版本说明页不挂 */
  function mountDocRounds(path, isMeta) {
    $('btnRounds').classList.toggle('hidden', !!isMeta);
    const box = $('docRounds');
    if (!box) return;
    const b = currentBranch();
    if (isMeta || !b) {
      box.innerHTML = '';
      box.classList.add('hidden');
      return;
    }
    box.classList.remove('hidden');
    if (window.DocRounds) {
      window.DocRounds.mount({
        model: S.sel.project || '',
        branch: b.slug,
        branchPath: path,
        asUserId: S.viewAs?.id,
      });
    }
  }

  function stripFrontMatter(text) {
    const src = String(text).replace(/^\uFEFF/, '').replace(/\r\n/g, '\n');
    if (!src.startsWith('---\n')) return src;
    const end = src.indexOf('\n---', 4);
    if (end === -1) return src;
    let body = src.slice(end + 4);
    if (body.startsWith('\n')) body = body.slice(1);
    return body;
  }

  function renderDocView() {
    const b = currentBranch();
    const v = currentVersion();
    const p = currentProject();

    // 面包屑
    const crumbs = [];
    if (p) crumbs.push(`<a data-nav="p">${MD.esc(p.title)}</a>`);
    if (v) crumbs.push(`<a data-nav="v">${MD.esc(v.title)}</a>`);
    if (b) crumbs.push(`<span class="cur">${MD.esc(b.title)}</span>`);
    else if (S.doc.isMeta) {
      crumbs.push(`<span class="cur">${v ? '版本说明' : '课题说明'}</span>`);
    }
    $('breadcrumb').innerHTML = crumbs.join('<span class="sep">/</span>');

    $('breadcrumb').querySelectorAll('[data-nav]').forEach((a) => {
      a.onclick = () => {
        if (a.dataset.nav === 'p') selectProject(S.sel.project);
        else selectVersion(S.sel.version);
      };
    });

    renderDocMetaOnly();
    const isProjectDoc = S.doc.path && /\/project\.md$/.test(S.doc.path);
    let bodyHtml = MD.render(stripFrontMatter(S.doc.content));
    if (isProjectDoc) bodyHtml = buildOverview(p) + bodyHtml;
    $('docBody').innerHTML = bodyHtml;
    resolveAssets($('docBody'), S.doc.path);
    enhanceDocBody();
    buildOutline();
    if (isProjectDoc) bindOverview(p);
    $('docView').querySelectorAll('a:not([href])').forEach(a => {
      a.tabIndex = 0;
      a.setAttribute('role', 'link');
      a.onkeydown = e => { if (e.key === 'Enter') a.click(); };
      a.title = a.textContent;
    });
  }

  function renderDocMetaOnly() {
    const b = currentBranch();
    $('btnDelete').classList.toggle('hidden', !b);
    $('docMeta').replaceChildren();
    if (!b) return;
    const parts = [];
    if (b.status) parts.push(statusBadge(b.status));
    if (b.from) parts.push(`<span class="badge plain">来自 ${MD.esc(b.from)}</span>`);
    (b.tags || []).forEach((t) => parts.push(`<span class="badge">${MD.esc(t)}</span>`));
    $('docMeta').innerHTML = parts.join('');
  }

  function enhanceDocBody() {
    // 点击图片放大
    $('docBody').querySelectorAll('img.md-img').forEach((img) => {
      img.onclick = () => {
        const box = el('div', 'lightbox');
        box.append(el('span', 'close-tip', 'ESC / 点击关闭'), img.cloneNode());
        box.onclick = () => box.remove();
        document.body.appendChild(box);
      };
    });
  }

  function buildOutline() {
    const box = $('outlineList');
    box.replaceChildren();
    function add(title, target, level) {
      const button = el('button', 'outline-item lv' + Math.min(level, 4));
      button.textContent = title;
      button.onclick = () => {
        $('outlinePanel').classList.add('hidden');
        target.scrollIntoView({ block: 'start' });
      };
      box.appendChild(button);
    }
    const overview = $('docBody').querySelector('.overview');
    if (overview) add('版本与分支一览', overview, 1);
    $('docBody').querySelectorAll('h1,h2,h3,h4,h5,h6').forEach(h => {
      if (!h.closest('.overview')) add(h.textContent, h, Number(h.tagName[1]));
    });
    if (currentBranch()) add('回合', $('docRounds'), 1);
    if (!box.children.length) box.innerHTML = '<div class="muted" style="padding:8px">无标题</div>';
  }

  /* ------------------------------------------------------------ */
  /* 图片上传（粘贴 / 拖拽 / 选择）                                  */
  /* ------------------------------------------------------------ */
  function insertAtCursor(textarea, text) {
    const start = textarea.selectionStart;
    const end = textarea.selectionEnd;
    textarea.value = textarea.value.slice(0, start) + text + textarea.value.slice(end);
    textarea.selectionStart = textarea.selectionEnd = start + text.length;
    textarea.focus();
    textarea.dispatchEvent(new Event('input'));
  }

  async function uploadImage(file) {
    if (readOnly()) throw new Error('只读查看模式，不能上传图片');
    const path = S.doc.path;
    const dir = assetDirFor(path);
    const data = await new Promise((resolve, reject) => {
      const fr = new FileReader();
      fr.onload = () => resolve(fr.result);
      fr.onerror = reject;
      fr.readAsDataURL(file);
    });
    const r = await API.post('/api/asset', { dir, name: file.name, data });
    // 文档里用相对路径引用
    const relFromDoc = normalizePath('', r.path.slice(docDir(path).length + 1));
    return relFromDoc;
  }

  async function handleFiles(files) {
    const imgs = [...files].filter((f) => /^image\//.test(f.type));
    if (!imgs.length) return toast('只支持图片文件', 'err');
    let inserted = 0;
    const doc = S.doc;
    for (const f of imgs) {
      try {
        const rel = await uploadImage(f);
        if (!S.editing || S.doc !== doc) return;
        inserted++;
        insertAtCursor($('editor'), `\n![${f.name.replace(/\.[^.]+$/, '')}](${rel})\n`);
      } catch (e) {
        toast('上传失败：' + e.message, 'err');
      }
    }
    if (inserted) toast(`已插入 ${inserted} 张图片`, 'ok');
  }

  /* ------------------------------------------------------------ */
  /* 编辑                                                          */
  /* ------------------------------------------------------------ */
  function startEdit() {
    if (readOnly()) return toast('只读查看模式，不能编辑', 'err');
    $('outlinePanel').classList.add('hidden');
    $('editorView').classList.remove('previewing');
    $('btnPreview').textContent = '预览';
    if (!S.doc.path) return;
    S.editing = true;
    $('docView').classList.add('hidden');
    $('editorView').classList.remove('hidden');
    $('editorTitle').textContent = $('editorTitle').title = S.doc.path;
    $('btnCancelEdit').textContent = '返回';
    $('editor').value = S.doc.content;
    $('editorPreview').innerHTML = MD.render(stripFrontMatter(S.doc.content));
    $('saveState').textContent = '';
    resolveAssets($('editorPreview'), S.doc.path);
    $('editor').setSelectionRange(0, 0);
    $('editor').scrollTop = $('editorPreview').scrollTop = 0;
    $('editor').focus();
  }

  function cancelEdit() {
    if (S.doc.saving || (S.doc.dirty && !confirm('放弃未保存的修改？'))) return;
    if (matchMedia('(max-width: 800px)').matches) showPane(4);
    S.editing = false;
    S.doc.dirty = false;
    $('editorView').classList.add('hidden');
    $('docView').classList.remove('hidden');
    renderDocView();
  }

  async function saveDoc() {
    if (readOnly()) return;
    const doc = S.doc;
    if (!S.editing || doc.saving) return;
    const content = $('editor').value;
    doc.saving = $('btnSave').disabled = $('btnCancelEdit').disabled = true;
    $('saveState').textContent = '保存中…';
    try {
      const r = await API.post('/api/doc', { path: doc.path, content });
      if (S.doc !== doc) return;
      doc.content = content;
      doc.mtime = r.mtime;
      await loadTree();
      if (S.doc !== doc) return;
      doc.dirty = $('editor').value !== content;
      $('saveState').textContent = doc.dirty ? '未保存' : '已保存';
      $('btnCancelEdit').textContent = doc.dirty ? '取消' : '返回';
      toast(doc.dirty ? '上一版已保存，仍有新修改' : '已保存', 'ok');
    } catch (e) {
      if (S.doc === doc) $('saveState').textContent = '保存失败';
      toast('保存失败：' + e.message, 'err');
    } finally {
      doc.saving = $('btnSave').disabled = $('btnCancelEdit').disabled = false;
    }
  }

  /* ------------------------------------------------------------ */
  /* 新建                                                          */
  /* ------------------------------------------------------------ */
  let previousFocus;
  function modal(title, bodyHtml, footHtml, wide) {
    if ($('modalMask').classList.contains('hidden')) previousFocus = document.activeElement;
    $('modalTitle').textContent = title;
    $('modalBody').innerHTML = bodyHtml;
    $('modalFoot').innerHTML = footHtml || '';
    $('modal').classList.toggle('wide', !!wide);
    $('modalMask').classList.remove('hidden');
    $('modalBody').scrollTop = 0;
    if ($('fTitle')) $('fTitle').maxLength = 200;
    if ($('fSummary')) $('fSummary').maxLength = 1000;
    if ($('fFrom')) $('fFrom').maxLength = 120;
    $('modalBody').querySelectorAll('.field > label').forEach(label => {
      const field = label.nextElementSibling;
      if (field?.id) label.htmlFor = field.id;
    });
    const target = $('modalBody').querySelector('input:not([type=hidden]), textarea') || $('modal');
    target.focus({ preventScroll: true });
    return $('modalBody');
  }
  function closeModal() {
    $('modalMask').classList.add('hidden');
    if (previousFocus?.isConnected) previousFocus.focus({ preventScroll: true });
    previousFocus = null;
  }

  const PROJECT_TPL = `---
title: 新课题
order: 10
status: active
summary: 一句话说明这个课题要解决的问题
tags: [水下图像增强]
---

# 新课题

## 研究背景与问题

（为什么做这个课题，现有方法的不足）

## 整体技术路线

（几条主线，彼此的关系）

## 数据集与评测协议

| 数据集 | 规模 | 用途 |
|---|---:|---|
| UIEB | 890 对 | 主要基准 |

## 通用评测指标

- 有参考：PSNR ↑ / SSIM ↑ / LPIPS ↓ / ΔE00 ↓
- 无参考：UIQM ↑ / UCIQE ↑ / NIQE ↓
`;

  const VERSION_TPL = (title) => `---
title: ${title}
order: 10
status: planned
summary: 这个版本相对上一版改了什么
date: ${new Date().toISOString().slice(0, 10)}
---

# ${title}

## 版本目标

## 相对上一版的改动

| 模块 | 上一版 | 本版 | 目的 |
|---|---|---|---|
|  |  |  |  |

## 并行分支说明

本版本下有多条分支，分别探索不同方向：
`;

  const BRANCH_TPL = (title) => `---
title: ${title}
order: 10
status: active
summary: 这条分支解决什么问题
date: ${new Date().toISOString().slice(0, 10)}
from: 上一版本
dataset: LSUI
metrics:
  PSNR: "-"
  SSIM: "-"
tags: []
---

# ${title}

## 1. 创新点

（这条分支与其它分支/基线的核心区别，尽量写清"为什么这样做"）

## 2. 模型实现

### 2.1 整体结构

### 2.2 关键模块

\`\`\`python
# 核心代码片段
\`\`\`

### 2.3 训练配置

| 项目 | 设置 |
|---|---|
| 数据集 |  |
| 输入尺寸 |  |
| 批大小 |  |
| 优化器 |  |
| 学习率 |  |
| 轮数 |  |
| 种子 |  |

## 3. 实验结果

| 指标 | 基线 | 本分支 | 变化 |
|---|---:|---:|---:|
| PSNR ↑ |  |  |  |
| SSIM ↑ |  |  |  |
| ΔE00 ↓ |  |  |  |

## 4. 结论与后续

（是否保留，下一步做什么）
`;

  function slugifyName(s) {
    const m = String(s).trim().replace(/[^\w\u4e00-\u9fa5\s-]/g, '').replace(/\s+/g, '-').toLowerCase();
    return m || 'item-' + Date.now();
  }

  function bindCreate(endpoint, build, onCreated, label) {
    const button = $('fOk');
    button.onclick = async () => {
      const title = $('fTitle').value.trim();
      if (!title) return toast('请填写名称', 'err');
      const slug = $('fSlug').value.trim() || slugifyName(title);
      const summary = $('fSummary').value.trim().replace(/[\r\n]+/g, ' ');
      if (slug.length > 60 || /[\\/:*?"<>|]/.test(slug)) return toast('请使用不含路径符号的标识，最多 60 个字符', 'err');
      button.disabled = true;
      try {
        const created = await API.post(endpoint, { slug, title, summary, ...build(title, summary) });
        const loaded = await loadTree();
        if (!button.isConnected || $('modalMask').classList.contains('hidden')) return;
        closeModal();
        if (loaded) await onCreated(created.slug);
        toast(label + '已创建', 'ok');
      } catch (e) {
        toast('创建失败：' + e.message, 'err');
      } finally {
        button.disabled = false;
      }
    };
  }

  function newProject() {
    if (readOnly()) return toast('只读查看模式，不能新建课题', 'err');
    modal('新建课题', `
      <div class="field"><label>课题名称</label><input type="text" id="fTitle" placeholder="例如：水下图像增强"></div>
      <div class="field"><label>标识（用于文件夹名）</label><input type="text" id="fSlug" placeholder="留空按名称生成"></div>
      <div class="field"><label>一句话说明</label><textarea id="fSummary" placeholder="这个课题要解决什么问题"></textarea></div>
    `, `<button class="btn" data-close>取消</button><button class="btn primary" id="fOk">创建</button>`);

    bindCreate('/api/projects', (title, summary) => ({
      content: PROJECT_TPL
        .replace('title: 新课题', () => 'title: ' + title)
        .replace('summary: 一句话说明这个课题要解决的问题', () => 'summary: ' + summary)
        .replace('# 新课题', () => '# ' + title)
    }), selectProject, '课题');
  }

  function newVersion(p = currentProject()) {
    if (readOnly()) return toast('只读查看模式，不能新建版本', 'err');
    if (!p) return toast('请先选择一个课题', 'err');
    modal('新建版本', `
      <div class="field"><label>版本名称</label><input type="text" id="fTitle" placeholder="例如：2.2 ASPR + COC + PICD"></div>
      <div class="field"><label>版本标识（文件夹名）</label><input type="text" id="fSlug" placeholder="例如：v2.2"></div>
      <div class="field"><label>版本目标</label><textarea id="fSummary" placeholder="相对上一版改了什么"></textarea></div>
    `, `<button class="btn" data-close>取消</button><button class="btn primary" id="fOk">创建</button>`);

    bindCreate('/api/projects/' + encodeURIComponent(p.slug) + '/versions', (title, summary) => ({
      content: VERSION_TPL(title).replace('summary: 这个版本相对上一版改了什么', () => 'summary: ' + summary)
    }), slug => openByPath(`projects/${p.slug}/${slug}/version.md`), '版本');
  }

  function newBranch(p = currentProject(), v = currentVersion()) {
    if (readOnly()) return toast('只读查看模式，不能新建分支', 'err');
    if (!v) return toast('请先选择一个版本', 'err');
    modal('新建分支', `
      <div class="field"><label>分支名称</label><input type="text" id="fTitle" placeholder="例如：AB · ASPR + COC"></div>
      <div class="field"><label>分支标识（文件名）</label><input type="text" id="fSlug" placeholder="例如：AB-aspr-coc"></div>
      <div class="field"><label>这条分支要解决什么</label><textarea id="fSummary"></textarea></div>
      <div class="field"><label>继承自</label><input type="text" id="fFrom" placeholder="例如：M0 基线 / v2.1"></div>
    `, `<button class="btn" data-close>取消</button><button class="btn primary" id="fOk">创建</button>`);

    const endpoint = `/api/projects/${encodeURIComponent(p.slug)}/versions/${encodeURIComponent(v.slug)}/branches`;
    bindCreate(endpoint, (title, summary) => {
      const from = $('fFrom').value.trim();
      const content = BRANCH_TPL(title)
        .replace('summary: 这条分支解决什么问题', () => 'summary: ' + summary)
        .replace('from: 上一版本', () => 'from: ' + from);
      return { content, from };
    }, slug => openByPath(`projects/${p.slug}/${v.slug}/branches/${slug}.md`), '分支');
  }

  /* ------------------------------------------------------------ */
  /* 设置 / DeepSeek 接入                                           */
  /* ------------------------------------------------------------ */
  async function openSettings() {
    let cfg = {
      baseURL: 'https://api.deepseek.com', model: 'deepseek-flash',
      hasKey: false, keyHint: '', thinking: true, reasoningEffort: 'high',
      temperature: 0.3, maxTokens: 8192,
    };
    try { cfg = { ...cfg, ...(await API.get('/api/ai/config')) }; } catch { /* ignore */ }

    // 官方模型列表（拉不到就用内置项）
    let models = [];
    try {
      const r = await API.get('/api/ai/models');
      if (r.ok) models = r.models;
    } catch { /* ignore */ }

    const fallback = [
      { id: 'deepseek-flash', name: 'DeepSeek-V4.1-Flash' },
      { id: 'deepseek-v4-pro', name: 'DeepSeek-V4-Pro' },
    ];
    const list = models.length ? models : fallback;
    if (!list.some((m) => m.id === cfg.model)) {
      list.unshift({ id: cfg.model, name: cfg.model });
    }

    const modelOptions = list.map((m) => {
      const meta = [];
      if (m.contextWindow) meta.push('上下文 ' + Math.round(m.contextWindow / 1024) + 'K');
      if (m.maxOutputTokens) meta.push('输出 ' + Math.round(m.maxOutputTokens / 1024) + 'K');
      if (m.inputModalities?.includes('image')) meta.push('支持图像');
      const label = (m.name || m.id) + (meta.length ? `（${meta.join(' · ')}）` : '');
      return `<option value="${MD.esc(m.id)}"${m.id === cfg.model ? ' selected' : ''}>${MD.esc(label)}</option>`;
    }).join('');

    const effortLevels = ['low', 'high', 'max'];
    const effortOptions = effortLevels
      .map((e) => `<option value="${e}"${e === cfg.reasoningEffort ? ' selected' : ''}>${e}</option>`)
      .join('');

    const modelInfo = models.length
      ? `<div class="desc">以上信息来自官方 <code>GET /models</code> 接口。</div>`
      : `<div class="desc">未能拉取官方模型列表（可能未配置 Key），显示的是内置项。</div>`;

    modal('设置 · DeepSeek 接入', `
      <div class="field">
        <label>API 地址（Base URL）</label>
        <input type="text" id="sBase" value="${MD.esc(cfg.baseURL)}" placeholder="https://api.deepseek.com">
        <div class="desc">官方地址为 <code>https://api.deepseek.com</code>，端点会自动补成 <code>/chat/completions</code>。兼容 OpenAI 协议的其它服务也可填，例如本地 Ollama 的 <code>http://127.0.0.1:11434/v1</code>。</div>
      </div>
      <div class="field">
        <label>API Key ${cfg.hasKey ? `<span class="badge ok">已配置 ${MD.esc(cfg.keyHint)}</span>` : '<span class="badge warn">未配置</span>'}</label>
        <input type="password" id="sKey" placeholder="${cfg.hasKey ? '留空则保持不变' : 'sk-...'}">
        <div class="desc">密钥保存在本机 <code>data/ai-config.json</code>，也可通过 <code>DEEPSEEK_API_KEY</code> 设置。调用模型时，请求内容会发送至配置的服务。</div>
      </div>
      <div class="field">
        <label>模型</label>
        <select id="sModel">${modelOptions}</select>
        ${modelInfo}
      </div>
      <div class="field-row">
        <div class="field">
          <label>思考模式</label>
          <select id="sThinking">
            <option value="1"${cfg.thinking ? ' selected' : ''}>开启（默认）</option>
            <option value="0"${!cfg.thinking ? ' selected' : ''}>关闭</option>
          </select>
          <div class="desc">开启后模型先输出思维链再作答，准确率更高但更慢、更贵。</div>
        </div>
        <div class="field">
          <label>思考强度</label>
          <select id="sEffort">${effortOptions}</select>
          <div class="desc">仅思考模式生效。</div>
        </div>
      </div>
      <div class="field">
        <label>最大输出 tokens</label>
        <input type="number" id="sMax" value="${cfg.maxTokens}" min="256" max="384000" step="256">
        <div class="desc">官方上限 384K。设太大只影响上限，不会真的都输出。</div>
      </div>
      <div id="sTestBox"></div>
    `, `
      <button class="btn" data-close>关闭</button>
      <button class="btn" id="sTestBtn">测试连接</button>
      <button class="btn primary" id="sSaveBtn">保存</button>
    `);

    $('sSaveBtn').onclick = async () => {
      const body = {
        baseURL: $('sBase').value.trim() || 'https://api.deepseek.com',
        model: $('sModel').value,
        thinking: $('sThinking').value === '1',
        reasoningEffort: $('sEffort').value,
        maxTokens: Number($('sMax').value) || 8192,
      };
      const k = $('sKey').value.trim();
      if (k) body.apiKey = k;
      try {
        await API.post('/api/ai/config', body);
        closeModal();
        toast('设置已保存', 'ok');
        await refreshAIStatus();
      } catch (e) { toast('保存失败：' + e.message, 'err'); }
    };

    $('sTestBtn').onclick = async () => {
      const box = $('sTestBox');
      box.innerHTML = '<div class="test-result">测试中…</div>';
      try {
        const r = await API.post('/api/ai/test', {
          apiKey: $('sKey').value.trim() || undefined,
          baseURL: $('sBase').value.trim(),
          model: $('sModel').value,
        });
        box.innerHTML = r.ok
          ? `<div class="test-result ok">连接成功 · 模型 ${MD.esc(r.model)} · 延迟 ${r.latency} ms</div>`
          : `<div class="test-result err">连接失败：${MD.esc(r.message || '未知错误')}</div>`;
      } catch (e) {
        box.innerHTML = `<div class="test-result err">连接失败：${MD.esc(e.message)}</div>`;
      }
    };
  }

  /** 右上角的模型 + 思考档位小标签 */
  function updateModelChip() {
    const chip = $('aiModelChip');
    if (!chip) return;
    const effortTag = S.ai.thinking ? ` · ${S.ai.effort}` : ' · 非思考';
    chip.textContent = S.ai.configured ? S.ai.model + effortTag : '未配置';
  }

  async function refreshAIStatus() {
    try {
      const cfg = await API.get('/api/ai/config');
      S.ai.configured = cfg.hasKey;
      S.ai.model = cfg.model;
      S.ai.thinking = cfg.thinking !== false;
      S.ai.effort = cfg.reasoningEffort || 'high';

      const effortTag = S.ai.thinking ? ` · 思考 ${S.ai.effort}` : ' · 非思考';
      $('aiModelChip').textContent = cfg.hasKey ? cfg.model + effortTag : '未配置';
      $('aiStatus').textContent = cfg.hasKey ? '已连接 · ' + cfg.baseURL : '未配置 API Key';
      $('aiStatus').style.color = cfg.hasKey ? 'var(--ok)' : '';
      $('aiDot').className = 'dot-idle' + (cfg.hasKey ? ' on' : '');

      // 模型下拉：优先用官方列表，失败则用内置项
      await fillModelSelect(cfg.model);

      const chk = $('chkThinking');
      if (chk) chk.checked = S.ai.thinking;
      const eff = $('selEffort');
      if (eff) {
        eff.value = S.ai.effort;
        eff.disabled = !S.ai.thinking;      // 非思考模式下 effort 无意义
      }
      const rng = $('rngTemp');
      if (rng) {
        rng.value = cfg.temperature;
        rng.disabled = S.ai.thinking;        // 思考模式忽略 temperature
      }
      const tv = $('tempVal');
      if (tv) {
        tv.textContent = S.ai.thinking ? '—' : cfg.temperature;
        tv.title = S.ai.thinking ? '思考模式下该参数不生效' : '';
      }
    } catch { /* ignore */ }
  }

  /** 用官方 /models 填充模型下拉框。 */
  async function fillModelSelect(selected) {
    const sel = $('selModel');
    if (!sel) return;
    const builtin = [
      { id: 'deepseek-flash', name: 'deepseek-flash' },
      { id: 'deepseek-v4-pro', name: 'deepseek-v4-pro' },
    ];
    let list = builtin;
    try {
      const r = await API.get('/api/ai/models');
      if (r.ok && r.models?.length) {
        list = r.models;
        S.ai.models = r.models;
      }
    } catch { /* ignore */ }
    if (selected && !list.some((m) => m.id === selected)) {
      list = [{ id: selected, name: selected }].concat(list);
    }
    sel.innerHTML = list.map((m) => {
      const bits = [];
      if (m.contextWindow) bits.push(Math.round(m.contextWindow / 1024) + 'K 上下文');
      if (m.inputModalities?.includes('image')) bits.push('图像');
      const suffix = bits.length ? ` — ${bits.join(' · ')}` : '';
      return `<option value="${MD.esc(m.id)}">${MD.esc(m.name || m.id)}${MD.esc(suffix)}</option>`;
    }).join('');
    if (selected) sel.value = selected;
  }

  /* ------------------------------------------------------------ */
  /* AI 面板                                                       */
  /* ------------------------------------------------------------ */
  const AI_TABS = {
    organize: {
      hint: '把当前文档重新组织成"创新点 / 实现方式 / 实验结果"三段式，消除重复段落，保留所有数字与结论。',
      build(ctx) {
        return [{
          role: 'system',
          content: [
            '你是水下图像增强方向的科研助理，帮助研究者整理实验记录。',
            '要求：',
            '1. 输出严格保留原文中的所有数值、数据集名、轮次和结论，不得编造、不得四舍五入到原文未给出的精度。',
            '2. 若同一内容在多处重复出现（例如多个分支共享的基线结果），合并为一处，并明确标注它被哪些分支共用。',
            '3. 用 Markdown 输出，结构为：## 一句话结论 / ## 创新点 / ## 模型实现 / ## 实验结果 / ## 与其他分支的关系 / ## 待确认的问题。',
            '4. "待确认的问题"只列出原文中确实存在矛盾或缺失的地方，不要臆测。',
            '5. 不要输出前言、不要复述我的要求。',
          ].join('\n'),
        }, {
          role: 'user',
          content: `下面是这个分支的 Markdown 原文：\n\n<document>\n${ctx.content}\n</document>${ctx.siblings}`,
        }];
      },
    },
    explain: {
      hint: '选中文档中的一段文字后点击「开始」，让模型解释其中的方法、公式或指标含义。',
      build(ctx) {
        const sel = ctx.selection || '';
        return [{
          role: 'system',
          content: '你是水下图像增强领域的研究导师。用中文解释用户选中的内容：它在做什么、为什么这样做、与常见做法的区别、可能的失效场景。公式用文字配合符号说明。回答控制在 400 字以内，分点作答。',
        }, {
          role: 'user',
          content: sel
            ? `选中内容：\n\n${sel}\n\n文档上下文（仅供参考）：\n${ctx.content.slice(0, 3000)}`
            : `请解释这篇文档的核心方法：\n\n${ctx.content.slice(0, 6000)}`,
        }];
      },
    },
    diff: {
      hint: '把同一版本下所有分支放在一起，让模型梳理它们各自的差异与重叠。',
      build(ctx) {
        return [{
          role: 'system',
          content: [
            '你是科研助理，帮助研究者理清同一版本下多条并行技术分支的关系。',
            '输出格式：',
            '1. 一张对比表：分支 | 核心改动 | 与基线的差异 | 关键结果。只填原文有的数字，没有就写「未报告」。',
            '2. 哪些模块是多个分支共用的（说明重叠部分）。',
            '3. 哪些结论目前只有单种子/单数据集支持，属于待验证。',
            '严禁编造数据。',
          ].join('\n'),
        }, {
          role: 'user',
          content: ctx.versionBundle,
        }];
      },
    },
    ask: {
      hint: '基于当前文档自由提问，例如"AB 分支为什么 PSNR 反而下降？"',
      build(ctx) {
        return [{
          role: 'system',
          content: '你是水下图像增强方向的科研助理。只依据下面提供的文档内容回答；文档中没有的信息要明确说"文档未记录"，不要凭常识补充数字。',
        }, {
          role: 'user',
          content: `文档：\n\n${ctx.content}\n\n---\n问题：${ctx.question || '请总结这篇文档。'}`,
        }];
      },
    },
  };

  function renderAIPanel() {
    const tab = AI_TABS[S.ai.tab];
    $('aiHint').textContent = tab.hint;
    const box = $('aiOptions');
    box.innerHTML = '';

    if (S.ai.tab === 'ask') {
      box.innerHTML = `<label>问题</label><textarea id="aiQuestion" placeholder="例如：AB 分支的 PSNR 下降可能是什么原因？"></textarea>`;
    } else if (S.ai.tab === 'explain') {
      box.innerHTML = `<label>当前选中：<span id="aiSelText" class="muted">（在文档中选中一段文字）</span></label>`;
      updateSelectionPreview();
    } else if (S.ai.tab === 'diff') {
      const v = currentVersion();
      box.innerHTML = `<label>范围：<b>${MD.esc(v ? v.title : '未选择版本')}</b> 下的全部分支（${v ? v.branches.length : 0} 条）</label>`;
    } else {
      box.innerHTML = `<label>范围：<b id="aiScope">${MD.esc(currentBranch() ? currentBranch().title : (S.doc.path ? '当前文档' : '未选择文档'))}</b></label>`;
    }
    // 未配置时的引导
    if (!S.ai.configured) {
      box.innerHTML += `<div class="ai-nokey">
        请在设置中填写 DeepSeek API Key，或设置环境变量 <code>DEEPSEEK_API_KEY</code>。
        <button class="btn sm" id="aiGoSettings" style="margin-top:8px">现在配置</button>
      </div>`;
      const b = $('aiGoSettings');
      if (b) b.onclick = openSettings;
    }
  }

  function updateSelectionPreview() {
    const t = $('aiSelText');
    if (!t) return;
    const sel = S.ai.selection || '';
    t.textContent = sel ? sel.slice(0, 60) + (sel.length > 60 ? '…' : '') : '（在文档中选中一段文字）';
  }

  async function collectContext() {
    const b = currentBranch();
    const v = currentVersion();
    const content = stripFrontMatter(S.editing ? $('editor').value : S.doc.content || '');

    if (S.ai.tab === 'diff') {
      if (!v) throw new Error('请先选择一个版本');
      let bundle = `版本：${v.title}\n\n`;
      for (const br of v.branches) {
        try {
          const r = await API.get(withView('/api/doc?path=' + encodeURIComponent(br.path)));
          bundle += `\n\n===== 分支：${br.title}（${br.status}）=====\n${stripFrontMatter(r.content)}`;
        } catch { /* ignore */ }
      }
      if (bundle.length > 60000) bundle = bundle.slice(0, 60000) + '\n\n[内容过长已截断]';
      return { versionBundle: bundle, content };
    }

    // 兄弟分支摘要，帮助模型区分重叠内容
    let siblings = '';
    if (v && v.branches.length > 1) {
      siblings = '\n\n同一版本下的其他分支（仅标题与摘要，用于判断重叠）：\n' +
        v.branches.filter((x) => x.slug !== S.sel.branch)
          .map((x) => `- ${x.title}：${x.summary || '（无摘要）'}`).join('\n');
    }

    return {
      content,
      siblings,
      selection: S.ai.selection || '',
      question: ($('aiQuestion') && $('aiQuestion').value.trim()) || '',
    };
  }

  async function runAI() {
    if (S.ai.streaming) return;
    const source = S.doc.path;
    const scope = workspace;
    if (!S.ai.configured) { openSettings(); return toast('请先配置 API Key', 'err'); }
    if (!S.doc.path && !['diff', 'ask'].includes(S.ai.tab)) return toast('请先打开一篇文档', 'err');

    let messages;
    let ctx;
    try {
      ctx = await collectContext();
      if (scope !== workspace || source !== S.doc.path) return;
      messages = AI_TABS[S.ai.tab].build(ctx);
    } catch (e) { return toast(e.message, 'err'); }

    S.ai.source = source;
    const out = $('aiOutput');
    out.innerHTML = '<span class="muted">生成中…</span>';
    S.ai.output = '';
    S.ai.reasoning = '';
    S.ai.streaming = true;
    $('btnRunAI').disabled = true;
    $('btnStopAI').disabled = false;

    const stream = $('aiStream').checked;
    const thinking = $('chkThinking') ? $('chkThinking').checked : S.ai.thinking;
    const effort = $('selEffort') ? $('selEffort').value : S.ai.effort;
    const controller = new AbortController();
    S.ai.controller = controller;

    /** 渲染输出：思维链折叠显示，正文始终可见 */
    const paint = () => {
      if (scope !== workspace) return;
      let html = '';
      if (S.ai.reasoning) {
        html += `<details class="reasoning-box"${S.ai.showReasoning ? ' open' : ''}>
          <summary>思考过程（${S.ai.reasoning.length} 字）</summary>
          <div class="reasoning-text">${MD.esc(S.ai.reasoning)}</div>
        </details>`;
      }
      html += S.ai.output ? MD.render(S.ai.output) : '<span class="muted">思考中…</span>';
      out.innerHTML = html;
      out.scrollTop = out.scrollHeight;
    };

    try {
      const resp = await fetch('/api/ai/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          messages,
          model: $('selModel').value,
          thinking,
          reasoning_effort: effort,
          stream,
        }),
        signal: controller.signal,
      });

      if (!resp.ok) {
        let msg = resp.statusText;
        try { const j = await resp.json(); msg = j.message || j.error || msg; } catch { /* ignore */ }
        throw new Error(msg);
      }

      if (!stream) {
        const j = await resp.json();
        const msg = j.choices?.[0]?.message || {};
        S.ai.output = msg.content || '';
        S.ai.reasoning = msg.reasoning_content || '';
        paint();
        return;
      }

      const reader = resp.body.getReader();
      const decoder = new TextDecoder();
      let buf = '';
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        buf += decoder.decode(value, { stream: true });
        const lines = buf.split('\n');
        buf = lines.pop() || '';
        for (const line of lines) {
          const s = line.trim();
          if (!s.startsWith('data:')) continue;
          const payload = s.slice(5).trim();
          if (payload === '[DONE]') continue;
          try {
            const j = JSON.parse(payload);
            if (j.error) throw new Error(j.error);
            const d = j.choices?.[0]?.delta || {};
            let dirty = false;
            if (d.reasoning_content) {
              S.ai.reasoning += d.reasoning_content;
              dirty = true;
            }
            if (d.content) {
              S.ai.output += d.content;
              dirty = true;
            }
            if (dirty) paint();
          } catch { /* 跳过不完整行 */ }
        }
      }
      if (!S.ai.output && !S.ai.reasoning) out.innerHTML = '<span class="muted">模型没有返回内容</span>';
      else paint();
    } catch (e) {
      if (scope !== workspace) return;
      if (e.name === 'AbortError') {
        paint();
        out.insertAdjacentHTML('beforeend', '<p class="muted">— 已停止 —</p>');
      } else {
        out.innerHTML = `<div class="test-result err">请求失败：${MD.esc(e.message)}</div>`;
      }
    } finally {
      S.ai.streaming = false;
      S.ai.controller = null;
      $('btnRunAI').disabled = false;
      $('btnStopAI').disabled = true;
    }
  }

  function openAIDrawer(tab) {
    if (tab) S.ai.tab = tab;
    $('aiDrawer').classList.remove('hidden');
    document.querySelectorAll('.ai-tab').forEach((t) => t.classList.toggle('active', t.dataset.tab === S.ai.tab));
    renderAIPanel();
    refreshAIStatus();
  }

  /* ------------------------------------------------------------ */
  /* 演进总览                                                       */
  /* ------------------------------------------------------------ */
  function openTimeline() {
    const p = currentProject();
    if (!p) return toast('请先选择一个课题', 'err');

    let html = `<div class="tl-wrap">`;

    // 指标演进：取每个版本下"代表分支"的关键指标
    const rows = [];
    p.versions.forEach((v) => {
      const bs = v.branches.filter((b) => b.metrics && Object.keys(b.metrics).length);
      if (!bs.length) return;
      rows.push({ v, bs });
    });

    if (rows.length) {
      // 收集指标键
      const keys = [];
      rows.forEach((r) => r.bs.forEach((b) => Object.keys(b.metrics).forEach((k) => { if (!keys.includes(k)) keys.push(k); })));
      const shown = keys.filter((k) => /psnr|ssim|dE|ΔE|UIQM|UCIQE/i.test(k)).slice(0, 5);
      const anyKeys = shown.length ? shown : keys.slice(0, 5);

      html += `<h4 class="tl-h4">关键指标演进</h4>
        <div class="table-wrap"><table class="md-table tl-table">
        <thead><tr><th style="width:150px">版本</th><th style="width:210px">分支</th>
        ${anyKeys.map((k) => `<th style="text-align:right">${MD.esc(k)}</th>`).join('')}</tr></thead><tbody>`;
      rows.forEach((r) => {
        r.bs.forEach((b, i) => {
          html += '<tr>';
          if (i === 0) {
            html += `<td rowspan="${r.bs.length}" class="tl-vcell">
              <div class="tl-vname">${MD.esc(r.v.title)}</div>
              <div class="tl-vdate">${fmtDate(r.v.date) || '—'}</div>
            </td>`;
          }
          html += `<td>${MD.esc(b.title)} ${statusBadge(b.status)}</td>`;
          anyKeys.forEach((k) => {
            const val = b.metrics[k];
            html += `<td style="text-align:right" class="${val ? '' : 'muted'}">${val ? MD.esc(String(val)) : '—'}</td>`;
          });
          html += '</tr>';
        });
      });
      html += '</tbody></table></div>';
    }

    // 版本叙事：每个版本的 summary
    html += `<h4 class="tl-h4">版本脉络</h4><div class="tl-list">`;
    p.versions.forEach((v, i) => {
      html += `<div class="tl-item">
        <div class="tl-dot"></div>
        <div class="tl-body">
          <div class="tl-title">${MD.esc(v.title)} ${statusBadge(v.status)}
            <span class="tl-count">${v.branches.length} 条分支</span></div>
          <div class="tl-sum">${MD.esc(v.summary || '（无摘要）')}</div>
          ${v.branches.length ? `<div class="tl-branches">${v.branches
            .map((b) => `<span class="badge plain">${MD.esc(b.title)}</span>`).join('')}</div>` : ''}
        </div>
      </div>`;
    });
    html += `</div></div>`;

    modal(`演进总览 · ${p.title}`, html, '<button class="btn" data-close>关闭</button>', true);
  }

  async function openCompare() {
    const v = currentVersion();
    if (!v || v.branches.length < 2) return toast('当前版本至少需要 2 条分支才能对比', 'err');

    const body = modal(`分支对比 · ${v.title}`, '<div class="compare-grid" id="cmpGrid"></div>', '<button class="btn" data-close>关闭</button>', true);
    const grid = $('cmpGrid');
    if (!grid) return;
    grid.style.gridTemplateColumns = `repeat(${Math.min(v.branches.length, 3)}, minmax(0,1fr))`;

    for (const b of v.branches) {
      const col = el('div', 'compare-col');
      col.innerHTML = `<header>${MD.esc(b.title)}</header><div class="body"><span class="muted">加载中…</span></div>`;
      grid.appendChild(col);
      try {
        const r = await API.get(withView('/api/doc?path=' + encodeURIComponent(b.path)));
        col.querySelector('.body').innerHTML = MD.render(stripFrontMatter(r.content));
        resolveAssets(col.querySelector('.body'), b.path);
      } catch {
        col.querySelector('.body').innerHTML = '<span class="muted">加载失败</span>';
      }
    }

    /* 两栏滚动联动：按滚动比例同步，避免长度不同时两栏错位。
       指针在某一栏上时，另一栏跟随；这解决的是 BUG-04。 */
    const bodies = [...grid.querySelectorAll('.compare-col .body')];
    if (bodies.length > 1) {
      let syncing = false;
      bodies.forEach((src) => {
        src.addEventListener('scroll', () => {
          if (syncing) return;
          syncing = true;
          const ratio = src.scrollHeight > src.clientHeight
            ? src.scrollTop / (src.scrollHeight - src.clientHeight)
            : 0;
          bodies.forEach((dst) => {
            if (dst === src) return;
            const room = dst.scrollHeight - dst.clientHeight;
            if (room > 0) dst.scrollTop = ratio * room;
          });
          requestAnimationFrame(() => { syncing = false; });
        }, { passive: true });
      });
    }
  }

  /* ------------------------------------------------------------ */
  /* 右键菜单                                                       */
  /* ------------------------------------------------------------ */
  let ctxMenu = null;

  function closeCtx() {
    if (ctxMenu) { ctxMenu.remove(); ctxMenu = null; }
  }

  function showCtx(x, y, items) {
    closeCtx();
    const m = el('div', 'ctx-menu');
    items.filter(Boolean).forEach((it) => {
      if (it.sep) { m.appendChild(el('div', 'ctx-sep')); return; }
      const d = el('button', 'ctx-item' + (it.danger ? ' danger' : ''), MD.esc(it.label));
      d.onclick = (e) => { e.stopPropagation(); closeCtx(); it.onClick(); };
      m.appendChild(d);
    });
    document.body.appendChild(m);
    m.style.left = Math.max(8, Math.min(x, innerWidth - m.offsetWidth - 8)) + 'px';
    m.style.top = Math.max(8, Math.min(y, innerHeight - m.offsetHeight - 8)) + 'px';
    m.querySelector('button')?.focus({ preventScroll: true });
    ctxMenu = m;
  }

  document.addEventListener('click', closeCtx);
  window.addEventListener('resize', closeCtx);
  document.addEventListener('scroll', e => {
    if (!ctxMenu?.contains(e.target)) closeCtx();
  }, true);
  document.addEventListener('contextmenu', (e) => { if (!e.target.closest('.ctx-menu')) closeCtx(); });

  function bindItemCtx(node, kind, obj) {
    node.tabIndex = 0;
    node.setAttribute('role', 'button');
    node.onkeydown = e => {
      if (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10')) {
        e.preventDefault();
        const rect = node.getBoundingClientRect();
        node.dispatchEvent(new MouseEvent('contextmenu', { clientX: rect.left + 15, clientY: rect.top + 20 }));
        return;
      }
      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); node.click(); }
    };
    node.addEventListener('contextmenu', (e) => {
      e.preventDefault();
      e.stopPropagation();
      if (readOnly()) {
        const only = [];
        if (kind === 'project') only.push({ label: '复制标识', onClick: () => copyPath(obj.slug) });
        else if (kind === 'version') only.push({ label: '复制标识', onClick: () => copyPath(`${S.sel.project}/${obj.slug}`) });
        else only.push({ label: '复制文档路径', onClick: () => copyPath('data/' + obj.path) });
        showCtx(e.clientX, e.clientY, only);
        return;
      }
      const p = currentProject();
      const v = currentVersion();
      const items = [];
      if (kind === 'project') {
        items.push({ label: '新建版本', onClick: () => newVersion(obj) });
        items.push({ label: '复制标识', onClick: () => copyPath(obj.slug) });
        items.push({ sep: true });
        items.push({ label: '重命名/改摘要', onClick: () => editMeta(obj.slug, null, null) });
      } else if (kind === 'version') {
        items.push({ label: '新建分支', onClick: () => newBranch(p, obj) });
        items.push({ label: '编辑版本说明', onClick: () => editMeta(p.slug, obj.slug, null) });
        items.push({ label: '复制标识', onClick: () => copyPath(`${p.slug}/${obj.slug}`) });
      } else if (kind === 'branch') {
        items.push({ label: '复制文档路径', onClick: () => copyPath('data/' + obj.path) });
        items.push({ label: '复制为 Markdown 链接', onClick: () => copyPath(`[${obj.title}](data/${obj.path})`) });
        items.push({ sep: true });
        items.push({ label: '编辑前端信息（标题/状态/指标）', onClick: () => editBranchMeta(obj) });
        items.push({
          label: '删除此分支', danger: true,
          onClick: async () => {
            if (!confirm(`确定删除分支「${obj.title}」？\n文件：data/${obj.path}`)) return;
            try {
              await API.del('/api/doc?path=' + encodeURIComponent(obj.path));
              if (S.doc.path === obj.path) closeDoc();
              await loadTree();
              toast('已删除', 'ok');
            } catch (err) { toast('删除失败：' + err.message, 'err'); }
          },
        });
      }
      showCtx(e.clientX, e.clientY, items);
    });
  }

  async function copyPath(text) {
    try { await navigator.clipboard.writeText(text); toast('已复制：' + text.slice(0, 40), 'ok'); }
    catch { toast('复制失败', 'err'); }
  }

  /* ------------------------------------------------------------ */
  /* 编辑 front matter                                              */
  /* ------------------------------------------------------------ */
  function parseFM(text) {
    const src = String(text).replace(/^\uFEFF/, '').replace(/\r\n/g, '\n');
    if (!src.startsWith('---\n')) return { head: null, body: src };
    const end = src.indexOf('\n---', 4);
    if (end === -1) return { head: null, body: src };
    return { head: src.slice(4, end), body: src.slice(end + 4).replace(/^\n/, '') };
  }

  async function editBranchMeta(b) {
    if (readOnly()) return toast('只读查看模式，不能修改', 'err');
    let raw = '';
    try {
      const r = await API.get('/api/doc?path=' + encodeURIComponent(b.path));
      raw = r.content;
    } catch (e) { return toast('读取失败：' + e.message, 'err'); }

    const { head, body } = parseFM(raw);
    if (head === null) return toast('该文件没有 front matter，请直接在编辑器中修改', 'err');

    modal('编辑前端信息', `
      <div class="field">
        <label>front matter（YAML）</label>
        <textarea id="fmEdit" style="min-height:230px">${MD.esc(head)}</textarea>
        <div class="desc">修改 title / status / summary / order / metrics 等字段。正文不会被改动。</div>
      </div>
    `, `<button class="btn" data-close>取消</button><button class="btn primary" id="fmSave">保存</button>`);

    $('fmSave').onclick = async () => {
      const newHead = $('fmEdit').value.replace(/\r\n/g, '\n').replace(/^---\n?/, '').replace(/\n---$/, '');
      const content = '---\n' + newHead.replace(/\n+$/, '') + '\n---\n\n' + body.replace(/^\n+/, '');
      try {
        await API.post('/api/doc', { path: b.path, content });
        closeModal();
        await loadTree();
        if (S.doc.path === b.path) await openDoc(b.path);
        toast('已保存', 'ok');
      } catch (e) { toast('保存失败：' + e.message, 'err'); }
    };
  }

  async function editMeta(pslug, vslug, bslug) {
    if (readOnly()) return toast('只读查看模式，不能修改', 'err');
    const path = bslug ? `projects/${pslug}/${vslug}/branches/${bslug}.md`
      : vslug ? `projects/${pslug}/${vslug}/version.md`
        : `projects/${pslug}/project.md`;
    let raw = '';
    try { raw = (await API.get('/api/doc?path=' + encodeURIComponent(path))).content; }
    catch (e) { return toast('读取失败：' + e.message, 'err'); }
    const { head, body } = parseFM(raw);
    if (head === null) return toast('该文件没有 front matter', 'err');

    modal('编辑前端信息', `
      <div class="field">
        <label>${MD.esc(path)}</label>
        <textarea id="fmEdit" style="min-height:230px">${MD.esc(head)}</textarea>
      </div>
    `, `<button class="btn" data-close>取消</button><button class="btn primary" id="fmSave">保存</button>`);

    $('fmSave').onclick = async () => {
      const newHead = $('fmEdit').value.replace(/^---\n?/, '').replace(/\n---$/, '');
      const content = '---\n' + newHead.replace(/\n+$/, '') + '\n---\n\n' + body.replace(/^\n+/, '');
      try {
        await API.post('/api/doc', { path, content });
        closeModal();
        await loadTree();
        if (S.doc.path === path) await openDoc(path, true);
        toast('已保存', 'ok');
      } catch (e) { toast('保存失败：' + e.message, 'err'); }
    };
  }

  /* ------------------------------------------------------------ */
  /* 搜索                                                          */
  /* ------------------------------------------------------------ */
  let searchTimer = null;
  let searchHits = [];
  let searchIdx = -1;

  let searchRequest = 0;
  function closeSearch(clear = false) {
    clearTimeout(searchTimer);
    searchRequest++;
    searchIdx = -1;
    searchHits = [];
    $('searchResults').replaceChildren();
    $('searchResults').classList.add('hidden');
    if (clear) $('searchInput').value = '';
  }

  function onSearchInput() {
    closeSearch();
    const request = searchRequest;
    const q = $('searchInput').value.trim();
    const box = $('searchResults');
    if (!q) { box.classList.add('hidden'); return; }
    searchTimer = setTimeout(async () => {
      try {
        const r = await API.get(withView('/api/search?q=' + encodeURIComponent(q)));
        if (request !== searchRequest) return;
        searchHits = r.hits;
        searchIdx = -1;
        renderSearchResults(q);
      } catch (e) {
        if (request === searchRequest) toast('搜索失败：' + e.message, 'err');
      }
    }, 180);
  }

  function renderSearchResults(q) {
    const box = $('searchResults');
    box.innerHTML = '';
    if (!searchHits.length) {
      box.innerHTML = '<div class="sr-item"><div class="sr-snip muted">没有匹配的结果</div></div>';
      box.classList.remove('hidden');
      return;
    }
    searchHits.slice(0, 20).forEach((h, i) => {
      const d = el('div', 'sr-item');
      d.innerHTML = `<div class="sr-path">${MD.esc(h.title)}${h.crumb ? ` · ${MD.esc(h.crumb)}` : ''}</div>
        <div class="sr-snip">${h.snippets.map((s) => MD.esc(s)).join('<br>').replace(new RegExp(MD.esc(q).replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'gi'), (m) => `<mark>${m}</mark>`)}</div>`;
      d.onclick = () => { closeSearch(); $('searchInput').blur(); openByPath(h.path); };
      box.appendChild(d);
    });
    box.classList.remove('hidden');
  }

  function openByPath(path) {
    const [, project, version] = path.split('/');
    const p = S.tree.projects.find(x => x.slug === project);
    const v = p?.versions.find(x => x.slug === version);
    const b = v?.branches.find(x => x.path === path);
    if (p?.path === path) return navigateTo(p, null, null, true);
    if (v?.path === path) return navigateTo(p, v, null, true);
    if (b) return navigateTo(p, v, b, true);
    toast('找不到该文档，请刷新后重试', 'err');
  }

  /* ------------------------------------------------------------ */
  /* 事件绑定                                                       */
  /* ------------------------------------------------------------ */
  function bind() {
    $('menuToggle').onclick = () => setMenu(!$('topActions').classList.contains('open'));
    document.addEventListener('click', e => {
      if (!e.target.closest('#menuToggle')) setMenu(false);
    });
    $('paneTabs').onclick = e => {
      if (e.target.dataset.pane) showPane(Number(e.target.dataset.pane));
    };
    matchMedia('(max-width: 800px)').onchange = e => {
      if (e.matches && S.doc.path) showPane(4);
      else showPane(currentVersion() ? 3 : currentProject() ? 2 : 1);
    };
    $('btnRounds').onclick = () => $('docRounds').scrollIntoView({ block: 'start' });
    // 账号
    $('tabLogin').onclick = () => switchAuthTab('login');
    $('tabRegister').onclick = () => switchAuthTab('register');
    $('loginForm').addEventListener('submit', doLogin);
    $('registerForm').addEventListener('submit', doRegister);
    $('regRole').onchange = () => { $('regMentorField').style.display = $('regRole').value === 'STUDENT' ? '' : 'none'; };
    $('btnLogout').onclick = doLogout;
    $('btnStudents').onclick = openStudents;
    $('btnAdmin').onclick = openAdminPanel;
    $('btnBackToMine').onclick = exitViewAs;

    $('btnTheme').onclick = () => { S.theme = S.theme === 'dark' ? 'light' : 'dark'; applyTheme(); };
    $('btnSettings').onclick = openSettings;
    $('btnAI').onclick = () => openAIDrawer(S.ai.tab);
    $('btnCloseAI').onclick = () => $('aiDrawer').classList.add('hidden');
    $('btnCompare').onclick = openCompare;
    $('btnTimeline').onclick = openTimeline;
    $('btnNewProject').onclick = newProject;
    $('btnNewVersion').onclick = () => newVersion();
    $('btnNewBranch').onclick = () => newBranch();
    const benp = $('btnEmptyNewProject');
    if (benp) benp.onclick = newProject;
    $('btnEdit').onclick = startEdit;
    $('btnPreview').onclick = () => {
      const preview = $('editorView').classList.toggle('previewing');
      $('btnPreview').textContent = preview ? '返回编辑' : '预览';
      if (!preview) $('editor').focus();
    };
    $('btnCancelEdit').onclick = cancelEdit;
    $('btnSave').onclick = saveDoc;
    $('btnDelete').onclick = async () => {
      if (readOnly()) return toast('只读查看模式，不能删除', 'err');
      if (!S.doc.path) return;
      if (!currentBranch() || !confirm('确定删除当前分支及其文档？此操作不可撤销。')) return;
      const doc = S.doc;
      try {
        await API.del('/api/doc?path=' + encodeURIComponent(S.doc.path));
        if (S.doc === doc) closeDoc();
        await loadTree();
        toast('已删除', 'ok');
      } catch (e) { toast('删除失败：' + e.message, 'err'); }
    };

    $('btnOutline').onclick = () => $('outlinePanel').classList.toggle('hidden');
    $('btnCloseOutline').onclick = () => $('outlinePanel').classList.add('hidden');
    $('btnAIOnDoc').onclick = () => openAIDrawer('organize');

    $('searchInput').addEventListener('input', onSearchInput);
    $('searchInput').addEventListener('focus', onSearchInput);
    $('searchInput').addEventListener('keydown', (e) => {
      const items = $('searchResults').querySelectorAll('.sr-item');
      if (e.isComposing) return;
      if (e.key === 'Escape') { e.stopPropagation(); closeSearch(); $('searchInput').blur(); }
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        e.preventDefault();
        searchIdx += e.key === 'ArrowDown' ? 1 : -1;
        searchIdx = Math.max(0, Math.min(items.length - 1, searchIdx));
        items.forEach((n, i) => n.classList.toggle('active', i === searchIdx));
        if (items[searchIdx]) items[searchIdx].scrollIntoView({ block: 'nearest' });
      }
      if (e.key === 'Enter' && items.length && searchHits.length) {
        (items[Math.max(0, searchIdx)] || items[0]).click();
      }
    });

    document.addEventListener('click', (e) => {
      if (!e.target.closest('.search-box')) closeSearch();
    });

    // 编辑器
    $('editor').addEventListener('input', () => {
      S.doc.dirty = $('editor').value !== S.doc.content.replace(/\r\n?/g, '\n');
      $('saveState').textContent = S.doc.dirty ? '未保存' : '';
      $('btnCancelEdit').textContent = S.doc.dirty ? '取消' : '返回';
      $('editorPreview').innerHTML = MD.render(stripFrontMatter($('editor').value));
      resolveAssets($('editorPreview'), S.doc.path);
    });
    $('editor').addEventListener('keydown', (e) => {
      if (e.key === 'Tab' && !e.shiftKey && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        const t = e.target;
        const s = t.selectionStart;
        t.value = t.value.slice(0, s) + '  ' + t.value.slice(t.selectionEnd);
        t.selectionStart = t.selectionEnd = s + 2;
        t.dispatchEvent(new Event('input'));
      }
    });
    $('editor').addEventListener('paste', (e) => {
      const items = [...(e.clipboardData?.items || [])];
      const imgs = items.filter((it) => it.type.startsWith('image/')).map((it) => it.getAsFile()).filter(Boolean);
      if (imgs.length) { e.preventDefault(); handleFiles(imgs); }
    });
    $('editor').addEventListener('dragover', (e) => { e.preventDefault(); });
    $('editor').addEventListener('drop', (e) => {
      if (!e.dataTransfer?.files?.length) return;
      e.preventDefault();
      handleFiles(e.dataTransfer.files);
    });
    $('btnInsertImage').onclick = () => $('fileInput').click();
    $('fileInput').onchange = (e) => {
      if (e.target.files?.length) handleFiles(e.target.files);
      e.target.value = '';
    };

    // AI 面板
    document.querySelectorAll('.ai-tab').forEach((t) => {
      t.onclick = () => {
        S.ai.tab = t.dataset.tab;
        document.querySelectorAll('.ai-tab').forEach((x) => x.classList.toggle('active', x === t));
        renderAIPanel();
      };
    });
    $('btnRunAI').onclick = runAI;
    $('btnStopAI').onclick = () => { if (S.ai.controller) S.ai.controller.abort(); };
    $('btnCopyAI').onclick = async () => {
      try { await navigator.clipboard.writeText(S.ai.output); toast('已复制', 'ok'); }
      catch { toast('复制失败', 'err'); }
    };
    $('btnApplyAI').onclick = async () => {
      if (readOnly()) return toast('只读查看模式，不能修改文档', 'err');
      if (!S.ai.output) return toast('没有可插入的内容', 'err');
      if (!S.doc.path) return toast('请先打开一篇文档', 'err');
      if (S.ai.streaming) return toast('请等待生成结束', 'err');
      if (S.ai.source !== S.doc.path && !confirm('输出来自其他文档，仍要插入当前草稿吗？')) return;
      if (!S.editing) startEdit();
      $('editorView').classList.remove('previewing');
      $('btnPreview').textContent = '预览';
      const editor = $('editor');
      editor.setSelectionRange(editor.value.length, editor.value.length);
      insertAtCursor(editor, (editor.value.endsWith('\n') ? '\n' : '\n\n') + S.ai.output + '\n');
      editor.scrollTop = editor.scrollHeight;
      $('aiDrawer').classList.add('hidden');
      toast('已插入草稿，请确认后保存', 'ok');
    };
    $('rngTemp').oninput = () => {
      $('tempVal').textContent = $('rngTemp').value;
      API.post('/api/ai/config', { temperature: Number($('rngTemp').value) }).catch(() => {});
    };
    $('selModel').onchange = () => {
      S.ai.model = $('selModel').value;
      API.post('/api/ai/config', { model: S.ai.model }).catch(() => {});
      updateModelChip();
    };
    $('chkThinking').onchange = () => {
      S.ai.thinking = $('chkThinking').checked;
      $('selEffort').disabled = !S.ai.thinking;
      $('rngTemp').disabled = S.ai.thinking;
      $('tempVal').textContent = S.ai.thinking ? '—' : $('rngTemp').value;
      API.post('/api/ai/config', { thinking: S.ai.thinking }).catch(() => {});
      updateModelChip();
    };
    $('selEffort').onchange = () => {
      S.ai.effort = $('selEffort').value;
      API.post('/api/ai/config', { reasoningEffort: S.ai.effort }).catch(() => {});
      updateModelChip();
    };

    document.addEventListener('selectionchange', () => {
      const selection = window.getSelection();
      if (selection?.anchorNode && $('docBody').contains(selection.anchorNode)) {
        S.ai.selection = selection.toString().trim();
      } else if (S.editing && document.activeElement === $('editor')) {
        const t = $('editor');
        S.ai.selection = t.value.slice(t.selectionStart, t.selectionEnd).trim();
      }
      if (!$('aiDrawer').classList.contains('hidden') && S.ai.tab === 'explain') updateSelectionPreview();
    });

    // 弹窗
    $('modalClose').onclick = closeModal;
    $('modalMask').onclick = (e) => { if (e.target === $('modalMask')) closeModal(); };
    $('modalFoot').addEventListener('click', (e) => {
      if (e.target.hasAttribute('data-close')) closeModal();
    });

    // 快捷键只作用于当前打开的最上层界面。
    document.addEventListener('keydown', (e) => {
      if (!S.user || e.isComposing) return;
      const dialog = document.querySelector('.hr-paste-mask') || (!$('modalMask').classList.contains('hidden') && $('modal'));
      if (dialog) {
        if (e.key === 'Escape') {
          if (dialog === $('modal')) closeModal();
          else dialog.querySelector('[data-cancel]')?.click();
        } else if (e.key === 'Tab') {
          const items = [...dialog.querySelectorAll('button,input,textarea,select,a[href]')].filter(x => !x.disabled && x.getClientRects().length);
          const first = items[0], last = items.at(-1);
          if (first && (e.shiftKey ? [first, dialog].includes(e.target) : e.target === last)) {
            e.preventDefault();
            (e.shiftKey ? last : first).focus();
          }
        }
        return;
      }
      const lightbox = document.querySelector('.lightbox');
      if (lightbox) {
        if (e.key === 'Escape') lightbox.remove();
        return;
      }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        $('searchInput').focus();
        $('searchInput').select();
      }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
        e.preventDefault();
        if (S.editing) saveDoc();
      }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'e') {
        e.preventDefault();
        if (!S.editing && S.doc.path) startEdit();
      }
      if (e.key === 'Escape') {
        if (ctxMenu) closeCtx();
        else if ($('topActions').classList.contains('open')) setMenu(false);
        else if (!$('aiDrawer').classList.contains('hidden')) $('aiDrawer').classList.add('hidden');
        else if (!$('outlinePanel').classList.contains('hidden')) $('outlinePanel').classList.add('hidden');
        else if (S.editing) cancelEdit();
      }
    });

    // 离开提示
    window.addEventListener('beforeunload', (e) => {
      if (S.doc.dirty || pendingDraft) { e.preventDefault(); e.returnValue = ''; }
    });
  }

  /* ------------------------------------------------------------ */
  /* 启动                                                          */
  /* ------------------------------------------------------------ */
  /* ------------------------------------------------------------ */
  /* 账号：登录 / 注册 / 只读查看 / 用户管理                         */
  /* ------------------------------------------------------------ */
  function resetWorkspace() {
    workspace++;
    treeRequest++;
    setMenu(false);
    closeSearch(true);
    closeCtx();
    closeModal();
    document.querySelectorAll('.hr-paste-mask,.lightbox').forEach(n => n.remove());
    $('aiDrawer').classList.add('hidden');
    S.ai.controller?.abort();
    S.ai.output = S.ai.reasoning = '';
    $('aiOutput').textContent = '等待运行…';
    $('aiOptions').replaceChildren();
    $('toastWrap').replaceChildren();
    ROUND_BADGES = {};
    S.tree = { projects: [] };
    S.sel = { project: null, version: null, branch: null };
    closeDoc();
    $('editor').value = '';
    for (const id of ['editorPreview','docBody','breadcrumb','docMeta','modalBody','modalFoot','outlineList']) $(id).replaceChildren();
    renderAll();
  }

  // 只在当前标签页的内存里保留过期会话的草稿，同一账号重新登录后恢复。
  let pendingDraft;
  function onAuthLost() {
    if (!S.user) return;
    if (S.editing && S.doc.dirty) {
      pendingDraft = { uid: S.user.id, path: S.doc.path, text: $('editor').value };
    }
    S.user = null; S.viewAs = null;
    resetWorkspace();
    showAuthScreen(pendingDraft ? '登录已过期，请用原账号重新登录恢复草稿。刷新页面将丢失草稿。' : '登录已失效，请重新登录');
  }

  function showAuthScreen(msg) {
    document.body.classList.add('signed-out');
    switchAuthTab('login');
    $('authScreen').classList.remove('hidden');
    $('loginMsg').textContent = msg || '';
    document.body.classList.remove('viewing-as');
    updateUserUI();
  }
  function hideAuthScreen() {
    $('authScreen').classList.add('hidden');
    document.body.classList.remove('signed-out');
    $('loginForm').reset();
    $('registerForm').reset();
    switchAuthTab('login');
    $('regMentorField').style.display = '';
  }

  function updateUserUI() {
    const u = S.user;
    $('userName').textContent = u ? `${u.displayName}（${u.username}）` : '';
    $('userName').title = $('userName').textContent;
    $('userRole').textContent = u ? (u.roleLabel || u.role) : '';
    $('userChip').classList.toggle('hidden', !u);
    $('btnStudents').classList.toggle('hidden', !(u && (u.role === 'MENTOR' || u.role === 'ADMIN')));
    $('btnAdmin').classList.toggle('hidden', !(u && u.role === 'ADMIN'));
    updateViewAsBar();
  }

  function updateViewAsBar() {
    const bar = $('viewAsBar');
    if (!bar) return;
    if (S.viewAs) {
      $('viewAsText').textContent = `只读查看：${S.viewAs.displayName}（${S.viewAs.username}）的实验进展 · 不能修改对方数据`;
      bar.classList.remove('hidden');
      document.body.classList.add('viewing-as');
    } else {
      bar.classList.add('hidden');
      document.body.classList.remove('viewing-as');
    }
  }

  async function enterViewAs(u) {
    if (!canLeave()) return;
    resetWorkspace();
    S.viewAs = { id: u.id, username: u.username, displayName: u.displayName, roleLabel: u.roleLabel || '' };
    updateViewAsBar();
    if (!await loadTree()) return;
    refreshRoundBadges();
    toast(`正在查看 ${u.displayName} 的实验数据（只读）`, 'ok');
  }

  async function exitViewAs() {
    if (!S.viewAs) return;
    if (S.doc.dirty && !confirm('当前文档有未保存的修改，确定离开吗？')) return;
    S.viewAs = null;
    resetWorkspace();
    updateViewAsBar();
    await loadTree();
    refreshRoundBadges();
  }

  function switchAuthTab(tab) {
    const login = tab === 'login';
    document.querySelector('.auth-card').scrollTop = 0;
    $('tabLogin').classList.toggle('active', login);
    $('tabRegister').classList.toggle('active', !login);
    $('loginForm').classList.toggle('hidden', !login);
    $('registerForm').classList.toggle('hidden', login);
    $('loginMsg').textContent = '';
    $('regMsg').textContent = '';
    if (!login) loadMentorsForRegister();
  }

  async function loadMentorsForRegister() {
    const sel = $('regMentor');
    const selected = sel.value;
    try {
      const r = await API.get('/api/auth/mentors');
      const list = r.mentors || [];
      sel.innerHTML = list.length
        ? '<option value="">请选择导师</option>' + list.map((m) => `<option value="${m.id}">${MD.esc(m.displayName)}（${MD.esc(m.username)}）</option>`).join('')
        : '<option value="">暂无可用导师，请先注册导师账号</option>';
      if (selected && list.some(m => String(m.id) === selected)) sel.value = selected;
    } catch (e) {
      sel.innerHTML = '<option value="">导师列表加载失败</option>';
    }
  }

  async function doLogin(e) {
    if (e) e.preventDefault();
    const username = $('loginUser').value.trim();
    const password = $('loginPass').value;
    const msg = $('loginMsg');
    msg.textContent = '';
    if (!username || !password) { msg.textContent = '请输入用户名和密码'; return; }
    try {
      $('btnLogin').disabled = true;
      const r = await API.post('/api/auth/login', { username, password });
      S.user = r.user;
      hideAuthScreen();
      await enterApp();
    } catch (err) { msg.textContent = err.message || '登录失败'; }
    finally { $('btnLogin').disabled = false; }
  }

  async function doRegister(e) {
    if (e) e.preventDefault();
    const msg = $('regMsg');
    msg.textContent = '';
    const username = $('regUser').value.trim();
    const displayName = $('regName').value.trim();
    const email = $('regEmail').value.trim();
    const role = $('regRole').value;
    const password = $('regPass').value;
    const password2 = $('regPass2').value;
    const mentorId = $('regMentor').value;
    if (!username) { msg.textContent = '请输入用户名'; return; }
    if (password.length < 6) { msg.textContent = '密码至少 6 位'; return; }
    if (password !== password2) { msg.textContent = '两次输入的密码不一致'; return; }
    if (role === 'STUDENT' && !mentorId) { msg.textContent = '学生注册必须选择导师'; return; }
    try {
      $('btnRegister').disabled = true;
      const r = await API.post('/api/auth/register', {
        username, displayName, email, role, password,
        mentorId: role === 'STUDENT' ? Number(mentorId) : null,
      });
      S.user = r.user;
      hideAuthScreen();
      await enterApp();
      toast('注册成功，已自动登录', 'ok');
    } catch (err) { msg.textContent = err.message || '注册失败'; }
    finally { $('btnRegister').disabled = false; }
  }

  async function doLogout() {
    if (!canLeave()) return;
    try { await API.post('/api/auth/logout', {}); }
    catch (e) { return toast('退出失败：' + e.message, 'err'); }
    S.user = null; S.viewAs = null;
    resetWorkspace();
    showAuthScreen('');
  }

  /* ---------------- 我的学生 ---------------- */
  async function openStudents() {
    let r;
    try { r = await API.get('/api/mentor/students'); }
    catch (e) { return toast('加载学生失败：' + e.message, 'err'); }
    const list = r.students || [];
    const html = list.length ? `<div class="people-list">${list.map((s) => `
      <div class="person-card">
        <div class="person-head"><b>${MD.esc(s.displayName)}</b> <span class="muted">@${MD.esc(s.username)}</span>
          <span class="badge info">${MD.esc(s.roleLabel || '学生')}</span></div>
        <div class="person-sub muted">导师：${MD.esc(s.mentorName || '—')} ${s.email ? '· ' + MD.esc(s.email) : ''}</div>
        <div class="person-stats">
          <span class="badge plain">${s.stats.projects} 课题</span>
          <span class="badge plain">${s.stats.versions} 版本</span>
          <span class="badge plain">${s.stats.branches} 分支</span>
          <span class="badge plain">${s.stats.tickets} 工单</span>
          <span class="badge plain">最近更新：${s.stats.lastUpdated ? new Date(s.stats.lastUpdated).toLocaleString('zh-CN', { hour12: false }) : '—'}</span>
        </div>
        <div class="person-actions"><button class="btn sm" data-view="${s.id}">查看实验进展</button></div>
      </div>`).join('')}</div>`
      : '<p class="muted">还没有学生注册在你的名下。</p>';
    modal('我的学生', html, '<button class="btn" data-close>关闭</button>', true);
    $('modalBody').querySelectorAll('[data-view]').forEach((btn) => {
      btn.onclick = () => {
        const stu = list.find((x) => String(x.id) === btn.dataset.view);
        if (stu) enterViewAs(stu);
      };
    });
  }

  /* ---------------- 用户管理（超级管理员） ---------------- */
  async function openAdminPanel() {
    let users;
    try { users = await API.get('/api/admin/users'); }
    catch (e) { return toast('加载用户失败：' + e.message, 'err'); }
    const rows = users.map((u) => `
      <tr data-id="${u.id}">
        <td><b>${MD.esc(u.displayName)}</b><div class="muted">@${MD.esc(u.username)}</div></td>
        <td>${MD.esc(u.roleLabel || u.role)}</td>
        <td>${MD.esc(u.mentorName || '—')}</td>
        <td>${MD.esc(u.email || '—')}</td>
        <td><span class="badge plain">${u.stats.projects} 课题</span> <span class="badge plain">${u.stats.versions} 版本</span> <span class="badge plain">${u.stats.branches} 分支</span></td>
        <td>${u.enabled ? '<span class="badge ok">正常</span>' : '<span class="badge danger">已停用</span>'}</td>
        <td class="admin-ops">
          <button class="btn mini" data-op="view" data-id="${u.id}">查看数据</button>
          ${u.id === S.user.id ? '' : `<button class="btn mini" data-op="toggle" data-id="${u.id}" data-enabled="${u.enabled ? '1' : '0'}">${u.enabled ? '停用' : '启用'}</button>`}
          <button class="btn mini" data-op="pwd" data-id="${u.id}">重置密码</button>
          ${u.id === S.user.id || u.role === 'ADMIN' ? '' : `<button class="btn mini danger" data-op="del" data-id="${u.id}">删除</button>`}
        </td>
      </tr>`).join('');
    modal('用户管理', `
      <div class="admin-toolbar">
        <span class="muted">共 ${users.length} 个账号。管理员可查看任意用户的数据、启停账号或重置密码。</span>
        <button class="btn sm primary" id="btnAdminAddUser">＋ 新建用户</button>
      </div>
      <table class="admin-table">
        <thead><tr><th>用户</th><th>角色</th><th>导师</th><th>邮箱</th><th>数据规模</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>${rows}</tbody>
      </table>
    `, '<button class="btn" data-close>关闭</button>', true);

    $('btnAdminAddUser').onclick = () => openAdminCreateUser();
    $('modalBody').querySelectorAll('[data-op]').forEach((btn) => {
      btn.onclick = async () => {
        const id = Number(btn.dataset.id);
        const u = users.find((x) => x.id === id);
        if (!u) return;
        try {
          if (btn.dataset.op === 'view') {
            enterViewAs(u);
          } else if (btn.dataset.op === 'toggle') {
            await API.post(`/api/admin/users/${id}/enabled`, { enabled: btn.dataset.enabled !== '1' });
            toast('已更新账号状态', 'ok');
            openAdminPanel();
          } else if (btn.dataset.op === 'pwd') {
            const pwd = prompt(`为 ${u.displayName}（${u.username}）设置新密码（至少 6 位）：`);
            if (!pwd) return;
            await API.post(`/api/admin/users/${id}/password`, { password: pwd });
            toast('密码已重置', 'ok');
          } else if (btn.dataset.op === 'del') {
            if (!confirm(`确定删除用户 ${u.displayName}（@${u.username}）及其全部实验数据？此操作不可撤销。`)) return;
            await API.del(`/api/admin/users/${id}`);
            toast('用户已删除', 'ok');
            openAdminPanel();
          }
        } catch (err) { toast(err.message, 'err'); }
      };
    });
  }

  async function openAdminCreateUser() {
    let mentors = [];
    try { mentors = (await API.get('/api/auth/mentors')).mentors || []; } catch { /* ignore */ }
    modal('新建用户', `
      <div class="field-row">
        <div class="field"><label>用户名</label><input type="text" id="auUser" placeholder="3~20 位字母、数字或下划线"></div>
        <div class="field"><label>显示名称</label><input type="text" id="auName" placeholder="例如：赵雪"></div>
      </div>
      <div class="field-row">
        <div class="field"><label>角色</label>
          <select id="auRole"><option value="STUDENT">学生</option><option value="MENTOR">导师</option><option value="ADMIN">超级管理员</option></select>
        </div>
        <div class="field" id="auMentorField"><label>导师</label>
          <select id="auMentor"><option value="">请选择导师</option>${mentors.map((m) => `<option value="${m.id}">${MD.esc(m.displayName)}（${MD.esc(m.username)}）</option>`).join('')}</select>
        </div>
      </div>
      <div class="field-row">
        <div class="field"><label>密码</label><input type="password" id="auPass" placeholder="至少 6 位"></div>
        <div class="field"><label>邮箱（可选）</label><input type="email" id="auEmail"></div>
      </div>
      <div class="auth-msg" id="auMsg"></div>
    `, '<button class="btn" data-close>取消</button><button class="btn primary" id="auOk">创建</button>');
    const syncField = () => { $('auMentorField').style.display = $('auRole').value === 'STUDENT' ? '' : 'none'; };
    $('auRole').onchange = syncField; syncField();
    $('auOk').onclick = async () => {
      try {
        await API.post('/api/admin/users', {
          username: $('auUser').value.trim(), displayName: $('auName').value.trim(),
          role: $('auRole').value, password: $('auPass').value, email: $('auEmail').value.trim(),
          mentorId: $('auRole').value === 'STUDENT' ? Number($('auMentor').value) : null,
        });
        closeModal();
        toast('用户已创建', 'ok');
        openAdminPanel();
      } catch (err) { $('auMsg').textContent = err.message; }
    };
  }

  async function enterApp() {
    updateUserUI();
    refreshAIStatus();
    if (!await loadTree()) return;
    refreshRoundBadges();
    if (pendingDraft && pendingDraft.uid === S.user?.id) {
      const draft = pendingDraft;
      await openByPath(draft.path);
      if (S.doc.path === draft.path && S.user?.id === draft.uid) {
        startEdit();
        $('editor').value = draft.text;
        $('editor').dispatchEvent(new Event('input'));
        pendingDraft = null;
        toast('已恢复未保存的草稿，请核对后保存');
        return;
      }
    }
    // 支持 URL 定位：#/<project>/<version>/<branch>
    if (location.hash) {
      try {
        const [ps, vs, bs] = decodeURIComponent(location.hash.replace(/^#\/?/, '')).split('/');
        const p = S.tree.projects.find(x => x.slug === ps);
        const v = p?.versions.find(x => x.slug === vs);
        const b = v?.branches.find(x => x.slug === bs);
        if (p && (!vs || v) && (!bs || b)) await navigateTo(p, v, b, true);
      } catch { toast('链接格式有误', 'err'); }
    }
  }

  async function init() {
    applyTheme();
    bind();
    try {
      const r = await API.get('/api/auth/me');
      if (r && r.user) {
        S.user = r.user;
        hideAuthScreen();
        await enterApp();
        return;
      }
    } catch (e) { /* 未登录 */ }
    if (!S.user && $('registerForm').classList.contains('hidden') && !$('loginMsg').textContent) showAuthScreen('');
  }

  document.addEventListener('DOMContentLoaded', init);
})();
