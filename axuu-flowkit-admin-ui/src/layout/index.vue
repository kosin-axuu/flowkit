<template>
  <el-container class="shell">
    <el-aside v-if="!isMobile" :width="collapsed ? '64px' : '236px'" class="sidebar">
      <div class="logo" :class="{ compact: collapsed }" @click="router.push('/dashboard')">
        <span class="brand-mark" aria-hidden="true">
          <svg width="15" height="15" viewBox="0 0 16 16" fill="none">
            <rect x="2" y="2.5" width="4.5" height="4.5" rx="1.4" fill="#ffffff"/>
            <rect x="9.5" y="9" width="4.5" height="4.5" rx="1.4" fill="#a4d4c5"/>
            <path d="M6.5 4.75H10.5C11.19 4.75 11.75 5.31 11.75 6V9" stroke="#ffffff" stroke-width="1.5"
                  stroke-linecap="round"/>
            <circle cx="4.25" cy="11.25" r="2" fill="#ffb084"/>
          </svg>
        </span>
        <span v-if="!collapsed" class="brand-text">FlowKit</span>
        <span v-if="!collapsed" class="brand-env">Admin</span>
      </div>
      <el-scrollbar class="nav-scroll">
        <el-menu :default-active="route.path" :collapse="collapsed" :collapse-transition="false" router unique-opened>
          <el-menu-item index="/dashboard">
            <el-icon>
              <Odometer/>
            </el-icon>
            <template #title>驾驶舱</template>
          </el-menu-item>
          <template v-for="m in menuTree" :key="m.id">
            <el-sub-menu v-if="m.children && m.children.length" :index="'D' + m.id">
              <template #title>
                <el-icon>
                  <component :is="iconOf(m.icon)"/>
                </el-icon>
                <span>{{ m.name }}</span>
              </template>
              <el-menu-item v-for="c in m.children" :key="c.id" :index="full(m, c)">
                <el-icon>
                  <component :is="iconOf(c.icon)"/>
                </el-icon>
                <template #title>{{ c.name }}</template>
              </el-menu-item>
            </el-sub-menu>
            <el-menu-item v-else :index="'/' + (m.path || '')">
              <el-icon>
                <component :is="iconOf(m.icon)"/>
              </el-icon>
              <template #title>{{ m.name }}</template>
            </el-menu-item>
          </template>
        </el-menu>
      </el-scrollbar>
    </el-aside>

    <el-container class="workspace">
      <el-header class="topbar" height="64px">
        <button v-if="!isMobile" type="button" class="icon-btn" :aria-label="collapsed ? '展开侧栏' : '收起侧栏'"
                @click="collapsed = !collapsed">
          <el-icon :size="16">
            <Fold v-if="!collapsed"/>
            <Expand v-else/>
          </el-icon>
        </button>
        <button v-else type="button" class="icon-btn" aria-label="打开导航" @click="navOpen = true">
          <el-icon :size="16">
            <Expand/>
          </el-icon>
        </button>
        <span class="crumb-sep" aria-hidden="true">/</span>
        <span class="crumb">{{ route.meta.title || '工作区' }}</span>
        <div class="spacer"/>
        <el-dropdown trigger="click">
          <button type="button" class="user-btn">
            <span class="avatar">{{ userInitial }}</span>
            <span class="uname">{{ displayName }}</span>
            <el-icon :size="12" class="caret">
              <ArrowDown/>
            </el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item @click="auth.doLogout().then(() => router.push('/login'))">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-header>
      <el-main class="main" :style="{ padding: isMobile ? '14px' : '28px 32px' }">
        <router-view/>
      </el-main>
    </el-container>

    <!-- 移动端抽屉导航 -->
    <el-drawer v-model="navOpen" direction="ltr" size="240px" :with-header="false" class="nav-drawer">
      <div class="logo" @click="navOpen = false; router.push('/dashboard')">
        <span class="brand-mark" aria-hidden="true">
          <svg width="15" height="15" viewBox="0 0 16 16" fill="none">
            <rect x="2" y="2.5" width="4.5" height="4.5" rx="1.4" fill="#ffffff"/>
            <rect x="9.5" y="9" width="4.5" height="4.5" rx="1.4" fill="#a4d4c5"/>
            <path d="M6.5 4.75H10.5C11.19 4.75 11.75 5.31 11.75 6V9" stroke="#ffffff" stroke-width="1.5"
                  stroke-linecap="round"/>
            <circle cx="4.25" cy="11.25" r="2" fill="#ffb084"/>
          </svg>
        </span>
        <span class="brand-text">FlowKit</span>
        <span class="brand-env">Admin</span>
      </div>
      <el-scrollbar class="nav-scroll">
        <el-menu :default-active="route.path" router unique-opened @select="navOpen = false">
          <el-menu-item index="/dashboard">
            <el-icon>
              <Odometer/>
            </el-icon>
            <template #title>驾驶舱</template>
          </el-menu-item>
          <template v-for="m in menuTree" :key="m.id">
            <el-sub-menu v-if="m.children && m.children.length" :index="'D' + m.id">
              <template #title>
                <el-icon>
                  <component :is="iconOf(m.icon)"/>
                </el-icon>
                <span>{{ m.name }}</span>
              </template>
              <el-menu-item v-for="c in m.children" :key="c.id" :index="full(m, c)">
                <el-icon>
                  <component :is="iconOf(c.icon)"/>
                </el-icon>
                <template #title>{{ c.name }}</template>
              </el-menu-item>
            </el-sub-menu>
            <el-menu-item v-else :index="'/' + (m.path || '')">
              <el-icon>
                <component :is="iconOf(m.icon)"/>
              </el-icon>
              <template #title>{{ m.name }}</template>
            </el-menu-item>
          </template>
        </el-menu>
      </el-scrollbar>
    </el-drawer>
  </el-container>
