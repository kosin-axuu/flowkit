# axuu-flowkit-admin-ui

FlowKit 运行时流程管理台前端，基于 **Vue 3 + Vite 5 + TypeScript + Element Plus + Pinia + Vue Router + bpmn-js 17** 构建。

## 1. 环境要求

| 项 | 要求 |
|---|---|
| Node.js | ≥ 18（推荐 LTS） |
| 包管理器 | 推荐 **pnpm**（仓库自带 `pnpm-lock.yaml`），亦可使用 npm |
| 后端服务 | `axuu-flowkit-admin`（`:8083`）；流程相关能力需至少启动一套引擎（`axuu-flowkit-camunda :8081` 或 `axuu-flowkit-flowable :8082`）；CUSTOM 表单示例按需启动 `axuu-flowkit-biz-example :8084` |
| 数据库 | 初始化请参考 [`../sql/README.md`](../sql/README.md) |

## 2. 本地开发

```bash
cd axuu-flowkit-admin-ui
pnpm install
pnpm dev          # 启动开发服务器 http://localhost:5173
```

- `vite.config.ts` 默认将 `/api` 代理至 `http://localhost:8083`；后端更换端口时同步调整代理目标即可。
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
4. 直接访问 `http://localhost:8083/`。后端 `SpaWebConfig` 已处理 History 路由兜底，缺失静态资源保持 404，`/api/admin/**` 鉴权不受影响。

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
        proxy_pass http://127.0.0.1:8083;   # 原样转发，不要 rewrite 前缀
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }

    location /api/open/ {
        proxy_pass http://127.0.0.1:8082;   # 指向实际部署的引擎（Flowable 8082 或 Camunda 8081）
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

## 6. 开发注意事项

1. **后端菜单驱动权限**：侧边栏菜单与按钮权限由 `sys_menu` 与 `/api/admin/auth/me` 动态下发；菜单缺失或按钮不可见请优先检查角色菜单授权。
2. **统一响应与状态码**：后端返回统一包装 `{ ok, data, error }`，业务拒绝返回 HTTP `400`，权限不足返回 `403`，启停状态统一使用数字 `1`（启用）/ `0`（停用）。
3. **无 DI 图形自动补齐**：`src/utils/ensureDiagram.ts` 负责为缺少图形坐标层的外部 BPMN XML 自动补全布局，请勿移除。
4. **口令加密传输**：管理端默认启用 RSA-OAEP(SHA-256) 口令密文传输，前端自动通过 `GET /api/admin/auth/public-key` 拉取公钥并用 WebCrypto 加密提交；多实例部署时请在后端配置固定 `flowkit.security.rsa-private-key`。
5. **生产密钥配置**：正式部署前务必通过环境变量覆盖 `JWT_SECRET`、`HOOK_SECRET` 与数据库口令。
