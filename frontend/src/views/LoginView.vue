<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../api/http'
import type { LoginResp } from '../api/types'
import { isAdmin, setSession } from '../auth'

const route = useRoute()
const router = useRouter()

const username = ref('')
const password = ref('')
const error = ref('')
const loading = ref(false)

async function submit() {
  error.value = ''
  if (!username.value.trim() || !password.value) {
    error.value = '请输入账号和密码'
    return
  }
  loading.value = true
  try {
    const resp = await api.post<LoginResp>('/api/auth/login', {
      username: username.value.trim(),
      password: password.value,
    })
    setSession(resp.token, resp.user)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    const target = redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : ''
    await router.replace(target || (isAdmin() ? '/dashboard' : '/projects'))
  } catch (e: any) {
    error.value = e?.message || '登录失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <aside class="login-plate" aria-hidden="true">
      <div class="plate-brand">
        <span class="brand-mark">勘</span>
        <span class="plate-name">标勘智审</span>
      </div>
      <p class="plate-line">逐页对校，</p>
      <p class="plate-line">逐条落印。</p>
      <p class="plate-note">投标文件智能审查平台</p>
      <div class="plate-foot">
        <span>解析</span><span>规则审查</span><span>复核导出</span>
      </div>
    </aside>

    <main class="login-main">
      <section class="login-sheet" aria-labelledby="login-title">
        <header class="login-head">
          <p class="login-kicker">投 标 文 件 智 能 审 查</p>
          <h1 id="login-title" class="login-title">登录</h1>
          <p class="login-sub">使用平台分配的账号进入工作区。</p>
        </header>
        <form class="login-form" @submit.prevent="submit">
          <div class="field">
            <label for="login-username">账号</label>
            <input
              id="login-username"
              v-model="username"
              class="input"
              autocomplete="username"
              placeholder="请输入账号"
              autofocus
            />
          </div>
          <div class="field">
            <label for="login-password">密码</label>
            <input
              id="login-password"
              v-model="password"
              class="input"
              type="password"
              autocomplete="current-password"
              placeholder="请输入密码"
            />
          </div>
          <p v-if="error" class="error-text" role="alert">{{ error }}</p>
          <button class="btn btn-primary btn-block login-submit" type="submit" :disabled="loading">
            {{ loading ? '正在登录…' : '登录' }}
          </button>
        </form>
        <p class="login-foot">忘记密码请联系平台管理员重置。</p>
      </section>
    </main>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(320px, 42%) 1fr;
  background: var(--paper);
}

.login-plate {
  background: var(--spine);
  color: var(--spine-text);
  padding: 56px 52px 44px;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.login-plate::after {
  content: '';
  position: absolute;
  inset: 22px;
  border: 1px solid rgba(211, 218, 211, 0.14);
  pointer-events: none;
}

.plate-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 72px;
}

.plate-name {
  font-family: var(--font-display);
  font-size: 24px;
  letter-spacing: 0.12em;
  color: #f2f4ef;
}

.plate-line {
  font-family: var(--font-display);
  font-size: 46px;
  line-height: 1.3;
  letter-spacing: 0.06em;
  color: #f2f4ef;
}

.plate-note {
  margin-top: 20px;
  font-size: 13px;
  letter-spacing: 0.32em;
  color: var(--spine-muted);
}

.plate-foot {
  margin-top: auto;
  display: flex;
  gap: 18px;
  font-size: 12px;
  letter-spacing: 0.2em;
  color: var(--spine-muted);
  border-top: 1px solid rgba(211, 218, 211, 0.16);
  padding-top: 16px;
}

.plate-foot span + span::before {
  content: '';
  display: inline-block;
  width: 4px;
  height: 4px;
  background: var(--seal-bright);
  margin-right: 18px;
  vertical-align: middle;
}

.login-main {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 32px;
}

.login-sheet {
  width: 100%;
  max-width: 392px;
  background: var(--sheet);
  border: 1px solid var(--ink);
  border-top: 4px solid var(--seal);
  padding: 40px 40px 32px;
  box-shadow: 8px 8px 0 rgba(27, 35, 32, 0.14);
}

.login-head {
  margin-bottom: 28px;
}

.login-kicker {
  font-size: 12px;
  letter-spacing: 0.3em;
  color: var(--seal);
  font-weight: 600;
  margin-bottom: 10px;
}

.login-title {
  font-family: var(--font-display);
  font-size: 40px;
  line-height: 1.1;
  color: var(--ink);
  margin-bottom: 10px;
}

.login-sub {
  font-size: 13px;
  color: var(--ink-3);
}

.login-form {
  display: grid;
  gap: 16px;
}

.login-submit {
  margin-top: 6px;
  height: 42px;
}

.login-foot {
  margin-top: 22px;
  padding-top: 14px;
  border-top: 1px dashed var(--rule);
  font-size: 12px;
  color: var(--ink-4);
}

@media (max-width: 860px) {
  .login-page {
    grid-template-columns: 1fr;
  }
  .login-plate {
    padding: 28px 28px 22px;
  }
  .login-plate::after {
    inset: 10px;
  }
  .plate-brand {
    margin-bottom: 20px;
  }
  .plate-line {
    font-size: 28px;
    display: inline;
  }
  .plate-line + .plate-line {
    margin-left: 4px;
  }
  .plate-note {
    margin-top: 8px;
  }
  .plate-foot {
    display: none;
  }
  .login-main {
    padding: 28px 16px 48px;
    align-items: flex-start;
  }
  .login-sheet {
    padding: 28px 24px 24px;
  }
}
</style>
