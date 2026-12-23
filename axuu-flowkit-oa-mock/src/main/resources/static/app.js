const state = {
  view: 'overview',
  health: null,
  summary: {},
  deptsTree: [],
  depts: [],
  employees: [],
  roles: [],
  positions: [],
  secret: sessionStorage.getItem('oa-secret') || '',
  needsAuth: false,
  loadError: '',
  employeeFilter: { keyword: '', deptCode: '', status: '' }
};

const $ = (s, root = document) => root.querySelector(s);
const $$ = (s, root = document) => [...root.querySelectorAll(s)];
const esc = v => String(v ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const enc = new TextEncoder();

const viewTitles = {
  overview: '组织概览', depts: '组织架构', employees: '人员档案',
  roles: '角色权限', positions: '岗位目录', api: '接入说明'
};
const scopeLabels = {
  ALL: '全部数据', DEPT_AND_CHILD: '本部门及下级', DEPT_ONLY: '仅本部门',
  CUSTOM_DEPT: '自定义部门', SELF: '仅本人'
};

async function hmacHex(secret, message) {
  const key = await crypto.subtle.importKey('raw', enc.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const sig = await crypto.subtle.sign('HMAC', key, enc.encode(message));
  return [...new Uint8Array(sig)].map(b => b.toString(16).padStart(2, '0')).join('');
}

async function publicHealth() {
  const res = await fetch('/api/oa/health');
  const json = await res.json();
  if (!res.ok || !json.ok) throw new Error(json.error || `健康检查失败 ${res.status}`);
  return json.data;
}

async function api(path, options = {}) {
  const url = new URL(path, location.origin);
  const method = (options.method || 'GET').toUpperCase();
  const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) };
  if (state.secret) {
    const ts = String(Date.now());
    const sig = await hmacHex(state.secret, `${ts}.${method}.${url.pathname}${url.search}`);
    headers['X-FK-Timestamp'] = ts;
    headers['X-FK-Signature'] = sig;
    headers['X-FK-Client'] = 'web';
  }
  const res = await fetch(url, {
    method, headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body)
  });
  let json;
  try { json = await res.json(); } catch { throw new Error(`HTTP ${res.status}`); }
  if (!res.ok || !json.ok) throw new Error(json.error || `HTTP ${res.status}`);
  return json.data;
}

function toast(message, error = false) {
  const el = document.createElement('div');
  el.className = `toast${error ? ' error' : ''}`;
  el.textContent = message;
  $('#toast-root').appendChild(el);
  setTimeout(() => el.remove(), 3200);
}

function refreshAuthUi() {
  const pill = $('#auth-pill');
  if (state.health?.authRequired) {
    pill.className = `pill ${state.secret ? 'ok' : 'warn'}`;
    pill.textContent = state.secret ? 'HMAC 已启用' : '需要访问密钥';
  } else {
    pill.className = 'pill off';
    pill.textContent = '本地免鉴权';
  }
  $('#secret-input').value = state.secret;
}

async function reload() {
  state.loadError = '';
  try {
    const [tree, flat, employees, roles, positions, summary] = await Promise.all([
      api('/api/oa/depts?tree=true'),
      api('/api/oa/depts'),
      api('/api/oa/admin/employees'),
      api('/api/oa/roles'),
      api('/api/oa/positions'),
      api('/api/oa/admin/summary')
    ]);
    state.deptsTree = tree; state.depts = flat; state.employees = employees;
    state.roles = roles; state.positions = positions; state.summary = summary;
    state.needsAuth = false;
    render();
  } catch (e) {
    state.loadError = e.message;
    state.needsAuth = !!state.health?.authRequired;
    render();
    toast(e.message, true);
  }
}

function statusBadge(status) {
  return status === 1
    ? '<span class="tag teal"><i class="status-dot"></i>启用</span>'
    : '<span class="tag"><i class="status-dot off"></i>停用</span>';
}

function depthOf(d) { return d.ancestors ? d.ancestors.split(',').length : 0; }

function deptOptions(selected = '', exclude = '') {
  const rows = state.depts.filter(d => d.deptCode !== exclude)
    .map(d => `<option value="${esc(d.deptCode)}" ${d.deptCode === selected ? 'selected' : ''}>${'　'.repeat(depthOf(d))}${esc(d.deptName)} (${esc(d.deptCode)})</option>`).join('');
  return `<option value="">无（顶级）</option>${rows}`;
}

