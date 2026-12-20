// 原型自检：用 JSDOM 驱动 prototype.html 的真实脚本，逐项断言页面/形态/交互。
// 用法（仓库根）：node docs/archive/ui-flat-redesign/.proto-qa.js docs/archive/ui-flat-redesign/prototype.html
// 依赖：jsdom（不入库、不放进仓库）。先在仓库外临时目录安装并设置 NODE_PATH：
//   npm install --prefix "$env:TEMP\protoqa_deps" jsdom
//   $env:NODE_PATH="$env:TEMP\protoqa_deps\node_modules"
// 退出码：0 = 全部断言通过且无脚本错误；1 = 有断言失败或 jsdom/页面脚本错误。
const fs = require('fs');
const { JSDOM, VirtualConsole } = require('jsdom');

const htmlPath = process.argv[2] || 'docs/archive/ui-flat-redesign/prototype.html';
const html = fs.readFileSync(htmlPath, 'utf8');
const errs = [];
const fails = [];
let passed = 0;
function check(name, cond, detail) {
  if (cond) { passed++; console.log('PASS ' + name + (detail ? ' — ' + detail : '')); }
  else {
    fails.push(name);
    console.log('FAIL ' + name + (detail ? ' — ' + detail : ''));
  }
}

const vc = new VirtualConsole();
vc.on('jsdomError', e => errs.push('jsdomError: ' + e.message));
vc.on('error', (...a) => errs.push('console.error: ' + a.join(' ')));
const dom = new JSDOM(html, { runScripts: 'dangerously', pretendToBeVisual: true, url: 'http://localhost/', virtualConsole: vc });
const w = dom.window, d = w.document;
w.addEventListener('error', e => errs.push('window.error: ' + (e.message || e.error)));

