<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { api, download } from '../api/http'
import { openSse } from '../api/sse'
import type { ReviewIssueResp, ReviewTaskResp } from '../api/types'
import { auth, canReview } from '../auth'
import Seal from '../components/Seal.vue'
import UiDialog from '../components/UiDialog.vue'
import { toast } from '../toast'
import {
  REVIEW_STATUS,
  SEVERITY,
  TASK_STATUS,
  fmtDateTime,
  ruleName,
  severityTone,
  taskTone,
} from '../utils/format'

const route = useRoute()
const taskId = Number(route.params.id)

const task = ref<ReviewTaskResp | null>(null)
const issues = ref<ReviewIssueResp[]>([])
const loadError = ref('')
const loading = ref(true)
const issuesLoading = ref(false)
const exporting = ref(false)
const reporting = ref(false)
const streamNote = ref('')

const filterSev = ref(0)
const filterRule = ref('')
const filterStatus = ref(-1)

const selected = ref<Set<number>>(new Set())
const batchBusy = ref(false)

const reviewTarget = ref<ReviewIssueResp | null>(null)
const reviewStatus = ref(1)
const reviewRemark = ref('')
const reviewBusy = ref(false)
const reviewError = ref('')

const reviewer = computed(() => canReview())

const running = computed(() => {
  const s = task.value?.status
  return s === 0 || s === 1 || s === 2
})

const taskToneClass = computed(() => `tone-${task.value ? taskTone(task.value.status) : 'muted'}`)

const ruleOptions = computed(() => {
  const seen = new Map<string, string>()
  for (const i of issues.value) seen.set(i.ruleCode, ruleName(i.ruleCode))
  return Array.from(seen.entries()).map(([code, name]) => ({ code, name }))
})

const filtered = computed(() =>
  issues.value.filter((i) => {
    if (filterSev.value && i.severity !== filterSev.value) return false
    if (filterRule.value && i.ruleCode !== filterRule.value) return false
    if (filterStatus.value !== -1 && i.reviewStatus !== filterStatus.value) return false
    return true
  })
)

const counts = computed(() => {
  const c = { 1: 0, 2: 0, 3: 0 } as Record<number, number>
  for (const i of issues.value) {
    if (i.severity === 1 || i.severity === 2 || i.severity === 3) c[i.severity] += 1
  }
  return c
})

const allChecked = computed(
  () => filtered.value.length > 0 && filtered.value.every((i) => selected.value.has(i.id))
)

let controller: AbortController | null = null
let disposed = false

function applyProgress(payload: { status?: number; progress?: number }) {
  if (!task.value) return
  if (typeof payload.status === 'number') task.value = { ...task.value, status: payload.status }
  if (typeof payload.progress === 'number') task.value = { ...task.value, progress: payload.progress }
}

async function loadTask() {
  task.value = await api.get<ReviewTaskResp>(`/api/review-tasks/${taskId}`)
  if (task.value && task.value.status === 3) await loadIssues()
}

async function loadIssues() {
  issuesLoading.value = true
  try {
    issues.value = (await api.get<ReviewIssueResp[]>(`/api/review-tasks/${taskId}/issues`)) || []
    const ids = new Set(issues.value.map((i) => i.id))
    for (const id of Array.from(selected.value)) if (!ids.has(id)) selected.value.delete(id)
  } catch (e: any) {
    toast.err(e?.message || '问题清单加载失败')
  } finally {
    issuesLoading.value = false
  }
}

async function loadAll() {
  loading.value = true
  loadError.value = ''
  try {
    await loadTask()
  } catch (e: any) {
    loadError.value = e?.message || '审查任务加载失败'
  } finally {
    loading.value = false
  }
}

async function subscribe() {
  if (!task.value || !running.value) return
  controller?.abort()
  controller = new AbortController()
  streamNote.value = '正在连接进度通道…'
  try {
    await openSse(`/api/review-tasks/${taskId}/stream`, {
      signal: controller.signal,
      onEvent(event, data) {
        if (disposed) return
        if (event === 'progress') {
          streamNote.value = ''
          try {
            applyProgress(JSON.parse(data))
          } catch {
            /* ignore malformed frame */
          }
        } else if (event === 'done') {
          streamNote.value = ''
          finish()
        }
      },
    })
    if (!disposed && running.value && task.value) {
      // 通道被服务端正常关闭但任务仍未完成：重新拉取一次状态
      await refreshTask()
    }
  } catch (e: any) {
    if (e?.name === 'AbortError' || disposed) return
    streamNote.value = e?.message || '进度通道连接失败，可点击刷新查看最新状态'
  }
}

