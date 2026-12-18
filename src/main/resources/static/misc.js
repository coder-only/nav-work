/* 易办公 · 公共信息：列表（按分类分组、公告置顶）/ 详情（Markdown）/ 编辑 / 分类管理 */
(function () {
  'use strict';

  var V = Nav.views;
  var $ = Nav.$, esc = Nav.esc, api = Nav.api, toast = Nav.toast;

  var NOTICE = '公告';
  var catsCache = [];

  /* ================= 列表（首页区块） ================= */
  var miscData = null, miscJson = '';

  var miscQ = '';

  function setMiscQ(v) {
    miscQ = (v || '').trim();
    var b = $('#miscList');
    if (b && miscData) { renderMisc(b, miscData.items, miscData.cats); }
  }

  function getMiscQ() { return miscQ; }

  function loadMisc() {
    var box = $('#miscList');
    if (!box) { return; }
    if (miscData) { renderMisc(box, miscData.items, miscData.cats); }
    api('/api/misc').then(function (d) {
      var items = d.items || [];
      var cats = d.categories || [];
      var json = JSON.stringify([items, cats]);
      if (json === miscJson) { return; }
      miscJson = json;
      miscData = { items: items, cats: cats };
      catsCache = cats;
      Nav.miscCats = cats;
      var b = $('#miscList');
      if (b) { renderMisc(b, items, cats); }
    }).catch(function (e) {
      if (miscData) { return; }
      var b = $('#miscList');
      if (b) { b.innerHTML = '<div class="empty"><b>无法加载</b>' + esc(e.message) + '</div>'; }
    });
  }

  function renderMisc(box, list, cats) {
    if (miscQ) {
      var q = miscQ.toLowerCase();
      list = (list || []).filter(function (m) {
        return (((m.title || '') + ' ' + (m.content || '') + ' ' + (m.category || '')).toLowerCase().indexOf(q) >= 0);
      });
      var hitNames = {};
      list.forEach(function (m) {
        var cn = (m.category && m.category.trim()) ? m.category.trim() : NOTICE;
        hitNames[cn] = 1;
      });
      cats = (cats || []).filter(function (c) { return hitNames[c.name]; });
      if (!list.length) {
        box.innerHTML = '<div class="empty"><b>没有匹配的内容</b></div>';
        return;
      }
    }
    if (!list.length && !cats.length) {
      box.innerHTML = '<div class="empty"><b>还没有内容</b>' +
        (Nav.isEdit() ? '点右上角「＋ 新建文档」发布公司公告、运维信息、基础设施说明等。' : '') + '</div>';
      return;
    }

    // 按分类表顺序分组（公告排最前），每条单独占一行
    var groups = {};
    var order = [];
    cats.forEach(function (c) { groups[c.name] = []; order.push(c.name); });
    list.forEach(function (m) {
      var c = (m.category && m.category.trim()) ? m.category.trim() : NOTICE;
      if (!groups[c]) { groups[c] = []; order.push(c); }
      groups[c].push(m);
    });

    box.innerHTML = '';
    order.forEach(function (c) {
      var arr = groups[c] || [];
      var sec = document.createElement('div');
      sec.className = 'misc-group' + (c === NOTICE ? ' is-notice' : '');
      sec.innerHTML = '<div class="group-head' + (c === NOTICE ? ' notice-head' : '') + '">' +
        '<h3>' + esc(c) + '</h3><span class="count">' + arr.length + '</span></div>';

      if (!arr.length) {
        var hint = document.createElement('div');
        hint.className = 'hint misc-empty';
        hint.textContent = '暂无内容';
        sec.appendChild(hint);
      }

      arr.forEach(function (m) {
        var a = document.createElement('a');
        a.className = 'misc-row' + (c === NOTICE ? ' notice' : '');
        a.href = '#/misc/' + m.id;
        a.innerHTML =
          (c === NOTICE ? '<span class="notice-tag">[公告]</span>' : '') +
          '<span class="mt">' + esc(stripHtml(m.title)) + '</span>' +
          '<span class="mm">' + esc(m.updatedBy || '') + ' · ' + esc(m.updatedAt || m.createdAt || '') + '</span>';
        sec.appendChild(a);
      });
      box.appendChild(sec);
    });
  }

  /* ================= 详情 ================= */
  V.miscDetail = function (el, params) {
    var id = params[0];
    el.innerHTML = '<p class="hint">加载中…</p>';
    api('/api/misc/' + id).then(function (d) {
      renderDetail(el, d.item);
    }).catch(function (e) {
      el.innerHTML = '<div class="empty"><b>无法加载</b>' + esc(e.message) + '</div>';
    });
  };

  function renderDetail(el, m) {
    var edit = Nav.isEdit();
    var isNotice = (m.category || '') === NOTICE;
    el.innerHTML = '';

    var head = document.createElement('div');
    head.className = 'page-head';
    head.innerHTML =
      '<h2>' + (isNotice ? '<span class="notice-tag">[公告]</span>' : '') + esc(m.title) + '</h2>' +
      '<span class="badge">' + esc(m.category || NOTICE) + '</span>' +
      '<span class="spacer"></span>' +
      '<button class="btn edit-only" id="btnMiscEdit">编辑</button>' +
      '<button class="btn btn-danger edit-only" id="btnMiscDel">删除</button>' +
      '<a class="btn btn-back btn-lg" href="#/nav">← 返回首页</a>';
    el.appendChild(head);

    var meta = document.createElement('p');
    meta.className = 'hint';
    meta.textContent = '最近更新：' + (m.updatedAt || m.createdAt || '-') + (m.updatedBy ? ' · ' + m.updatedBy : '');
    el.appendChild(meta);

    var panel = document.createElement('div');
    panel.className = 'panel';
    var raw = m.content || '';
    var html = /^\s*</.test(raw) ? sanitize(raw) : Nav.md(raw);
    panel.innerHTML = '<div class="md-body">' + html + '</div>';
    el.appendChild(panel);

    var b;
    if ((b = $('#btnMiscEdit'))) {
      b.onclick = function () { openMiscModal(m); };
    }
    if ((b = $('#btnMiscDel'))) {
      b.onclick = function () {
        Nav.confirmDlg('删除文档「' + m.title + '」？', function () {
          api('/api/misc/' + m.id, { method: 'DELETE' }).then(function () {
            toast('已删除');
            location.hash = '#/nav';
            Nav.route();
          }).catch(function (e) { toast(e.message, true); });
        }, { danger: true });
      };
    }
  }

  /* ================= 新建 / 编辑 ================= */
  function openMiscModal(item) {
    var cur = item || {};
    var ensure = function () {
      if (catsCache.length) { return Promise.resolve(catsCache); }
      return api('/api/misc').then(function (d) { catsCache = d.categories || []; Nav.miscCats = catsCache; return catsCache; });
    };
    ensure().then(function (cats) {
      var curCat = cur.category || NOTICE;
      var opts = cats.map(function (c) {
        return '<option value="' + esc(c.name) + '"' + (c.name === curCat ? ' selected' : '') + '>' + esc(c.name) + '</option>';
      }).join('');
      if (!opts) {
        opts = '<option value="' + NOTICE + '" selected>' + NOTICE + '</option>';
      }
      Nav.openModal({
        title: item ? '编辑文档' : '新建文档',
        wide: true,
        bodyHtml:
          '<div class="row">' +
            '<label class="field"><span>标题 <b>*</b></span><input id="msTitle" maxlength="80" value="' + esc(cur.title || '') + '" placeholder=""></label>' +
            '<label class="field"><span>分类 <b>*</b></span><select id="msCat">' + opts + '</select></label>' +
          '</div>' +
          '<div class="field"><span>正文</span>' +
            '<div id="msToolbar" class="ms-toolbar"></div>' +
            '<div id="msEditor" class="ms-editor"></div>' +
          '</div>' +
          '<p class="err" id="msErr" hidden></p>',
        actions: [
          { label: '取消', cls: 'ghost', onClick: Nav.closeModal },
          { label: '保存', cls: 'primary', onClick: function () { submitMisc(item); } }
        ],
        onMount: function () {
          setTimeout(function () { var t = $('#msTitle'); if (t) { t.focus(); } }, 60);
          initEditor(contentToHtml(cur.content || ''));
          Nav._modalClose = destroyEditor;
        }
      });
    }).catch(function (e) { toast(e.message, true); });
  }

  function submitMisc(item) {
    var title = $('#msTitle').value.trim();
    var errEl = $('#msErr');
    if (!title) { errEl.textContent = '请填写标题'; errEl.hidden = false; return; }
    var html = editor ? editor.getHtml() : '';
    var plain = html.replace(/<[^>]+>/g, '').replace(/&nbsp;/g, '').trim();
    if (!plain) { errEl.textContent = '请填写正文内容'; errEl.hidden = false; return; }
    var body = {
      title: title,
      category: $('#msCat').value,
      content: html
    };
    var req = item
      ? api('/api/misc/' + item.id, { method: 'PUT', body: body })
      : api('/api/misc', { method: 'POST', body: body });
    req.then(function (d) {
      destroyEditor();
      Nav.closeModal();
      toast(d.message || '已保存');
      Nav.route();
    }).catch(function (e) { errEl.textContent = e.message; errEl.hidden = false; });
  }

  /* ================= 富文本编辑器（wangEditor 5，本地 static/wangeditor） ================= */
  var editor = null;

  function destroyEditor() {
    try { if (editor) { editor.destroy(); } } catch (e) {}
    editor = null;
  }

  function stripHtml(s) {
    if (!s) { return ''; }
    var d = document.createElement('div');
    d.innerHTML = String(s);
    return (d.textContent || d.innerText || '').replace(/\s+/g, ' ').trim();
  }

    function contentToHtml(c) {
    if (!c) { return ''; }
    if (/^\s*</.test(c)) { return c; }
    return Nav.md ? Nav.md(c) : ('<p>' + esc(c) + '</p>');
  }

  function sanitize(html) {
    var div = document.createElement('div');
    div.innerHTML = html;
    var bad = div.querySelectorAll('script,iframe,object,embed,style,link,form');
    for (var i = 0; i < bad.length; i++) { bad[i].parentNode.removeChild(bad[i]); }
    var all = div.querySelectorAll('*');
    for (var j = 0; j < all.length; j++) {
      var el = all[j];
      var attrs = Array.prototype.slice.call(el.attributes);
      for (var k = 0; k < attrs.length; k++) {
        var n = attrs[k].name.toLowerCase();
        var v = (attrs[k].value || '').trim().toLowerCase();
        if (n.indexOf('on') === 0) { el.removeAttribute(attrs[k].name); }
        if ((n === 'href' || n === 'src') && v.indexOf('javascript:') === 0) { el.removeAttribute(attrs[k].name); }
      }
    }
    return div.innerHTML;
  }

  /** 通用富文本编辑器：toolbarSel / editorSel 为页面上的容器选择器，uploadServer 为图片上传接口 */
  function createRichEditor(toolbarSel, editorSel, html, uploadServer) {
    var E = window.wangEditor;
    if (!E) {
      return {
        getHtml: function () { return html || ''; },
        destroy: function () {}
      };
    }
    var cfg = {
      placeholder: '在这里写正文，可直接粘贴图片（Ctrl+V）…',
      MENU_CONF: {
        fontSize: { fontSizeList: ['12px', '14px', '16px', '18px', '22px', '28px'] },
        fontFamily: { fontFamilyList: ['宋体', '微软雅黑', '楷体', '仿宋', 'Arial', 'Times New Roman'] },
        uploadImage: {
          server: uploadServer,
          fieldName: 'file',
          maxFileSize: 10 * 1024 * 1024,
          allowedFileTypes: ['image/*'],
          customInsert: function (res, insertFn) {
            var d = (res && res.data) || {};
            if (d.url) { insertFn(d.url, d.alt || '', d.href || d.url); }
            else { toast((res && res.message) || '图片上传失败', true); }
          }
        }
      }
    };
    var ed = E.createEditor({ selector: editorSel, html: html || '', config: cfg });
    var tb = E.createToolbar({
      editor: ed,
      selector: toolbarSel,
      config: {
        toolbarKeys: ['fontFamily', 'fontSize', '|', 'bold', 'italic', 'underline', 'color', '|',
          'bulletedList', 'numberedList', '|', 'uploadImage', '|', 'undo', 'redo']
      }
    });
    return {
      getHtml: function () { return ed.getHtml(); },
      destroy: function () {
        try { tb.destroy(); } catch (e) {}
        try { ed.destroy(); } catch (e) {}
      }
    };
  }

  function initEditor(html) {
    editor = createRichEditor('#msToolbar', '#msEditor', html, '/api/misc/imgs');
    return editor;
  }

  Nav.createRichEditor = createRichEditor;
  Nav.stripHtml = stripHtml;
  Nav.sanitizeHtml = sanitize;
  Nav.contentToHtml = contentToHtml;

  Nav.loadMisc = loadMisc;
  Nav.setMiscQ = setMiscQ;
  Nav.getMiscQ = getMiscQ;
  Nav.openMiscModal = openMiscModal;
  Nav.openMiscCatsModal = openMiscCatsModal;
})();
