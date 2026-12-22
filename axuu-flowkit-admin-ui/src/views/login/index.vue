<template>
  <div class="wrap">
    <!-- 顶部品牌栏（Clay 64px 暖奶油顶栏） -->
    <header class="top">
      <div class="logo-row">
        <span class="mark" aria-hidden="true">
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
            <rect x="2" y="2.5" width="4.5" height="4.5" rx="1.4" fill="#ffffff"/>
            <rect x="9.5" y="9" width="4.5" height="4.5" rx="1.4" fill="#a4d4c5"/>
            <path d="M6.5 4.75H10.5C11.19 4.75 11.75 5.31 11.75 6V9" stroke="#ffffff" stroke-width="1.5"
                  stroke-linecap="round"/>
            <circle cx="4.25" cy="11.25" r="2" fill="#ffb084"/>
          </svg>
        </span>
        <span class="name">FlowKit</span>
        <span class="env-pill">Admin</span>
      </div>
      <span class="conn-pill" :class="pingOk ? 'ok' : 'err'">
        <i class="dot"/>{{ pingOk ? '服务正常' : '未连通' }}
      </span>
    </header>

    <!-- 主体：Clay 7/5 暖奶油双栏（左 3D 黏土视觉 + 右白色登录卡片） -->
    <main class="stage">
      <section class="brand">
        <span class="eyebrow">WORKFLOW RUNTIME</span>
        <h1>流程编排与运行管理台</h1>
        <p class="slogan">
          Camunda 7.24 与 Flowable 7.1 各自独立运行。建模、发布、工作台办理、开放接入与办结回调在同一暖色工作区完成。
        </p>

        <!-- Clay hero-illustration-card（24px 圆角 + 3D 黏土插画 + 嵌入式流程状态片段） -->
        <div class="hero-card">
          <img :src="clayHero" alt="FlowKit 流程编排三维黏土插画" class="hero-img"/>
          <div class="mockup" aria-hidden="true">
            <div class="mk-head">
              <span class="mono mk-id">INIT-45B14A05</span>
              <span class="mk-pill"><i class="dot ok"/>RUNNING</span>
            </div>
            <div class="mk-nodes">
              <div class="mk-node teal">
                <span class="mk-title">发起立项</span>
                <span class="mono mk-meta">start · 已完成</span>
              </div>
              <div class="mk-node lavender">
                <span class="mk-title">部门初审</span>
                <span class="mono mk-meta">t1 · 进行中</span>
              </div>
              <div class="mk-node peach">
                <span class="mk-title">财务复核</span>
                <span class="mono mk-meta">t2 · 待流转</span>
              </div>
            </div>
          </div>
        </div>

        <div class="pills">
          <div class="feat-chip">
            <span class="swatch teal"/>
            <span><strong>引擎独立</strong> · 内置 <code class="mono">/api/open/**</code></span>
          </div>
          <div class="feat-chip">
            <span class="swatch lavender"/>
            <span><strong>热发布治理</strong> · BPMN 设计与 XSD 校验</span>
          </div>
          <div class="feat-chip">
            <span class="swatch peach"/>
            <span><strong>细粒度权限</strong> · RBAC 与加密登录</span>
          </div>
        </div>
      </section>

      <section class="pane">
        <div class="card">
          <span class="card-tag">欢迎回来</span>
          <h2>登录管理台</h2>
          <p class="sub">使用管理员或业务账号进入 FlowKit</p>

          <el-form @submit.prevent="doLogin" size="large" label-position="top">
            <el-form-item label="账号">
              <el-input v-model="form.username" placeholder="输入登录账号" :prefix-icon="User" autocomplete="username"/>
            </el-form-item>
            <el-form-item label="密码">
              <el-input
                  v-model="form.password"
                  type="password"
                  show-password
                  placeholder="输入登录密码"
                  :prefix-icon="Lock"
                  autocomplete="current-password"
                  @keyup.enter="doLogin"
              />
            </el-form-item>
          </el-form>

          <el-button type="primary" class="go" size="large" :loading="loading" @click="doLogin">
            {{ loading ? '正在验证...' : '登录' }}
          </el-button>

          <div class="tips">
            <span class="tip-lbl">默认演示账号</span>
            <span class="mono cred">admin / {{ 'admin' + '123' }}</span>
          </div>
        </div>
        <div class="foot">FlowKit Admin · © 2026 kosin</div>
      </section>
    </main>
  </div>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {useRoute, useRouter} from 'vue-router'
import {ElMessage} from 'element-plus'
import {Lock, User} from '@element-plus/icons-vue'
import {useAuthStore} from '@/stores/auth'
import {ping} from '@/api/system'
import clayHero from '@/assets/clay-hero.jpg'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const form = reactive({username: 'admin', password: ''})
const loading = ref(false)
const pingOk = ref(false)

onMounted(async () => {
  try {
    await ping()
    pingOk.value = true
  } catch {
    pingOk.value = false
  }
})

async function doLogin() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入账号与密码')
    return
  }
  loading.value = true
  try {
    await auth.doLogin(form.username, form.password)
    router.push((route.query.redirect as string) || '/dashboard')
  } catch {
    // 拦截器与 auth store 已处理错误提示与公钥轮换重试
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.wrap {
  min-height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--color-canvas);
  color: var(--color-ink);
}

.top {
  height: 64px;
  max-width: 1280px;
  width: 100%;
  margin: 0 auto;
  padding: 0 32px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex: none;
}

.logo-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.mark {
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: var(--color-brand-teal);
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.name {
  font-family: var(--font-display);
  font-size: 18px;
  font-weight: 500;
  letter-spacing: -0.4px;
  color: var(--color-ink);
}

.env-pill {
  font-size: 11px;
  font-weight: 600;
  color: var(--color-brand-teal);
  background: var(--color-brand-mint);
  border-radius: var(--radius-pill);
  padding: 2px 9px;
}

.stage {
  flex: 1;
  max-width: 1280px;
  width: 100%;
  margin: 0 auto;
  padding: 24px 32px 48px;
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(360px, 0.9fr);
  gap: 56px;
  align-items: center;
}

.eyebrow {
  display: inline-block;
  margin-bottom: 14px;
  padding: 4px 12px;
  border-radius: var(--radius-pill);
  background: var(--color-surface-card);
  color: var(--color-body-strong);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 1.5px;
}

.brand h1 {
  margin: 0 0 12px;
  font-family: var(--font-display);
  font-size: 42px;
  font-weight: 500;
  line-height: 1.1;
  letter-spacing: -1.2px;
  color: var(--color-ink);
}

.slogan {
  margin: 0 0 26px;
  max-width: 580px;
  font-size: 15px;
  line-height: 1.55;
  color: var(--color-body);
}

.hero-card {
  position: relative;
  background: var(--color-surface-soft);
  border: 1px solid var(--color-surface-strong);
  border-radius: var(--radius-xl);
  overflow: hidden;
  padding-bottom: 16px;
}

.hero-img {
  display: block;
  width: 100%;
  height: 290px;
  object-fit: cover;
  object-position: center 62%;
}

.mockup {
  margin: -14px 18px 0;
  position: relative;
  background: var(--color-surface-white);
  border: 1px solid var(--color-hairline);
  border-radius: var(--radius-lg);
  padding: 14px 16px;
}

.mk-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.mk-id {
  font-size: 12px;
  color: var(--color-muted);
}

.mk-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 600;
  color: #144034;
  background: #e2f3ec;
  border-radius: var(--radius-pill);
  padding: 2px 10px;
}

.mk-nodes {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.mk-node {
  border-radius: var(--radius-md);
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.mk-node.teal {
  background: var(--color-brand-teal);
  color: var(--color-on-dark);
}

.mk-node.teal .mk-meta {
  color: rgba(255, 255, 255, 0.78);
}

.mk-node.lavender {
  background: var(--color-brand-lavender);
  color: var(--color-ink);
}

.mk-node.peach {
  background: var(--color-brand-peach);
  color: var(--color-ink);
}

.mk-title {
  font-size: 13px;
  font-weight: 600;
}

.mk-meta {
  font-size: 11px;
  opacity: 0.82;
}

.pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 16px;
}

.feat-chip {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  background: var(--color-surface-card);
  border-radius: var(--radius-pill);
  padding: 6px 12px;
  font-size: 12px;
  color: var(--color-body);
  white-space: nowrap;
}

.feat-chip strong {
  color: var(--color-ink);
  font-weight: 600;
}

.feat-chip code {
  font-size: 11px;
  color: var(--color-brand-teal);
}

.swatch {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
}

.swatch.teal {
  background: var(--color-brand-teal);
}

.swatch.lavender {
  background: var(--color-brand-lavender);
}

.swatch.peach {
  background: var(--color-brand-peach);
}

.pane {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.card {
  width: 100%;
  max-width: 420px;
  background: var(--color-surface-white);
  border: 1px solid var(--color-hairline);
  border-radius: var(--radius-xl);
  padding: 36px 32px 30px;
}

.card-tag {
  display: inline-block;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-ink);
  background: var(--color-brand-ochre);
  border-radius: var(--radius-pill);
  padding: 3px 11px;
  margin-bottom: 14px;
}

.card h2 {
  margin: 0 0 6px;
  font-family: var(--font-display);
  font-size: 28px;
  font-weight: 500;
  letter-spacing: -0.6px;
  color: var(--color-ink);
}

.sub {
  margin: 0 0 24px;
  font-size: 14px;
  color: var(--color-muted);
}

.go {
  width: 100%;
  margin-top: 8px;
}

.tips {
  margin-top: 22px;
  padding: 10px 14px;
  background: var(--color-surface-soft);
  border-radius: var(--radius-md);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.tip-lbl {
  font-size: 12px;
  color: var(--color-muted);
}

.cred {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-ink);
}

.conn-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  font-weight: 500;
  border-radius: var(--radius-pill);
  padding: 5px 12px;
  background: var(--color-surface-card);
  color: var(--color-ink);
  white-space: nowrap;
}

.dot {
  display: inline-block;
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.dot.ok,
.conn-pill.ok .dot {
  background: var(--color-success);
}

.conn-pill.err .dot {
  background: var(--color-error);
}

.foot {
  margin-top: 20px;
  font-size: 12px;
  color: var(--color-muted-soft);
}

@media (max-width: 960px) {
  .top {
    padding: 0 18px;
  }

  .stage {
    grid-template-columns: 1fr;
    gap: 28px;
    padding: 12px 18px 36px;
  }

  .brand h1 {
    font-size: 32px;
    letter-spacing: -0.6px;
  }

  .hero-img {
    height: 220px;
  }

  .pane {
    order: -1;
  }

  .card {
    max-width: 100%;
    padding: 28px 22px;
  }
}

@media (max-width: 560px) {
  .mk-nodes {
    grid-template-columns: 1fr;
  }
}
</style>
