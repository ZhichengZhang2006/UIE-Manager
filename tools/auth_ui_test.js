// 用 CDP 驱动无头 Edge 验证：登录/注册/导师看学生/管理员/只读模式，并截图新功能界面。
const http = require('http');
const fs = require('fs');
const path = require('path');

const PORT = 9222;
const BASE = 'http://127.0.0.1:4318/';
const OUT = process.argv[2] || '.tmp_auth_ui';

function httpJson(url) {
  return new Promise((res, rej) => {
    http.get(url, (r) => {
      let b = '';
      r.on('data', (c) => (b += c));
      r.on('end', () => { try { res(JSON.parse(b)); } catch (e) { rej(e); } });
    }).on('error', rej);
  });
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  fs.mkdirSync(OUT, { recursive: true });

  let ws = null;
  for (let i = 0; i < 60; i++) {
    try {
      const list = await httpJson(`http://127.0.0.1:${PORT}/json/list`);
      const page = list.find((t) => t.type === 'page');
      if (page && page.webSocketDebuggerUrl) { ws = new WebSocket(page.webSocketDebuggerUrl); break; }
    } catch (e) { /* not ready */ }
    await sleep(500);
  }
  if (!ws) { console.error('NO_WS'); process.exit(1); }
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });

  let id = 0;
  const pending = new Map();
  ws.onmessage = (ev) => {
    const msg = JSON.parse(ev.data);
    if (msg.id && pending.has(msg.id)) {
      const { res, rej } = pending.get(msg.id);
      pending.delete(msg.id);
      msg.error ? rej(new Error(JSON.stringify(msg.error))) : res(msg.result);
    }
  };
  const send = (method, params = {}) => new Promise((res, rej) => {
    const myId = ++id;
    pending.set(myId, { res, rej });
    ws.send(JSON.stringify({ id: myId, method, params }));
  });
  const evalJs = async (expr) => {
    const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true });
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.text + ' ' + JSON.stringify(r.exceptionDetails.exception?.description || ''));
    return r.result.value;
  };
  const shoot = async (name, projName) => {
    const r = await send('Page.captureScreenshot', { format: 'png' });
    fs.writeFileSync(path.join(OUT, name + '.png'), Buffer.from(r.data, 'base64'));
    console.log('  shot', name);
  };

  await send('Page.enable');
  await send('Runtime.enable');
  await send('Emulation.setDeviceMetricsOverride', { width: 1600, height: 1000, deviceScaleFactor: 1, mobile: false });
  await send('Page.navigate', { url: BASE });
  await sleep(2600);

  const check = [];
  const assert = (name, cond, detail = '') => {
    check.push({ name, ok: !!cond, detail });
    console.log(`  ${cond ? 'PASS' : 'FAIL'}  ${name}${cond ? '' : '  ' + detail}`);
  };
  const login = async (u, p) => {
    await evalJs(`(() => {
      document.querySelector('#tabLogin').click();
      document.querySelector('#loginUser').value = ${JSON.stringify(u)};
      document.querySelector('#loginPass').value = ${JSON.stringify(p)};
      document.querySelector('#btnLogin').click();
    })()`);
    await sleep(1600);
  };
  const logout = async () => {
    await evalJs(`document.querySelector('#btnLogout').click()`);
    await sleep(900);
  };

  // ---- 1) 未登录：出现登录页 ----
  assert('未登录显示登录页', await evalJs(`!document.querySelector('#authScreen').classList.contains('hidden')`));
  assert('登录页有登录/注册两个页签', (await evalJs(`document.querySelectorAll('.auth-tab').length`)) === 2);
  await shoot('00-login', 'fig-login');

  // ---- 2) 学生登录 ----
  await login('wanghao', '123456');
  assert('学生登录后进入工作区', await evalJs(`document.querySelector('#authScreen').classList.contains('hidden')`));
  assert('顶栏显示当前用户与角色', (await evalJs(`document.querySelector('#userName').textContent`)).includes('王浩')
    && (await evalJs(`document.querySelector('#userRole').textContent`)).includes('学生'));
  assert('学生不显示“我的学生/用户管理”', await evalJs(`document.querySelector('#btnStudents').classList.contains('hidden') && document.querySelector('#btnAdmin').classList.contains('hidden')`));
  assert('学生看到自己的 3 个课题', (await evalJs(`document.querySelectorAll('#listProjects .item').length`)) === 3);
  await shoot('01-student-home');
  // 打开分支文档
  await evalJs(`document.querySelectorAll('#listProjects .item')[0].click()`);
  await sleep(700);
  await evalJs(`document.querySelectorAll('#listVersions .item')[0].click()`);
  await sleep(700);
  await evalJs(`document.querySelectorAll('#listBranches .item')[1].click()`);
  await sleep(1400);
  assert('分支文档正常渲染', (await evalJs(`document.querySelector('#docBody').innerHTML.length`)) > 500);
  await logout();
  assert('退出后回到登录页', await evalJs(`!document.querySelector('#authScreen').classList.contains('hidden')`));

  // ---- 3) 导师登录：我的学生 -> 查看进展 ----
  await login('zhangwei', '123456');
  assert('导师显示“我的学生”', !(await evalJs(`document.querySelector('#btnStudents').classList.contains('hidden')`)));
  assert('导师不显示“用户管理”', await evalJs(`document.querySelector('#btnAdmin').classList.contains('hidden')`));
  assert('导师自己的树有 1 个课题', (await evalJs(`document.querySelectorAll('#listProjects .item').length`)) === 1);
  await evalJs(`document.querySelector('#btnStudents').click()`);
  await sleep(1000);
  const cards = await evalJs(`document.querySelectorAll('.person-card').length`);
  assert('“我的学生”弹窗显示 2 位学生', cards === 2, 'cards=' + cards);
  await shoot('02-mentor-students', 'fig-mentor-students');
  await evalJs(`document.querySelector('[data-view]').click()`);
  await sleep(1300);
  assert('进入只读查看模式（出现提示条）', !(await evalJs(`document.querySelector('#viewAsBar').classList.contains('hidden')`)));
  assert('只读看到学生 3 个课题', (await evalJs(`document.querySelectorAll('#listProjects .item').length`)) === 3);
  assert('只读模式隐藏新建/编辑入口', await evalJs(`getComputedStyle(document.querySelector('#btnNewProject')).display === 'none'`));
  await shoot('03-view-as', 'fig-view-as');
  await evalJs(`document.querySelector('#btnBackToMine').click()`);
  await sleep(1200);
  assert('返回我的实验后恢复自己的 1 个课题', (await evalJs(`document.querySelectorAll('#listProjects .item').length`)) === 1
    && await evalJs(`document.querySelector('#viewAsBar').classList.contains('hidden')`));
  await logout();

  // ---- 4) 管理员：用户管理 ----
  await login('admin', 'admin123');
  assert('管理员显示“用户管理”', !(await evalJs(`document.querySelector('#btnAdmin').classList.contains('hidden')`)));
  await evalJs(`document.querySelector('#btnAdmin').click()`);
  await sleep(1100);
  const rows = await evalJs(`document.querySelectorAll('.admin-table tbody tr').length`);
  assert('用户管理列出 8 个账号', rows === 8, 'rows=' + rows);
  const txt = await evalJs(`document.querySelector('.admin-table').textContent`);
  assert('用户列表含导师/学生角色与状态', txt.includes('导师') && txt.includes('学生') && txt.includes('已停用'), txt.slice(0, 80));
  await shoot('04-admin-users', 'fig-admin-users');
  await evalJs(`document.querySelector('#modalClose').click()`);
  await logout();

  // ---- 5) 公开注册（学生挂在导师名下） ----
  await evalJs(`document.querySelector('#tabRegister').click()`);
  await sleep(900);
  assert('注册页有导师下拉且加载出 2 位导师', (await evalJs(`document.querySelectorAll('#regMentor option').length`)) === 3);
  await shoot('05-register', 'fig-register');
  const newName = 'uitest_' + String(Date.now()).slice(-6);
  await evalJs(`(() => {
    document.querySelector('#regUser').value = ${JSON.stringify(newName)};
    document.querySelector('#regName').value = '界面测试学生';
    document.querySelector('#regEmail').value = 'uitest@uie.local';
    const sel = document.querySelector('#regMentor');
    sel.value = [...sel.options].find(o => o.textContent.includes('李敏')).value;
    document.querySelector('#regPass').value = '123456';
    document.querySelector('#regPass2').value = '123456';
    document.querySelector('#btnRegister').click();
  })()`);
  await sleep(1600);
  assert('注册后自动登录并进入工作区', await evalJs(`document.querySelector('#authScreen').classList.contains('hidden')`));
  assert('新学生默认空课题树', (await evalJs(`document.querySelectorAll('#listProjects .item').length`)) === 0);
  const chip = await evalJs(`document.querySelector('#userChip').textContent`);
  assert('顶栏显示新学生名称与角色', chip.includes('界面测试学生') && chip.includes('学生'), chip);
  await shoot('06-register-new');
  await logout();

  console.log('');
  const failed = check.filter((c) => !c.ok);
  console.log(`通过 ${check.length - failed.length}，失败 ${failed.length}`);
  if (failed.length) { console.log('失败项:', failed.map((f) => f.name)); process.exit(1); }
  ws.close();
  process.exit(0);
})().catch((e) => { console.error('ERR', e.message); process.exit(1); });