async function finish() {
  try {
    await loadTask()
    if (task.value?.status === 3) {
      await loadIssues()
      toast.ok('审查已完成')
    } else if (task.value?.status === 4) {
      toast.err(`审查失败：${task.value.errorMessage || '未知原因'}`)
    }
  } catch {
    /* keep current view */
  }
}

async function refreshTask() {
  try {
    const prev = task.value?.status
    await loadTask()
    if (task.value?.status === 3 && prev !== 3) await loadIssues()
  } catch (e: any) {
    toast.err(e?.message || '刷新失败')
  }
}

async function cancelTask() {
  try {
    await api.post(`/api/review-tasks/${taskId}/cancel`)
    toast.ok('已取消审查任务')
    await refreshTask()
  } catch (e: any) {
    toast.err(e?.message || '取消失败')
  }
}

async function retryTask() {
  try {
    await api.post(`/api/review-tasks/${taskId}/retry`)
    toast.ok('已重新发起审查')
    await refreshTask()
    subscribe()
  } catch (e: any) {
    toast.err(e?.message || '重试失败')
  }
}

async function exportIssues() {
  exporting.value = true
  try {
    const name = await download(`/api/review-tasks/${taskId}/issues/export`, `review-issues-${taskId}.xlsx`)
    toast.ok(`已导出「${name}」`)
  } catch (e: any) {
    toast.err(e?.message || '导出失败')
  } finally {
    exporting.value = false
  }
}

async function exportReport() {
  reporting.value = true
  try {
    const name = await download(`/api/review-tasks/${taskId}/report`, `review-report-${taskId}.docx`)
    toast.ok(`已生成审查报告「${name}」`)
  } catch (e: any) {
    toast.err(e?.message || '报告生成失败')
  } finally {
    reporting.value = false
  }
}

function toggleAll() {
  if (allChecked.value) {
    for (const i of filtered.value) selected.value.delete(i.id)
  } else {
    for (const i of filtered.value) selected.value.add(i.id)
  }
  selected.value = new Set(selected.value)
}

function toggleOne(id: number) {
  if (selected.value.has(id)) selected.value.delete(id)
  else selected.value.add(id)
  selected.value = new Set(selected.value)
}

async function batchReview(status: 1 | 2) {
  if (!selected.value.size) return
  batchBusy.value = true
  const ids = Array.from(selected.value)
  try {
    const n = await api.put<number>(`/api/review-tasks/${taskId}/issues/batch-review`, {
      issueIds: ids,
      status,
      remark: status === 2 ? '批量标记误报' : null,
    })
    toast.ok(`已将 ${n ?? ids.length} 条问题标记为「${REVIEW_STATUS[status]}」`)
    selected.value = new Set()
    await loadIssues()
  } catch (e: any) {
    toast.err(e?.message || '批量复核失败')
  } finally {
    batchBusy.value = false
  }
}

function openReview(issue: ReviewIssueResp, status?: 1 | 2) {
  reviewTarget.value = issue
  reviewStatus.value = status ?? (issue.reviewStatus === 2 ? 2 : 1)
  reviewRemark.value = issue.reviewRemark || ''
  reviewError.value = ''
}

async function submitReview() {
  if (!reviewTarget.value) return
  reviewBusy.value = true
  reviewError.value = ''
  const id = reviewTarget.value.id
  try {
    const updated = await api.put<ReviewIssueResp>(`/api/review-tasks/${taskId}/issues/${id}/review`, {
      status: reviewStatus.value,
      remark: reviewRemark.value.trim() || null,
    })
    const idx = issues.value.findIndex((i) => i.id === id)
    if (idx !== -1 && updated) issues.value[idx] = updated
    toast.ok(`已标记为「${REVIEW_STATUS[reviewStatus.value]}」`)
    reviewTarget.value = null
  } catch (e: any) {
    reviewError.value = e?.message || '复核失败，请稍后重试'
  } finally {
    reviewBusy.value = false
  }
}

function resetFilters() {
  filterSev.value = 0
  filterRule.value = ''
  filterStatus.value = -1
}

onMounted(async () => {
  await loadAll()
  subscribe()
})

onBeforeUnmount(() => {
  disposed = true
  controller?.abort()
})
</script>