function deptSelectFilter(selected) {
  return `<option value="">全部部门</option>` + state.depts.map(d =>
    `<option value="${esc(d.deptCode)}" ${d.deptCode === selected ? 'selected' : ''}>${esc(d.deptName)}</option>`).join('');
}

function employeeOptions(selected = '', includeEmpty = false) {
  const rows = state.employees.map(u => `<option value="${esc(u.username)}" ${u.username === selected ? 'selected' : ''}>${esc(u.displayName)}（${esc(u.username)}）${u.status === 1 ? '' : ' · 停用'}</option>`).join('');
  return (includeEmpty ? '<option value="">暂不指定</option>' : '') + rows;
}

function positionOptions(selected = '', includeEmpty = true) {
  return (includeEmpty ? '<option value="">暂不指定</option>' : '') + state.positions.map(p =>
    `<option value="${esc(p.positionCode)}" ${p.positionCode === selected ? 'selected' : ''}>${esc(p.positionName)}（${esc(p.positionCode)}）</option>`).join('');
}

function roleChecks(selected = []) {
  return state.roles.map(r => `<label class="check"><input type="checkbox" name="roles" value="${esc(r.roleCode)}" ${selected.includes(r.roleCode) ? 'checked' : ''}>${esc(r.roleName)} <span class="tag code">${esc(r.roleCode)}</span></label>`).join('');
}

function customDeptChecks(selected = []) {
  return state.depts.map(d => `<label class="check"><input type="checkbox" name="customDeptCodes" value="${esc(d.deptCode)}" ${selected.includes(d.deptCode) ? 'checked' : ''}>${esc(d.deptName)} <span class="tag code">${esc(d.deptCode)}</span></label>`).join('');
}

function renderTree(nodes, actions = false) {
  return nodes.map(d => `
    <div class="tree-node" style="--depth:${depthOf(d)}">
      <div class="tree-symbol">${esc(d.deptCode.slice(0, 2))}</div>
      <div class="tree-info">
        <strong>${esc(d.deptName)} <span class="tag code">${esc(d.deptCode)}</span></strong>
        <small>负责人：${d.leaderUser ? `${esc(d.leaderName || d.leaderUser)} · ${esc(d.leaderUser)}` : '暂未设置'} · ${d.status === 1 ? '启用' : '停用'}</small>
      </div>
      ${actions ? `<button class="btn tiny" data-action="edit-dept" data-code="${esc(d.deptCode)}">编辑</button>
      <button class="btn tiny danger" data-action="delete-dept" data-code="${esc(d.deptCode)}">删除</button>` : ''}
    </div>
    ${d.children?.length ? renderTree(d.children, actions) : ''}`).join('');
}

function filteredEmployees() {
  const f = state.employeeFilter;
  const kw = f.keyword.trim().toLowerCase();
  return state.employees.filter(e => {
    if (f.deptCode && e.deptCode !== f.deptCode) return false;
    if (f.status !== '' && String(e.status) !== String(f.status)) return false;
    if (!kw) return true;
    return [e.username, e.displayName, e.employeeNo, e.email, e.mobile].some(v => String(v || '').toLowerCase().includes(kw));
  });
}

function renderEmployeeRows() {
  const body = $('#emp-body');
  if (!body) return;
  const rows = filteredEmployees();
  if (!rows.length) {
    body.innerHTML = '<tr><td colspan="7"><div class="empty">没有匹配的人员</div></td></tr>';
    return;
  }
  body.innerHTML = rows.map(e => `
    <tr>
      <td><div class="user-cell"><div class="avatar">${esc((e.displayName || e.username).slice(0, 1))}</div><div><strong>${esc(e.displayName)}</strong><small>${esc(e.username)} · ${esc(e.employeeNo)}</small></div></div></td>
      <td>${esc(e.deptName || e.deptCode)}</td>
      <td>${esc(e.positionName || e.positionCode || '—')}</td>
      <td>${(e.roles || []).slice(0, 2).map(r => `<span class="tag code">${esc(r)}</span>`).join('')}${(e.roles || []).length > 2 ? `<span class="tag">+${e.roles.length - 2}</span>` : ''}</td>
      <td><span class="tag ${e.dataScope === 'ALL' ? 'amber' : 'teal'}">${esc(scopeLabels[e.dataScope] || e.dataScope || 'SELF')}</span></td>
      <td>${statusBadge(e.status)}</td>
      <td><button class="btn tiny" data-action="edit-employee" data-username="${esc(e.username)}">编辑</button> <button class="btn tiny danger" data-action="delete-employee" data-username="${esc(e.username)}">删除</button></td>
    </tr>`).join('');
}

