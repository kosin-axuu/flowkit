# axuu-flowkit-oa-mock

模拟**公司公共人事 OA** 的独立 Spring Boot 子项目（默认端口 **`:10085`**），与两套流程引擎、`axuu-flowkit-admin`、`axuu-flowkit-example` 零代码依赖。它维护公司统一的部门、岗位、人员和角色目录，供 `orgMode=PUBLIC_OA` 的接入应用及后续 `ExternalOaOrgProvider` 查询。

> 默认使用文件型 H2，克隆后无需准备 MySQL 即可启动；同时支持切换 MySQL 8。
> 对引擎的调用约定：**短 TTL 缓存 + fail-closed**。公共 OA 不可达且缓存过期时，发起/转办/加签等需要组织校验的操作应失败，不能静默放行。

## 1. 快速启动

```powershell
# 仓库根目录
.\gradlew.bat :axuu-flowkit-oa-mock:bootRun
```

- 管理页：<http://localhost:10085/>
- Swagger UI：<http://localhost:10085/swagger-ui.html>
- 健康检查：<http://localhost:10085/api/oa/health>
- 默认 H2 文件：`axuu-flowkit-oa-mock/data/flowkit_oa_mock.mv.db`（删除 `data/` 可重置演示库）
- 空库首次启动自动写入演示组织、人员、岗位与角色；设置 `OA_SEED_ENABLED=false` 可关闭

关闭启动初始化后，可用管理页或 `/api/oa/admin/**` 从零维护。

## 2. 存储配置

### 默认 H2（无需配置）

```yaml
spring.datasource.url: jdbc:h2:file:./data/flowkit_oa_mock;MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=TRUE
```

### 切换 MySQL 8

1. DBA 执行 [`sql/01_oa_mock.sql`](../sql/01_oa_mock.sql) 创建 `flowkit_oa_mock` 与表结构；
2. 配置环境变量后启动：

```powershell
$env:OA_DB_URL = 'jdbc:mysql://localhost:3306/flowkit_oa_mock?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true'
$env:OA_DB_DRIVER = 'com.mysql.cj.jdbc.Driver'
$env:OA_DB_USERNAME = 'flowkit_oa_mock'
$env:OA_DB_PASSWORD = 'change-me'
.\gradlew.bat :axuu-flowkit-oa-mock:bootRun
```

`spring.sql.init.mode=always` 使用同一份 `schema.sql` 做 `CREATE TABLE IF NOT EXISTS` 幂等建表，MySQL/H2 均兼容。

## 3. 内置管理页

访问 <http://localhost:10085/> 后可以：

- 查看组织规模、部门树、人员在岗/停用概览；
- 维护部门层级、负责人、排序与启停（自动计算 `ancestors`、阻止循环层级）；
- 维护人员档案、主部门、主岗位、在职状态与多角色；
- 维护岗位目录；
- 维护角色数据范围：`ALL / DEPT_AND_CHILD / DEPT_ONLY / CUSTOM_DEPT / SELF`（兼容输入别名 `DEPT`、`CUSTOM`）。

管理页是纯静态 HTML/CSS/JS，不需要 Node 构建；内置接口与只读目录共用同一套可选 HMAC 保护。

## 4. 只读目录接口

统一响应：`{ "ok": true, "data": ..., "error": null }`。

| 方法 | 路径 | 用途 |
|---|---|---|
| `GET` | `/api/oa/depts?tree=false&status=1` | 部门平铺列表或部门树（`tree=true` 带 `children`） |
| `GET` | `/api/oa/depts/{deptCode}/sub-codes` | 返回启用态本部门及全部子部门编码（含自身） |
| `GET` | `/api/oa/users?deptCode=&roleCode=&status=&keyword=` | 条件检索人员；`keyword` 匹配账号/姓名/工号/邮箱/手机 |
| `GET` | `/api/oa/users/{username}` | 人员详情、角色、数据范围、可见部门集合、部门负责人 |
| `POST` | `/api/oa/users/batch-check` | 批量校验人员/角色/令牌，避免引擎预校验 N+1 HTTP |
| `GET` | `/api/oa/users/{username}/dept-leader` | 部门负责人回溯（本人是负责人时沿祖先部门向上查找） |
| `GET` | `/api/oa/roles?status=1` | 角色、数据范围、自定义部门、成员账号 |
| `GET` | `/api/oa/positions?status=1` | 岗位目录 |
| `GET` | `/api/oa/health` | 探活、认证模式、组织规模摘要（不受 HMAC 保护） |

### 人员详情示例：`GET /api/oa/users/zhang`

```json
{
  "ok": true,
  "data": {
    "username": "zhang",
    "employeeNo": "E0003",
    "displayName": "张工",
    "deptCode": "RD",
    "deptName": "研发部",
    "positionCode": "DEPT_HEAD",
    "positionName": "部门负责人",
    "status": 1,
    "active": true,
    "roles": ["APPROVER", "DEPT_MANAGER", "EMPLOYEE"],
    "dataScope": "DEPT_AND_CHILD",
    "dataScopes": ["SELF", "DEPT_AND_CHILD", "SELF"],
    "visibleDeptCodes": ["RD"],
    "allData": false,
    "deptAncestors": ["GROUP", "DIGITAL", "RD"],
    "roleDetails": [
      { "roleCode": "DEPT_MANAGER", "roleName": "部门负责人", "dataScope": "DEPT_AND_CHILD", "customDeptCodes": [] }
    ],
    "deptLeader": {
      "resolved": true,
      "leaderUser": "wang",
      "leaderDisplayName": "王工",
      "resolvedFromDeptCode": "DIGITAL",
      "resolvedFromDeptName": "数字化中心"
    }
  }
}
```

说明：

