# axuu-flowkit-admin-ui

FlowKit 运行时流程管理台前端，基于 **Vue 3 + Vite 5 + TypeScript + Element Plus + Pinia + Vue Router + bpmn-js 17** 构建。

## 1. 环境要求

| 项 | 要求 |
|---|---|
| Node.js | ≥ 18（推荐 LTS） |
| 包管理器 | 推荐 **pnpm**（仓库自带 `pnpm-lock.yaml`），亦可使用 npm |
| 后端服务 | `axuu-flowkit-admin`（`:10083`）；流程相关能力需至少启动一套引擎（`axuu-flowkit-camunda :10081` 或 `axuu-flowkit-flowable :10082`）；CUSTOM 表单示例按需启动 `axuu-flowkit-example :10084` |
| 数据库 | 初始化请参考 [`../sql/README.md`](../sql/README.md) |

## 2. 本地开发

```bash
cd axuu-flowkit-admin-ui
pnpm install
pnpm dev          # 启动开发服务器 http://localhost:5173
```

- `vite.config.ts` 默认将 `/api` 代理至 `http://localhost:10083`；后端更换端口时同步调整代理目标即可。
- 默认演示账号：`admin / admin123`；演示用户 `zhang / li / wang / keeper` 密码为 `flowkit`（生产请务必修改）。
- JWT 存储在 `localStorage` 键 `ff-token` 中。
- `pnpm preview` 仅用于静态预览，不带 `/api` 代理；接口联调请使用 `pnpm dev` 或 Nginx / 一体化部署。
- 若 pnpm 提示 `ERR_PNPM_IGNORED_BUILDS`，请检查 `pnpm-workspace.yaml` 中 `esbuild` 与 `vue-demi` 的构建脚本放行设置后重新 `pnpm install`。

## 3. 构建

```bash
pnpm build        # vue-tsc 类型检查 + vite 生产打包
pnpm build:fast   # 跳过类型检查快速出包
```

构建产物输出到 `dist/` 目录。

## 4. 部署方式

### 方式 A：一体化部署（内置于 `axuu-flowkit-admin`，单进程对外）

1. 执行 `pnpm build` 生成 `dist/`；
2. 清空 `../axuu-flowkit-admin/src/main/resources/static/`，将 `dist/` 全部内容拷入该目录（该目录已加入 `.gitignore`，不提交编译产物）；
3. 打包后端并启动：
   ```bash
   ./gradlew :axuu-flowkit-admin:bootJar
   java -jar axuu-flowkit-admin/build/libs/axuu-flowkit-admin-1.0.0.jar
   ```
4. 直接访问 `http://localhost:10083/`。后端 `SpaWebConfig` 已处理 History 路由兜底，缺失静态资源保持 404，`/api/admin/**` 鉴权不受影响。

### 方式 B：Nginx 独立托管（前后端分离）

将 `dist/` 部署到静态站点目录，参考配置：

```nginx
server {
    listen 80;
    server_name flow.example.com;

    location / {
        root  /srv/axuu-flowkit-admin-ui/dist;
        index index.html;
        try_files $uri $uri/ /index.html;   # Vue Router History 模式必需
    }

    location /api/admin/ {
        proxy_pass http://127.0.0.1:10083;   # 原样转发，不要 rewrite 前缀
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }

    location /api/open/ {
        proxy_pass http://127.0.0.1:10082;   # 指向实际部署的引擎（Flowable 10082 或 Camunda 10081）
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }
}
```

> 如需部署在子路径（如 `/flow/`），请在 `vite.config.ts` 配置 `base: '/flow/'` 并同步调整 Nginx `location`。

## 5. 主要功能模块

- **驾驶舱**：运行实例、今日发起、我的待办、超时催办统计与近 7 日发起趋势。
- **工作台**：流程模板发起、我的待办 / 已办 / 我发起的（支持办理、退回节点自动计算、转办、委派、前/后加签、减签、撤回、撤销、催办）、我的抄送、流程实例运维（流转图着色叠加、变量编辑、迁移向导、HTML/PDF 审批单打印导出）、消息中心。
- **流程设计**：流程分类、流程模型（内置 `bpmn-js` 设计器、候选人策略、字段级权限矩阵、校验部署与 BPMN 导入/导出）、流程定义版本管理、动态表单设计、CUSTOM 远程表单适配器管理、用户组。
- **流程分析**：发起与办结趋势、节点耗时 Top 榜、滞留任务预警与退回记录统计。
- **系统管理**：用户、部门、岗位、角色、菜单、操作日志、**开放接入**（含「接入授权」与「租户管理」双 Tab，支持按引擎绑定审批流、确认交付/吊销授权码、重发回调与注册引擎原生 `tenantId`）、**调用审计**（开放接口调用日志与业务流办结回调重发）。