function viewAuthGate() {
  return `<div class="card"><div class="card-body"><div class="empty" style="padding:60px 20px">
    <div class="brand-mark" style="margin:0 auto 16px">OA</div>
    <h3 style="margin:0 0 8px;color:var(--ink)">该 OA 实例已启用 HMAC 访问保护</h3>
    <p style="max-width:520px;margin:0 auto;line-height:1.7">请在右上角填写共享密钥并点击「应用密钥」。签名算法：<code>HMAC-SHA256(secret, 时间戳 + "." + METHOD + "." + 路径与查询串)</code>。</p>
  </div></div></div>`;
}

function viewOverview() {
  const s = state.summary;
  const tree = state.deptsTree.length ? renderTree(state.deptsTree) : '<div class="empty">暂无部门数据</div>';
  return `
    <section class="hero">
      <div class="kicker">COMPANY-WIDE ORGANIZATION DIRECTORY</div>
      <h2>一套公司公共组织，供所有接入应用按需读取</h2>
      <p>这里是模拟公司公共人事 OA：维护部门、岗位、人员与角色数据范围。PUBLIC_OA 模式的接入应用不需要把组织复制进引擎，由引擎通过组织目录接口实时解析。</p>
      <div class="hero-tags"><span>部门树与汇报线</span><span>人员在职状态</span><span>角色与数据范围</span><span>批量处理人校验</span></div>
    </section>
    <section class="kpi-grid">
      <div class="kpi"><label>启用部门</label><strong>${s.activeDeptCount ?? '—'}</strong><small>共 ${s.deptCount ?? 0} 个组织节点</small></div>
      <div class="kpi"><label>在职人员</label><strong>${s.activeEmployeeCount ?? '—'}</strong><small>共 ${s.employeeCount ?? 0} 条档案</small></div>
      <div class="kpi"><label>角色</label><strong>${s.roleCount ?? '—'}</strong><small>可映射为候选组</small></div>
      <div class="kpi"><label>岗位</label><strong>${s.positionCount ?? '—'}</strong><small>公司统一岗位目录</small></div>
      <div class="kpi"><label>目录服务</label><strong style="font-size:20px;color:var(--teal)">ONLINE</strong><small>端口 10085 · H2 / MySQL</small></div>
    </section>
    <section class="grid-2">
      <div class="card">
        <div class="card-head"><div><h3>组织架构快照</h3><p>部门编码、负责人、层级关系均作为稳定组织目录返回</p></div><button class="btn tiny" data-action="go-depts">管理组织</button></div>
        <div class="card-body"><div class="tree">${tree}</div></div>
      </div>
      <div style="display:grid;gap:20px">
        <div class="card"><div class="card-head"><div><h3>引擎侧常用查询</h3><p>覆盖发起校验、待办角色、数据范围和负责人兜底</p></div></div>
          <div class="card-body endpoint-list">
            <div class="endpoint"><span class="method">GET</span>/api/oa/users/{username}</div>
            <div class="endpoint"><span class="method">GET</span>/api/oa/depts/{code}/sub-codes</div>
            <div class="endpoint"><span class="method post">POST</span>/api/oa/users/batch-check</div>
            <div class="endpoint"><span class="method">GET</span>/api/oa/users/{username}/dept-leader</div>
          </div>
        </div>
        <div class="card"><div class="card-head"><div><h3>快速开始</h3><p>从演示数据到接入引擎只需三步</p></div></div>
          <div class="card-body quick-list">
            <div class="quick-item"><span class="num">1</span><div><strong>维护主数据</strong><span>在组织、人员、角色页面调整部门、岗位、在职状态与数据范围。</span></div></div>
            <div class="quick-item"><span class="num">2</span><div><strong>接入申请选 PUBLIC_OA</strong><span>在 FlowKit 开放接入中选择“使用公司公共人事 OA”，不申请 org:sync。</span></div></div>
            <div class="quick-item"><span class="num">3</span><div><strong>引擎按需解析</strong><span>ExternalOaOrgProvider 调用本目录 API，短 TTL 缓存，故障时 fail-closed。</span></div></div>
          </div>
        </div>
      </div>
    </section>`;
}

