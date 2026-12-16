<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '../../api/http'
import type { LoginLogResp, OnlineUserResp, PageResp } from '../../api/types'
import UiDialog from '../../components/UiDialog.vue'
import UiPagination from '../../components/UiPagination.vue'
import { toast } from '../../toast'
import { fmtDateTime, fmtMillis } from '../../utils/format'

const PAGE_SIZE = 12

const online = ref<OnlineUserResp[]>([])
const onlineLoading = ref(true)
const onlineError = ref('')
const kickTarget = ref<OnlineUserResp | null>(null)
const kicking = ref(false)
const kickError = ref('')

const page = ref(1)
const total = ref(0)
const logs = ref<LoginLogResp[]>([])
const logsLoading = ref(true)
const logsError = ref('')

const username = ref('')
const successFilter = ref('')
const applied = ref({ username: '', success: '' })

async function loadOnline() {
  onlineLoading.value = true
  onlineError.value = ''
  try {
    online.value = (await api.get<OnlineUserResp[]>('/api/admin/online-users')) || []
  } catch (e: any) {
    onlineError.value = e?.message || '在线用户加载失败'
  } finally {
    onlineLoading.value = false
  }
}

async function loadLogs() {
  logsLoading.value = true
  logsError.value = ''
  try {
    let q = `page=${page.value}&size=${PAGE_SIZE}`
    if (applied.value.username) q += `&username=${encodeURIComponent(applied.value.username)}`
    if (applied.value.success !== '') q += `&success=${applied.value.success}`
    const resp = await api.get<PageResp<LoginLogResp>>(`/api/admin/login-logs?${q}`)
    logs.value = resp.records || []
    total.value = resp.total || 0
    if (!logs.value.length && page.value > 1 && total.value > 0) {
      page.value -= 1
      await loadLogs()
    }
  } catch (e: any) {
    logsError.value = e?.message || '登录日志加载失败'
  } finally {
    logsLoading.value = false
  }
}

function refreshAll() {
  loadOnline()
  loadLogs()
}

function searchLogs() {
  applied.value = { username: username.value.trim(), success: successFilter.value }
  page.value = 1
  loadLogs()
}

function resetFilter() {
  username.value = ''
  successFilter.value = ''
  searchLogs()
}

function changePage(p: number) {
  page.value = p
  loadLogs()
}

function askKick(u: OnlineUserResp) {
  kickError.value = ''
  kickTarget.value = u
}

async function confirmKick() {
  if (!kickTarget.value?.userId) return
  kicking.value = true
  kickError.value = ''
  const name = kickTarget.value.username
  try {
    await api.post(`/api/admin/online-users/${kickTarget.value.userId}/kick`)
    kickTarget.value = null
    toast.ok(`已强制「${name}」下线`)
    await loadOnline()
  } catch (e: any) {
    kickError.value = e?.message || '下线失败，请稍后重试'
  } finally {
    kicking.value = false
  }
}

function shortAgent(ua?: string | null) {
  if (!ua) return '—'
  if (ua.length <= 46) return ua
  return `${ua.slice(0, 46)}…`
}