## 6. 目录结构与源码文件职责说明

前端严格与流程引擎解耦，所有接口只请求 `axuu-flowkit-admin` 的 `/api/admin/**`，源码位于 `src/`：

### 入口、布局、路由与状态管理

| 文件 | 职责与作用 |
|---|---|
| `src/main.ts` / `src/App.vue` | Vue 3 应用挂载入口、Element Plus / Pinia / Router 与全局自定义指令注册；根组件 `App.vue` 承载 `<router-view />`。 |
| `src/layout/index.vue` | 管理台主布局壳：左侧动态权限菜单栏、顶部面包屑/个人中心/改密弹窗与主内容区。 |
| `src/router/index.ts` | 静态路由表（`/login`、`/403`、根布局壳）与全局路由守卫（JWT 校验、拉取 `/me` 动态挂路由、未授权拦截）。 |
| `src/router/dynamic.ts` | 将后端 `sys_menu` 下发的菜单树动态转换为 Vue Router 路由记录并映射至 `src/views/**` 组件。 |
| `src/stores/auth.ts` | 登录态 Pinia Store：管理 JWT Token（`localStorage` 键 `ff-token`）、当前用户信息、菜单树、按钮权限集合 `perms` 与登出清理。 |
| `src/stores/capability.ts` | 能力注册表 Pinia Store：缓存 `GET /api/admin/capabilities` 返回的双引擎在线状态、候选策略、字段权限、表单类型等元数据供设计器与驾驶舱动态消费。 |
| `src/directives/perm.ts` | 自定义按钮权限指令 `v-perm="'system:user:create'"`，按 `auth.perms`（含 `*:*:*` 通配）动态隐藏无权按钮。 |
| `src/styles/index.css` / `src/assets/clay-hero.jpg` | Clay 暖奶油风格全局设计令牌与样式（`#fffaf0` 画布、卡片/表格/BPMN 画布主题）及登录页 3D 视觉图。 |

### API 客户端封装（`src/api/`）

| 文件 | 职责与作用 |
|---|---|
| `src/api/http.ts` | Axios 实例封装：统一附加 `Authorization: Bearer <token>` 请求头、解包后端 `{ ok, data, error }` 响应、统一提示业务错误并在 401 时跳回登录页。 |
| `src/api/auth.ts` | 登录、拉取 RSA 公钥（`/auth/public-key`）、查询当前用户 `/auth/me` 与修改密码接口。 |
| `src/api/capability.ts` | 能力注册表查询接口（`/capabilities`）。 |
| `src/api/bpm.ts` | 流程全域接口：分类、模型草稿与校验部署/导入导出、定义版本、动态表单、CUSTOM 适配器、模板、任务工作台（认领/办理/退回/加减签/转办/委派/催办）、实例运维（轨迹/变量/迁移/打印）、抄送、驾驶舱与流程 BI。 |
| `src/api/system.ts` | 系统管理接口：用户、部门、岗位、角色、菜单、租户、站内信、操作日志、引擎身份同步，以及开放接入管理与调用审计代理接口。 |

### 核心业务组件与工具函数（`src/components/` & `src/utils/`）

| 文件 | 职责与作用 |
|---|---|
| `src/components/bpmn/designer.vue` | 基于 `bpmn-js 17` 的可视化流程设计器：集成 Flowable/Camunda 命名空间属性面板、候选人策略配置、节点字段权限矩阵、超时提醒与退回配置。 |
| `src/components/bpmn/ffModdle.ts` | 自定义 BPMN Moddle 扩展描述符，定义 `flowable:` / `camunda:` 扩展属性元数据供 `bpmn-js` 读写。 |
| `src/components/bpmn/viewer.vue` | 只读流程图查看器：支持在实例详情与监控页按轨迹高亮已完成节点、当前活跃节点与已走连线。 |
| `src/components/form/FormRender.vue` | 通用动态表单渲染器：同时承接平台内置 `NORMAL` 表单与外部 `CUSTOM` 远程适配器 Schema，并按节点字段权限（`EDIT` / `READ` / `HIDDEN` / `REQUIRED`）控制字段交互。 |
| `src/utils/ensureDiagram.ts` | 无 DI 图形自动补齐工具：解析缺少 `<bpmndi:BPMNDiagram>` 坐标层的外部 BPMN XML 并生成确定性网格布局，确保设计器与查看器正常渲染。 |
| `src/utils/bpmXml.ts` | BPMN XML 读写与节点提取辅助函数（解析节点列表、替换命名空间、提取流程 key/name 等）。 |
| `src/utils/rsa.ts` | 浏览器原生 WebCrypto `RSA-OAEP(SHA-256)` 公钥加密工具，用于登录与改密口令密文传输。 |
| `src/utils/dict.ts` | 通用状态标签与业务枚举字典映射（引擎名、审批状态、回调状态、授权状态等）。 |
| `src/utils/download.ts` | 二进制流文件下载工具（用于 BPMN XML/ZIP 导出与审批单 HTML/PDF 下载）。 |
| `src/utils/device.ts` | 视口/设备尺寸检测辅助，支撑窄屏响应式侧边栏折叠。 |