function viewDepts() {
  return `<div class="card">
    <div class="toolbar"><span style="color:var(--muted);font-size:12px">共 ${state.depts.length} 个部门 · 修改层级后自动重算 ancestors</span><div class="spacer"></div>
      <button class="btn" data-action="refresh">刷新</button><button class="btn primary" data-action="add-dept">新增部门</button></div>
    <div class="card-body"><div class="tree">${state.deptsTree.length ? renderTree(state.deptsTree, true) : '<div class="empty">暂无部门，点击“新增部门”开始</div>'}</div></div>
  </div>`;
}

function viewEmployees() {
  const f = state.employeeFilter;
  return `<div class="card">
    <div class="toolbar">
      <input id="emp-search" class="input small" placeholder="搜索账号 / 姓名 / 工号" value="${esc(f.keyword)}">
      <select id="emp-dept">${deptSelectFilter(f.deptCode)}</select>
      <select id="emp-status"><option value="">全部状态</option><option value="1" ${f.status === '1' ? 'selected' : ''}>在职</option><option value="0" ${f.status === '0' ? 'selected' : ''}>停用</option></select>
      <button class="btn" data-action="reset-emp-filter">重置</button>
      <div class="spacer"></div>
      <button class="btn primary" data-action="add-employee">新增人员</button>
    </div>
    <div class="table-wrap"><table><thead><tr><th>人员</th><th>部门</th><th>岗位</th><th>角色</th><th>数据范围</th><th>状态</th><th style="width:130px">操作</th></tr></thead><tbody id="emp-body"></tbody></table></div>
  </div>`;
}

function viewRoles() {
  return `<div class="card">
    <div class="toolbar"><span style="color:var(--muted);font-size:12px">角色既可作为流程候选组，也携带数据权限范围</span><div class="spacer"></div>
      <button class="btn" data-action="refresh">刷新</button><button class="btn primary" data-action="add-role">新增角色</button></div>
    <div class="table-wrap"><table><thead><tr><th>角色</th><th>数据范围</th><th>自定义部门</th><th>成员</th><th>状态</th><th style="width:130px">操作</th></tr></thead><tbody>
      ${state.roles.map(r => `<tr>
        <td><strong>${esc(r.roleName)}</strong><br><span class="tag code">${esc(r.roleCode)}</span></td>
        <td><span class="tag ${r.dataScope === 'ALL' ? 'amber' : 'teal'}">${esc(scopeLabels[r.dataScope] || r.dataScope)}</span></td>
        <td>${(r.customDeptCodes || []).length ? r.customDeptCodes.map(d => `<span class="tag code">${esc(d)}</span>`).join('') : '—'}</td>
        <td title="${esc((r.usernames || []).join(', '))}">${(r.usernames || []).length} 人</td>
        <td>${statusBadge(r.status)}</td>
        <td><button class="btn tiny" data-action="edit-role" data-code="${esc(r.roleCode)}">编辑</button> <button class="btn tiny danger" data-action="delete-role" data-code="${esc(r.roleCode)}">删除</button></td>
      </tr>`).join('') || '<tr><td colspan="6"><div class="empty">暂无角色</div></td></tr>'}
    </tbody></table></div>
  </div>`;
}

function viewPositions() {
  return `<div class="card">
    <div class="toolbar"><span style="color:var(--muted);font-size:12px">岗位是人员的主岗位属性，可作为后续候选组目录的扩展来源</span><div class="spacer"></div>
      <button class="btn" data-action="refresh">刷新</button><button class="btn primary" data-action="add-position">新增岗位</button></div>
    <div class="table-wrap"><table><thead><tr><th>岗位编码</th><th>岗位名称</th><th>排序</th><th>说明</th><th>状态</th><th style="width:130px">操作</th></tr></thead><tbody>
      ${state.positions.map(p => `<tr><td><span class="tag code">${esc(p.positionCode)}</span></td><td><strong>${esc(p.positionName)}</strong></td><td>${p.sort}</td><td>${esc(p.remark || '—')}</td><td>${statusBadge(p.status)}</td>
        <td><button class="btn tiny" data-action="edit-position" data-code="${esc(p.positionCode)}">编辑</button> <button class="btn tiny danger" data-action="delete-position" data-code="${esc(p.positionCode)}">删除</button></td></tr>`).join('') || '<tr><td colspan="6"><div class="empty">暂无岗位</div></td></tr>'}
    </tbody></table></div>
  </div>`;
}