<template>
  <div class="view">
    <router-link class="back-link" :to="task ? `/projects/${task.projectId}` : '/projects'">
      返回项目
    </router-link>

    <div v-if="loading" class="loading-line">正在调取审查任务…</div>
    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="loadAll">重试</button>
    </div>

    <template v-else-if="task">
      <header class="page-head">
        <div>
          <h1 class="page-title">审查任务 <span class="task-no">#{{ task.id }}</span></h1>
          <p class="page-sub task-meta">
            <span class="state" :class="taskToneClass">{{ TASK_STATUS[task.status] || '未知' }}</span>
            <span>发起于 {{ fmtDateTime(task.createdAt) }}</span>
            <span v-if="task.startedAt">开始于 {{ fmtDateTime(task.startedAt) }}</span>
            <span v-if="task.finishedAt">结束于 {{ fmtDateTime(task.finishedAt) }}</span>
          </p>
        </div>
        <div class="head-actions">
          <button class="btn btn-ghost" type="button" @click="refreshTask">刷新</button>
          <button v-if="running" class="btn btn-ghost" type="button" @click="cancelTask">取消任务</button>
          <button v-if="task.status === 4" class="btn btn-primary" type="button" @click="retryTask">
            重试任务
          </button>
          <button
            v-if="task.status === 3"
            class="btn btn-ghost"
            type="button"
            :disabled="reporting"
            @click="exportReport"
          >
            {{ reporting ? '正在生成…' : '生成审查报告' }}
          </button>
          <button
            v-if="task.status === 3"
            class="btn btn-primary"
            type="button"
            :disabled="exporting"
            @click="exportIssues"
          >
            {{ exporting ? '正在导出…' : '导出问题清单' }}
          </button>
        </div>
      </header>

      <section v-if="running" class="sheet-panel progress-panel" aria-live="polite">
        <div class="progress-top">
          <h2 class="sec-title">正在审查</h2>
          <span class="progress-num">{{ task.progress ?? 0 }}%</span>
        </div>
        <div class="progress-track" role="progressbar" :aria-valuenow="task.progress ?? 0" aria-valuemin="0" aria-valuemax="100">
          <i :style="{ width: `${Math.min(100, task.progress ?? 0)}%` }"></i>
        </div>
        <p class="hint">
          {{ streamNote || '解析文件、逐条比对审查规则并回写问题清单，完成后会自动显示结果。' }}
        </p>
      </section>

      <div v-if="task.status === 4" class="notice notice-error">
        审查失败：{{ task.errorMessage || '未知原因' }}。可点击右上角「重试任务」重新发起。
      </div>

      <template v-if="task.status === 3">
        <section class="figures" aria-label="问题统计">
          <div class="figure">
            <div class="figure-value">{{ task.issueCount ?? issues.length }}</div>
            <div class="figure-label">问题总数</div>
          </div>
          <div class="figure">
            <div class="figure-value tone-seal">{{ counts[1] || task.fatalCount || 0 }}</div>
            <div class="figure-label">致命</div>
          </div>
          <div class="figure">
            <div class="figure-value tone-ochre">{{ counts[2] }}</div>
            <div class="figure-label">严重</div>
          </div>
          <div class="figure">
            <div class="figure-value tone-muted">{{ counts[3] }}</div>
            <div class="figure-label">一般</div>
          </div>
          <div class="figure">
            <div class="figure-value tone-pine">{{ issues.filter((i) => i.reviewStatus === 1).length }}</div>
            <div class="figure-label">已确认</div>
          </div>
          <div class="figure">
            <div class="figure-value">{{ issues.filter((i) => i.reviewStatus === 2).length }}</div>
            <div class="figure-label">误报</div>
          </div>
        </section>

        <section class="sheet-panel">
          <div class="sec-head">
            <h2 class="sec-title">问题清单</h2>
            <div class="sec-actions">
              <template v-if="reviewer && selected.size">
                <span class="sel-note">已选 {{ selected.size }} 条</span>
                <button
                  class="btn btn-sm btn-primary"
                  type="button"
                  :disabled="batchBusy"
                  @click="batchReview(1)"
                >
                  批量确认
                </button>
                <button
                  class="btn btn-sm btn-ghost"
                  type="button"
                  :disabled="batchBusy"
                  @click="batchReview(2)"
                >
                  标记误报
                </button>
              </template>
              <button v-if="reviewer" class="btn btn-sm btn-ghost" type="button" @click="loadIssues">
                重载清单
              </button>
            </div>
          </div>

          <div class="filters">
            <div class="field">
              <label for="f-sev">严重度</label>
              <select id="f-sev" v-model.number="filterSev" class="input">
                <option :value="0">全部</option>
                <option :value="1">致命</option>
                <option :value="2">严重</option>
                <option :value="3">一般</option>
              </select>
            </div>
            <div class="field">
              <label for="f-rule">审查规则</label>
              <select id="f-rule" v-model="filterRule" class="input">
                <option value="">全部规则</option>
                <option v-for="r in ruleOptions" :key="r.code" :value="r.code">{{ r.name }}</option>
              </select>
            </div>
            <div class="field">
              <label for="f-status">复核状态</label>
              <select id="f-status" v-model.number="filterStatus" class="input">
                <option :value="-1">全部</option>
                <option :value="0">待复核</option>
                <option :value="1">已确认</option>
                <option :value="2">误报</option>
              </select>
            </div>
            <button
              v-if="filterSev || filterRule || filterStatus !== -1"
              class="btn btn-sm btn-text filter-reset"
              type="button"
              @click="resetFilters"
            >
              清空筛选
            </button>
          </div>

          <div v-if="issuesLoading" class="loading-line">正在读取问题清单…</div>

          <div v-else-if="!issues.length" class="empty">
            <p class="empty-title">未发现问题</p>
            <p>本次审查没有命中任何规则，可以导出问题清单留档。</p>
          </div>

          <div v-else-if="!filtered.length" class="empty">
            <p class="empty-title">没有符合筛选条件的问题</p>
            <p>换个严重度或规则再试，或者清空筛选查看全部 {{ issues.length }} 条问题。</p>
            <button class="btn btn-ghost" type="button" @click="resetFilters">清空筛选</button>
          </div>

          <div v-else class="ledger-wrap">
            <table class="ledger issues-table">
              <thead>
                <tr>
                  <th v-if="reviewer" class="check-col">
                    <input
                      type="checkbox"
                      :checked="allChecked"
                      aria-label="全选当前筛选结果"
                      @change="toggleAll"
                    />
                  </th>
                  <th>严重度</th>
                  <th>规则</th>
                  <th>定位</th>
                  <th>问题描述与整改建议</th>
                  <th>复核</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="i in filtered" :key="i.id" :class="{ 'row-confirmed': i.reviewStatus === 1 }">
                  <td v-if="reviewer" class="check-col">
                    <input
                      type="checkbox"
                      :checked="selected.has(i.id)"
                      :aria-label="`选择问题 ${i.id}`"
                      @change="toggleOne(i.id)"
                    />
                  </td>
                  <td>
                    <Seal
                      :text="SEVERITY[i.severity] || '未知'"
                      :tone="severityTone(i.severity)"
                      :solid="i.severity === 1"
                    />
                  </td>
                  <td>
                    <span class="issue-rule">{{ ruleName(i.ruleCode) }}</span>
                  </td>
                  <td class="loc">
                    <span v-if="i.chapter">{{ i.chapter }}</span>
                    <span v-if="i.pageNo != null" class="muted">第 {{ i.pageNo }} 页</span>
                    <span v-if="!i.chapter && i.pageNo == null" class="muted">—</span>
                  </td>
                  <td class="issue-body">
                    <p class="issue-content">{{ i.content }}</p>
                    <p v-if="i.suggestion" class="issue-suggest">
                      <span class="suggest-tag">整改建议</span>{{ i.suggestion }}
                    </p>
                    <p v-if="i.legalBasis" class="issue-basis">依据：{{ i.legalBasis }}</p>
                    <p v-if="i.reviewRemark" class="issue-remark">复核备注：{{ i.reviewRemark }}</p>
                  </td>
                  <td>
                    <span class="state" :class="`tone-${i.reviewStatus === 1 ? 'pine' : i.reviewStatus === 2 ? 'muted' : 'ochre'}`">
                      {{ REVIEW_STATUS[i.reviewStatus] || '待复核' }}
                    </span>
                    <span v-if="i.reviewedAt" class="reviewed-at">{{ fmtDateTime(i.reviewedAt) }}</span>
                  </td>
                  <td class="actions">
                    <button
                      v-if="reviewer"
                      class="btn btn-sm btn-ghost"
                      type="button"
                      @click="openReview(i)"
                    >
                      复核
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </template>
    </template>

    <UiDialog :open="!!reviewTarget" title="复核问题" width="500px" @update:open="reviewTarget = null">
      <div v-if="reviewTarget" class="form-grid">
        <p class="review-quote">{{ reviewTarget.content }}</p>
        <fieldset class="choice-set">
          <legend>复核结论</legend>
          <label class="choice">
            <input v-model.number="reviewStatus" type="radio" :value="1" />
            <span>确认</span>
            <small>问题属实，保留在清单中</small>
          </label>
          <label class="choice">
            <input v-model.number="reviewStatus" type="radio" :value="2" />
            <span>误报</span>
            <small>规则误命中，标记后保留记录</small>
          </label>
        </fieldset>
        <div class="field">
          <label for="rv-remark">复核备注</label>
          <textarea
            id="rv-remark"
            v-model="reviewRemark"
            class="input"
            rows="3"
            maxlength="500"
            placeholder="选填，说明判断理由"
          />
        </div>
        <p v-if="reviewError" class="error-text" role="alert">{{ reviewError }}</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="reviewTarget = null">取消</button>
        <button class="btn btn-primary" type="button" :disabled="reviewBusy" @click="submitReview">
          {{ reviewBusy ? '提交中…' : '提交复核' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.task-no {
  font-family: var(--font-num);
  font-weight: 400;
  letter-spacing: 0;
  color: var(--ink-3);
}

.task-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 22px;
}

.progress-panel {
  border-top: 3px solid var(--proof);
}

.progress-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
}

