/* 易办公 · 知识分享记录：列表（首页右栏）/ 详情页（内容 + 文档 + 图片 + 点赞）/ 编辑 / 上传 */
(function () {
  'use strict';

  var V = Nav.views;
  var $ = Nav.$, esc = Nav.esc, api = Nav.api, toast = Nav.toast;

  function fmtSize(n) {
    if (n == null) { return ''; }
    if (n < 1024) { return n + ' B'; }
    if (n < 1024 * 1024) { return (n / 1024).toFixed(1) + ' KB'; }
    return (n / 1024 / 1024).toFixed(1) + ' MB';
  }

  /** 纯文本转义 + http(s) 链接变可点击 */
  function linkify(text) {
    var safe = esc(text || '');
    return safe.replace(/(https?:\/\/[^\s<>"']+)/g, function (u) {
      return '<a href="' + u + '" target="_blank" rel="noopener noreferrer">' + u + '</a>';
    });
  }

  /** 富文本 HTML 里的纯文本 URL 也变成可点击链接 */
  function linkifyHtml(html) {
    var div = document.createElement('div');
    div.innerHTML = html;
    var walker = document.createTreeWalker(div, NodeFilter.SHOW_TEXT, null, false);
    var nodes = [];
    var n;
    while ((n = walker.nextNode())) { nodes.push(n); }
    nodes.forEach(function (node) {
      if (node.parentNode && node.parentNode.tagName === 'A') { return; }
      var txt = node.nodeValue || '';
      if (!/https?:\/\//.test(txt)) { return; }
      var parts = txt.split(/(https?:\/\/[^\s<>"']+)/g);
      if (parts.length < 2) { return; }
      var frag = document.createDocumentFragment();
      parts.forEach(function (part, i) {
        if (i % 2 === 1) {
          var a = document.createElement('a');
          a.href = part;
          a.target = '_blank';
          a.rel = 'noopener noreferrer';
          a.textContent = part;
          frag.appendChild(a);
        } else if (part) {
          frag.appendChild(document.createTextNode(part));
        }
      });
      node.parentNode.replaceChild(frag, node);
    });
    return div.innerHTML;
  }

  function contentHtml(raw) {
    if (!raw) { return ''; }
    if (/^\s*</.test(raw)) {
      var safe = Nav.sanitizeHtml ? Nav.sanitizeHtml(raw) : raw;
      return linkifyHtml(safe);
    }
    return linkify(raw);
  }

  function uploadFile(url, file) {
    var fd = new FormData();
    fd.append('file', file);
    return fetch(url, { method: 'POST', body: fd, credentials: 'same-origin' })
      .then(function (r) {
        return r.json().catch(function () { return {}; }).then(function (data) {
          if (!r.ok) { throw new Error(data.message || ('上传失败（' + r.status + '）')); }
          return data;
        });
      });
  }

  function pickAndUpload(kid, kind) {
    var inp = document.createElement('input');
    inp.type = 'file';
    if (kind === 'imgs') { inp.accept = 'image/*'; }
    inp.hidden = true;
    document.body.appendChild(inp);
    inp.onchange = function () {
      var f = inp.files && inp.files[0];
      if (!f) { document.body.removeChild(inp); return; }
      toast('正在上传…');
      uploadFile('/api/knowledge/' + kid + '/' + kind, f).then(function (d) {
        document.body.removeChild(inp);
        toast(d.message || '已上传');
        Nav.route();
      }).catch(function (e) {
        document.body.removeChild(inp);
        toast(e.message, true);
      });
    };
    inp.click();
  }

  /* ================= 首页右栏列表 ================= */
  var knowCache = null, knowJson = '';
  var knowQ = '';

  function setKnowQ(v) {
    knowQ = (v || '').trim();
    var b = $('#knowList');
    if (b && knowCache) { renderKnow(b, knowCache); }
  }

  function getKnowQ() { return knowQ; }

  function loadKnowledge() {
    var box = $('#knowList');
    if (!box) { return; }
    if (knowCache) { renderKnow(box, knowCache); }
    api('/api/knowledge').then(function (d) {
      var list = d.items || [];
      var json = JSON.stringify(list);
      if (json === knowJson) { return; }
      knowJson = json;
      knowCache = list;
      var b = $('#knowList');
      if (b) { renderKnow(b, list); }
    }).catch(function (e) {
      if (knowCache) { return; }
      var b = $('#knowList');
      if (b) { b.innerHTML = '<div class="empty"><b>无法加载</b>' + esc(e.message) + '</div>'; }
    });
  }

  function renderKnow(box, list) {
    if (knowQ) {
      var q = knowQ.toLowerCase();
      list = (list || []).filter(function (k) {
        return (((k.title || '') + ' ' + (k.content || '') + ' ' + (k.remark || '')).toLowerCase().indexOf(q) >= 0);
      });
      if (!list.length) {
        box.innerHTML = '<div class="empty"><b>没有匹配的内容</b></div>';
        return;
      }
    }
    if (!list.length) {
      box.innerHTML = '<div class="empty"><b>还没有知识分享记录</b>' +
        (Nav.isEdit() ? '点右上角「＋ 新建分享」录入分享会内容。' : '') + '</div>';
      return;
    }
    box.innerHTML = '';
    list.forEach(function (k) {
      var a = document.createElement('a');
      a.className = 'know-row';
      a.href = '#/knowledge/' + k.id;
      a.innerHTML =
        '<span class="kt">' + esc(k.title) + '</span>' +
        (k.content ? '<span class="ks">' + esc(Nav.stripHtml ? Nav.stripHtml(k.content) : k.content) + '</span>' : '') +
        '<span class="km">' +
          '<span class="k-like">👍 ' + (k.likeCount || 0) + '</span>' +
          '<span>文档 ' + (k.docCount || 0) + '</span>' +
          '<span>图片 ' + (k.imgCount || 0) + '</span>' +
          '<span class="k-time">' + esc(k.createdAt || '') + '</span>' +
        '</span>';
      box.appendChild(a);
    });
  }

  /* ================= 详情页 ================= */
  V.knowledgeDetail = function (el, params) {
    var id = params[0];
    el.innerHTML = '<p class="hint">加载中…</p>';
    api('/api/knowledge/' + id).then(function (d) {
      renderDetail(el, d.item);
    }).catch(function (e) {
      el.innerHTML = '<div class="empty"><b>无法加载</b>' + esc(e.message) + '</div>';
    });
  };

  function renderDetail(el, k) {
    var edit = Nav.isEdit();
    el.innerHTML = '';

    var head = document.createElement('div');
    head.className = 'page-head';
    head.innerHTML =
      '<h2>' + esc(k.title) + '</h2>' +
      '<span class="spacer"></span>' +
      '<button class="btn edit-only" id="btnKEdit">编辑</button>' +
      '<button class="btn btn-danger edit-only" id="btnKDel">删除</button>' +
      '<a class="btn btn-back btn-lg" href="#/nav">← 返回首页</a>';
    el.appendChild(head);

    var meta = document.createElement('p');
    meta.className = 'hint';
    meta.textContent = '分享：' + (k.createdAt || '-') + (k.opUser ? ' · ' + k.opUser : '') +
      ' · 最近更新 ' + (k.updatedAt || k.createdAt || '-');
    el.appendChild(meta);

    // 点赞栏
    var likeBar = document.createElement('div');
    likeBar.className = 'know-likebar';
    likeBar.innerHTML =
      '<button class="btn btn-like" id="btnKLike">👍 点赞 <b id="kLikeNum">' + (k.likeCount || 0) + '</b></button>' +
      '<span class="hint">' + (Nav.state.loggedIn ? '登录后可重复点赞' : '登录后才能点赞') + '</span>';
    el.appendChild(likeBar);

    // 主要内容
    if (k.content) {
      var c = document.createElement('div');
      c.className = 'panel know-content';
      c.innerHTML = '<div class="know-text">' + contentHtml(k.content) + '</div>';
      el.appendChild(c);
    }

    // 备注
    if (k.remark) {
      var r = document.createElement('div');
      r.className = 'know-remark';
      r.innerHTML = '<b>备注：</b>' + linkify(k.remark);
      el.appendChild(r);
    }

    // 文档
    var docs = k.docs || [];
    var docBox = document.createElement('div');
    docBox.className = 'know-section';
    docBox.innerHTML =
      '<div class="know-sec-head"><h3>相关文档（' + docs.length + '）</h3><span class="spacer"></span>' +
        '<button class="btn btn-upload sm edit-only" id="btnKDocAdd">＋ 上传文档</button>' +
      '</div>' +
      '<div id="kDocList"></div>';
    el.appendChild(docBox);

    var docList = $('#kDocList');
    if (!docs.length) {
      docList.innerHTML = '<p class="hint">暂无文档' + (edit ? '，点右上角上传' : '') + '。</p>';
    } else {
      docs.forEach(function (d) {
        var row = document.createElement('div');
        row.className = 'kdoc-row';
        row.innerHTML =
          '<span class="kdoc-icon">' + esc(extOf(d.name)) + '</span>' +
          '<span class="kdoc-main">' +
            '<span class="kdoc-name">' + esc(d.name) + '</span>' +
            '<span class="kdoc-meta">' + fmtSize(d.fileSize) + ' · 已下载 ' + (d.downloadCount || 0) + ' 次</span>' +
          '</span>' +
          '<a class="btn btn-download sm" href="/api/knowledge/docs/' + d.id + '/download">下载</a>';
        var bd = document.createElement('button');
        bd.className = 'btn btn-danger sm edit-only';
        bd.textContent = '删除';
        bd.onclick = function () {
          Nav.confirmDlg('删除文档「' + d.name + '」？', function () {
            api('/api/knowledge/docs/' + d.id, { method: 'DELETE' }).then(function () {
              toast('已删除'); Nav.route();
            }).catch(function (e) { toast(e.message, true); });
          }, { danger: true });
        };
        row.appendChild(bd);
        docList.appendChild(row);
      });
    }

    // 图片
    var imgs = k.imgs || [];
    var imgBox = document.createElement('div');
    imgBox.className = 'know-section';
    imgBox.innerHTML =
      '<div class="know-sec-head"><h3>相关图片（' + imgs.length + '）</h3><span class="spacer"></span>' +
        '<button class="btn btn-upload sm edit-only" id="btnKImgAdd">＋ 上传图片</button>' +
      '</div>' +
      '<div id="kImgList" class="kimg-grid"></div>';
    el.appendChild(imgBox);

    var imgList = $('#kImgList');
    if (!imgs.length) {
      imgList.innerHTML = '<p class="hint">暂无图片。</p>';
    } else {
      imgs.forEach(function (m) {
        var cell = document.createElement('div');
        cell.className = 'kimg-item';
        var raw = '/api/knowledge/imgs/' + m.id + '/raw';
        cell.innerHTML =
          '<a href="' + raw + '" target="_blank" rel="noopener noreferrer">' +
            '<img src="' + raw + '" alt="' + esc(m.name) + '" loading="lazy">' +
          '</a>';
        var bd = document.createElement('button');
        bd.className = 'btn btn-danger sm kimg-del edit-only';
        bd.textContent = '删除';
        bd.onclick = function () {
          Nav.confirmDlg('删除图片「' + m.name + '」？', function () {
            api('/api/knowledge/imgs/' + m.id, { method: 'DELETE' }).then(function () {
              toast('已删除'); Nav.route();
            }).catch(function (e) { toast(e.message, true); });
          }, { danger: true });
        };
        cell.appendChild(bd);
        imgList.appendChild(cell);
      });
    }

    // 绑定
    var b;
    if ((b = $('#btnKLike'))) {
      b.onclick = function () {
        if (!Nav.state.loggedIn) {
          toast('请先登录维护账号后再点赞', true);
          return;
        }
        api('/api/knowledge/' + k.id + '/like', { method: 'POST' }).then(function (d2) {
          var n = $('#kLikeNum');
          if (n) { n.textContent = d2.likeCount != null ? d2.likeCount : (Number(n.textContent) + 1); }
          toast('已点赞');
        }).catch(function (e) { toast(e.message, true); });
      };
    }
    if ((b = $('#btnKEdit'))) { b.onclick = function () { openKnowledgeModal(k); }; }
    if ((b = $('#btnKDel'))) {
      b.onclick = function () {
        Nav.confirmDlg('删除知识分享「' + k.title + '」？相关文档和图片也会一并删除。', function () {
          api('/api/knowledge/' + k.id, { method: 'DELETE' }).then(function () {
            toast('已删除');
            location.hash = '#/nav';
            Nav.route();
          }).catch(function (e) { toast(e.message, true); });
        }, { danger: true });
      };
    }
    if ((b = $('#btnKDocAdd'))) { b.onclick = function () { pickAndUpload(k.id, 'docs'); }; }
    if ((b = $('#btnKImgAdd'))) { b.onclick = function () { pickAndUpload(k.id, 'imgs'); }; }
  }

  function extOf(name) {
    var n = (name || '').toLowerCase();
    var i = n.lastIndexOf('.');
    if (i < 0) { return 'FILE'; }
    return n.substring(i + 1, i + 5).toUpperCase();
  }

  /* ================= 新建 / 编辑 ================= */
  function openKnowledgeModal(item) {
    var cur = item || {};
    Nav.openModal({
      title: item ? '编辑知识分享' : '新建知识分享',
      wide: true,
      bodyHtml:
        '<label class="field"><span>标题 <b>*</b></span>' +
          '<input id="knTitle" maxlength="80" value="' + esc(cur.title || '') + '" placeholder=""></label>' +
        '<div class="field"><span>主要内容</span>' +
          '<div id="knToolbar" class="ms-toolbar"></div>' +
          '<div id="knEditor" class="ms-editor"></div>' +
        '</div>' +
        '<label class="field"><span>备注</span>' +
          '<textarea id="knRemark" class="remark-area" rows="2" maxlength="400">' + esc(cur.remark || '') + '</textarea></label>' +
        '<p class="err" id="knErr" hidden></p>',
      actions: [
        { label: '取消', cls: 'ghost', onClick: Nav.closeModal },
        { label: '保存', cls: 'primary', onClick: function () { submitKnowledge(item); } }
      ],
      onMount: function () {
        setTimeout(function () { var t = $('#knTitle'); if (t) { t.focus(); } }, 60);
        kEditor = Nav.createRichEditor('#knToolbar', '#knEditor',
          Nav.contentToHtml(cur.content || ''), '/api/knowledge/imgs');
        Nav._modalClose = destroyKEditor;
      }
    });
  }

  var kEditor = null;
  function destroyKEditor() {
    try { if (kEditor) { kEditor.destroy(); } } catch (e) {}
    kEditor = null;
  }

  function submitKnowledge(item) {
    var title = $('#knTitle').value.trim();
    var errEl = $('#knErr');
    if (!title) { errEl.textContent = '请填写标题'; errEl.hidden = false; return; }
    var html = kEditor ? kEditor.getHtml() : '';
    var plain = html.replace(/<[^>]+>/g, '').replace(/&nbsp;/g, '').trim();
    if (!plain) { errEl.textContent = '请填写主要内容'; errEl.hidden = false; return; }
    var body = {
      title: title,
      content: html,
      remark: $('#knRemark').value.trim()
    };
    var req = item
      ? api('/api/knowledge/' + item.id, { method: 'PUT', body: body })
      : api('/api/knowledge', { method: 'POST', body: body });
    req.then(function (d) {
      destroyKEditor();
      Nav.closeModal();
      toast(d.message || '已保存');
      Nav.route();
    }).catch(function (e) { errEl.textContent = e.message; errEl.hidden = false; });
  }

  Nav.loadKnowledge = loadKnowledge;
  Nav.setKnowQ = setKnowQ;
  Nav.getKnowQ = getKnowQ;
  Nav.openKnowledgeModal = openKnowledgeModal;
})();