### 页面视图（`src/views/`）

| 分组 | 文件与页面职责 |
|---|---|
| 公共页 | `views/login/index.vue`（登录页，自动 RSA 加密）、`views/dashboard/index.vue`（驾驶舱 KPI 与 7 日趋势）、`views/error/403.vue`（无权限提示页）、`views/placeholder/index.vue`（未实现路由占位页）。 |
| 工作台与运维（`views/bpm/`） | `template/index.vue`（流程模板发起）、`task/index.vue`（待办/已办/我发起工作台与全套审批动作）、`cc/index.vue`（我的抄送）、`instance/index.vue`（实例运维、流转图高亮、变量编辑、迁移向导与打印导出）、`bi/index.vue`（流程耗时/滞留/退回 BI 分析）。 |
| 流程设计（`views/bpm/`） | `category/index.vue`（流程分类）、`model/index.vue`（模型列表、部署与导入导出）、`model/design.vue`（全屏 `bpmn-js` 设计器页）、`definition/index.vue`（流程定义版本激活/挂起/删除）、`form/index.vue`（动态表单配置）、`adapter/index.vue`（CUSTOM 远程表单适配器登记）。 |
| 系统管理（`views/system/`） | `user/index.vue`（用户与双引擎同步）、`dept/index.vue`（部门树）、`post/index.vue`（岗位）、`role/index.vue`（角色、菜单授权与数据范围）、`menu/index.vue`（动态菜单与按钮权限）、`notice/index.vue`（站内信消息中心）、`operlog/index.vue`（操作审计日志）、`access/index.vue`（**开放接入**，内嵌「接入授权」与「租户管理」双 Tab）、`tenant/index.vue`（租户管理视图，由 `access/index.vue` 作为 `TenantView` 内嵌引用，**请勿删除**）、`audit/index.vue`（开放接口调用审计与回调重发）。 |

### 构建与配置说明

| 文件 | 说明 |
|---|---|
| `vite.config.ts` | Vite 5 构建与开发代理配置：默认监听 `5173`，将 `/api` 代理至 `http://localhost:10083`；如需子路径部署可在此配置 `base`。 |
| `package.json` / `pnpm-workspace.yaml` | 依赖声明、脚本命令（`dev` / `build` / `build:fast` / `preview`）与 `esbuild` / `vue-demi` 构建脚本放行配置。 |
| `tsconfig.json` / `tsconfig.node.json` / `env.d.ts` | TypeScript 编译选项、路径别名 `@ -> src` 与 Vue SFC 类型声明。 |

---

## 7. 开发注意事项

1. **后端菜单驱动权限**：侧边栏菜单与按钮权限由 `sys_menu` 与 `/api/admin/auth/me` 动态下发；菜单缺失或按钮不可见请优先检查角色菜单授权。
2. **统一响应与状态码**：后端返回统一包装 `{ ok, data, error }`，业务拒绝返回 HTTP `400`，权限不足返回 `403`，启停状态统一使用数字 `1`（启用）/ `0`（停用）。
3. **无 DI 图形自动补齐**：`src/utils/ensureDiagram.ts` 负责为缺少图形坐标层的外部 BPMN XML 自动补全布局，请勿移除。
4. **口令加密传输**：管理端默认启用 RSA-OAEP(SHA-256) 口令密文传输，前端自动通过 `GET /api/admin/auth/public-key` 拉取公钥并用 WebCrypto 加密提交；多实例部署时请在后端配置固定 `flowkit.security.rsa-private-key`。
5. **生产密钥配置**：正式部署前务必通过环境变量覆盖 `JWT_SECRET`、`HOOK_SECRET` 与数据库口令。