.progress-num {
  font-family: var(--font-num);
  font-size: 30px;
  line-height: 1;
  color: var(--proof);
  font-variant-numeric: tabular-nums;
}

.progress-track {
  height: 10px;
  background: var(--paper-deep);
  border: 1px solid var(--rule);
  overflow: hidden;
}

.progress-track i {
  display: block;
  height: 100%;
  background: var(--proof);
  transition: width 0.45s ease;
}

.progress-panel .hint {
  margin-top: 10px;
}

.filters {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 10px 14px;
  margin-bottom: 16px;
  padding-bottom: 16px;
  border-bottom: 1px dashed var(--rule);
}

.filters .field {
  min-width: 150px;
}

.filters .input {
  height: 32px;
  font-size: 13px;
}

.filter-reset {
  margin-bottom: 5px;
}

.check-col {
  width: 34px;
  text-align: center !important;
  padding-left: 4px !important;
  padding-right: 4px !important;
}

.issues-table td {
  vertical-align: top;
  padding-top: 13px;
  padding-bottom: 13px;
}

.issues-table td:not(.issue-body):not(.check-col):not(.actions) {
  white-space: nowrap;
}

.row-confirmed td {
  background: rgba(51, 98, 74, 0.045);
}

.issue-rule {
  display: block;
  font-weight: 600;
  font-size: 13px;
}

