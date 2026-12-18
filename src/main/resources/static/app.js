/* 易办公 · 核心：公共工具 / 路由 / 登录 / 办公导航 / 快速登记查询 */
window.Nav = (function () {
  'use strict';

  var PALETTE = ['#2f5fe0', '#7a5cf0', '#0f9488', '#d97706', '#c2410c',
                 '#be123c', '#0369a1', '#4b5563', '#15803d', '#9333ea', '#b45309', '#0e7490'];

  var state = {
    loggedIn: false,
    operator: null,
    name: null,
    mode: (function () {
      try { return localStorage.getItem('nav_mode') || 'preview'; } catch (e) { return 'preview'; }
    })(),
    categories: [],
    items: [],
    q: '',
    editing: null,
    color: ''
  };

  function isEdit() { return state.loggedIn && state.mode === 'edit'; }

  function setMode(m) {
    state.mode = m;
    try { localStorage.setItem('nav_mode', m); } catch (e) {}
    renderTop();
    route();
  }

  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  function esc(s) {
    return String(s == null ? '' : s)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function isSafeUrl(u) { return /^https?:\/\//i.test(String(u || '')); }

  function hashColor(seed) {
    var s = String(seed || '');
    var h = 0;
    for (var i = 0; i < s.length; i++) { h = (h * 31 + s.charCodeAt(i)) % 100000; }
    return PALETTE[h % PALETTE.length];
  }

  function fmtSize(n) {
    n = Number(n || 0);
    if (n < 1024) { return n + ' B'; }
    if (n < 1048576) { return (n / 1024).toFixed(1) + ' KB'; }
    if (n < 1073741824) { return (n / 1048576).toFixed(1) + ' MB'; }
    return (n / 1073741824).toFixed(2) + ' GB';
  }

  var toastTimer = null;
  function toast(msg, bad) {
    var t = $('#toast');
    t.textContent = msg;
    t.className = 'toast' + (bad ? ' bad' : '');
    t.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { t.hidden = true; }, 2400);
  }

  function api(path, opts) {
    opts = opts || {};
    var cfg = { method: opts.method || 'GET', credentials: 'same-origin', headers: { 'Content-Type': 'application/json' } };
    if (opts.body !== undefined) { cfg.body = JSON.stringify(opts.body); }
    return fetch(path, cfg).then(function (res) {
      return res.json().catch(function () { return {}; }).then(function (data) {
        if (!res.ok) {
          if (res.status === 401 && state.loggedIn) { state.loggedIn = false; state.operator = null; state.name = null; renderAuth('login'); }
          var err = new Error(data.message || ('请求失败（' + res.status + '）'));
          err.status = res.status;
          throw err;
        }
        return data;
      });
    });
  }

  /* ---------------- 弹窗 ---------------- */
  var MODAL_MAIN = { root: '#modal', dialog: '#dialog', title: '#modalTitle', body: '#modalBody', foot: '#modalFoot' };
  var MODAL_SUB = { root: '#modal2', dialog: '#dialog2', title: '#modal2Title', body: '#modal2Body', foot: '#modal2Foot' };

  var BTN_CLS_MAP = {
    'primary': 'btn-add',
    'ghost': '',
    'btn-upload solid': 'btn-upload solid',
    'btn-danger': 'btn-danger',
    'btn-query': 'btn-query',
    'btn-warning-solid': 'btn-download'
  };

  function renderModal(ids, opts) {
    $(ids.title).textContent = opts.title || '';
    $(ids.body).innerHTML = opts.bodyHtml || '';
    var foot = $(ids.foot);
    foot.innerHTML = '';
    (opts.actions || []).forEach(function (a) {
      var b = document.createElement('button');
      var raw = a.cls || '';
      b.className = 'btn ' + (Object.prototype.hasOwnProperty.call(BTN_CLS_MAP, raw) ? BTN_CLS_MAP[raw] : raw);
      b.textContent = a.label;
      b.onclick = function () { if (a.onClick) { a.onClick(); } };
      foot.appendChild(b);
    });
    var dlg = $(ids.dialog);
    dlg.classList.toggle('wide', !!opts.wide);
    dlg.classList.toggle('sm', !!opts.small);
    $(ids.root).hidden = false;
    if (opts.onMount) { opts.onMount($(ids.body)); }
  }

  function openModal(opts) { renderModal(MODAL_MAIN, opts); }
  function closeModal() {
    var m = $('#modal');
    if (m) { m.hidden = true; }
    if (Nav._modalClose) {
      try { Nav._modalClose(); } catch (e) {}
      Nav._modalClose = null;
    }
  }
  function openSubModal(opts) { renderModal(MODAL_SUB, opts); }
  function closeSubModal() { var m = $('#modal2'); if (m) { m.hidden = true; } }

  /** 主子弹窗：主弹窗开着就叠在它上面，否则就用主弹窗 */
  function modalLayer() {
    var m = $('#modal');
    if (m && !m.hidden) { return { ids: MODAL_SUB, close: closeSubModal }; }
    return { ids: MODAL_MAIN, close: closeModal };
  }

  /* ---------------- 自定义弹窗：确认 / 输入（替代浏览器原生 confirm / prompt） ---------------- */
  function confirmDlg(message, onOk, opts) {
    opts = opts || {};
    var layer = modalLayer();
    renderModal(layer.ids, {
      title: opts.title || '请确认',
      small: true,
      bodyHtml: '<p class="confirm-msg">' + esc(message).replace(/\n/g, '<br>') + '</p>',
      actions: [
        { label: opts.cancelLabel || '取消', cls: 'ghost', onClick: layer.close },
        { label: opts.okLabel || '确定', cls: opts.danger ? 'btn-danger' : 'primary', onClick: function () {
          layer.close();
          if (onOk) { onOk(); }
        } }
      ]
    });
  }

  function promptDlg(opts) {
    opts = opts || {};
    var layer = modalLayer();
    var inp = null, err = null;
    renderModal(layer.ids, {
      title: opts.title || '请输入',
      small: true,
      bodyHtml:
        (opts.hint ? '<p class="hint">' + esc(opts.hint) + '</p>' : '') +
        '<label class="field"><span>' + esc(opts.label || '') + '</span>' +
        '<input id="pdInput" maxlength="' + (opts.maxlength || 60) + '" value="' + esc(opts.value || '') + '" placeholder="' + esc(opts.placeholder || '') + '"></label>' +
        '<p class="err" id="pdErr" hidden></p>',
      actions: [
        { label: opts.cancelLabel || '取消', cls: 'ghost', onClick: function () {
          layer.close();
          if (opts.onCancel) { opts.onCancel(); }
        } },
        { label: opts.okLabel || '确定', cls: 'primary', onClick: function () {
          var v = (inp ? inp.value : '').trim();
          if (!v) {
            if (err) { err.textContent = opts.emptyMsg || '请填写内容'; err.hidden = false; }
            return;
          }
          if (opts.onOk) { opts.onOk(v); }
        } }
      ],
      onMount: function (b) {
        inp = b.querySelector('#pdInput');
        err = b.querySelector('#pdErr');
        setTimeout(function () { if (inp) { inp.focus(); inp.select(); } }, 60);
        if (inp) {
          inp.addEventListener('keydown', function (e) {
            if (e.key === 'Enter') {
              e.preventDefault();
              var btns = b.parentNode.querySelectorAll('.dialog-foot .btn');
              if (btns.length) { btns[btns.length - 1].click(); }
            }
          });
        }
      }
    });
  }

  /* ---------------- 登录 / 注册 / 忘记密码（整页） ---------------- */
  function renderAuth(tab) {
    tab = tab || 'login';
    var el = $('#view');
    el.className = 'view view-auth';
    document.body.classList.remove('body-home');
    document.body.classList.add('body-auth');
    el.innerHTML =
      '<div class="auth-card">' +
        '<div class="auth-brand">' +
          '<div class="logo">易</div>' +
          '<div><h1>易办公</h1><p>公司内部办公导航与资料库</p></div>' +
        '</div>' +
        '<div class="auth-tabs">' +
          '<button data-tab="login" class="' + (tab === 'login' ? 'on' : '') + '">登录</button>' +
          '<button data-tab="register" class="' + (tab === 'register' ? 'on' : '') + '">注册</button>' +
          '<button data-tab="forgot" class="' + (tab === 'forgot' ? 'on' : '') + '">忘记密码</button>' +
        '</div>' +
        '<div id="authForm"></div>' +
      '</div>';
    $$('.auth-tabs button').forEach(function (b) {
      b.onclick = function () { renderAuth(b.dataset.tab); };
    });
    renderAuthForm(tab);
  }

  function renderAuthForm(tab) {
    var box = $('#authForm');
    if (!box) { return; }
    var passLabel = tab === 'forgot' ? '新密码' : '密码';
    var btnLabel = tab === 'login' ? '登录' : (tab === 'register' ? '注册并登录' : '重置密码');
    box.innerHTML =
      '<div class="auth-form">' +
        (tab === 'register'
          ? '<label class="field"><span>姓名</span><input id="auName" maxlength="30" ></label>'
          : '') +
        '<label class="field"><span>用户名</span>' +
          '<input id="auUser" maxlength="30" autocomplete="username" placeholder="' +
            '请输入用户名' + '"></label>' +
        '<label class="field"><span>' + passLabel + '</span>' +
          '<input id="auPass" type="password" maxlength="64" autocomplete="' +
            (tab === 'login' ? 'current-password' : 'new-password') + '" ></label>' +
        '<p class="err" id="auErr" hidden></p>' +
        '<button class="btn btn-add auth-btn" id="auSubmit">' + btnLabel + '</button>' +

      '</div>';
    $('#auSubmit').onclick = function () { authSubmit(tab); };
    var pass = $('#auPass');
    var user = $('#auUser');
    pass.addEventListener('keydown', function (e) { if (e.key === 'Enter') { authSubmit(tab); } });
    user.addEventListener('keydown', function (e) { if (e.key === 'Enter' && pass.value) { authSubmit(tab); } });
    setTimeout(function () { user.focus(); }, 60);
  }

  function authSubmit(tab) {
    var u = ($('#auUser').value || '').trim();
    var p = $('#auPass').value || '';
    var nameEl = $('#auName');
    var nm = nameEl ? nameEl.value.trim() : '';
    var errEl = $('#auErr');
    if (tab === 'register') {
      if (!nm) { errEl.textContent = '请填写姓名'; errEl.hidden = false; return; }
      if (nm.length < 2) { errEl.textContent = '姓名至少 2 个字'; errEl.hidden = false; return; }
    }
    if (!u) { errEl.textContent = '请输入用户名'; errEl.hidden = false; return; }
    if (!p) { errEl.textContent = '请输入密码'; errEl.hidden = false; return; }
    var btn = $('#auSubmit');
    if (btn) { btn.disabled = true; }
    var url = tab === 'login' ? '/api/login' : (tab === 'register' ? '/api/register' : '/api/forgot');
    var body = tab === 'forgot'
      ? { username: u, newPassword: p }
      : (tab === 'register' ? { username: u, name: nm, password: p } : { username: u, password: p });
    api(url, { method: 'POST', body: body }).then(function (d) {
      if (tab === 'forgot') {
        toast(d.message || '密码已重置，请重新登录');
        renderAuth('login');
        return;
      }
      state.loggedIn = true;
      state.operator = u;
      state.name = d.name || nm || u;
      state.mode = 'preview';
      try { localStorage.setItem('nav_mode', 'preview'); } catch (e2) {}
      document.body.classList.remove('body-auth');
      toast(tab === 'login' ? '登录成功' : '注册成功');
      renderTop();
      location.hash = '#/nav';
      route();
    }).catch(function (e) {
      errEl.textContent = e.message;
      errEl.hidden = false;
      if (btn) { btn.disabled = false; }
    });
  }

  function openLogin() {
    openModal({
      title: '维护登录',
      small: true,
      bodyHtml:
        '<p class="hint">登录后可维护导航、项目资料与杂项文档。浏览和快速登记无需登录。</p>' +
        '<label class="field"><span>账号</span><input id="lgUser" value="admin" autocomplete="username"></label>' +
        '<label class="field"><span>口令</span><input id="lgPass" type="password" autocomplete="current-password"></label>' +
        '<p class="err" id="lgErr" hidden></p>',
      actions: [
        { label: '取消', cls: 'ghost', onClick: closeModal },
        { label: '登录', cls: 'primary', onClick: doLogin }
      ],
      onMount: function () {
        setTimeout(function () { var p = $('#lgPass'); if (p) { p.focus(); } }, 60);
        var p = $('#lgPass');
        if (p) { p.addEventListener('keydown', function (e) { if (e.key === 'Enter') { doLogin(); } }); }
      }
    });
  }

  function doLogin() {
    var u = $('#lgUser').value.trim();
    var p = $('#lgPass').value;
    var errEl = $('#lgErr');
    if (!u || !p) { errEl.textContent = '请填写账号和口令'; errEl.hidden = false; return; }
    var btn = $('#modalFoot .btn.primary');
    if (btn) { btn.disabled = true; }
    api('/api/login', { method: 'POST', body: { username: u, password: p } })
      .then(function () {
        state.loggedIn = true;
        state.operator = u;
        state.mode = 'preview';
        closeModal();
        toast('登录成功');
        renderTop();
        route();
      })
      .catch(function (e) { errEl.textContent = e.message; errEl.hidden = false; })
      .then(function () { if (btn) { btn.disabled = false; } });
  }

  function doLogout() {
    api('/api/logout', { method: 'POST' }).then(function () {
      state.loggedIn = false;
      state.operator = null;
      state.name = null;
      toast('已退出');
      renderTop();
      renderAuth('login');
    });
  }

  /* ---------------- 顶栏 ---------------- */
  function renderTop() {
    var box = $('#topActions');
    var html = '';
    if (state.loggedIn) {
      html += '<span class="mode-switch" title="编辑模式可维护内容；预览模式只浏览">' +
        '<button data-mode="preview" class="' + (state.mode === 'preview' ? 'on' : '') + '">预览模式</button>' +
        '<button data-mode="edit" class="' + (state.mode === 'edit' ? 'on' : '') + '">编辑模式</button>' +
        '</span>';
      html += '<span class="who">◉ ' + esc(state.name || state.operator || 'admin') + '</span>';
      html += '<button class="btn" id="btnLogout">退出</button>';
    } else {
      html = '';
    }
    box.innerHTML = html;
    var b;
    if ((b = $('#btnLogin'))) { b.onclick = openLogin; }
    if ((b = $('#btnLogout'))) { b.onclick = doLogout; }
    $$('.mode-switch button').forEach(function (btn) {
      btn.onclick = function () { setMode(btn.dataset.mode); };
    });
    document.body.classList.toggle('mode-edit', isEdit());
    document.body.classList.toggle('mode-preview', !isEdit());
    renderMainNav();
  }

  /* ---------------- 顶栏一级导航 ---------------- */
  function renderMainNav() {
    var box = $('#mainNav');
    if (!box) { return; }
    if (!state.loggedIn) { box.innerHTML = ''; return; }
    var h = location.hash || '#/nav';
    var isAdmin = h.indexOf('#/admin') === 0;
    box.innerHTML =
      '<a href="#/nav" class="' + (isAdmin ? '' : 'on') + '">首页</a>' +
      '<a href="#/admin" class="' + (isAdmin ? 'on' : '') + '">后台</a>';
  }

  /* ---------------- 路由 ---------------- */
  var views = {};

  function parseHash() {
    var h = location.hash || '#/nav';
    var m;
    if ((m = h.match(/^#\/projects\/(\d+)$/))) { return { name: 'projectDetail', params: [m[1]] }; }
    if ((m = h.match(/^#\/misc\/(\d+)$/))) { return { name: 'miscDetail', params: [m[1]] }; }
    if ((m = h.match(/^#\/knowledge\/(\d+)$/))) { return { name: 'knowledgeDetail', params: [m[1]] }; }
    if (h.indexOf('#/admin') === 0) { return { name: 'admin', params: [] }; }
    return { name: 'nav', params: [] };
  }

  function route() {
    if (!state.loggedIn) { return; }
    var r = parseHash();
    renderMainNav();
    var el = $('#view');
    el.className = 'view';
    document.body.classList.remove('body-home');
    el.innerHTML = '';
    var fn = views[r.name];
    if (!fn) { el.innerHTML = '<div class="empty">页面不存在</div>'; return; }
    try {
      fn(el, r.params);
    } catch (e) {
      el.innerHTML = '<div class="empty"><b>出错了</b>' + esc(e.message) + '</div>';
    }
    window.scrollTo(0, 0);
  }

  /* ================= 办公导航 ================= */
  function renderNav(el) {
    var edit = isEdit();
    el.className = 'view view-home';
    document.body.classList.add('body-home');
    el.innerHTML =
      '<div class="home-layout">' +
        // 左上：办公导航（独立滚动）
        '<aside class="home-col home-left">' +
          '<div class="sec-head">' +
            '<h2><span class="sec-badge nav">导</span>办公导航</h2>' +
            '<span class="spacer"></span>' +
            '<button class="btn edit-only" id="btnNavCats">管理分类</button>' +
            '<button class="btn btn-add edit-only" id="btnNavAdd">＋ 新增导航</button>' +
          '</div>' +
          '<div class="search sec-search">' +
            '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>' +
            '<input id="navQ" type="search" placeholder="搜索名称、地址或备注…" value="' + esc(state.q) + '">' +
          '</div>' +
          '<div id="navBoard"></div>' +
        '</aside>' +
        // 右上：项目收纳（独立滚动）
        '<section class="home-col home-right">' +
          '<div class="sec-head">' +
            '<h2><span class="sec-badge proj">项</span>项目收纳</h2>' +
            '<span class="spacer"></span>' +
            '<button class="btn btn-add preview-only" id="btnContactAdd">＋ 快速登记</button>' +
            '<button class="btn btn-query preview-only" id="btnContactSearch">快速查询</button>' +
            '<button class="btn btn-add edit-only" id="btnProjAdd">＋ 新建项目</button>' +
          '</div>' +
          '<div class="search sec-search">' +
            '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>' +
            '<input id="projQ" type="search" placeholder="搜索项目名称或描述…" value="' + esc(Nav.getProjQ ? Nav.getProjQ() : '') + '">' +
          '</div>' +
          '<div id="projList"><p class="hint">加载中…</p></div>' +
        '</section>' +
        // 下 1/3：左 公共信息 / 右 知识分享记录
        '<section class="home-col home-bottom">' +
          '<div class="home-split">' +
            '<div class="home-split-col">' +
              '<div class="sec-head">' +
                '<h2><span class="sec-badge misc">公</span>公共信息</h2>' +
                '<span class="spacer"></span>' +
                '<button class="btn edit-only" id="btnMiscCats">管理分类</button>' +
                '<button class="btn btn-add edit-only" id="btnMiscAdd">＋ 新建文档</button>' +
              '</div>' +
              '<div class="search sec-search">' +
                '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>' +
                '<input id="miscQ" type="search" placeholder="搜索标题或正文…" value="' + esc(Nav.getMiscQ ? Nav.getMiscQ() : '') + '">' +
              '</div>' +
              '<div id="miscList" class="misc-list"><p class="hint">加载中…</p></div>' +
            '</div>' +
            '<div class="home-split-col">' +
              '<div class="sec-head">' +
                '<h2><span class="sec-badge know">识</span>知识分享记录</h2>' +
                '<span class="spacer"></span>' +
                '<button class="btn btn-add edit-only" id="btnKnowAdd">＋ 新建分享</button>' +
              '</div>' +
              '<div class="search sec-search">' +
                '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>' +
                '<input id="knowQ" type="search" placeholder="搜索标题、内容或备注…" value="' + esc(Nav.getKnowQ ? Nav.getKnowQ() : '') + '">' +
              '</div>' +
              '<div id="knowList" class="know-list"><p class="hint">加载中…</p></div>' +
            '</div>' +
          '</div>' +
        '</section>' +
      '</div>';

    var b;
    if ((b = $('#btnContactAdd'))) { b.onclick = openContactAdd; }
    if ((b = $('#btnContactSearch'))) { b.onclick = openContactSearch; }
    if ((b = $('#btnNavCats'))) { b.onclick = openNavCatsModal; }
    if ((b = $('#btnNavAdd'))) { b.onclick = function () { openEditItem(null); }; }
    if ((b = $('#btnProjAdd'))) { b.onclick = function () { if (Nav.openProjectModal) { Nav.openProjectModal(null); } }; }
    if ((b = $('#btnMiscAdd'))) { b.onclick = function () { if (Nav.openMiscModal) { Nav.openMiscModal(null); } }; }
    if ((b = $('#btnMiscCats'))) { b.onclick = function () { if (Nav.openMiscCatsModal) { Nav.openMiscCatsModal(); } }; }
    if ((b = $('#btnKnowAdd'))) { b.onclick = function () { if (Nav.openKnowledgeModal) { Nav.openKnowledgeModal(null); } }; }

    var q = $('#navQ');
    if (q) { q.addEventListener('input', function () { state.q = q.value; renderNavItems(); }); }
    var pq = $('#projQ');
    if (pq) { pq.addEventListener('input', function () { if (Nav.setProjQ) { Nav.setProjQ(pq.value); } }); }
    var mq = $('#miscQ');
    if (mq) { mq.addEventListener('input', function () { if (Nav.setMiscQ) { Nav.setMiscQ(mq.value); } }); }
    var kq = $('#knowQ');
    if (kq) { kq.addEventListener('input', function () { if (Nav.setKnowQ) { Nav.setKnowQ(kq.value); } }); }

    loadNavData();
    if (Nav.loadProjects) { Nav.loadProjects(); }
    if (Nav.loadMisc) { Nav.loadMisc(); }
    if (Nav.loadKnowledge) { Nav.loadKnowledge(); }
  }

  var navJson = '';
  function loadNavData() {
    // 已有数据先同步渲染（切换预览/编辑模式时不闪烁），再静默刷新
    if (state.categories.length || state.items.length) { renderNavItems(); }
    return api('/api/data').then(function (d) {
      var cats = d.categories || [];
      var items = d.items || [];
      var json = JSON.stringify([cats, items]);
      if (json === navJson) { return; }
      navJson = json;
      state.categories = cats;
      state.items = items;
      renderNavItems();
    }).catch(function (e) {
      if (state.categories.length || state.items.length) { return; }
      var b = $('#navBoard');
      if (b) { b.innerHTML = '<div class="empty"><b>无法加载数据</b>' + esc(e.message) + '</div>'; }
    });
  }

  function renderNavItems() {
    var board = $('#navBoard');
    if (!board) { return; }
    var q = state.q.trim().toLowerCase();
    function hit(it) {
      if (!q) { return true; }
      return (it.name + ' ' + it.url + ' ' + (it.remark || '')).toLowerCase().indexOf(q) >= 0;
    }

    var groups = [];
    state.categories.forEach(function (c) {
      var list = state.items.filter(function (i) { return i.categoryId === c.id && hit(i); });
      if (!list.length && q) { return; }
      groups.push({ id: c.id, name: c.name, items: list, cat: c });
    });
    var orphan = state.items.filter(function (i) { return i.categoryId == null && hit(i); });
    if (orphan.length) { groups.push({ id: null, name: '未分类', items: orphan, cat: null }); }

    board.innerHTML = '';
    if (!groups.length) {
      var hasAny = state.items.length > 0;
      board.innerHTML = '<div class="empty"><b>' +
        (q ? '没有匹配「' + esc(state.q) + '」的链接' : (hasAny ? '暂无可见分类' : '还没有添加任何链接')) +
        '</b>' + (isEdit() ? '点「＋ 新增」开始添加。' : '') + '</div>';
      return;
    }

    groups.forEach(function (g) {
      var sec = document.createElement('section');
      sec.className = 'group';
      var head = document.createElement('div');
      head.className = 'group-head';
      head.innerHTML = '<h3>' + esc(g.name) + '</h3><span class="count">' + g.items.length + '</span><span class="spacer"></span>';

      sec.appendChild(head);

      var grid = document.createElement('div');
      grid.className = 'grid';
      g.items.forEach(function (it) { grid.appendChild(navCardEl(it)); });
      if (g.items.length === 0) {
        var emptyHint = document.createElement('div');
        emptyHint.className = 'hint';
        emptyHint.style.padding = '2px 2px 8px';
        emptyHint.textContent = '暂无链接';
        grid.appendChild(emptyHint);
      }
      sec.appendChild(grid);
      board.appendChild(sec);
    });
  }

  function iconTxtWidth(s) {
    var w = 0;
    for (var i = 0; i < s.length; i++) {
      w += (s.charCodeAt(i) > 0x2E80) ? 2 : 1;
    }
    return w;
  }

  function iconTextOf(it) {
    if (it.iconText) { return it.iconText; }
    var n = String(it.name || '?').trim();
    if (!n) { return '?'; }
    var m = n.match(/^[A-Za-z0-9]+/);
    if (m) { return m[0].slice(0, 2).toUpperCase(); }
    return Array.from(n).slice(0, 1).join('');
  }

  function hostOf(u) {
    try { var a = document.createElement('a'); a.href = u; return a.host || u; } catch (e) { return u; }
  }

  function navCardEl(it) {
    var el = document.createElement('a');
    el.className = 'card';
    el.dataset.id = it.id;
    var safe = isSafeUrl(it.url);
    el.href = safe ? it.url : '#';
    el.target = '_blank';
    el.rel = 'noopener noreferrer';
    el.draggable = isEdit();

    var color = it.iconColor || hashColor(it.name + it.id);
    var sub = it.remark || hostOf(it.url);
    el.title = it.name + (it.remark ? '\n' + it.remark : '') + '\n' + it.url;

    el.innerHTML =
      '<span class="icon" style="--c:' + esc(color) + '">' + esc(iconTextOf(it)) + '</span>' +
      '<span class="meta"><span class="name">' + esc(it.name) + '</span>' +
      '<span class="sub">' + esc(sub) + '</span></span>';

    if (isEdit()) {
      var tools = document.createElement('span');
      tools.className = 'tools';
      var be = document.createElement('button');
      be.className = 'btn sm';
      be.textContent = '编辑';
      be.onclick = function (e) { e.preventDefault(); e.stopPropagation(); openEditItem(it); };
      var bd = document.createElement('button');
      bd.className = 'btn btn-danger sm del';
      bd.textContent = '删除';
      bd.onclick = function (e) { e.preventDefault(); e.stopPropagation(); deleteItem(it); };
      tools.appendChild(be);
      tools.appendChild(bd);
      el.appendChild(tools);
    }

    el.addEventListener('click', function (e) {
      if (!safe) { e.preventDefault(); toast('该地址格式不合法，请在维护模式中修正', true); return; }
      try { fetch('/api/items/' + it.id + '/click', { method: 'POST', keepalive: true }); } catch (err) {}
    });

    if (isEdit()) {
      el.addEventListener('dragstart', function (e) {
        el.classList.add('dragging');
        e.dataTransfer.effectAllowed = 'move';
        try { e.dataTransfer.setData('text/plain', String(it.id)); } catch (err) {}
      });
      el.addEventListener('dragend', function () {
        el.classList.remove('dragging');
        $$('.card.drag-over').forEach(function (n) { n.classList.remove('drag-over'); });
      });
      el.addEventListener('dragover', function (e) { e.preventDefault(); el.classList.add('drag-over'); });
      el.addEventListener('dragleave', function () { el.classList.remove('drag-over'); });
      el.addEventListener('drop', function (e) {
        e.preventDefault();
        el.classList.remove('drag-over');
        var dragEl = $('.card.dragging');
        if (!dragEl || dragEl === el) { return; }
        if (dragEl.parentNode !== el.parentNode) { toast('只能在同一分类内调整顺序', true); return; }
        var r = el.getBoundingClientRect();
        var after = (e.clientX - r.left) > r.width / 2;
        el.parentNode.insertBefore(dragEl, after ? el.nextSibling : el);
        saveOrder(el.parentNode);
      });
    }
    return el;
  }

  function saveOrder(grid) {
    var ids = $$('.card', grid).map(function (n) { return Number(n.dataset.id); });
    api('/api/items/reorder', { method: 'POST', body: { ids: ids } }).then(function () {
      ids.forEach(function (id, idx) {
        var it = state.items.filter(function (x) { return x.id === id; })[0];
        if (it) { it.sortNo = (idx + 1) * 10; }
      });
      state.items.sort(function (a, b) { return (a.sortNo || 0) - (b.sortNo || 0); });
      toast('顺序已保存');
    }).catch(function (e) { toast(e.message, true); });
  }

  /* ---------------- 导航条目增删改 ---------------- */
  function openEditItem(it, presetCatId) {
    state.editing = it || null;
    state.color = it && it.iconColor ? it.iconColor : '';

    var catOpts = '<option value="">未分类</option>' + state.categories.map(function (c) {
      return '<option value="' + c.id + '">' + esc(c.name) + '</option>';
    }).join('');
    var cur = it ? (it.categoryId == null ? '' : String(it.categoryId)) : (presetCatId == null ? '' : String(presetCatId));

    openModal({
      title: it ? '编辑导航' : '新增导航',
      bodyHtml:
        '<label class="field"><span>名称 <b>*</b></span><input id="edName" maxlength="60" value="' + esc(it ? it.name : '') + '"></label>' +
        '<label class="field"><span>地址 <b>*</b></span><input id="edUrl" maxlength="900" value="' + esc(it ? it.url : '') + '"></label>' +
        '<div class="row">' +
          '<label class="field"><span>分类</span><select id="edCat">' + catOpts + '</select></label>' +
          '<label class="field"><span>图标文字</span><input id="edIconText" maxlength="6" value="' + esc(it ? (it.iconText || '') : '') + '"></label>' +
        '</div>' +
        '<label class="field"><span>备注</span><textarea id="edRemark" class="remark-area" rows="2" maxlength="400">' + esc(it ? (it.remark || '') : '') + '</textarea></label>' +
        '<div class="field"><span>图标颜色</span><div class="colors" id="edColors"></div></div>',
      actions: [
        { label: '取消', cls: 'ghost', onClick: closeModal },
        { label: '保存', cls: 'primary', onClick: submitItem }
      ],
      onMount: function (body) {
        body.querySelector('#edCat').value = cur;
        renderColors();
        setTimeout(function () { var n = $('#edName'); if (n) { n.focus(); } }, 60);
      }
    });
  }

  function renderColors() {
    var box = $('#edColors');
    if (!box) { return; }
    box.innerHTML = '';
    var opts = [''].concat(PALETTE);
    opts.forEach(function (c) {
      var b = document.createElement('button');
      b.type = 'button';
      if (c) { b.style.background = c; } else { b.style.background = 'linear-gradient(135deg,#cbd5e1,#94a3b8)'; b.title = '自动配色'; }
      b.className = state.color === c ? 'on' : '';
      b.onclick = function () { state.color = c; renderColors(); };
      box.appendChild(b);
    });
  }

  function submitItem() {
    var name = $('#edName').value.trim();
    var url = $('#edUrl').value.trim();
    if (!name) { toast('请填写名称', true); return; }
    if (!url) { toast('请填写地址', true); return; }
    if (url.indexOf('://') < 0) { url = 'http://' + url; }
    if (!isSafeUrl(url)) { toast('地址必须以 http:// 或 https:// 开头', true); return; }
    var iconTxt = $('#edIconText').value.trim();
    if (iconTxtWidth(iconTxt) > 4) { toast('图标文字最多 2 个汉字或 4 个英文字母', true); return; }
    var catVal = $('#edCat').value;
    var body = {
      categoryId: catVal === '' ? null : Number(catVal),
      name: name,
      url: url,
      remark: $('#edRemark').value.trim(),
      iconText: $('#edIconText').value.trim(),
      iconColor: state.color || ''
    };
    var req = state.editing
      ? api('/api/items/' + state.editing.id, { method: 'PUT', body: body })
      : api('/api/items', { method: 'POST', body: body });
    req.then(function (d) {
      closeModal();
      toast(d.message || '已保存');
      loadNavData();
    }).catch(function (e) { toast(e.message, true); });
  }

  function deleteItem(it) {
    confirmDlg('把「' + it.name + '」移入回收站？\n进入回收站后仍可恢复。', function () {
      api('/api/items/' + it.id, { method: 'DELETE' }).then(function (d) {
        toast(d.message || '已删除');
        loadNavData();
      }).catch(function (e) { toast(e.message, true); });
    }, { danger: true });
  }

  /* ---------------- 管理导航分类 ---------------- */
  function openNavCatsModal() {
    openModal({
      title: '管理导航分类',
      bodyHtml:
        
        '<div id="navCatList" class="list"><p class="hint">加载中…</p></div>' +
        '<div class="row" style="margin-top:14px;grid-template-columns:1fr 130px">' +
          '<input id="navCatNew" maxlength="30" placeholder="输入新分类名称" class="plain-input">' +
          '<button class="btn btn-add" id="navCatAddBtn">＋ 添加分类</button>' +
        '</div>',
      actions: [{ label: '关闭', cls: 'ghost', onClick: closeModal }],
      onMount: function (body) {
        loadNavCats(body);
        var btn = body.querySelector('#navCatAddBtn');
        var inp = body.querySelector('#navCatNew');
        btn.onclick = function () {
          var name = inp.value.trim();
          if (!name) { toast('请输入分类名称', true); return; }
          api('/api/categories', { method: 'POST', body: { name: name } }).then(function () {
            inp.value = '';
            toast('已添加分类');
            loadNavCats(body);
            loadNavData();
          }).catch(function (e) { toast(e.message, true); });
        };
        inp.addEventListener('keydown', function (e) { if (e.key === 'Enter') { btn.click(); } });
      }
    });
  }

  function loadNavCats(body) {
    var box = body.querySelector('#navCatList');
    if (!box) { return; }
    api('/api/data').then(function (d) {
      var cats = d.categories || [];
      if (!cats.length) { box.innerHTML = '<p class="hint">暂无分类</p>'; return; }
      box.innerHTML = '';
      cats.forEach(function (c) {
        var row = document.createElement('div');
        row.className = 'list-row';
        row.innerHTML = '<span class="grow"><span class="t">' + esc(c.name) + '</span></span>';
        var acts = document.createElement('span');
        acts.className = 'acts';
        var be = document.createElement('button');
        be.className = 'btn sm';
        be.textContent = '改名';
        be.onclick = function () {
          promptDlg({
            title: '分类改名',
            label: '分类名称',
            value: c.name,
            maxlength: 30,
            okLabel: '保存',
            onOk: function (nn) {
              api('/api/categories/' + c.id, { method: 'PUT', body: { name: nn } })
                .then(function () {
                  closeSubModal();
                  toast('已保存');
                  loadNavCats(body);
                  loadNavData();
                })
                .catch(function (e) { toast(e.message, true); });
            }
          });
        };
        var bd = document.createElement('button');
        bd.className = 'btn btn-danger sm';
        bd.textContent = '删除';
        bd.onclick = function () {
          confirmDlg('删除分类「' + c.name + '」？\n（只有分类下没有链接时才能删除）', function () {
            api('/api/categories/' + c.id, { method: 'DELETE' }).then(function (d2) {
              toast(d2.message || '已删除');
              loadNavCats(body);
              loadNavData();
            }).catch(function (e) { toast(e.message, true); });
          }, { danger: true });
        };
        acts.appendChild(be);
        acts.appendChild(bd);
        row.appendChild(acts);
        box.appendChild(row);
      });
    }).catch(function (e) { box.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; });
  }

  function newCategory() {
    promptDlg({
      title: '新建分类',
      label: '分类名称',
      placeholder: '例如：财务系统',
      maxlength: 30,
      okLabel: '添加',
      emptyMsg: '请填写分类名称',
      onOk: function (name) {
        api('/api/categories', { method: 'POST', body: { name: name } }).then(function () {
          closeModal();
          toast('已添加分类');
          loadNavData();
        }).catch(function (e) { toast(e.message, true); });
      }
    });
  }

  function renameCategory(cat) {
    promptDlg({
      title: '分类改名',
      label: '分类名称',
      value: cat.name,
      maxlength: 30,
      okLabel: '保存',
      onOk: function (name) {
        api('/api/categories/' + cat.id, { method: 'PUT', body: { name: name } }).then(function () {
          closeModal();
          toast('已保存');
          loadNavData();
        }).catch(function (e) { toast(e.message, true); });
      }
    });
  }

  function deleteCategory(cat) {
    confirmDlg('删除分类「' + cat.name + '」？\n（只有分类下没有链接时才能删除）', function () {
      api('/api/categories/' + cat.id, { method: 'DELETE' }).then(function (d) {
        toast(d.message || '已删除');
        loadNavData();
      }).catch(function (e) { toast(e.message, true); });
    }, { danger: true });
  }

  /* ---------------- 回收站 / 记录 ---------------- */
  function openTrash() {
    openModal({
      title: '回收站',
      bodyHtml: '<p class="hint">加载中…</p>',
      onMount: function (body) {
        api('/api/trash').then(function (d) {
          var list = d.items || [];
          if (!list.length) { body.innerHTML = '<p class="hint">回收站是空的。</p>'; return; }
          var wrap = document.createElement('div');
          wrap.className = 'list';
          list.forEach(function (it) {
            var row = document.createElement('div');
            row.className = 'list-row';
            row.innerHTML = '<span class="grow"><span class="t">' + esc(it.name) + '</span>' +
              '<span class="d">' + esc(it.url) + ' · 删除于 ' + esc(it.updatedAt || '-') + '</span></span>';
            var acts = document.createElement('span');
            acts.className = 'acts';
            var b1 = document.createElement('button');
            b1.className = 'btn sm';
            b1.textContent = '恢复';
            b1.onclick = function () {
              api('/api/items/' + it.id + '/restore', { method: 'POST' }).then(function () {
                toast('已恢复'); openTrash(); loadNavData();
              }).catch(function (e) { toast(e.message, true); });
            };
            var b2 = document.createElement('button');
            b2.className = 'btn btn-danger sm';
            b2.textContent = '彻底删除';
            b2.onclick = function () {
              confirmDlg('彻底删除「' + it.name + '」？此操作不可恢复。', function () {
                api('/api/items/' + it.id + '/purge', { method: 'DELETE' }).then(function () {
                  toast('已彻底删除'); openTrash();
                }).catch(function (e) { toast(e.message, true); });
              }, { danger: true });
            };
            acts.appendChild(b1); acts.appendChild(b2);
            row.appendChild(acts);
            wrap.appendChild(row);
          });
          body.innerHTML = '';
          body.appendChild(wrap);
        }).catch(function (e) { body.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; });
      }
    });
  }

  function openAudit() {
    openModal({
      title: '最近操作',
      wide: true,
      bodyHtml: '<p class="hint">加载中…</p>',
      onMount: function (body) {
        api('/api/audit').then(function (d) {
          var logs = d.logs || [];
          if (!logs.length) { body.innerHTML = '<p class="hint">暂无操作记录。</p>'; return; }
          var wrap = document.createElement('div');
          logs.forEach(function (g) {
            var row = document.createElement('div');
            row.className = 'audit-row';
            var cls = (g.action === 'DELETE' || g.action === 'PURGE') ? 'tag d' : 'tag';
            row.innerHTML = '<span class="' + cls + '">' + esc(g.action) + '</span>' +
              '<span class="body">' + esc(g.detail || '') + ' <span class="dim">— ' + esc(g.operator || '?') + '</span></span>' +
              '<span class="time">' + esc(g.createdAt || '') + '</span>';
            wrap.appendChild(row);
          });
          body.innerHTML = '';
          body.appendChild(wrap);
        }).catch(function (e) { body.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; });
      }
    });
  }

  /* ---------------- 快速登记 / 快速查询 ---------------- */
  function openContactAdd() {
    api('/api/projects').then(function (d) {
      var projects = (d.projects || []).filter(function (p) { return !p.deleted; });
      if (!projects.length) {
        toast('还没有项目，请先到「项目」页新建项目', true);
        return;
      }
      var opts = projects.map(function (p) {
        return '<option value="' + p.id + '">' + esc(p.name) + '</option>';
      }).join('');
      openModal({
        title: '快速登记 · 第三方对接人',
        bodyHtml:
          
          '<label class="field"><span>所属项目 <b>*</b></span><select id="caProj">' + opts + '</select></label>' +
          '<label class="field"><span>姓名 <b>*</b></span><input id="caName" maxlength="20" placeholder=""></label>' +
          '<label class="field"><span>手机号 <b>*</b></span><input id="caPhone" maxlength="20" placeholder=""></label>' +
          '<label class="field"><span>备注</span><textarea id="caRemark" class="remark-area" rows="2" maxlength="150"></textarea></label>' +
          '<p class="err" id="caErr" hidden></p>',
        actions: [
          { label: '取消', cls: 'ghost', onClick: closeModal },
          { label: '登记', cls: 'primary', onClick: submitContact }
        ],
        onMount: function () { setTimeout(function () { var n = $('#caName'); if (n) { n.focus(); } }, 60); }
      });
    }).catch(function (e) { toast(e.message, true); });
  }

  function submitContact() {
    var pid = $('#caProj').value;
    var name = $('#caName').value.trim();
    var phone = $('#caPhone').value.trim();
    var remark = $('#caRemark').value.trim();
    var errEl = $('#caErr');
    if (!name) { errEl.textContent = '请填写姓名'; errEl.hidden = false; return; }
    if (!phone) { errEl.textContent = '请填写手机号'; errEl.hidden = false; return; }
    if (!/^[0-9+\-\s]{5,20}$/.test(phone)) { errEl.textContent = '手机号格式不正确'; errEl.hidden = false; return; }
    var btn = $('#modalFoot .btn.primary');
    if (btn) { btn.disabled = true; }
    api('/api/contacts', {
      method: 'POST',
      body: { projectId: Number(pid), name: name, phone: phone, remark: remark }
    }).then(function (d) {
      closeModal();
      toast(d.message || '登记成功');
    }).catch(function (e) {
      errEl.textContent = e.message; errEl.hidden = false;
    }).then(function () { if (btn) { btn.disabled = false; } });
  }

  function openContactSearch() {
    openModal({
      title: '快速查询 · 对接人',
      wide: true,
      bodyHtml:
        '<div style="display:flex;gap:8px;margin-bottom:12px">' +
          '<input id="csQ" placeholder="输入姓名、手机号或项目名搜索" style="flex:1;height:36px;padding:0 11px;border:1px solid var(--line);border-radius:9px;background:var(--panel-2);color:var(--text);font-size:13px;outline:none">' +
          '<button class="btn btn-query" id="csBtn">查询</button>' +
        '</div>' +
        '<div id="csList" class="list"></div>',
      onMount: function (body) {
        var inp = body.querySelector('#csQ');
        var btn = body.querySelector('#csBtn');
        function go() { doContactSearch(inp.value); }
        btn.onclick = go;
        inp.addEventListener('keydown', function (e) { if (e.key === 'Enter') { go(); } });
        doContactSearch('');
        setTimeout(function () { inp.focus(); }, 60);
      }
    });
  }

  function doContactSearch(q) {
    var box = $('#csList');
    if (!box) { return; }
    box.innerHTML = '<p class="hint">查询中…</p>';
    api('/api/contacts?q=' + encodeURIComponent(q || '')).then(function (d) {
      var list = d.contacts || [];
      if (!list.length) {
        box.innerHTML = '<p class="hint">' + (q ? '没有找到匹配的对接人。' : '还没有登记记录。') + '</p>';
        return;
      }
      box.innerHTML = '';
      list.forEach(function (c) {
        var row = document.createElement('div');
        row.className = 'list-row';
        row.innerHTML =
          '<span class="grow">' +
            '<span class="t">' + esc(c.name) + ' <span class="badge">' + esc(c.projectName || '未知项目') + '</span></span>' +
            '<span class="d">' + esc(c.phone) + (c.remark ? ' · ' + esc(c.remark) : '') + ' · ' + esc(c.createdAt || '') + ' 登记</span>' +
          '</span>';
        if (isEdit()) {
          var acts = document.createElement('span');
          acts.className = 'acts';
          var b = document.createElement('button');
          b.className = 'btn btn-danger sm';
          b.textContent = '删除';
          b.onclick = function () {
            confirmDlg('删除这条登记记录？', function () {
              api('/api/contacts/' + c.id, { method: 'DELETE' }).then(function () {
                toast('已删除'); doContactSearch(q);
              }).catch(function (e) { toast(e.message, true); });
            }, { danger: true });
          };
          acts.appendChild(b);
          row.appendChild(acts);
        }
        box.appendChild(row);
      });
    }).catch(function (e) { box.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; });
  }

  /* ---------------- 初始化 ---------------- */
  views.nav = renderNav;

  function init() {
    // 顶栏 logo 点击回首页
    $$('[data-close-tab]').forEach(function (a) {
      a.addEventListener('click', function () { if (location.hash === '#/nav') { route(); } });
    });

    var modal = $('#modal');
    if (modal) {
      modal.addEventListener('mousedown', function (e) { if (e.target === modal) { closeModal(); } });
    }
    var modal2 = $('#modal2');
    if (modal2) {
      modal2.addEventListener('mousedown', function (e) { if (e.target === modal2) { closeSubModal(); } });
    }
    var mc = $('#modalClose');
    if (mc) { mc.onclick = closeModal; }
    var mc2 = $('#modal2Close');
    if (mc2) { mc2.onclick = closeSubModal; }
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') {
        if ($('#modal2') && !$('#modal2').hidden) { closeSubModal(); } else { closeModal(); }
      }
      if (e.key === '/' && document.activeElement && document.activeElement.tagName !== 'INPUT' && document.activeElement.tagName !== 'TEXTAREA') {
        var q = $('#navQ');
        if (q) { e.preventDefault(); q.focus(); }
      }
    });

    window.addEventListener('hashchange', route);

    api('/api/session').then(function (d) {
      state.loggedIn = !!d.loggedIn;
      state.operator = d.username || null;
      state.name = d.name || d.username || null;
    }).catch(function () {}).then(function () {
      renderTop();
      if (!state.loggedIn) {
        renderAuth('login');
        return;
      }
      route();
    });
  }

  return {
    state: state,
    $: $, $$: $$,
    esc: esc, api: api, toast: toast, fmtSize: fmtSize,
    hashColor: hashColor,
    openModal: openModal, closeModal: closeModal,
    confirmDlg: confirmDlg, promptDlg: promptDlg, closeSubModal: closeSubModal,
    views: views,
    route: route,
    renderTop: renderTop,
    renderMainNav: renderMainNav,
    renderNavItems: renderNavItems,
    loadNavData: loadNavData,
    openLogin: openLogin,
    renderAuth: renderAuth,
    isEdit: isEdit,
    setMode: setMode,
    init: init
  };
})();
