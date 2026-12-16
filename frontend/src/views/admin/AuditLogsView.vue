<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '../../api/http'
import type { AuditLogResp, PageResp } from '../../api/types'
import UiPagination from '../../components/UiPagination.vue'
import { fmtDateTime, fmtMillis } from '../../utils/format'

const PAGE_SIZE = 15
const MODULES = ['项目', '审查', '规则', '知识库', '用户']

const page = ref(1)
const total = ref(0)
const records = ref<AuditLogResp[]>([])
const loading = ref(true)
const loadError = ref('')

const keyword = ref('')
const moduleFilter = ref('')
const applied = ref({ keyword: '', module: '' })

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    let q = `page=${page.value}&size=${PAGE_SIZE}`
    if (applied.value.keyword) q += `&keyword=${encodeURIComponent(applied.value.keyword)}`
    if (applied.value.module) q += `&module=${encodeURIComponent(applied.value.module)}`
    const resp = await api.get<PageResp<AuditLogResp>>(`/api/admin/audit-logs?${q}`)
    records.value = resp.records || []
    total.value = resp.total || 0
    if (!records.value.length && page.value > 1 && total.value > 0) {
      page.value -= 1
      await load()
    }
  } catch (e: any) {
    loadError.value = e?.message || '操作日志加载失败'
  } finally {
    loading.value = false
  }
}

function search() {
  applied.value = { keyword: keyword.value.trim(), module: moduleFilter.value }
  page.value = 1
  load()
}

function reset() {
  keyword.value = ''
  moduleFilter.value = ''
  search()
}

function changePage(p: number) {
  page.value = p
  load()
}

onMounted(load)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">操作日志</h1>
        <p class="page-sub">记录项目、审查、规则、知识库和用户管理中的关键写操作，便于追查变更来源。</p>
      </div>
    </header>

    <form class="filter-bar" @submit.prevent="search">
      <input v-model="keyword" class="input" placeholder="按操作人或路径搜索" aria-label="关键词" />
      <select v-model="moduleFilter" class="input" aria-label="业务模块">
        <option value="">全部模块</option>
        <option v-for="m in MODULES" :key="m" :value="m">{{ m }}</option>
      </select>
      <button class="btn btn-primary" type="submit">查询</button>
      <button v-if="keyword || moduleFilter" class="btn btn-text" type="button" @click="reset">清空条件</button>
    </form>

    <div v-if="loading" class="loading-line">正在读取操作日志…</div>
    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="load">重试</button>
    </div>
    <div v-else-if="!records.length" class="empty">
      <p class="empty-title">没有符合条件的日志</p>
      <p>换个关键词或模块再试；执行一次项目或审查操作后这里就会留下记录。</p>
    </div>

    <template v-else>
      <div class="ledger-wrap">
        <table class="ledger">
          <thead>
            <tr>
              <th>时间</th>
              <th>操作人</th>
              <th>模块</th>
              <th>动作</th>
              <th>请求</th>
              <th>IP</th>
              <th>耗时</th>
              <th>结果</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="l in records" :key="l.id">
              <td class="num muted nowrap">{{ fmtDateTime(l.createdAt) }}</td>
              <td>{{ l.username || '—' }}</td>
              <td>{{ l.module || '—' }}</td>
              <td class="act">{{ l.action || '—' }}</td>
              <td class="req">
                <span class="method">{{ l.method }}</span>
                <span class="uri">{{ l.uri }}</span>
              </td>
              <td class="num muted nowrap">{{ l.ip || '—' }}</td>
              <td class="num nowrap">{{ l.costMs != null ? `${l.costMs} ms` : '—' }}</td>
              <td>
                <span class="state" :class="l.success === 1 ? 'tone-pine' : 'tone-seal'">
                  {{ l.success === 1 ? '成功' : '失败' }}
                </span>
                <span v-if="l.success !== 1 && l.errorMsg" class="err-msg" :title="l.errorMsg">{{ l.errorMsg }}</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <UiPagination :page="page" :size="PAGE_SIZE" :total="total" @change="changePage" />
    </template>
  </div>
</template>

<style scoped>
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 18px;
}

.filter-bar .input {
  width: 220px;
  height: 34px;
}

.filter-bar select.input {
  width: 140px;
}

.nowrap {
  white-space: nowrap;
}

.act {
  font-weight: 600;
}

.req {
  max-width: 320px;
}

.method {
  display: inline-block;
  margin-right: 6px;
  padding: 0 5px;
  font-family: var(--font-code);
  font-size: 11px;
  font-weight: 600;
  color: var(--proof-deep);
  background: var(--proof-wash);
  border-radius: var(--radius);
}

.uri {
  font-family: var(--font-code);
  font-size: 12px;
  color: var(--ink-2);
  word-break: break-all;
}

.err-msg {
  display: block;
  margin-top: 3px;
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--seal);
}

@media (max-width: 720px) {
  .filter-bar .input {
    flex: 1 1 140px;
    width: auto;
  }
}
</style>