function viewApi() {
  return `<div class="grid-2">
    <div class="card"><div class="card-head"><div><h3>只读目录接口</h3><p>统一返回 <code>{ ok, data, error }</code>；OpenAPI 可在 Swagger 中直接试调</p></div><a class="btn tiny" href="/swagger-ui.html" target="_blank">打开 Swagger</a></div>
      <div class="card-body endpoint-list">
        <div class="endpoint"><span class="method">GET</span>/api/oa/depts?tree=true&amp;status=1</div>
        <div class="endpoint"><span class="method">GET</span>/api/oa/depts/{deptCode}/sub-codes</div>
        <div class="endpoint"><span class="method">GET</span>/api/oa/users?deptCode=&amp;roleCode=&amp;status=&amp;keyword=</div>
        <div class="endpoint"><span class="method">GET</span>/api/oa/users/{username}</div>
        <div class="endpoint"><span class="method post">POST</span>/api/oa/users/batch-check</div>
        <div class="endpoint"><span class="method">GET</span>/api/oa/users/{username}/dept-leader</div>
        <div class="endpoint"><span class="method">GET</span>/api/oa/roles?status=1</div>
        <div class="endpoint"><span class="method">GET</span>/api/oa/positions?status=1</div>
        <div class="endpoint"><span class="method">GET</span>/api/oa/health</div>
      </div>
    </div>
    <div style="display:grid;gap:20px">
      <div class="card"><div class="card-head"><div><h3>HMAC 签名</h3><p>设置 OA_AUTH_SECRET 后，/api/oa/**（health 除外）强制验签</p></div></div><div class="card-body">
        <div class="note">请求头：<code>X-FK-Timestamp</code>（毫秒）、<code>X-FK-Signature</code>（小写十六进制）。时间窗 ±5 分钟。签名串包含原始查询串，避免筛选条件被篡改。</div>
        <pre class="code-block">payload = timestamp + "." + METHOD + "." + pathAndQuery
signature = hex(HMAC_SHA256(OA_AUTH_SECRET, payload))

示例（GET /api/oa/users/zhang?x=1）：
payload = "1766450000000.GET./api/oa/users/zhang?x=1"</pre>
      </div></div>
      <div class="card"><div class="card-head"><div><h3>引擎对接约定</h3><p>供后续 ExternalOaOrgProvider 使用</p></div></div><div class="card-body">
        <div class="quick-list">
          <div class="quick-item"><span class="num">A</span><div><strong>短 TTL 缓存</strong><span>目录查询结果可在引擎侧缓存 30–60 秒；人员停用/转岗不要求毫秒级强一致，但写操作校验应尽量短缓存。</span></div></div>
          <div class="quick-item"><span class="num">B</span><div><strong>fail-closed</strong><span>公共 OA 不可达且没有可用的未过期缓存时，发起、转办、加签等校验必须失败，禁止静默放行。</span></div></div>
          <div class="quick-item"><span class="num">C</span><div><strong>数据范围合并</strong><span>人员详情的 visibleDeptCodes 已合并多角色范围；ALL 范围返回全部启用部门且 allData=true。</span></div></div>
        </div>
      </div></div>
    </div>
  </div>`;
}

function render() {
  refreshAuthUi();
  $$('.nav-item').forEach(b => b.classList.toggle('active', b.dataset.view === state.view));
  $('#page-title').textContent = viewTitles[state.view] || '公共人事 OA';
  const content = $('#content');
  if (state.health?.authRequired && (!state.secret || state.needsAuth)) {
    $('#page-title').textContent = '等待访问密钥';
    content.innerHTML = viewAuthGate();
    return;
  }
  const html = state.view === 'overview' ? viewOverview()
    : state.view === 'depts' ? viewDepts()
    : state.view === 'employees' ? viewEmployees()
    : state.view === 'roles' ? viewRoles()
    : state.view === 'positions' ? viewPositions() : viewApi();
  content.innerHTML = html;
  if (state.view === 'employees') renderEmployeeRows();
}

function closeModal() {
  const root = $('#modal-root');
  root.hidden = true;
  $('#modal-body').innerHTML = '';
}