onMounted(refreshAll)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">登录与在线</h1>
        <p class="page-sub">查看当前在线账号并可强制下线；登录日志记录每次登录尝试的来源与结果。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost" type="button" @click="refreshAll">刷新</button>
      </div>
    </header>

    <section class="sheet-panel">
      <div class="sec-head">
        <h2 class="sec-title">在线用户</h2>
        <span class="sec-note">最近活跃时间在令牌有效期内的账号</span>
      </div>
      <div v-if="onlineLoading" class="loading-line">正在读取在线用户…</div>
      <div v-else-if="onlineError" class="notice notice-error">
        {{ onlineError }}
        <button class="btn btn-sm btn-ghost" type="button" @click="loadOnline">重试</button>
      </div>
      <div v-else-if="!online.length" class="empty">
        <p class="empty-title">当前没有在线用户</p>
        <p>账号登录后会自动出现在这里。</p>
      </div>
      <div v-else class="ledger-wrap">
        <table class="ledger">
          <thead>
            <tr>
              <th>账号</th>
              <th>用户 ID</th>
              <th>最近活跃</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="u in online" :key="`${u.userId}-${u.username}`">
              <td class="oname">{{ u.username }}</td>
              <td class="num muted">{{ u.userId ?? '—' }}</td>
              <td class="num">{{ fmtMillis(u.lastActiveAt) }}</td>
              <td class="actions">
                <button
                  class="btn btn-sm btn-danger"
                  type="button"
                  :disabled="!u.userId"
                  @click="askKick(u)"
                >
                  强制下线
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <section class="sheet-panel">
      <div class="sec-head">
        <h2 class="sec-title">登录日志</h2>
      </div>

      <form class="filter-bar" @submit.prevent="searchLogs">
        <input v-model="username" class="input" placeholder="按账号搜索" aria-label="账号" />
        <select v-model="successFilter" class="input" aria-label="登录结果">
          <option value="">全部结果</option>
          <option value="1">成功</option>
          <option value="0">失败</option>
        </select>
        <button class="btn btn-primary" type="submit">查询</button>
        <button v-if="username || successFilter" class="btn btn-text" type="button" @click="resetFilter">清空条件</button>
      </form>

      <div v-if="logsLoading" class="loading-line">正在读取登录日志…</div>
      <div v-else-if="logsError" class="notice notice-error">
        {{ logsError }}
        <button class="btn btn-sm btn-ghost" type="button" @click="loadLogs">重试</button>
      </div>
      <div v-else-if="!logs.length" class="empty">
        <p class="empty-title">没有符合条件的登录记录</p>
        <p>调整账号或结果筛选后再试。</p>
      </div>

      <template v-else>
        <div class="ledger-wrap">
          <table class="ledger">
            <thead>
              <tr>
                <th>时间</th>
                <th>账号</th>
                <th>结果</th>
                <th>IP</th>
                <th>客户端</th>
                <th>说明</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in logs" :key="l.id">
                <td class="num muted nowrap">{{ fmtDateTime(l.createdAt) }}</td>
                <td class="oname">{{ l.username || '—' }}</td>
                <td>
                  <span class="state" :class="l.success === 1 ? 'tone-pine' : 'tone-seal'">
                    {{ l.success === 1 ? '成功' : '失败' }}
                  </span>
                </td>
                <td class="num nowrap">{{ l.ip || '—' }}</td>
                <td class="agent muted" :title="l.userAgent || ''">{{ shortAgent(l.userAgent) }}</td>
                <td class="msg">{{ l.message || '—' }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <UiPagination :page="page" :size="PAGE_SIZE" :total="total" @change="changePage" />
      </template>
    </section>

    <UiDialog :open="!!kickTarget" title="强制下线" width="420px" @update:open="kickTarget = null">
      <p>确认将账号「{{ kickTarget?.username }}」强制下线？该账号当前持有的登录令牌会立即失效，需要重新登录。</p>
      <p v-if="kickError" class="error-text" role="alert">{{ kickError }}</p>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="kickTarget = null">取消</button>
        <button class="btn btn-primary" type="button" :disabled="kicking" @click="confirmKick">
          {{ kicking ? '处理中…' : '确认下线' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.sec-note {
  font-size: 12.5px;
  color: var(--ink-3);
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}

.filter-bar .input {
  width: 180px;
  height: 34px;
}

.filter-bar select.input {
  width: 130px;
}

.nowrap {
  white-space: nowrap;
}

.oname {
  font-weight: 600;
}

.agent {
  max-width: 240px;
}

.msg {
  color: var(--ink-2);
  font-size: 13px;
}

@media (max-width: 720px) {
  .filter-bar .input {
    flex: 1 1 140px;
    width: auto;
  }
}
</style>