.issue-code {
  display: block;
  margin-top: 2px;
  font-family: var(--font-code);
  font-size: 11px;
  color: var(--ink-4);
}

.loc {
  font-size: 13px;
  color: var(--ink-2);
}

.loc span {
  display: block;
}

.issue-body {
  min-width: 280px;
  max-width: 520px;
}

.issue-content {
  line-height: 1.65;
  color: var(--ink);
}

.issue-suggest {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--proof-deep);
}

.suggest-tag {
  display: inline-block;
  margin-right: 6px;
  padding: 0 5px;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--proof);
  border: 1px solid currentColor;
  border-radius: var(--radius);
  vertical-align: 1px;
}

.issue-basis {
  margin-top: 4px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.issue-remark {
  margin-top: 4px;
  font-size: 12.5px;
  color: var(--pine);
}

.reviewed-at {
  display: block;
  margin-top: 4px;
  font-size: 11.5px;
  color: var(--ink-4);
  white-space: nowrap;
}

.sel-note {
  font-size: 12.5px;
  color: var(--ink-3);
}

.review-quote {
  padding: 10px 12px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink-2);
  background: var(--paper);
  border-left: 3px solid var(--rule);
}

.choice-set {
  display: grid;
  gap: 8px;
  margin: 0;
  padding: 0;
  border: 0;
}

.choice-set legend {
  margin-bottom: 8px;
  padding: 0;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink-2);
}

.choice {
  display: grid;
  grid-template-columns: auto auto 1fr;
  align-items: center;
  gap: 4px 10px;
  padding: 10px 12px;
  border: 1px solid var(--rule);
  border-radius: var(--radius);
  cursor: pointer;
}

.choice small {
  font-size: 12px;
  color: var(--ink-3);
  text-align: right;
}

@media (max-width: 960px) {
  .filters .field {
    flex: 1 1 140px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .progress-track i {
    transition: none;
  }
}
</style>