function openModal(title, html, onSubmit, onReady) {
  const root = $('#modal-root');
  $('#modal-title').textContent = title;
  $('#modal-body').innerHTML = `<form id="modal-form">${html}<div class="modal-actions"><button type="button" class="btn" data-close="1">取消</button><button type="submit" class="btn primary">保存</button></div></form>`;
  root.hidden = false;
  const form = $('#modal-form');
  if (onReady) onReady(form);
  form.onsubmit = async e => {
    e.preventDefault();
    const submit = form.querySelector('button[type="submit"]');
    submit.disabled = true; submit.textContent = '保存中…';
    try {
      await onSubmit(new FormData(form));
      closeModal();
      toast('保存成功');
      await reload();
    } catch (err) {
      toast(err.message, true);
      submit.disabled = false; submit.textContent = '保存';
    }
  };
}

function openDeptModal(code) {
  const d = code ? state.depts.find(x => x.deptCode === code) : null;
  const html = `<div class="form-grid">
    <div class="field"><label>部门编码 *</label><input class="input" name="deptCode" required ${d ? 'readonly' : ''} value="${esc(d?.deptCode || '')}" placeholder="如 RD"></div>
    <div class="field"><label>部门名称 *</label><input class="input" name="deptName" required value="${esc(d?.deptName || '')}" placeholder="如 研发部"></div>
    <div class="field"><label>上级部门</label><select name="parentCode">${deptOptions(d?.parentCode || '', d?.deptCode || '')}</select></div>
    <div class="field"><label>部门负责人</label><select name="leaderUser">${employeeOptions(d?.leaderUser || '', true)}</select></div>
    <div class="field"><label>排序</label><input class="input" type="number" name="sort" min="0" value="${d?.sort ?? 0}"></div>
    <div class="field"><label>状态</label><select name="status"><option value="1" ${!d || d.status === 1 ? 'selected' : ''}>启用</option><option value="0" ${d?.status === 0 ? 'selected' : ''}>停用</option></select></div>
  </div><div class="note" style="margin-top:14px">部门编码保存后不建议修改；移动部门会自动重算完整祖先路径并阻止循环层级。</div>`;
  openModal(d ? '编辑部门' : '新增部门', html, async fd => {
    await api('/api/oa/admin/depts', { method: 'POST', body: {
      deptCode: fd.get('deptCode'), deptName: fd.get('deptName'), parentCode: fd.get('parentCode'),
      leaderUser: fd.get('leaderUser') || null, sort: Number(fd.get('sort') || 0), status: Number(fd.get('status'))
    }});
  });
}

function openEmployeeModal(username) {
  const e = username ? state.employees.find(x => x.username === username) : null;
  const html = `<div class="form-grid">
    <div class="field"><label>登录账号（工号 username）*</label><input class="input" name="username" required ${e ? 'readonly' : ''} value="${esc(e?.username || '')}" placeholder="字母开头，如 zhang"></div>
    <div class="field"><label>员工工号</label><input class="input" name="employeeNo" value="${esc(e?.employeeNo || '')}" placeholder="留空自动生成"></div>
    <div class="field"><label>姓名 *</label><input class="input" name="displayName" required value="${esc(e?.displayName || '')}"></div>
    <div class="field"><label>所属部门 *</label><select name="deptCode" required><option value="">请选择</option>${state.depts.map(d => `<option value="${esc(d.deptCode)}" ${d.deptCode === e?.deptCode ? 'selected' : ''}>${esc(d.deptName)} (${esc(d.deptCode)})</option>`).join('')}</select></div>
    <div class="field"><label>岗位</label><select name="positionCode">${positionOptions(e?.positionCode || '', true)}</select></div>
    <div class="field"><label>在职状态</label><select name="status"><option value="1" ${!e || e.status === 1 ? 'selected' : ''}>在职</option><option value="0" ${e?.status === 0 ? 'selected' : ''}>停用 / 离职</option></select></div>
    <div class="field"><label>邮箱</label><input class="input" type="email" name="email" value="${esc(e?.email || '')}"></div>
    <div class="field"><label>手机号</label><input class="input" name="mobile" value="${esc(e?.mobile || '')}"></div>
    <div class="field"><label>入职日期</label><input class="input" type="date" name="hireDate" value="${esc(e?.hireDate || '')}"></div>
    <div class="field"><label>排序</label><input class="input" type="number" name="sort" min="0" value="${e?.sort ?? 1}"></div>
    <div class="field full"><label>角色与数据权限</label><div class="check-grid">${roleChecks(e?.roles || ['EMPLOYEE'])}</div></div>
    <div class="field full"><label>备注</label><textarea name="remark">${esc(e?.remark || '')}</textarea></div>
  </div>`;
  openModal(e ? '编辑人员' : '新增人员', html, async fd => {
    await api('/api/oa/admin/employees', { method: 'POST', body: {
      username: fd.get('username'), employeeNo: fd.get('employeeNo') || null, displayName: fd.get('displayName'),
      deptCode: fd.get('deptCode'), positionCode: fd.get('positionCode') || null, email: fd.get('email') || null,
      mobile: fd.get('mobile') || null, hireDate: fd.get('hireDate') || null, sort: Number(fd.get('sort') || 0),
      status: Number(fd.get('status')), remark: fd.get('remark') || null, roles: fd.getAll('roles')
    }});
  });
}

