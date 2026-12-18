/* 易办公 · 项目：列表 / 详情（两列）/ 补充信息 / 文档上传预览 */
(function () {
  'use strict';

  var V = Nav.views;
  var $ = Nav.$, esc = Nav.esc, api = Nav.api, toast = Nav.toast;

  /* 简单 Markdown 渲染 + 轻量 HTML 清洗（只允许安全标签） */
  Nav.md = function (text) {
    var raw = String(text == null ? '' : text);
    if (!window.marked) { return '<pre>' + esc(raw) + '</pre>'; }
    var html;
    try {
      html = window.marked.parse(raw, { gfm: true, breaks: true });
    } catch (e) {
      return '<pre>' + esc(raw) + '</pre>';
    }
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
  };

  /* ================= 项目列表（首页区块） ================= */
  var projCache = null, projJson = '';
  var PROJ_PAGE = 4;
  var projQ = '', projPage = 1;

  function setProjQ(v) {
    projQ = (v || '').trim();
    projPage = 1;
    var b = $('#projList');
    if (b && projCache) { renderProjects(b, projCache); }
  }

  function getProjQ() { return projQ; }

  function loadProjects() {
    var box = $('#projList');
    if (!box) { return; }
    if (projCache) { renderProjects(box, projCache); }
    api('/api/projects').then(function (d) {
      var list = d.projects || [];
      var json = JSON.stringify(list);
      if (json === projJson) { return; }
      projJson = json;
      projCache = list;
      var b = $('#projList');
      if (b) { renderProjects(b, projCache); }
    }).catch(function (e) {
      if (projCache) { return; }
      var b = $('#projList');
      if (b) { b.innerHTML = '<div class="empty"><b>无法加载</b>' + esc(e.message) + '</div>'; }
    });
  }

  function renderProjects(box, list) {
    var all = list || [];
    if (projQ) {
      var q = projQ.toLowerCase();
      all = all.filter(function (p) {
        return (((p.name || '') + ' ' + (p.summary || '') + ' ' + (p.gitUrl || '') + ' ' + (p.status || '')).toLowerCase().indexOf(q) >= 0);
      });
    }
    if (!all.length) {
      box.innerHTML = projQ
        ? '<div class="empty"><b>没有匹配的项目</b></div>'
        : '<div class="empty"><b>还没有项目</b>' +
          (Nav.isEdit() ? '点右上角「＋ 新建项目」开始。' : '') + '</div>';
      return;
    }
    var pages = Math.max(1, Math.ceil(all.length / PROJ_PAGE));
    if (projPage > pages) { projPage = pages; }
    if (projPage < 1) { projPage = 1; }
    var slice = all.slice((projPage - 1) * PROJ_PAGE, projPage * PROJ_PAGE);
    box.innerHTML = '';
    var wrap = document.createElement('div');
    wrap.className = 'proj-list';
    slice.forEach(function (p) {
      var a = document.createElement('a');
      a.className = 'proj-row';
      a.href = '#/projects/' + p.id;
      a.innerHTML =
        '<div class="pr-main">' +
          '<div class="pr-title">' + esc(p.name) +
            (p.status ? ' <span class="badge">' + esc(p.status) + '</span>' : '') +
          '</div>' +
          '<div class="pr-desc">' + esc(p.summary || '暂无描述') + '</div>' +
          '<div class="pr-meta">' +
            '<span>文档 ' + (p.docCount || 0) + '</span>' +
            '<span>补充记录 ' + (p.noteCount || 0) + '</span>' +
            (p.gitUrl ? '<span class="pr-git">' + esc(p.gitUrl) + '</span>' : '') +
          '</div>' +
        '</div>' +
        '<div class="pr-time">' + esc(p.updatedAt || '') + '</div>';
      wrap.appendChild(a);
    });
    box.appendChild(wrap);

    var pg = document.createElement('div');
    pg.className = 'pager';
    pg.innerHTML = '<span class="hint">共 ' + all.length + ' 个 · 第 ' + projPage + '/' + pages + ' 页</span>';
    var bPrev = document.createElement('button');
    bPrev.className = 'btn sm';
    bPrev.textContent = '上一页';
    bPrev.disabled = projPage <= 1;
    bPrev.onclick = function () { if (projPage > 1) { projPage--; renderProjects(box, projCache || list); } };
    var bNext = document.createElement('button');
    bNext.className = 'btn sm';
    bNext.textContent = '下一页';
    bNext.disabled = projPage >= pages;
    bNext.onclick = function () { if (projPage < pages) { projPage++; renderProjects(box, projCache || list); } };
    pg.appendChild(bPrev);
    pg.appendChild(bNext);
    box.appendChild(pg);
  }

  /* ================= 项目详情 ================= */
  V.projectDetail = function (el, params) {
    var id = params[0];
    el.innerHTML = '<p class="hint">加载中…</p>';
    api('/api/projects/' + id).then(function (d) {
      renderDetail(el, d);
    }).catch(function (e) {
      el.innerHTML = '<div class="empty"><b>无法加载</b>' + esc(e.message) + '</div>';
    });
  };

  function renderDetail(el, d) {
    var p = d.project;
    var notes = d.notes || [];
    var docs = d.docs || [];
    var cats = d.categories || [];
    var edit = Nav.isEdit();

    el.innerHTML = '';

    // 头部
    var head = document.createElement('div');
    head.className = 'page-head';
    head.innerHTML =
      '<h2>' + esc(p.name) + '</h2>' +
      (p.status ? '<span class="badge">' + esc(p.status) + '</span>' : '') +
      '<span class="spacer"></span>' +
      '<button class="btn edit-only" id="btnProjEdit">编辑项目</button>' +
      '<button class="btn btn-danger edit-only" id="btnProjDel">删除项目</button>' +
      '<a class="btn btn-back btn-lg" href="#/nav">← 返回首页</a>';
    el.appendChild(head);

    var two = document.createElement('div');
    two.className = 'two-col';

    // ---------- 左列 ----------
    var left = document.createElement('div');

    // 项目信息
    var info = document.createElement('div');
    info.className = 'panel';
    var infoHtml = '<h3><span class="sec-badge info">信</span>项目信息</h3>';
    infoHtml += p.summary
      ? '<div class="summary-text">' + esc(p.summary) + '</div>'
      : '<div class="hint">暂无项目简介</div>';
    if (p.gitUrl) {
      infoHtml += '<div class="kv"><span>Git</span><code>' + esc(p.gitUrl) + '</code>' +
        '<button class="btn sm" id="btnCopyGit">复制</button></div>';
    }
    infoHtml += '<div class="kv"><span>创建 ' + esc(p.createdAt || '-') + ' · 更新 ' + esc(p.updatedAt || '-') + '</span></div>';
    info.innerHTML = infoHtml;
    left.appendChild(info);

    // 补充信息
    var notesPanel = document.createElement('div');
    notesPanel.className = 'panel';
    notesPanel.innerHTML =
      '<h3><span class="sec-badge proj">补</span>项目补充信息<span class="spacer"></span>' +
        '<button class="btn btn-add edit-only" id="btnNoteAdd">＋ 添加</button>' +
      '</h3>' +
      '<div id="notesBox"></div>';
    left.appendChild(notesPanel);

    // ---------- 右列 ----------
    var right = document.createElement('div');
    var docsPanel = document.createElement('div');
    docsPanel.className = 'panel';
    docsPanel.innerHTML =
      '<h3><span class="sec-badge doc">档</span>项目文档<span class="spacer"></span>' +
        '<button class="btn edit-only" id="btnDocCats">管理分类</button>' +
        '<button class="btn btn-upload edit-only" id="btnDocAdd">＋ 上传文档</button>' +
      '</h3>' +
      '<div id="docsBox"></div>';
    right.appendChild(docsPanel);

    two.appendChild(left);
    two.appendChild(right);
    el.appendChild(two);

    // ---------- 绑定 ----------
    var b;
    if ((b = $('#btnCopyGit'))) {
      b.onclick = function () {
        copyText(p.gitUrl);
      };
    }
    if ((b = $('#btnProjEdit'))) {
      b.onclick = function () { openProjectModal(p); };
    }
    if ((b = $('#btnProjDel'))) {
      b.onclick = function () {
        Nav.confirmDlg('删除项目「' + p.name + '」？\n项目下的补充信息和文档记录会一并隐藏。', function () {
          api('/api/projects/' + p.id, { method: 'DELETE' }).then(function () {
            toast('项目已删除');
            location.hash = '#/nav';
            Nav.route();
          }).catch(function (e) { toast(e.message, true); });
        }, { danger: true });
      };
    }
    if ((b = $('#btnNoteAdd'))) {
      b.onclick = function () { openNoteModal(null); };
    }
    if ((b = $('#btnDocCats'))) {
      b.onclick = function () { openCatsModal(p.id); };
    }
    if ((b = $('#btnDocAdd'))) {
      b.onclick = function () { openUploadModal(p.id, cats); };
    }

    renderNotes(notes);
    renderDocs(docs, p, cats);
  }

  function copyText(t) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(t).then(function () { toast('已复制'); }, function () { fallbackCopy(t); });
    } else {
      fallbackCopy(t);
    }
  }

  function fallbackCopy(t) {
    try {
      var ta = document.createElement('textarea');
      ta.value = t;
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      toast('已复制');
    } catch (e) { toast('复制失败，请手动选择复制', true); }
  }

  /* ---------------- 补充信息 ---------------- */
  function renderNotes(notes) {
    var box = $('#notesBox');
    if (!box) { return; }
    if (!notes.length) {
      box.innerHTML = '<div class="hint">暂无补充信息' + (Nav.isEdit() ? '，点右上角「＋ 添加」。' : '。') + '</div>';
      return;
    }
    box.innerHTML = '';
    notes.forEach(function (n) {
      var card = document.createElement('div');
      card.className = 'note-card';
      card.innerHTML =
        '<div class="nh"><span class="nt">' + esc(n.title) + '</span>' +
          '<button class="btn sm edit-only" data-act="edit">编辑</button>' +
          '<button class="btn btn-danger sm edit-only" data-act="del">删除</button>' +
          '<span class="ntime">' + esc(n.updatedAt || n.createdAt || '') + '</span>' +
        '</div>' +
        '<div class="nc">' + esc(n.content || '') + '</div>';
      if (Nav.isEdit()) {
        card.querySelector('[data-act="edit"]').onclick = function () { openNoteModal(n); };
        card.querySelector('[data-act="del"]').onclick = function () {
          Nav.confirmDlg('删除这条补充信息「' + n.title + '」？', function () {
            api('/api/project-notes/' + n.id, { method: 'DELETE' }).then(function () {
              toast('已删除');
              Nav.route();
            }).catch(function (e) { toast(e.message, true); });
          }, { danger: true });
        };
      }
      box.appendChild(card);
    });
  }

  function openNoteModal(note) {
    var cur = note || {};
    Nav.openModal({
      title: note ? '编辑补充信息' : '添加补充信息',
      bodyHtml:
        '<label class="field"><span>标题 <b>*</b></span><input id="ntTitle" maxlength="80" value="' + esc(cur.title || '') + '" placeholder=""></label>' +
        '<label class="field"><span>内容</span><textarea id="ntContent" class="mono" rows="8" maxlength="5000" placeholder="">' + esc(cur.content || '') + '</textarea></label>' +
        '<p class="err" id="ntErr" hidden></p>',
      actions: [
        { label: '取消', cls: 'ghost', onClick: Nav.closeModal },
        { label: '保存', cls: 'primary', onClick: function () { submitNote(note); } }
      ],
      onMount: function () { setTimeout(function () { var t = $('#ntTitle'); if (t) { t.focus(); } }, 60); }
    });
  }

  function submitNote(note) {
    var title = $('#ntTitle').value.trim();
    var content = $('#ntContent').value;
    var errEl = $('#ntErr');
    if (!title) { errEl.textContent = '请填写标题'; errEl.hidden = false; return; }

    var projectId = null;
    // 当前项目 id 从 hash 取
    var m = location.hash.match(/#\/projects\/(\d+)/);
    if (m) { projectId = m[1]; }

    var req = note
      ? api('/api/project-notes/' + note.id, { method: 'PUT', body: { title: title, content: content } })
      : api('/api/projects/' + projectId + '/notes', { method: 'POST', body: { title: title, content: content } });

    req.then(function () {
      Nav.closeModal();
      toast('已保存');
      Nav.route();
    }).catch(function (e) { errEl.textContent = e.message; errEl.hidden = false; });
  }

  /* ---------------- 文档 ---------------- */
  function renderDocs(docs, p, cats) {
    var box = $('#docsBox');
    if (!box) { return; }
    var edit = Nav.isEdit();
    var groups = {};
    var order = [];
    (cats || []).forEach(function (c) {
      groups[c.name] = [];
      order.push(c.name);
    });
    docs.forEach(function (d) {
      var c = (d.category && d.category.trim()) ? d.category.trim() : '默认分类';
      if (!groups[c]) { groups[c] = []; order.push(c); }
      groups[c].push(d);
    });

    if (!docs.length && !order.length) {
      box.innerHTML = '<div class="hint">暂无文档' + (edit ? '，点右上角「＋ 上传文档」。' : '。') + '</div>';
      return;
    }
    if (!order.length) {
      box.innerHTML = '<div class="hint">暂无文档' + (edit ? '，点右上角「＋ 上传文档」。' : '。') + '</div>';
      return;
    }

    box.innerHTML = '';
    order.forEach(function (c) {
      var list = groups[c] || [];
      var g = document.createElement('div');
      g.className = 'doc-group';
      g.innerHTML = '<h4>' + esc(c) + '（' + list.length + '）</h4>';
      if (!list.length) {
        g.innerHTML += '<div class="hint" style="margin:4px 0 0">暂无文档</div>';
      }
      list.forEach(function (d) { g.appendChild(docRow(d, cats)); });
      box.appendChild(g);
    });
  }

  function extOf(name) {
    var s = String(name || '');
    var i = s.lastIndexOf('.');
    return i >= 0 ? s.substring(i + 1).toLowerCase() : '';
  }

  function docRow(d, cats) {
    var ext = extOf(d.name);
    var row = document.createElement('div');
    row.className = 'doc-row';

    var color = Nav.hashColor(d.name);
    var html =
      '<span class="doc-ic" style="background:' + color + '">' + esc((ext || '?').slice(0, 3).toUpperCase()) + '</span>' +
      '<span class="doc-main">' +
        '<span class="doc-name">' + esc(d.name) + '</span>' +
        '<span class="doc-meta">' +
          '<span>' + esc(d.category || '未分类') + '</span>' +
          '<span>·</span><span>' + Nav.fmtSize(d.fileSize) + '</span>' +
          '<span>·</span><span>' + esc(d.uploadedAt || '') + '</span>' +
          (d.uploadedBy ? '<span>·</span><span>' + esc(d.uploadedBy) + '</span>' : '') +
        '</span>' +
        (d.remark ? '<span class="doc-remark">备注：' + esc(d.remark) + '</span>' : '') +
      '</span>';
    row.innerHTML = html;

    var acts = document.createElement('span');
    acts.className = 'doc-acts';
    var bPrev = document.createElement('button');
    bPrev.className = 'btn btn-preview sm';
    bPrev.textContent = '预览';
    bPrev.onclick = function () { previewDoc(d); };
    var bDown = document.createElement('a');
    bDown.className = 'btn btn-download sm';
    bDown.textContent = '下载';
    bDown.href = '/api/docs/' + d.id + '/download';
    bDown.target = '_blank';
    acts.appendChild(bPrev);
    acts.appendChild(bDown);

    var bEdit = document.createElement('button');
    bEdit.className = 'btn sm edit-only';
    bEdit.textContent = '分类/备注';
    bEdit.onclick = function () { openDocMetaModal(d, cats); };
    var bDel = document.createElement('button');
    bDel.className = 'btn btn-danger sm edit-only';
    bDel.textContent = '删除';
    bDel.onclick = function () {
      Nav.confirmDlg('删除文档「' + d.name + '」？', function () {
        api('/api/docs/' + d.id, { method: 'DELETE' }).then(function () {
          toast('已删除');
          Nav.route();
        }).catch(function (e) { toast(e.message, true); });
      }, { danger: true });
    };
    acts.appendChild(bEdit);
    acts.appendChild(bDel);
    row.appendChild(acts);
    return row;
  }

  function openDocMetaModal(d, cats) {
    var cur = d.category || '默认分类';
    var opts = (cats || []).map(function (c) {
      return '<option value="' + esc(c.name) + '"' + (c.name === cur ? ' selected' : '') + '>' + esc(c.name) + '</option>';
    }).join('');
    if (!opts) {
      opts = '<option value="默认分类" selected>默认分类</option>';
    }
    Nav.openModal({
      title: '分类 / 备注',
      bodyHtml:
        '<label class="field"><span>所属分类</span><select id="dmCat">' + opts + '</select></label>' +
        '<label class="field"><span>备注</span><textarea id="dmRemark" class="remark-area" rows="2" maxlength="400">' + esc(d.remark || '') + '</textarea></label>',
      actions: [
        { label: '取消', cls: 'ghost', onClick: Nav.closeModal },
        { label: '保存', cls: 'primary', onClick: function () {
          api('/api/docs/' + d.id, { method: 'PUT', body: {
            category: $('#dmCat').value,
            remark: $('#dmRemark').value.trim()
          }}).then(function () {
            Nav.closeModal(); toast('已保存'); Nav.route();
          }).catch(function (e) { toast(e.message, true); });
        } }
      ]
    });
  }

  /* ---------------- 上传 ---------------- */
  function openUploadModal(projectId, cats) {
    var opts = (cats || []).map(function (c) {
      var sel = (c.name === '默认分类') ? ' selected' : '';
      return '<option value="' + esc(c.name) + '"' + sel + '>' + esc(c.name) + '</option>';
    }).join('');
    if (!opts) {
      opts = '<option value="默认分类" selected>默认分类</option>';
    }

    Nav.openModal({
      title: '上传文档',
      bodyHtml:
        
        '<div class="field"><span>文件 <b>*</b></span>' +
          '<div class="file-pick">' +
            '<input id="upFile" type="file" hidden>' +
            '<button type="button" class="btn btn-upload sm" id="upPickBtn">选择文件</button>' +
            '<span class="file-name" id="upFileName">未选择文件</span>' +
          '</div>' +
        '</div>' +
        '<label class="field"><span>分类 <b>*</b></span><select id="upCat">' + opts + '</select></label>' +
        '<label class="field"><span>备注</span><textarea id="upRemark" class="remark-area" rows="2" maxlength="400"></textarea></label>' +
        '<p class="err" id="upErr" hidden></p>',
      actions: [
        { label: '取消', cls: 'ghost', onClick: Nav.closeModal },
        { label: '上传', cls: 'btn-upload solid', onClick: function () { doUpload(projectId); } }
      ],
      onMount: function () {
        var fi = $('#upFile');
        var btn = $('#upPickBtn');
        var nm = $('#upFileName');
        if (btn) { btn.onclick = function () { fi.click(); }; }
        if (fi) {
          fi.onchange = function () {
            if (fi.files && fi.files[0]) {
              nm.textContent = fi.files[0].name;
              nm.classList.add('has');
            } else {
              nm.textContent = '未选择文件';
              nm.classList.remove('has');
            }
          };
        }
      }
    });
  }

  function doUpload(projectId) {
    var f = $('#upFile').files[0];
    var errEl = $('#upErr');
    if (!f) { errEl.textContent = '请选择文件'; errEl.hidden = false; return; }
    if (f.size > 100 * 1024 * 1024) { errEl.textContent = '文件超过 100MB'; errEl.hidden = false; return; }

    var fd = new FormData();
    fd.append('file', f);
    fd.append('category', $('#upCat').value.trim());
    fd.append('remark', $('#upRemark').value.trim());

    var btn = $('#modalFoot .btn.primary');
    if (btn) { btn.disabled = true; btn.textContent = '上传中…'; }

    fetch('/api/projects/' + projectId + '/docs', {
      method: 'POST',
      body: fd,
      credentials: 'same-origin'
    }).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (d) {
        if (!r.ok) { throw new Error(d.message || ('上传失败（' + r.status + '）')); }
        return d;
      });
    }).then(function (d) {
      Nav.closeModal();
      toast(d.message || '上传成功');
      Nav.route();
    }).catch(function (e) {
      errEl.textContent = e.message;
      errEl.hidden = false;
      if (btn) { btn.disabled = false; btn.textContent = '上传'; }
    });
  }

  /* ---------------- 预览 ---------------- */
  var IMG = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg'];
  var TXT = ['txt', 'md', 'markdown', 'log', 'json', 'xml', 'yml', 'yaml', 'csv', 'sql', 'js', 'css', 'html', 'java', 'py', 'sh', 'bat', 'ini', 'conf', 'properties'];

  function previewDoc(d) {
    var ext = extOf(d.name);
    var raw = '/api/docs/' + d.id + '/raw';
    var dl = '/api/docs/' + d.id + '/download';

    if (IMG.indexOf(ext) >= 0) {
      Nav.openModal({
        title: d.name,
        wide: true,
        bodyHtml: '<div style="text-align:center;background:var(--panel-2);border-radius:10px;padding:10px">' +
          '<img src="' + raw + '" style="max-width:100%;max-height:66vh" alt="">' +
          '</div>',
        actions: [
          { label: '下载', onClick: function () { location.href = dl; } },
          { label: '关闭', cls: 'ghost', onClick: Nav.closeModal }
        ]
      });
      return;
    }

    if (ext === 'pdf') {
      Nav.openModal({
        title: d.name,
        wide: true,
        bodyHtml: '<iframe src="' + raw + '" style="width:100%;height:68vh;border:0;border-radius:10px"></iframe>',
        actions: [
          { label: '下载', onClick: function () { location.href = dl; } },
          { label: '关闭', cls: 'ghost', onClick: Nav.closeModal }
        ]
      });
      return;
    }

    if (TXT.indexOf(ext) >= 0) {
      Nav.openModal({
        title: d.name,
        wide: true,
        bodyHtml: '<p class="hint">读取中…</p>',
        actions: [
          { label: '下载', onClick: function () { location.href = dl; } },
          { label: '关闭', cls: 'ghost', onClick: Nav.closeModal }
        ]
      });
      fetch(raw).then(function (r) { return r.text(); }).then(function (t) {
        var html = (ext === 'md' || ext === 'markdown')
          ? '<div class="md-body">' + Nav.md(t) + '</div>'
          : '<pre style="white-space:pre-wrap;word-break:break-word;font-size:12.5px;margin:0;line-height:1.6">' + esc(t) + '</pre>';
        var body = $('#modalBody');
        if (body) { body.innerHTML = html; }
      }).catch(function (e) {
        var body = $('#modalBody');
        if (body) { body.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; }
      });
      return;
    }

    Nav.openModal({
      title: d.name,
      bodyHtml: '<p class="hint">该类型（' + (ext ? '.' + esc(ext) : '未知') + '）暂不支持在线预览，请下载后用本地软件打开。</p>',
      actions: [
        { label: '下载', cls: 'btn-warning-solid', onClick: function () { location.href = dl; } },
        { label: '关闭', cls: 'ghost', onClick: Nav.closeModal }
      ]
    });
  }

  /* ---------------- 项目新建/编辑 ---------------- */
  function openProjectModal(project) {
    var cur = project || {};
    Nav.openModal({
      title: project ? '编辑项目' : '新建项目',
      bodyHtml:
        '<label class="field"><span>项目名称 <b>*</b></span><input id="pjName" maxlength="60" value="' + esc(cur.name || '') + '"></label>' +
        '<div class="row">' +
          '<label class="field"><span>Git 地址</span><input id="pjGit" maxlength="800" value="' + esc(cur.gitUrl || '') + '" placeholder=""></label>' +
          '<label class="field"><span>状态</span><input id="pjStatus" maxlength="12" value="' + esc(cur.status || '') + '" placeholder=""></label>' +
        '</div>' +
        '<label class="field"><span>项目简介</span><textarea id="pjSummary" rows="4" maxlength="500" placeholder="">' + esc(cur.summary || '') + '</textarea></label>' +
        '<p class="err" id="pjErr" hidden></p>',
      actions: [
        { label: '取消', cls: 'ghost', onClick: Nav.closeModal },
        { label: '保存', cls: 'primary', onClick: function () { submitProject(project); } }
      ],
      onMount: function () { setTimeout(function () { var n = $('#pjName'); if (n) { n.focus(); } }, 60); }
    });
  }

  function submitProject(project) {
    var name = $('#pjName').value.trim();
    var errEl = $('#pjErr');
    if (!name) { errEl.textContent = '请填写项目名称'; errEl.hidden = false; return; }
    var body = {
      name: name,
      gitUrl: $('#pjGit').value.trim(),
      status: $('#pjStatus').value.trim(),
      summary: $('#pjSummary').value
    };
    var req = project
      ? api('/api/projects/' + project.id, { method: 'PUT', body: body })
      : api('/api/projects', { method: 'POST', body: body });
    req.then(function (d) {
      Nav.closeModal();
      toast(d.message || '已保存');
      if (project) { Nav.route(); } else { location.hash = '#/nav'; Nav.route(); }
    }).catch(function (e) { errEl.textContent = e.message; errEl.hidden = false; });
  }
  /* ---------------- 文档分类管理 ---------------- */
  function openCatsModal(projectId) {
    Nav.openModal({
      title: '管理文档分类',
      bodyHtml:
        
        '<div id="catList" class="list"><p class="hint">加载中…</p></div>' +
        '<div class="row" style="margin-top:14px;grid-template-columns:1fr 130px">' +
          '<input id="catNew" maxlength="30" placeholder="输入新分类名称" class="plain-input">' +
          '<button class="btn btn-add" id="catAddBtn">＋ 添加分类</button>' +
        '</div>',
      actions: [{ label: '关闭', cls: 'ghost', onClick: Nav.closeModal }],
      onMount: function (body) {
        loadCats(projectId);
        var btn = body.querySelector('#catAddBtn');
        var inp = body.querySelector('#catNew');
        btn.onclick = function () {
          var name = inp.value.trim();
          if (!name) { toast('请输入分类名称', true); return; }
          api('/api/projects/' + projectId + '/doc-categories', { method: 'POST', body: { name: name } })
            .then(function () { inp.value = ''; toast('已添加'); loadCats(projectId); Nav.route(); })
            .catch(function (e) { toast(e.message, true); });
        };
        inp.addEventListener('keydown', function (e) {
          if (e.key === 'Enter') { btn.click(); }
        });
      }
    });
  }

  function loadCats(projectId) {
    var box = $('#catList');
    if (!box) { return; }
    api('/api/projects/' + projectId).then(function (d) {
      var cats = d.categories || [];
      if (!cats.length) { box.innerHTML = '<p class="hint">暂无分类</p>'; return; }
      box.innerHTML = '';
      cats.forEach(function (c) {
        var row = document.createElement('div');
        row.className = 'list-row';
        var isDefault = c.name === '默认分类';
        row.innerHTML = '<span class="grow"><span class="t">' + esc(c.name) + '</span></span>';
        var acts = document.createElement('span');
        acts.className = 'acts';
        if (isDefault) {
          var tag = document.createElement('span');
          tag.className = 'badge';
          tag.textContent = '默认';
          acts.appendChild(tag);
        } else {
          var be = document.createElement('button');
          be.className = 'btn sm';
          be.textContent = '改名';
          be.onclick = function () {
            Nav.promptDlg({
              title: '分类改名',
              label: '分类名称',
              value: c.name,
              maxlength: 30,
              okLabel: '保存',
              onOk: function (nn) {
                api('/api/doc-categories/' + c.id, { method: 'PUT', body: { name: nn } })
                  .then(function () {
                    Nav.closeSubModal();
                    toast('已保存');
                    loadCats(projectId);
                    Nav.route();
                  })
                  .catch(function (e) { toast(e.message, true); });
              }
            });
          };
          var bd = document.createElement('button');
          bd.className = 'btn btn-danger sm';
          bd.textContent = '删除';
          bd.onclick = function () {
            Nav.confirmDlg('删除分类「' + c.name + '」？该分类下的文档会移到默认分类。', function () {
              api('/api/doc-categories/' + c.id, { method: 'DELETE' })
                .then(function (d2) { toast(d2.message || '已删除'); openCatsModal(projectId); Nav.route(); })
                .catch(function (e) { toast(e.message, true); });
            }, { danger: true });
          };
          acts.appendChild(be);
          acts.appendChild(bd);
        }
        row.appendChild(acts);
        box.appendChild(row);
      });
    }).catch(function (e) { box.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; });
  }

  Nav.loadProjects = loadProjects;
  Nav.setProjQ = setProjQ;
  Nav.getProjQ = getProjQ;
  Nav.openUploadModal = openUploadModal;
  Nav.openProjectModal = openProjectModal;
})();
