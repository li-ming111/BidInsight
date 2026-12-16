<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { api } from '../../api/http'
import type { PageResp, UserResp } from '../../api/types'
import UiDialog from '../../components/UiDialog.vue'
import UiPagination from '../../components/UiPagination.vue'
import { toast } from '../../toast'
import { ROLE_TEXT, fmtDateTime } from '../../utils/format'

const PAGE_SIZE = 10

const page = ref(1)
const total = ref(0)
const records = ref<UserResp[]>([])
const loading = ref(true)
const loadError = ref('')
const keyword = ref('')
const appliedKeyword = ref('')

const createOpen = ref(false)
const createForm = reactive({ username: '', password: '', nickname: '', email: '', roles: ['USER'] as string[] })
const createError = ref('')
const creating = ref(false)

const pwdTarget = ref<UserResp | null>(null)
const pwdValue = ref('')
const pwdError = ref('')
const pwdBusy = ref(false)

const statusBusy = ref<number | null>(null)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const kw = appliedKeyword.value ? `&keyword=${encodeURIComponent(appliedKeyword.value)}` : ''
    const resp = await api.get<PageResp<UserResp>>(`/api/admin/users?page=${page.value}&size=${PAGE_SIZE}${kw}`)
    records.value = resp.records || []
    total.value = resp.total || 0
    if (!records.value.length && page.value > 1 && total.value > 0) {
      page.value -= 1
      await load()
    }
  } catch (e: any) {
    loadError.value = e?.message || '用户列表加载失败'
  } finally {
    loading.value = false
  }
}

function search() {
  appliedKeyword.value = keyword.value.trim()
  page.value = 1
  load()
}

function changePage(p: number) {
  page.value = p
  load()
}

function openCreate() {
  createForm.username = ''
  createForm.password = ''
  createForm.nickname = ''
  createForm.email = ''
  createForm.roles = ['USER']
  createError.value = ''
  createOpen.value = true
}

function toggleRole(code: string) {
  const idx = createForm.roles.indexOf(code)
  if (idx === -1) createForm.roles.push(code)
  else createForm.roles.splice(idx, 1)
}

async function submitCreate() {
  createError.value = ''
  if (!createForm.username.trim()) {
    createError.value = '用户名不能为空'
    return
  }
  if (createForm.password.length < 6 || createForm.password.length > 64) {
    createError.value = '密码长度需在 6 到 64 位之间'
    return
  }
  if (!createForm.roles.length) {
    createError.value = '至少选择一个角色'
    return
  }
  creating.value = true
  try {
    await api.post<UserResp>('/api/admin/users', {
      username: createForm.username.trim(),
      password: createForm.password,
      nickname: createForm.nickname.trim() || null,
      email: createForm.email.trim() || null,
      roles: createForm.roles,
    })
    toast.ok(`已创建用户「${createForm.username.trim()}」`)
    createOpen.value = false
    page.value = 1
    await load()
  } catch (e: any) {
    createError.value = e?.message || '创建失败，请稍后重试'
  } finally {
    creating.value = false
  }
}

async function toggleStatus(u: UserResp) {
  const next = u.status === 1 ? 0 : 1
  statusBusy.value = u.id
  try {
    const updated = await api.put<UserResp>(`/api/admin/users/${u.id}/status`, { status: next })
    const idx = records.value.findIndex((x) => x.id === u.id)
    if (idx !== -1 && updated) records.value[idx] = updated
    toast.ok(next === 1 ? `已启用账号「${u.username}」` : `已禁用账号「${u.username}」`)
  } catch (e: any) {
    toast.err(e?.message || '操作失败')
  } finally {
    statusBusy.value = null
  }
}

function openResetPwd(u: UserResp) {
  pwdTarget.value = u
  pwdValue.value = ''
  pwdError.value = ''
}

async function submitResetPwd() {
  if (!pwdTarget.value) return
  pwdError.value = ''
  if (pwdValue.value.length < 6 || pwdValue.value.length > 64) {
    pwdError.value = '密码长度需在 6 到 64 位之间'
    return
  }
  pwdBusy.value = true
  try {
    await api.put(`/api/admin/users/${pwdTarget.value.id}/password`, { password: pwdValue.value })
    toast.ok(`已重置「${pwdTarget.value.username}」的密码`)
    pwdTarget.value = null
  } catch (e: any) {
    pwdError.value = e?.message || '重置失败，请稍后重试'
  } finally {
    pwdBusy.value = false
  }
}

function roleText(u: UserResp) {
  return (u.roles || []).map((r) => ROLE_TEXT[r] || r).join('、') || '未分配'
}