function openRoleModal(code) {
  const r = code ? state.roles.find(x => x.roleCode === code) : null;
  const html = `<div class="form-grid">
    <div class="field"><label>角色编码 *</label><input class="input" name="roleCode" required ${r ? 'readonly' : ''} value="${esc(r?.roleCode || '')}" placeholder="如 FINANCE_APPROVER"></div>
    <div class="field"><label>角色名称 *</label><input class="input" name="roleName" required value="${esc(r?.roleName || '')}"></div>
    <div class="field"><label>数据范围</label><select name="dataScope">${Object.entries(scopeLabels).map(([k, v]) => `<option value="${k}" ${(r?.dataScope || 'SELF') === k ? 'selected' : ''}>${v} (${k})</option>`).join('')}</select></div>
    <div class="field"><label>排序</label><input class="input" type="number" name="sort" min="0" value="${r?.sort ?? 0}"></div>
    <div class="field"><label>状态</label><select name="status"><option value="1" ${!r || r.status === 1 ? 'selected' : ''}>启用</option><option value="0" ${r?.status === 0 ? 'selected' : ''}>停用</option></select></div>
    <div class="field full" id="role-custom-wrap"><label>自定义部门（CUSTOM_DEPT 时生效）</label><div class="check-grid">${customDeptChecks(r?.customDeptCodes || [])}</div></div>
    <div class="field full"><label>备注</label><textarea name="remark">${esc(r?.remark || '')}</textarea></div>
  </div>`;
  openModal(r ? '编辑角色' : '新增角色', html, async fd => {
    await api('/api/oa/admin/roles', { method: 'POST', body: {
      roleCode: fd.get('roleCode'), roleName: fd.get('roleName'), dataScope: fd.get('dataScope'),
      customDeptCodes: fd.getAll('customDeptCodes'), sort: Number(fd.get('sort') || 0),
      status: Number(fd.get('status')), remark: fd.get('remark') || null
    }});
  }, form => {
    const select = form.querySelector('[name="dataScope"]');
    const wrap = form.querySelector('#role-custom-wrap');
    const sync = () => { wrap.style.opacity = select.value === 'CUSTOM_DEPT' ? '1' : '.55'; };
    select.addEventListener('change', sync); sync();
  });
}

function openPositionModal(code) {
  const p = code ? state.positions.find(x => x.positionCode === code) : null;
  const html = `<div class="form-grid">
    <div class="field"><label>岗位编码 *</label><input class="input" name="positionCode" required ${p ? 'readonly' : ''} value="${esc(p?.positionCode || '')}" placeholder="如 engineer"></div>
    <div class="field"><label>岗位名称 *</label><input class="input" name="positionName" required value="${esc(p?.positionName || '')}"></div>
    <div class="field"><label>排序</label><input class="input" type="number" name="sort" min="0" value="${p?.sort ?? 0}"></div>
    <div class="field"><label>状态</label><select name="status"><option value="1" ${!p || p.status === 1 ? 'selected' : ''}>启用</option><option value="0" ${p?.status === 0 ? 'selected' : ''}>停用</option></select></div>
    <div class="field full"><label>说明</label><textarea name="remark">${esc(p?.remark || '')}</textarea></div>
  </div>`;
  openModal(p ? '编辑岗位' : '新增岗位', html, async fd => {
    await api('/api/oa/admin/positions', { method: 'POST', body: {
      positionCode: fd.get('positionCode'), positionName: fd.get('positionName'), sort: Number(fd.get('sort') || 0),
      status: Number(fd.get('status')), remark: fd.get('remark') || null
    }});
  });
}