</template>

<script setup lang="ts">
import {computed, ref} from 'vue'
import {useRoute, useRouter} from 'vue-router'
import * as ElIcons from '@element-plus/icons-vue'
import {isMobile} from '@/utils/device'
import {useAuthStore} from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const collapsed = ref(false)
const navOpen = ref(false)

const menuTree = computed(() => (auth.menus || []).filter((m: any) => m.type !== 'F'))
const displayName = computed(() => auth.user?.nickname || auth.user?.username || 'User')
const userInitial = computed(() => displayName.value.slice(0, 1).toUpperCase())

function full(parent: any, child: any) {
  const p = parent.path || ''
  const c = child.path || ''
  const base = p.startsWith('/') ? p : '/' + p
  return base.replace(/\/$/, '') + '/' + c
}

function iconOf(name?: string) {
  const raw = (name || 'Menu').trim()
  const pascal = raw.charAt(0).toUpperCase() + raw.slice(1)
  const icons = ElIcons as unknown as Record<string, any>
  return icons[pascal] || icons[raw] || icons.Menu
}
</script>

<style scoped>
.shell {
  height: 100%;
  background: var(--color-canvas);
}

.sidebar {
  display: flex;
  flex-direction: column;
  background: var(--color-surface-soft);
  border-right: 1px solid var(--color-hairline);
  transition: width 0.18s ease;
  overflow: hidden;
}

.logo {
  height: 64px;
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 18px;
  border-bottom: 1px solid var(--color-hairline);
  cursor: pointer;
  user-select: none;
}

.logo.compact {
  justify-content: center;
  padding: 0;
}

.brand-mark {
  width: 30px;
  height: 30px;
  border-radius: 10px;
  background: var(--color-brand-teal);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.brand-text {
  font-family: var(--font-display);
  font-size: 16px;
  font-weight: 500;
  letter-spacing: -0.4px;
  color: var(--color-ink);
  white-space: nowrap;
}

.brand-env {
  font-family: var(--font-sans);
  font-size: 11px;
  font-weight: 600;
  color: var(--color-brand-teal);
  background: var(--color-brand-mint);
  border-radius: var(--radius-pill);
  padding: 1px 8px;
  line-height: 18px;
}

.nav-scroll {
  flex: 1;
  min-height: 0;
  padding: 12px 0;
}

.workspace {
  min-width: 0;
  background: var(--color-canvas);
}

.topbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 24px;
  background: var(--color-canvas);
  border-bottom: 1px solid var(--color-hairline);
}

.icon-btn {
  width: 36px;
  height: 36px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  color: var(--color-muted);
  cursor: pointer;
  transition: background-color 0.14s ease, color 0.14s ease, border-color 0.14s ease;
}

.icon-btn:hover {
  background: var(--color-surface-card);
  border-color: var(--color-surface-strong);
  color: var(--color-ink);
}

.crumb-sep {
  color: var(--color-muted-soft);
  font-size: 14px;
}

.crumb {
  font-size: 14px;
  font-weight: 500;
  color: var(--color-body-strong);
}

.spacer {
  flex: 1;
}

.user-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 12px 4px 5px;
  background: var(--color-surface-card);
  border: 1px solid var(--color-surface-strong);
  border-radius: var(--radius-pill);
  color: var(--color-ink);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 0.14s ease, border-color 0.14s ease;
}

.user-btn:hover {
  background: var(--color-surface-strong);
  border-color: var(--color-hairline-warm);
}

.avatar {
  width: 26px;
  height: 26px;
  border-radius: var(--radius-pill);
  background: var(--color-brand-lavender);
  color: var(--color-ink);
  font-size: 12px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.uname {
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.caret {
  color: var(--color-muted);
}

.main {
  background: var(--color-canvas);
  overflow: auto;
}

:deep(.nav-drawer .el-drawer__body) {
  padding: 0;
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--color-surface-soft);
}
</style>
