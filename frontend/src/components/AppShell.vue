<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { auth, clearSession, isAdmin, setUser } from '../auth'
import { api } from '../api/http'
import { notify, refreshUnread } from '../notify'
import { ROLE_TEXT } from '../utils/format'
import { toast } from '../toast'
import UiDialog from './UiDialog.vue'
import type { UserInfo } from '../api/types'

const route = useRoute()
const router = useRouter()

const admin = computed(() => isAdmin())
const roleText = computed(() => (auth.user?.roles || []).map((r) => ROLE_TEXT[r] || r).join(' / ') || '—')

const workItems = [
  { to: '/dashboard', label: '工作台', adminOnly: true },
  { to: '/projects', label: '项目卷宗', adminOnly: false },
  { to: '/chat', label: '智能问答', adminOnly: false },
  { to: '/notifications', label: '消息通知', adminOnly: false },
]
const adminItems = [
  { to: '/admin/rules', label: '审查规则' },
  { to: '/admin/knowledge', label: '知识库' },
  { to: '/admin/users', label: '用户' },
  { to: '/admin/audit-logs', label: '操作日志' },
  { to: '/admin/security', label: '登录与在线' },
]

function isActive(to: string) {
  if (to === '/projects') {
    return route.path === '/projects' || route.path.startsWith('/projects/') || route.path.startsWith('/review-tasks/')
  }
  return route.path === to || route.path.startsWith(to + '/')
}

async function logout() {
  try {
    await api.post('/api/auth/logout')
  } catch {
    /* token may already be invalid */
  }
  clearSession()
  notify.unread = 0
  router.push('/login')
}

const pwdOpen = ref(false)
const oldPassword = ref('')
const newPassword = ref('')
const confirmPassword = ref('')
const pwdError = ref('')
const pwdSaving = ref(false)

function openPwd() {
  oldPassword.value = ''
  newPassword.value = ''
  confirmPassword.value = ''
  pwdError.value = ''
  pwdOpen.value = true
}

async function savePwd() {
  pwdError.value = ''
  if (!oldPassword.value) {
    pwdError.value = '请输入原密码'
    return
  }
  if (newPassword.value.length < 6 || newPassword.value.length > 64) {
    pwdError.value = '新密码长度需在 6 到 64 位之间'
    return
  }
  if (newPassword.value !== confirmPassword.value) {
    pwdError.value = '两次输入的新密码不一致'
    return
  }
  pwdSaving.value = true
  try {
    await api.put('/api/auth/password', { oldPassword: oldPassword.value, newPassword: newPassword.value })
    toast.ok('密码已修改')
    pwdOpen.value = false
  } catch (e: any) {
    pwdError.value = e?.message || '修改失败'
  } finally {
    pwdSaving.value = false
  }
}

onMounted(async () => {
  await refreshUnread()
  if (auth.token) {
    try {
      const me = await api.get<UserInfo>('/api/auth/me')
      setUser(me)
    } catch {
      /* 401 由全局处理 */
    }
  }
})

watch(
  () => route.path,
  () => {
    refreshUnread()
  }
)
</script>

<template>
  <div class="shell">
    <aside class="spine">
      <router-link to="/" class="brand" title="回到首页">
        <span class="brand-mark">勘</span>
        <span class="brand-text">
          <span class="brand-name">标勘智审</span>
          <span class="brand-sub">投标文件智能审查平台</span>
        </span>
      </router-link>

      <nav class="nav" aria-label="主导航">
        <div class="nav-group">
          <div class="nav-label">工作</div>
          <template v-for="item in workItems" :key="item.to">
            <router-link
              v-if="!item.adminOnly || admin"
              :to="item.to"
              class="nav-item"
              :class="{ active: isActive(item.to) }"
            >
              <span>{{ item.label }}</span>
              <span v-if="item.to === '/notifications' && notify.unread > 0" class="nav-badge">
                {{ notify.unread > 99 ? '99+' : notify.unread }}
              </span>
            </router-link>
          </template>
        </div>

        <div v-if="admin" class="nav-group">
          <div class="nav-label">管理</div>
          <router-link
            v-for="item in adminItems"
            :key="item.to"
            :to="item.to"
            class="nav-item"
            :class="{ active: isActive(item.to) }"
          >
            <span>{{ item.label }}</span>
          </router-link>
        </div>
      </nav>

      <div class="spine-foot">
        <div>
          <div class="user-name">{{ auth.user?.nickname || auth.user?.username || '未登录' }}</div>
          <div class="user-role">{{ roleText }}</div>
        </div>
        <div class="foot-links">
          <button class="spine-link" type="button" @click="openPwd">修改密码</button>
          <button class="spine-link" type="button" @click="logout">退出登录</button>
        </div>
      </div>
    </aside>

    <main class="main">
      <router-view />
    </main>

    <UiDialog v-model:open="pwdOpen" title="修改密码" width="420px">
      <form class="form-grid" @submit.prevent="savePwd">
        <div class="field">
          <label for="pwd-old">原密码</label>
          <input id="pwd-old" v-model="oldPassword" class="input" type="password" autocomplete="current-password" />
        </div>
        <div class="field">
          <label for="pwd-new">新密码</label>
          <input id="pwd-new" v-model="newPassword" class="input" type="password" autocomplete="new-password" />
          <span class="hint">6 到 64 位</span>
        </div>
        <div class="field">
          <label for="pwd-confirm">确认新密码</label>
          <input id="pwd-confirm" v-model="confirmPassword" class="input" type="password" autocomplete="new-password" />
        </div>
        <p v-if="pwdError" class="error-text" role="alert">{{ pwdError }}</p>
      </form>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="pwdOpen = false">取消</button>
        <button class="btn btn-primary" type="button" :disabled="pwdSaving" @click="savePwd">
          {{ pwdSaving ? '保存中…' : '保存新密码' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>