async function removeEntity(action, label, url) {
  if (!confirm(`确认删除「${label}」？此操作不可撤销。`)) return;
  try {
    await api(url, { method: 'DELETE' });
    toast('已删除');
    await reload();
  } catch (e) { toast(e.message, true); }
}

async function handleAction(target) {
  const a = target.dataset.action;
  if (a === 'refresh') return reload();
  if (a === 'go-depts') { state.view = 'depts'; return render(); }
  if (a === 'add-dept') return openDeptModal();
  if (a === 'edit-dept') return openDeptModal(target.dataset.code);
  if (a === 'delete-dept') return removeEntity(a, target.dataset.code, `/api/oa/admin/depts/${encodeURIComponent(target.dataset.code)}`);
  if (a === 'add-employee') return openEmployeeModal();
  if (a === 'edit-employee') return openEmployeeModal(target.dataset.username);
  if (a === 'delete-employee') return removeEntity(a, target.dataset.username, `/api/oa/admin/employees/${encodeURIComponent(target.dataset.username)}`);
  if (a === 'reset-emp-filter') { state.employeeFilter = { keyword: '', deptCode: '', status: '' }; return render(); }
  if (a === 'add-role') return openRoleModal();
  if (a === 'edit-role') return openRoleModal(target.dataset.code);
  if (a === 'delete-role') return removeEntity(a, target.dataset.code, `/api/oa/admin/roles/${encodeURIComponent(target.dataset.code)}`);
  if (a === 'add-position') return openPositionModal();
  if (a === 'edit-position') return openPositionModal(target.dataset.code);
  if (a === 'delete-position') return removeEntity(a, target.dataset.code, `/api/oa/admin/positions/${encodeURIComponent(target.dataset.code)}`);
}

function bindEvents() {
  $('#nav').addEventListener('click', e => {
    const btn = e.target.closest('.nav-item');
    if (!btn) return;
    state.view = btn.dataset.view;
    history.replaceState(null, '', '#' + state.view);
    render();
  });
  $('#content').addEventListener('click', e => {
    const target = e.target.closest('[data-action]');
    if (target) handleAction(target);
  });
  $('#content').addEventListener('input', e => {
    if (e.target.id === 'emp-search') { state.employeeFilter.keyword = e.target.value; renderEmployeeRows(); }
  });
  $('#content').addEventListener('change', e => {
    if (e.target.id === 'emp-dept') { state.employeeFilter.deptCode = e.target.value; renderEmployeeRows(); }
    if (e.target.id === 'emp-status') { state.employeeFilter.status = e.target.value; renderEmployeeRows(); }
  });
  $('#modal-root').addEventListener('click', e => {
    if (e.target.closest('[data-close]')) closeModal();
  });
  document.addEventListener('keydown', e => { if (e.key === 'Escape' && !$('#modal-root').hidden) closeModal(); });
  window.addEventListener('hashchange', () => {
    const v = location.hash.replace('#', '');
    if (viewTitles[v]) { state.view = v; render(); }
  });
  $('#secret-save').addEventListener('click', async () => {
    state.secret = $('#secret-input').value.trim();
    if (state.secret) sessionStorage.setItem('oa-secret', state.secret); else sessionStorage.removeItem('oa-secret');
    refreshAuthUi();
    await reload();
  });
  $('#secret-input').addEventListener('keydown', e => { if (e.key === 'Enter') $('#secret-save').click(); });
}

function startClock() {
  const tick = () => {
    $('#clock').textContent = new Intl.DateTimeFormat('zh-CN', {
      month: '2-digit', day: '2-digit', weekday: 'short', hour: '2-digit', minute: '2-digit', second: '2-digit'
    }).format(new Date());
  };
  tick(); setInterval(tick, 1000);
}

async function init() {
  const initialView = location.hash.replace('#', '');
  if (viewTitles[initialView]) state.view = initialView;
  bindEvents(); startClock();
  try {
    state.health = await publicHealth();
    state.summary = state.health.summary || {};
    refreshAuthUi();
    if (state.health.authRequired && !state.secret) {
      state.needsAuth = true; render(); return;
    }
    await reload();
  } catch (e) {
    state.loadError = e.message; render(); toast(e.message, true);
  }
}

init();