- `dataScope` 是合并后的主范围标签；多角色混合时请以 `visibleDeptCodes` / `roleDetails` 为准；
- `ALL` 会返回全部启用部门编码，且 `allData=true`；
- `CUSTOM_DEPT` 返回该角色配置的部门编码并过滤停用部门；
- 停用人员仍可查询到档案，但 `active=false`、`status=0`，批量校验返回 `valid=false`。

### 批量校验请求与响应

```json
{
  "users": ["zhang", "former", "ghost"],
  "roles": ["DEPT_MANAGER", "NO_ROLE"],
  "tokens": ["role:FINANCE_APPROVER", "dept:GRAIN", "zhang", "ghost"]
}
```

`tokens` 也支持 `group:CODE`（等价 `role:CODE`）。响应包含 `allValid`、`invalidUsers`、`invalidRoles`、`invalidDepts` 以及逐项校验明细。

## 5. 管理维护接口

`/api/oa/admin/**`：

- `GET /summary`
- `POST /depts`、`DELETE /depts/{deptCode}`
- `POST /positions`、`DELETE /positions/{positionCode}`
- `POST /roles`、`DELETE /roles/{roleCode}`
- `GET /employees?deptCode=&roleCode=&status=&keyword=`
- `POST /employees`（按 `username` 新增或更新；传入 `roles` 时覆盖角色）
- `DELETE /employees/{username}`

关键约束：

- 部门编码/角色编码/岗位编码统一转大写存储，长度 2–64；
- 删除部门前必须无子部门、无人员；删除岗位前必须无人员引用；删除角色前必须无人员分配；
- 人员仍是部门负责人时不能删除，需先更换负责人；
- `CUSTOM_DEPT` 必须至少配置一个已存在部门。

## 6. HMAC-SHA256 鉴权（可选）

默认 `OA_AUTH_SECRET` 为空，便于本地联调；配置非空后，除 `/api/oa/health` 外的全部 `/api/oa/**` 请求必须携带：

- `X-FK-Timestamp`：毫秒时间戳，允许与服务器相差 ±5 分钟；
- `X-FK-Signature`：小写十六进制 HMAC-SHA256；
- `X-FK-Client`：可选（如 `server` / `web`）。

签名载荷**包含原始查询串**：

```text
payload   = timestamp + "." + METHOD + "." + requestURI + "?" + rawQuery
signature = hex(HMAC_SHA256(OA_AUTH_SECRET, payload))
```

没有查询串时去掉 `?rawQuery`。内置管理页右上角填密钥后会用 Web Crypto 自动签名；密钥只存于浏览器 `sessionStorage`。浏览器 Web Crypto 仅在安全上下文可用，启用 HMAC 后请通过 `http://localhost:10085/` 或 HTTPS 域名访问管理页；通过局域网 HTTP IP 访问时请改用空密钥模式或用脚本/引擎客户端签名。

PowerShell 签名示例：

```powershell
$secret = 'change-me'
$ts = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds().ToString()
$path = '/api/oa/users/zhang'
$payload = "$ts.GET.$path"
$h = [System.Security.Cryptography.HMACSHA256]::new([Text.Encoding]::UTF8.GetBytes($secret))
$sig = [Convert]::ToHexString($h.ComputeHash([Text.Encoding]::UTF8.GetBytes($payload))).ToLowerInvariant()
Invoke-RestMethod "http://localhost:10085$path" -Headers @{ 'X-FK-Timestamp' = $ts; 'X-FK-Signature' = $sig }
```

## 7. 演示数据

默认种子（空库自动写入）：

- 部门：`GROUP` 集团总部、`EXEC` 经理层、`HR` 人力资源部、`FIN` 财务部、`DIGITAL` 数字化中心、`RD` 研发部（隶属数字化中心）、`GRAIN` 储备粮库
- 角色：`SUPER_ADMIN`、`HR_ADMIN`、`DEPT_MANAGER`、`FINANCE_APPROVER`（`CUSTOM_DEPT` = `FIN,EXEC`）、`GRAIN_APPROVER`、`APPROVER`、`EMPLOYEE`
- 岗位：`staff`、`dept_head`、`vp`、`accountant`、`engineer`、`keeper`、`registrar`、`hr_specialist`
- 人员：`admin`、`hr1`、`zhang`、`li`、`wang`、`boss`、`vp1`、`vp2`、`vp3`、`fin1`、`keeper`、`reg1`、`former`（停用离职演示账号）

## 8. 测试

新增了集成测试：目录种子与健康检查、部门树与子部门、人员角色/数据范围/负责人、批量校验、管理端 CRUD 闭环、HMAC 验签。

```powershell
.\gradlew.bat :axuu-flowkit-oa-mock:test
```

> 在包含中文的 Windows 路径下，如果 Gradle 测试 worker 报 `ClassNotFoundException`，可先用 `subst X: <当前 worktree>` 映射一个纯 ASCII 盘符，再从 `X:\` 运行同一命令；这是 Gradle/Windows 的 classpath 路径兼容问题，与业务代码无关。

## 9. 边界与后续

- 本工程目前模拟**单一公司**公共组织，不保存接入应用租户；`PUBLIC_OA` 应用共享这套公共目录；
- 引擎侧 `OrgDirectoryProvider / ExternalOaOrgProvider` 的 HTTP 客户端与本地缓存由主工程后续实现，本工程只提供稳定目录契约；
- `axuu-flowkit-admin` 的 `sys_user/sys_dept/sys_role` 保持独立，不由本模块直接读写；未来如需管理台选人，可通过 HTTP 调本目录接口；
- 管理端暂未做登录/RBAC，仅通过可选 HMAC 保护；真实生产人事 OA 应接入公司 SSO 与细粒度审计。
