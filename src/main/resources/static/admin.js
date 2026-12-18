/* 易办公 · 后台：操作记录（审计）/ 回收站 */
(function () {
  'use strict';

  var V = Nav.views;
  var $ = Nav.$, $$ = Nav.$$, esc = Nav.esc, api = Nav.api, toast = Nav.toast;

  var st = { tab: 'audit', page: 1, size: 20, module: '', act: '', q: '' };

  var MODULES = [
    ['', '全部模块'],
    ['ITEM', '导航链接'],
    ['CATEGORY', '导航分类'],
    ['PROJECT', '项目'],
    ['PROJECT_NOTE', '项目补充信息'],
    ['PROJECT_DOC', '项目文档'],
    ['KNOWLEDGE', '知识分享'],
    ['CONTACT', '对接人'],
    ['MISC', '公共信息']
  ];

  var ACTS = [
    ['', '全部动作'],
    ['CREATE', '新增'],
    ['UPDATE', '修改'],
    ['DELETE', '删除'],
    ['UPLOAD', '上传'],
    ['RESTORE', '恢复'],
    ['PURGE', '彻底删除']
  ];

  function labelOf(list, key) {
    for (var i = 0; i < list.length; i++) {
      if (list[i][0] === key) { return list[i][1]; }
    }
    return key || '-';
  }

  function options(list, cur) {
    return list.map(function (o) {
      return '<option value="' + esc(o[0]) + '"' + (o[0] === cur ? ' selected' : '') + '>' + esc(o[1]) + '</option>';
    }).join('');
  }

  /* ================= 页面 ================= */
  V.admin = function (el, params) {
    el.innerHTML =
      '<div class="page-head">' +
        '<h2>后台管理</h2>' +
        '<span class="spacer"></span>' +
        '<a class="btn btn-back btn-lg" href="#/nav">← 返回首页</a>' +
      '</div>' +
      '<div class="admin-layout">' +
        '<nav class="admin-tabs">' +
          '<button data-tab="audit" class="' + (st.tab === 'audit' ? 'on' : '') + '">操作记录</button>' +
          '<button data-tab="trash" class="' + (st.tab === 'trash' ? 'on' : '') + '">回收站</button>' +
        '</nav>' +
        '<section class="admin-panel" id="adminPanel"></section>' +
      '</div>';

    $$('.admin-tabs button').forEach(function (b) {
      b.onclick = function () {
        st.tab = b.dataset.tab;
        if (st.tab === 'audit') { st.page = 1; }
        V.admin(el, params);
      };
    });

    if (st.tab === 'audit') { renderAudit(); } else { renderTrash(); }
  };

  /* ================= 操作记录 ================= */
  function renderAudit() {
    var box = $('#adminPanel');
    if (!box) { return; }
    box.innerHTML =
      '<div class="audit-filter">' +
        '<select id="afModule">' + options(MODULES, st.module) + '</select>' +
        '<select id="afAct">' + options(ACTS, st.act) + '</select>' +
        '<input id="afQ" placeholder="搜索详情 / 用户" value="' + esc(st.q) + '">' +
        '<button class="btn btn-add sm" id="afSearch">查询</button>' +
        '<button class="btn sm" id="afReset">重置</button>' +
      '</div>' +
      '<div id="auditTable"><p class="hint">加载中…</p></div>';

    $('#afSearch').onclick = function () {
      st.module = $('#afModule').value;
      st.act = $('#afAct').value;
      st.q = $('#afQ').value.trim();
      st.page = 1;
      loadAudit();
    };
    $('#afReset').onclick = function () {
      st.module = ''; st.act = ''; st.q = ''; st.page = 1;
      renderAudit();
    };
    $('#afQ').addEventListener('keydown', function (e) {
      if (e.key === 'Enter') { $('#afSearch').click(); }
    });
    loadAudit();
  }

  function loadAudit() {
    var box = $('#auditTable');
    if (!box) { return; }
    box.innerHTML = '<p class="hint">加载中…</p>';
    api('/api/audit?module=' + encodeURIComponent(st.module) +
        '&act=' + encodeURIComponent(st.act) +
        '&q=' + encodeURIComponent(st.q) +
        '&page=' + st.page + '&size=' + st.size).then(function (d) {
      var logs = d.logs || [];
      var total = d.total || 0;
      var t = $('#auditTable');
      if (!t) { return; }
      if (!logs.length) {
        t.innerHTML = '<p class="hint">没有匹配的记录</p>';
        return;
      }
      var html = '<table class="audit-table">' +
        '<thead><tr><th>时间</th><th>用户</th><th>模块</th><th>动作</th><th>详情</th></tr></thead><tbody>';
      logs.forEach(function (l) {
        html += '<tr>' +
          '<td class="time">' + esc(l.createdAt || '') + '</td>' +
          '<td class="who">' + esc(l.operatorName || l.operator || '-') + '</td>' +
          '<td class="mod">' + esc(labelOf(MODULES, l.targetType)) + '</td>' +
          '<td class="act">' + esc(labelOf(ACTS, l.action)) + '</td>' +
          '<td>' + esc(l.detail || '') + '</td>' +
        '</tr>';
      });
      html += '</tbody></table>';
      var pages = Math.max(1, Math.ceil(total / st.size));
      html += '<div class="audit-pager">' +
        '<span class="hint">共 ' + total + ' 条 · 第 ' + st.page + ' / ' + pages + ' 页</span>' +
        '<button class="btn sm" id="afPrev"' + (st.page <= 1 ? ' disabled' : '') + '>上一页</button>' +
        '<button class="btn sm" id="afNext"' + (st.page >= pages ? ' disabled' : '') + '>下一页</button>' +
      '</div>';
      t.innerHTML = html;
      var pv = $('#afPrev'), nx = $('#afNext');
      if (pv) { pv.onclick = function () { if (st.page > 1) { st.page--; loadAudit(); } }; }
      if (nx) { nx.onclick = function () { if (st.page < pages) { st.page++; loadAudit(); } }; }
    }).catch(function (e) {
      var t = $('#auditTable');
      if (t) { t.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; }
    });
  }

  /* ================= 回收站 ================= */
  function renderTrash() {
    var box = $('#adminPanel');
    if (!box) { return; }
    box.innerHTML = '<div id="trashBox"><p class="hint">加载中…</p></div>';
    api('/api/trash').then(function (d) {
      var list = d.items || [];
      var t = $('#trashBox');
      if (!t) { return; }
      if (!list.length) {
        t.innerHTML = '<p class="hint">回收站是空的</p>';
        return;
      }
      t.innerHTML = '';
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
            toast('已恢复');
            renderTrash();
          }).catch(function (e) { toast(e.message, true); });
        };
        var b2 = document.createElement('button');
        b2.className = 'btn btn-danger sm';
        b2.textContent = '彻底删除';
        b2.onclick = function () {
          Nav.confirmDlg('彻底删除「' + it.name + '」？此操作不可恢复。', function () {
            api('/api/items/' + it.id + '/purge', { method: 'DELETE' }).then(function () {
              toast('已彻底删除');
              renderTrash();
            }).catch(function (e) { toast(e.message, true); });
          }, { danger: true });
        };
        acts.appendChild(b1);
        acts.appendChild(b2);
        row.appendChild(acts);
        wrap.appendChild(row);
      });
      t.appendChild(wrap);
    }).catch(function (e) {
      var t = $('#trashBox');
      if (t) { t.innerHTML = '<p class="err">' + esc(e.message) + '</p>'; }
    });
  }
})();
