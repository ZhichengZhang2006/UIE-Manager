// 用 CDP 驱动无头 Edge：进入页面、点开课题/版本/分支，逐步截图并校验 DOM。
const http = require('http');
const fs = require('fs');
const path = require('path');

const PORT = 9222;
const BASE = 'http://127.0.0.1:4318/';
const OUT = process.argv[2] || '.tmp_shot';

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
    } catch (e) { /* 未就绪 */ }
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
    const r = await send('Runtime.evaluate', {
      expression: expr, returnByValue: true, awaitPromise: true,
    });
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.text + ' ' + JSON.stringify(r.exceptionDetails.exception?.description || ''));
    return r.result.value;
  };

  const shoot = async (name) => {
    const r = await send('Page.captureScreenshot', { format: 'png' });
    fs.writeFileSync(path.join(OUT, name + '.png'), Buffer.from(r.data, 'base64'));
    console.log('  shot', name);
  };

  await send('Page.enable');
  await send('Runtime.enable');
  await send('Emulation.setDeviceMetricsOverride', { width: 1600, height: 1000, deviceScaleFactor: 1, mobile: false });
  await send('Page.navigate', { url: BASE });
  await sleep(2500);

  const check = [];
  const assert = (name, cond, detail = '') => {
    check.push({ name, ok: !!cond, detail });
    console.log(`  ${cond ? 'PASS' : 'FAIL'}  ${name}${cond ? '' : '  ' + detail}`);
  };

  // 0. 多用户版：先以示例学生账号登录
  await evalJs(`(() => {
    const u = document.querySelector('#loginUser'), p = document.querySelector('#loginPass');
    if (u && p) {
      u.value = 'wanghao'; p.value = '123456';
      document.querySelector('#btnLogin').click();
    }
  })()`);
  await sleep(1900);

  // 1. 课题列表
  const projCount = await evalJs(`document.querySelectorAll('#listProjects .item').length`);
  assert('课题列表渲染 3 项', projCount === 3, 'got ' + projCount);
  assert('页脚显示 3 个课题', (await evalJs(`document.querySelector('#footProjects').textContent`)).includes('3'));
  await shoot('01-projects');

  // 2. 点第一个课题 -> 版本列展开
  await evalJs(`document.querySelectorAll('#listProjects .item')[0].click()`);
  await sleep(900);
  const verCount = await evalJs(`document.querySelectorAll('#listVersions .item').length`);
  assert('版本列表渲染 2 项', verCount === 2, 'got ' + verCount);
  await shoot('02-versions');

  // 3. 点第一个版本 -> 分支列
  await evalJs(`document.querySelectorAll('#listVersions .item')[0].click()`);
  await sleep(900);
  const brCount = await evalJs(`document.querySelectorAll('#listBranches .item').length`);
  assert('分支列表渲染 2 项', brCount === 2, 'got ' + brCount);
  await shoot('03-branches');

  // 4. 点第二个分支（散射感知）-> 打开文档
  await evalJs(`document.querySelectorAll('#listBranches .item')[1].click()`);
  await sleep(1400);
  const docVisible = await evalJs(`!document.querySelector('#docView').classList.contains('hidden')`);
  assert('文档视图可见', docVisible);
  const docHtml = await evalJs(`document.querySelector('#docBody').innerHTML.length`);
  assert('文档正文已渲染', docHtml > 500, 'len=' + docHtml);
  const hasTable = await evalJs(`document.querySelectorAll('#docBody table').length`);
  assert('Markdown 表格被渲染', hasTable > 0, 'tables=' + hasTable);
  const hasH2 = await evalJs(`document.querySelectorAll('#docBody h2').length`);
  assert('Markdown 标题被渲染', hasH2 > 0, 'h2=' + hasH2);
  const hasCode = await evalJs(`document.querySelectorAll('#docBody pre').length`);
  assert('代码块被渲染', hasCode > 0, 'pre=' + hasCode);
  await shoot('04-doc');

  // 5. 左侧列表应显示分支标题与指标
  const branchText = await evalJs(`document.querySelector('#listBranches').textContent`);
  assert('分支列表含指标数值', branchText.includes('29.06') || branchText.includes('PSNR'), branchText.slice(0, 120));

  // 6. 搜索
  await evalJs(`(() => { const el = document.querySelector('#searchInput'); if (el) { el.value='散射'; el.dispatchEvent(new Event('input',{bubbles:true})); return 'ok'; } return 'no-input'; })()`);
  await sleep(1200);
  const overlay = await evalJs(`document.querySelectorAll('#searchResults .sr-item, #searchResults .item, #searchResults > div').length`);
  assert('搜索面板出现结果', overlay > 0, 'hits=' + overlay);
  await shoot('05-search');

  console.log('');
  const failed = check.filter((c) => !c.ok);
  console.log(`通过 ${check.length - failed.length}，失败 ${failed.length}`);
  if (failed.length) { console.log('失败项:', failed.map((f) => f.name)); process.exit(1); }
  ws.close();
  process.exit(0);
})().catch((e) => { console.error('ERR', e.message); process.exit(1); });
