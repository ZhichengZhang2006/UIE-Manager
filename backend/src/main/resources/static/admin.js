'use strict';
/* 独立的用户管理页面。登录态、弹窗与只读查看沿用实验工作区。 */
window.createUserDirectory = function ({ API, modal, closeModal, toast, getUser, openAdminCreateUser, view }) {
  const $ = id => document.getElementById(id);
  const esc = MD.esc;
  const root = $('userDirectory');
  const pages = [
    { key: 'all', name: '全部用户', hint: '查看全部账号，调整身份、导师归属与访问权限。' },
    { key: 'students', role: 'STUDENT', name: '学生', hint: '学生可管理个人实验，所属导师可以只读查看其进展。' },
    { key: 'mentors', role: 'MENTOR', name: '导师', hint: '导师可管理个人实验，并只读查看名下学生的实验和工单。' },
    { key: 'admins', role: 'ADMIN', name: '超级管理员', hint: '超级管理员可管理账号、授予或收回身份，并只读查看全体用户的实验。' },
  ];
  const roles = pages.slice(1);
  const roleName = r => roles.find(p => p.role === r).name;
  const active = () => !root.classList.contains('hidden');
  const students = id => users.filter(u => u.mentorId === id);
  let page, users = [], revision = 0, returnHash = '';

  function reset() {
    if (!active()) return;
    revision++;
    users = [];
    page = null;
    closeModal();
    root.replaceChildren();
    root.classList.add('hidden');
    document.body.classList.remove('managing-users');
    document.title = 'UIE 实验管理器';
  }
  function close() {
    if (!active()) return;
    reset();
    history.replaceState(null, '', location.pathname + location.search + returnHash);
    $('btnAdmin').focus();
  }
  function open(key) {
    if (!active()) returnHash = location.hash.startsWith('#admin/') ? '' : location.hash;
    if (location.hash === '#admin/' + key) route();
    else location.hash = 'admin/' + key;
  }
  function route() {
    const next = pages.find(p => '#admin/' + p.key === location.hash);
    if (!next || getUser()?.role !== 'ADMIN') {
      reset();
      return false;
    }
    closeModal();
    page = next;
    document.title = `${page.name} · 用户管理 · UIE`;
    document.body.classList.add('managing-users');
    root.classList.remove('hidden');
    root.scrollTop = 0;
    root.innerHTML = `<div class="ud-wrap">
      <button class="btn ghost" id="adminBack"><svg class="ico" viewBox="0 0 24 24"><path d="M20 12H4m7-7-7 7 7 7"/></svg>返回实验</button>
      <div class="ud-heading">
        <h1 id="directoryTitle" tabindex="-1">用户管理</h1>
        <button class="btn primary" id="btnAdminAddUser" disabled>＋ 新建用户</button>
      </div>
      <nav id="rolePages" aria-label="按身份查看"></nav>
      <section class="ud-list" aria-label="${page.name}">
        <div class="ud-tools">
          <div><h2>${page.name}</h2><span id="userCount" role="status"></span></div>
          <label class="ud-search"><svg class="ico" viewBox="0 0 24 24"><circle cx="10" cy="10" r="7"/><path d="M15 15l6 6"/></svg>
            <input id="adminSearch" type="search" aria-label="搜索用户" placeholder="搜索姓名、用户名、邮箱或导师"></label>
          <select id="adminStatus" aria-label="账号状态"><option value="">全部状态</option><option value="on">正常</option><option value="off">已停用</option></select>
        </div>
        <div id="adminRows">正在读取账号…</div>
      </section>
      <p class="ud-caption">${page.hint}</p>
    </div>`;
    $('adminBack').onclick = close;
    $('adminSearch').oninput = renderRows;
    $('adminStatus').onchange = renderRows;
    $('btnAdminAddUser').onclick = () => openAdminCreateUser(page.role, users.filter(u => u.role === 'MENTOR' && u.enabled));
    $('adminRows').onclick = e => {
      const btn = e.target.closest('button[data-op]');
      if (btn) act(btn);
    };
    $('directoryTitle').focus({ preventScroll: true });
    nav();
    reload();
    return true;
  }

  function nav() {
    $('rolePages').innerHTML = pages.map(p => `<a href="#admin/${p.key}" ${page === p ? 'aria-current="page"' : ''}>
      ${p.name}<span>${users.filter(u => !p.role || u.role === p.role).length}</span></a>`).join('');
  }
  async function reload() {
    if (!active()) return;
    const rev = ++revision;
    try {
      const list = await API.get('/api/admin/users');
      if (rev !== revision) return;
      users = list;
      nav();
      renderRows();
      $('btnAdminAddUser').disabled = false;
    } catch (e) {
      if (rev !== revision) return;
      users = [];
      nav();
      $('btnAdminAddUser').disabled = true;
      $('adminRows').innerHTML = `<p class="ud-empty">${esc(e.message)} <button class="btn" id="retryUsers">重试</button></p>`;
      $('retryUsers').onclick = reload;
    }
  }

  function renderRows() {
    const q = $('adminSearch').value.trim().toLowerCase();
    const status = $('adminStatus').value;
    const list = users.filter(u => !page.role || u.role === page.role);
    const filtered = list.filter(u => (!status || u.enabled === (status === 'on')) &&
      [u.username, '@' + u.username, u.displayName, u.email, u.mentorName].some(x => x?.toLowerCase().includes(q)));
    $('userCount').textContent = (q || status ? `${filtered.length} / ${list.length} 人` :
      `${list.length} 人 · ${list.filter(u => !u.enabled).length} 人停用`);
    $('adminRows').innerHTML = filtered.length ? `<table class="admin-table">
      <thead><tr><th>用户</th><th>身份</th><th>师生关系</th><th>实验数据</th><th>状态</th><th>操作</th></tr></thead>
      <tbody>${filtered.map(row).join('')}</tbody></table>` :
      `<div class="ud-empty">${list.length ? '没有符合条件的账号' : '暂无此类账号'}</div>`;
  }

  function row(u) {
    const self = u.id === getUser().id;
    const s = u.stats;
    const relation = u.role === 'MENTOR' ? `${students(u.id).length} 名学生` :
      u.mentorName ? '导师 · ' + esc(u.mentorName) : '—';
    return `<tr data-id="${u.id}" class="ud-${u.role}">
      <td><div class="ud-user"><span aria-hidden="true">${esc(Array.from(u.displayName || u.username)[0])}</span>
        <div><strong>${esc(u.displayName)}</strong> <small>@${esc(u.username)}</small>${self ? ' <em>本人</em>' : ''}
        <small class="ud-email">${esc(u.email || '未填写邮箱')}</small></div></div></td>
      <td><span class="ud-role">${esc(u.roleLabel)}</span></td>
      <td>${relation}</td>
      <td class="ud-stats">${s.projects} 课题 · ${s.versions} 版本<span>${s.branches} 分支 · ${s.tickets} 工单</span></td>
      <td><span class="ud-state ${u.enabled ? '' : 'off'}">${u.enabled ? '正常' : '已停用'}</span></td>
      <td class="admin-ops"><div>
        <button class="btn ghost" data-op="view" data-id="${u.id}">查看数据</button>
        ${self ? '' : `<button class="btn" data-op="role" data-id="${u.id}">身份权限</button>`}
        <button class="btn ghost" aria-label="${esc(u.displayName)}的更多操作" data-op="more" data-id="${u.id}">更多 ▾</button>
      </div></td></tr>`;
  }

  function act(btn) {
    const u = users.find(x => x.id === Number(btn.dataset.id));
    if (!u) return;
    if (btn.dataset.op === 'view') { close(); view(u); }
    if (btn.dataset.op === 'role') editRole(u);
    if (btn.dataset.op === 'more') account(u);
  }

  // 复用同一个提交入口，避免重复点击及晚到的响应关闭其他弹窗。
  function submitAction(fn, message) {
    const save = $('adminSave');
    const error = $('adminError');
    save.onclick = async () => {
      if (save.disabled) return;
      save.disabled = true;
      error.textContent = '';
      try {
        const result = await fn();
        if (!active()) return;
        if (save.isConnected) closeModal();
        toast(typeof message === 'function' ? message(result) : message, 'ok');
        await reload();
      } catch (e) {
        error.textContent = e.message;
        save.disabled = false;
        if (e.status === 403 || e.status === 409) reload();
      }
    };
  }

  function editRole(u) {
    const team = students(u.id);
    const mentors = users.filter(m => m.role === 'MENTOR' && m.enabled && m.id !== u.id);
    const options = '<option value="">请选择导师</option>' + mentors.map(m =>
      `<option value="${m.id}">${esc(m.displayName)}（@${esc(m.username)}）</option>`).join('');
    const labels = ['管理自己的课题、文档和工单', '可额外查看名下学生的实验进展', '可查看全部用户的数据并管理账号和身份'];
    modal('身份权限', `<div class="ud-target"><strong>${esc(u.displayName)}</strong> @${esc(u.username)} · 当前为${esc(u.roleLabel)}${u.enabled ? '' : '（已停用）'}</div>
      <fieldset class="ud-roles"><legend>选择身份</legend>
      ${roles.map((r,i) => `<label><input type="radio" name="newRole" value="${r.role}" ${u.role === r.role ? 'checked' : ''}>
        <b>${r.name}</b><span>${labels[i]}</span></label>`).join('')}</fieldset>
      <div class="field" id="studentField"><label>所属导师</label><select id="roleMentor">${options}</select></div>
      <div class="field" id="transferField"><label>为原有的 ${team.length} 名学生选择接收导师</label>
        <select id="transferMentor">${options}</select>
        <div class="desc">${team.map(s => esc(s.displayName) + (s.enabled ? '' : '（已停用）')).join('、')}</div></div>
      <div class="ud-impact" id="roleImpact" aria-live="polite"></div>
      <div class="auth-msg" id="adminError" role="alert"></div>`,
      '<button class="btn" data-close>取消</button><button id="adminSave" class="btn primary">确认变更</button>');
    const mentor = $('roleMentor'), transfer = $('transferMentor');
    const role = () => $('modalBody').querySelector('[name=newRole]:checked').value;
    if (u.mentorId) mentor.value = String(u.mentorId);
    const update = () => {
      const next = role();
      const needsMentor = next === 'STUDENT';
      const handover = team.length > 0 && next !== 'MENTOR';
      $('studentField').classList.toggle('hidden', !needsMentor);
      $('transferField').classList.toggle('hidden', !handover);
      const changed = next !== u.role || (needsMentor && Number(mentor.value) !== u.mentorId);
      $('adminSave').disabled = !changed || (needsMentor && !mentor.value) || (handover && !transfer.value);
      $('adminSave').textContent = next === u.role ? (needsMentor ? '确认更换导师' : '确认变更') :
        u.role === 'ADMIN' ? '收回管理员权限' : next === 'ADMIN' ? '授予管理员权限' :
        next === 'MENTOR' ? '授予导师权限' : '收回导师权限';
      let message = next !== u.role ? `收回${u.roleLabel}身份，授予${roleName(next)}身份。个人实验数据保留。` :
        needsMentor ? '更换导师后，原导师将无法继续查看该学生的数据。' : '选择新身份后，原身份的权限会一并收回。';
      if (next === 'ADMIN' && u.role !== next) message += '此账号将获得全部用户管理权限。';
      if ((handover || needsMentor) && !mentors.length) message = '暂无其他可用导师，请先创建或启用导师账号。';
      if (!u.enabled) message += '账号将保持停用。';
      $('roleImpact').textContent = message;
    };
    $('modalBody').querySelectorAll('select,input').forEach(el => el.onchange = update);
    update();
    submitAction(() => API.post(`/api/admin/users/${u.id}/role`, {
      currentRole: u.role, role: role(), mentorId: role() === 'STUDENT' ? Number(mentor.value) : null,
      transferMentorId: role() !== 'MENTOR' && team.length ? Number(transfer.value) : null,
    }), result => `${result.displayName} 的身份权限已更新（${result.roleLabel}）`);
  }

  function account(u) {
    const self = u.id === getUser().id;
    const path = `/api/admin/users/${u.id}`;
    const name = `${esc(u.displayName)}（@${esc(u.username)}）`;
    modal('账号管理', `<div class="ud-target">${name} · ${esc(u.roleLabel)}</div>
      <div class="ud-actions">
      <button class="btn" data-op="pwd">重置密码</button>
      ${self ? '<span class="muted">自己的管理员身份和访问权限受到保护。</span>' :
        `<button class="btn" data-op="toggle">${u.enabled ? '停用账号 · 暂停全部访问' : '启用账号 · 恢复身份权限'}</button>`}
      ${u.role !== 'ADMIN' ? '<button class="btn danger" data-op="del">删除账号及全部实验数据</button>' : ''}
      </div>`, '<button class="btn" data-close>关闭</button>');
    $('modalBody').querySelector('.ud-actions').onclick = e => {
      const action = e.target.dataset.op;
      if (!action) return;
      const pwd = action === 'pwd', del = action === 'del';
      const label = pwd ? '重置密码' : del ? '删除账号' : u.enabled ? '停用账号' : '启用账号';
      const desc = del ? '该账号和所有实验数据将永久删除，操作无法撤销。' :
        u.enabled ? '停用后无法继续访问系统，身份和实验数据会保留。' : '启用后将恢复当前身份对应的权限。';
      modal(label, `<p>${name}</p>${pwd ? '<div class="field"><label>新密码</label><input type="password" id="adminPassword" autocomplete="new-password" placeholder="6 至 64 位"></div>' : esc(desc)}
        <div class="auth-msg" id="adminError" role="alert"></div>`,
        `<button class="btn" data-close>取消</button><button id="adminSave" class="btn ${del ? 'danger' : 'primary'}">确认${label}</button>`);
      submitAction(() => pwd ? API.post(path + '/password', {password: $('adminPassword').value}) :
        del ? API.del(path) : API.post(path + '/enabled', {enabled: !u.enabled}), label + '成功');
    };
  }

  return { open, close, route, active, reset, reload };
};