setTimeout(() => {
  try {
    const set = (k, v) => w.eval(`state.${k}=${JSON.stringify(v)}`);

    // 16 页：都能渲染、有 .f、首焦点落在 .page 内
    const pages = ['home', 'library', 'nowplaying', 'mine', 'queue', 'settings', 'server', 'album', 'artist',
      'playlist', 'equalizer', 'netdisk', 'weather', 'playstats', 'quickpick', 'metadata'];
    const badPages = [];
    for (const p of pages) {
      set('page', p); set('search', false); w.eval('render()');
      const page = d.querySelector('.page');
      const f = page ? page.querySelectorAll('.f').length : 0;
      const a = d.activeElement;
      const inPage = !!(page && a && page.contains(a));
      if (!page || f === 0 || !inPage) badPages.push(`${p}(page=${!!page},f=${f},inPage=${inPage})`);
    }
    check(`16 页全部渲染且首焦点在页内`, badPages.length === 0, badPages.join(' ') || pages.length + ' 页');

    // 三形态
    const modeInfo = {};
    for (const m of ['tv', 'land', 'port']) {
      set('mode', m); set('page', 'home'); w.eval('render()');
      const dev = d.getElementById('device');
      modeInfo[m] = {
        cls: dev.className, size: dev.style.width + 'x' + dev.style.height,
        page: !!d.querySelector('.page'), topnav: !!d.querySelector('.topnav'),
        ptop: !!d.querySelector('.ptop'), pbnav: !!d.querySelector('.pbnav'),
      };
    }
    check('tv 1280x720 + topnav，无 ptop/pbnav',
      modeInfo.tv.size === '1280pxx720px' && modeInfo.tv.topnav && !modeInfo.tv.ptop && !modeInfo.tv.pbnav,
      JSON.stringify(modeInfo.tv));
    check('land 960x432 + topnav，无 ptop/pbnav',
      modeInfo.land.size === '960pxx432px' && modeInfo.land.topnav && !modeInfo.land.ptop && !modeInfo.land.pbnav,
      JSON.stringify(modeInfo.land));
    check('port 390x844 + ptop/pbnav，无 topnav',
      modeInfo.port.size === '390pxx844px' && !modeInfo.port.topnav && modeInfo.port.ptop && modeInfo.port.pbnav,
      JSON.stringify(modeInfo.port));

    // 顶栏导航点击
    set('mode', 'tv'); set('page', 'home'); w.eval('render()');
    const libBtn = [...d.querySelectorAll('.nav-i')].find(b => b.textContent === '曲库');
    libBtn.click();
    check('顶栏点击「曲库」→ page=library', w.eval('state.page') === 'library', 'page=' + w.eval('state.page'));
    check('顶栏点击后 active=曲库', (d.querySelector('.nav-i.on') || {}).textContent === '曲库');

    // 搜索弹层：打开、焦点、Esc 关闭
    d.querySelector('[data-search]').click();
    check('搜索点击 → state.search=true', w.eval('state.search') === true);
    check('搜索弹层含 input 且聚焦', !!d.querySelector('.search input') && d.activeElement.tagName === 'INPUT', 'focus=' + (d.activeElement && d.activeElement.tagName));
    d.dispatchEvent(new w.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    check('Esc → state.search=false', w.eval('state.search') === false);

    // CSS token 已定义
    const cs = w.getComputedStyle(d.documentElement);
    const tokKeys = ['--s0', '--s1', '--s2', '--line', '--pri', '--ink', '--meta'];
    const tokVals = tokKeys.map(k => [k, cs.getPropertyValue(k).trim()]);
    const missingTok = tokVals.filter(([, v]) => !v).map(([k]) => k);
    check('CSS token 全部有值', missingTok.length === 0, missingTok.join(',') || tokVals.map(([k, v]) => k + '=' + v).join(' '));

    // 图标引用 + 侧栏页数
    const missingRefs = [...new Set([...d.querySelectorAll('use')].map(u => u.getAttribute('href')).filter(h => h && !d.querySelector(h)))];
    check('无缺失 <use> 引用', missingRefs.length === 0, JSON.stringify(missingRefs));
    check('侧栏含 16 页', d.querySelectorAll('#pageNav button').length === 16, String(d.querySelectorAll('#pageNav button').length));

    // 设置 12 分区：每区有卡片/行；缓存页 4 个统计卡且仅缓存页有
    set('mode', 'tv'); set('page', 'settings');
    const secs = ['general', 'playback', 'lyrics', 'visual', 'photo', 'sources', 'download', 'cache', 'network', 'data', 'about', 'logs'];
    const emptySecs = [];
    const statsBySec = {};
    for (const sec of secs) {
      set('set', sec); w.eval('render()');
      const cards = d.querySelectorAll('.set-main .setcard').length;
      const rows = d.querySelectorAll('.set-main .srow').length;
      const stats = d.querySelectorAll('.set-main .kpi').length;
      statsBySec[sec] = stats;
      if (cards === 0 || rows === 0) emptySecs.push(`${sec}(cards=${cards},rows=${rows})`);
    }
    check('设置 12 分区均有卡片与行', emptySecs.length === 0, emptySecs.join(' ') || String(secs.length) + ' 区');
    check('缓存页 4 个统计卡', statsBySec.cache === 4, 'stats=' + statsBySec.cache);
    check('其余 11 区无统计卡', secs.filter(s => s !== 'cache').every(s => statsBySec[s] === 0));

    // 发现：播放全部
    set('page', 'library'); set('lib', 'discover'); set('query', ''); w.eval('render()');
    check('发现页有「播放全部」', !![...d.querySelectorAll('.tool .btn')].find(b => b.textContent.includes('播放全部')));

    // 搜索词过滤
    set('lib', 'song'); set('query', '谭'); w.eval('render()');
    const qRows = d.querySelectorAll('.page .row').length;
    check('搜索词过滤：有结果行 + 横幅', qRows > 0 && !!d.querySelector('.searchbanner'), `rows=${qRows}`);

    // 来源全关：空态 + 横幅
    set('sources', []); w.eval('render()');
    check('来源全关：空态 + 横幅', !!d.querySelector('.empty') && !!d.querySelector('.searchbanner'));
    set('sources', ['local', 'network', 'netdisk']); set('query', ''); w.eval('render()');

    // 竖屏播放页：无 MiniPlayer、有 npbar
    set('mode', 'port'); set('page', 'nowplaying'); w.eval('render()');
    check('竖屏播放页：无 MiniPlayer、有底栏',
      !d.querySelector('.mini') && !!d.querySelector('.npbar'), 'mini=' + !!d.querySelector('.mini') + ' npbar=' + !!d.querySelector('.npbar'));
    check('竖屏播放页：无 T1 行（T1 不显示）', d.querySelectorAll('.page .t1').length === 0, 't1=' + d.querySelectorAll('.page .t1').length);

    // 我的：竖屏/电视头图按钮数
    set('page', 'mine'); w.eval('render()');
    const portMineBtns = d.querySelectorAll('.ph .ibtn').length;
    set('mode', 'tv'); set('page', 'mine'); w.eval('render()');
    const tvMineBtns = d.querySelectorAll('.ph .ibtn').length;
    check('我的页头图按钮两形态一致', portMineBtns === tvMineBtns, `port=${portMineBtns} tv=${tvMineBtns}`);

    // 队列：不再有「长按 OK」提示
    set('mode', 'tv'); set('page', 'queue'); w.eval('render()');
    check('队列无「长按 OK」提示', !d.body.textContent.includes('长按 OK'));

    // 搜索弹层：只输入/来源/最近/关闭，无结果节点
    set('search', true); w.eval('render()');
    const resCount = d.querySelectorAll('.search .res').length;
    const chipCount = d.querySelectorAll('.search .chip').length;
    const recentCount = d.querySelectorAll('.search .hist .chip').length;
    check('搜索弹层无结果节点', resCount === 0, 'res=' + resCount);
    check('搜索弹层有来源 chip + 最近记录', chipCount > 0 && recentCount > 0, `chips=${chipCount} recent=${recentCount}`);

    // 来源 chip 可切换
    const srcChip = d.querySelector('[data-src="local"]');
    srcChip.click();
    check('来源 chip 点击可切换（关闭）', w.eval('state.sources.length') === 2 && !srcChip.classList.contains('on'), 'len=' + w.eval('state.sources.length'));
    srcChip.click();
    check('来源 chip 再点击恢复', w.eval('state.sources.length') === 3 && srcChip.classList.contains('on'), 'len=' + w.eval('state.sources.length'));

    // 提交搜索 → 落曲库歌曲 tab
    const inp = d.querySelector('.search input');
    inp.value = 'Beyond';
    d.querySelector('[data-search-submit]').click();
    const sub = { page: w.eval('state.page'), lib: w.eval('state.lib'), q: w.eval('state.query'),
      banner: !!d.querySelector('.searchbanner'), rows: d.querySelectorAll('.page .row').length };
    check('提交搜索 → 曲库歌曲 tab + 横幅 + 结果行',
      sub.page === 'library' && sub.lib === 'song' && sub.q === 'Beyond' && sub.banner && sub.rows > 0,
      JSON.stringify(sub));
    set('search', false);

    // 缓存页首焦点
    set('mode', 'tv'); set('page', 'settings'); set('set', 'cache'); w.eval('render()');
    const cacheFocus = String(d.activeElement.textContent).trim();
    check('缓存页首焦点=当前分区项', cacheFocus.startsWith('缓存'), cacheFocus.slice(0, 12));

    // 曲库 tab 计数 + A-Z 索引
    set('page', 'library'); set('query', ''); set('lib', 'album'); w.eval('render()');
    const tabCounts = [...d.querySelectorAll('.tabs .cnt')].map(x => x.textContent).join(',');
    const azNoQuery = !!d.querySelector('.az');
    set('lib', 'song'); set('query', '谭'); w.eval('render()');
    const queryCounts = [...d.querySelectorAll('.tabs .cnt')].map(x => x.textContent).join(',');
    const azQuery = !!d.querySelector('.az');
    check('曲库 tab 计数非空 + 无搜索词显示 A-Z', tabCounts.length > 0 && azNoQuery, `counts=${tabCounts}`);
    check('搜索态 tab 计数非空 + 隐藏 A-Z', queryCounts.length > 0 && !azQuery, `counts=${queryCounts}`);
  } catch (e) {
    errs.push('qa exception: ' + (e && e.stack || e));
  }

  check('jsdom / 页面脚本零错误', errs.length === 0, errs.join(' | '));
  const ok = fails.length === 0 && errs.length === 0;
  console.log(`\n${ok ? 'OK' : 'FAILED'} — ${passed} passed, ${fails.length} failed, ${errs.length} errors`);
  if (errs.length) console.log('ERRORS ' + JSON.stringify(errs));
  process.exitCode = ok ? 0 : 1;
}, 400);