onMounted(load)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">用户管理</h1>
        <p class="page-sub">管理平台账号、角色与启停状态。审查专家和管理员可以复核问题，管理员可进入管理菜单。</p>
      </div>
      <div class="head-actions">
        <form class="search-form" @submit.prevent="search">
          <input v-model="keyword" class="input" placeholder="搜索用户名或昵称" aria-label="搜索用户" />
          <button class="btn btn-ghost" type="submit">搜索</button>
        </form>
        <button class="btn btn-primary" type="button" @click="openCreate">新建用户</button>
      </div>
    </header>

    <div v-if="loading" class="loading-line">正在读取用户列表…</div>
    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="load">重试</button>
    </div>
    <div v-else-if="!records.length" class="empty">
      <p class="empty-title">{{ appliedKeyword ? '没有匹配的用户' : '还没有用户' }}</p>
      <p v-if="appliedKeyword">换个关键词再试，或清空搜索查看全部账号。</p>
      <p v-else>点击右上角「新建用户」创建第一个账号。</p>
    </div>

    <template v-else>
      <div class="ledger-wrap">
        <table class="ledger">
          <thead>
            <tr>
              <th>用户名</th>
              <th>昵称</th>
              <th>邮箱</th>
              <th>角色</th>
              <th>状态</th>
              <th>创建时间</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="u in records" :key="u.id">
              <td class="uname">{{ u.username }}</td>
              <td>{{ u.nickname || '—' }}</td>
              <td class="muted">{{ u.email || '—' }}</td>
              <td>{{ roleText(u) }}</td>
              <td>
                <span class="state" :class="u.status === 1 ? 'tone-pine' : 'tone-muted'">
                  {{ u.status === 1 ? '正常' : '已禁用' }}
                </span>
              </td>
              <td class="num muted">{{ fmtDateTime(u.createdAt) }}</td>
              <td class="actions">
                <button class="btn btn-sm btn-ghost" type="button" @click="openResetPwd(u)">重置密码</button>
                <button
                  class="btn btn-sm"
                  :class="u.status === 1 ? 'btn-danger' : 'btn-ghost'"
                  type="button"
                  :disabled="statusBusy === u.id"
                  @click="toggleStatus(u)"
                >
                  {{ statusBusy === u.id ? '处理中…' : u.status === 1 ? '禁用' : '启用' }}
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <UiPagination :page="page" :size="PAGE_SIZE" :total="total" @change="changePage" />
    </template>

    <UiDialog :open="createOpen" title="新建用户" width="500px" @update:open="createOpen = $event">
      <form class="form-grid" @submit.prevent="submitCreate">
        <div class="form-row">
          <div class="field">
            <label for="u-name">用户名</label>
            <input id="u-name" v-model="createForm.username" class="input" maxlength="50" autocomplete="off" />
          </div>
          <div class="field">
            <label for="u-pwd">初始密码</label>
            <input id="u-pwd" v-model="createForm.password" class="input" type="password" maxlength="64" autocomplete="new-password" />
          </div>
        </div>
        <div class="form-row">
          <div class="field">
            <label for="u-nick">昵称</label>
            <input id="u-nick" v-model="createForm.nickname" class="input" maxlength="50" placeholder="选填" />
          </div>
          <div class="field">
            <label for="u-mail">邮箱</label>
            <input id="u-mail" v-model="createForm.email" class="input" type="email" maxlength="100" placeholder="选填" />
          </div>
        </div>
        <fieldset class="role-set">
          <legend>角色</legend>
          <label v-for="(text, code) in ROLE_TEXT" :key="code" class="role-check" :class="{ on: createForm.roles.includes(String(code)) }">
            <input
              type="checkbox"
              :checked="createForm.roles.includes(String(code))"
              @change="toggleRole(String(code))"
            />
            <span>{{ text }}</span>
            <small v-if="code === 'ADMIN'">全部权限与系统管理</small>
            <small v-else-if="code === 'REVIEWER'">可复核问题清单</small>
            <small v-else>创建项目与发起审查</small>
          </label>
        </fieldset>
        <p v-if="createError" class="error-text" role="alert">{{ createError }}</p>
        <p class="hint">密码至少 6 位，创建后可在列表中重置。</p>
      </form>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="createOpen = false">取消</button>
        <button class="btn btn-primary" type="button" :disabled="creating" @click="submitCreate">
          {{ creating ? '创建中…' : '创建用户' }}
        </button>
      </template>
    </UiDialog>

    <UiDialog :open="!!pwdTarget" title="重置密码" width="420px" @update:open="pwdTarget = null">
      <form class="form-grid" @submit.prevent="submitResetPwd">
        <p>为账号「{{ pwdTarget?.username }}」设置新密码，旧密码会立即失效。</p>
        <div class="field">
          <label for="rp-pwd">新密码</label>
          <input id="rp-pwd" v-model="pwdValue" class="input" type="password" maxlength="64" autocomplete="new-password" placeholder="6 到 64 位" />
        </div>
        <p v-if="pwdError" class="error-text" role="alert">{{ pwdError }}</p>
      </form>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="pwdTarget = null">取消</button>
        <button class="btn btn-primary" type="button" :disabled="pwdBusy" @click="submitResetPwd">
          {{ pwdBusy ? '提交中…' : '重置密码' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.search-form {
  display: flex;
  gap: 6px;
}

.search-form .input {
  width: 190px;
  height: 34px;
}

.uname {
  font-weight: 600;
}

.role-set {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 0;
  padding: 0;
  border: 0;
}

.role-set legend {
  margin-bottom: 6px;
  padding: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--ink-3);
}

.role-check {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 10px;
  border: 1px solid var(--rule);
  border-radius: var(--radius);
  cursor: pointer;
  font-size: 13px;
  background: var(--sheet);
}

.role-check.on {
  border-color: var(--ink);
  background: var(--paper);
}

.role-check small {
  color: var(--ink-4);
  font-size: 11.5px;
}

@media (max-width: 720px) {
  .search-form .input {
    width: 130px;
  }
  .role-check small {
    display: none;
  }
}
</style>
