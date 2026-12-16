<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../api/http'
import type {
  DocumentResp,
  PageResp,
  ProjectResp,
  ProjectStatsResp,
  ReviewTaskResp,
} from '../api/types'
import ProjectFormDialog from '../components/ProjectFormDialog.vue'
import UiDialog from '../components/UiDialog.vue'
import { toast } from '../toast'
import { uploadBidDocument } from '../upload'
import {
  PARSE_STATUS,
  PROJECT_STATUS,
  TASK_STATUS,
  fmtDate,
  fmtDateTime,
  fmtSize,
  parseStatusTone,
  projectStatusTone,
  ruleName,
  sevCount,
  taskTone,
} from '../utils/format'

const route = useRoute()
const router = useRouter()
const projectId = Number(route.params.id)

const project = ref<ProjectResp | null>(null)
const projectError = ref('')
const stats = ref<ProjectStatsResp | null>(null)
const documents = ref<DocumentResp[]>([])
const tasks = ref<ReviewTaskResp[]>([])
const docsLoading = ref(true)
const tasksLoading = ref(true)
const tasksError = ref('')

const formOpen = ref(false)

const fileInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const uploadLabel = ref('')
const uploadError = ref('')

const startingId = ref<number | null>(null)
const cancellingId = ref<number | null>(null)
const retryingId = ref<number | null>(null)

const deleteDoc = ref<DocumentResp | null>(null)
const deletingDocBusy = ref(false)
const deleteDocError = ref('')

const docNames = computed(() => {
  const map: Record<number, string> = {}
  for (const d of documents.value) map[d.id] = d.fileName
  return map
})

const fatal = computed(() => sevCount(stats.value?.severityDistribution, 1))
const major = computed(() => sevCount(stats.value?.severityDistribution, 2))
const minor = computed(() => sevCount(stats.value?.severityDistribution, 3))
const ruleHits = computed(() => stats.value?.ruleDistribution || [])

async function loadProject() {
  projectError.value = ''
  try {
    project.value = await api.get<ProjectResp>(`/api/projects/${projectId}`)
  } catch (e: any) {
    projectError.value = e?.message || '项目信息加载失败'
  }
}

async function loadStats() {
  try {
    stats.value = await api.get<ProjectStatsResp>(`/api/projects/${projectId}/stats`)
  } catch {
    /* 统计失败不阻断主流程 */
  }
}

async function loadDocuments() {
  docsLoading.value = true
  try {
    documents.value = (await api.get<DocumentResp[]>(`/api/projects/${projectId}/documents`)) || []
  } catch (e: any) {
    uploadError.value = e?.message || '文档列表加载失败'
  } finally {
    docsLoading.value = false
  }
}

async function loadTasks() {
  tasksLoading.value = true
  tasksError.value = ''
  try {
    const resp = await api.get<PageResp<ReviewTaskResp>>(
      `/api/projects/${projectId}/review-tasks?page=1&size=20`
    )
    tasks.value = resp.records || []
  } catch (e: any) {
    tasksError.value = e?.message || '审查任务加载失败'
  } finally {
    tasksLoading.value = false
  }
}

function reloadAll() {
  loadStats()
  loadDocuments()
  loadTasks()
}

function onProjectSaved(p: ProjectResp) {
  project.value = p
}

function pickFile() {
  if (uploading.value) return
  uploadError.value = ''
  fileInput.value?.click()
}

async function onFilePicked(ev: Event) {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  uploadError.value = ''
  const lower = file.name.toLowerCase()
  if (!/\.(pdf|docx|doc)$/.test(lower)) {
    uploadError.value = `「${file.name}」不是支持的格式，请上传 PDF、DOCX 或 DOC 文件`
    return
  }
  if (file.size > 100 * 1024 * 1024) {
    uploadError.value = `「${file.name}」超过 100 MB 上限，请压缩后重新上传`
    return
  }
  uploading.value = true
  uploadLabel.value = `${file.name}，正在计算校验值…`
  try {
    const doc = await uploadBidDocument(projectId, file, (done, total) => {
      uploadLabel.value =
        total <= 1 ? `正在上传 ${file.name}…` : `正在上传 ${file.name}（${done}/${total} 分片）`
    })
    toast.ok(`已上传「${doc.fileName}」`)
    reloadAll()
  } catch (e: any) {
    uploadError.value = e?.message || '上传失败，请稍后重试'
  } finally {
    uploading.value = false
    uploadLabel.value = ''
  }
}

async function startReview(doc: DocumentResp) {
  startingId.value = doc.id
  try {
    const taskId = await api.post<number>(`/api/projects/${projectId}/review`, { documentId: doc.id })
    toast.ok(`已对「${doc.fileName}」发起审查`)
    await router.push(`/review-tasks/${taskId}`)
  } catch (e: any) {
    toast.err(e?.message || '发起审查失败')
  } finally {
    startingId.value = null
  }
}

async function cancelTask(task: ReviewTaskResp) {
  cancellingId.value = task.id
  try {
    await api.post(`/api/review-tasks/${task.id}/cancel`)
    toast.ok('已取消审查任务')
    reloadAll()
  } catch (e: any) {
    toast.err(e?.message || '取消失败')
  } finally {
    cancellingId.value = null
  }
}

async function retryTask(task: ReviewTaskResp) {
  retryingId.value = task.id
  try {
    const newId = await api.post<number>(`/api/review-tasks/${task.id}/retry`)
    toast.ok('已重新发起审查')
    await router.push(`/review-tasks/${newId}`)
  } catch (e: any) {
    toast.err(e?.message || '重试失败')
  } finally {
    retryingId.value = null
  }
}

function askDeleteDoc(doc: DocumentResp) {
  deleteDocError.value = ''
  deleteDoc.value = doc
}

async function confirmDeleteDoc() {
  if (!deleteDoc.value) return
  deletingDocBusy.value = true
  deleteDocError.value = ''
  const name = deleteDoc.value.fileName
  try {
    await api.del(`/api/projects/${projectId}/documents/${deleteDoc.value.id}`)
    deleteDoc.value = null
    toast.ok(`已删除「${name}」`)
    reloadAll()
  } catch (e: any) {
    deleteDocError.value = e?.message || '删除失败，请稍后重试'
  } finally {
    deletingDocBusy.value = false
  }
}

function taskDocName(t: ReviewTaskResp) {
  return docNames.value[t.documentId] || `文档 #${t.documentId}`
}

function taskToneOf(t: ReviewTaskResp) {
  return taskTone(t.status)
}

onMounted(() => {
  loadProject()
  reloadAll()
})
</script>

<template>
  <div class="view">
    <router-link class="back-link" to="/projects">返回项目卷宗</router-link>

    <div v-if="projectError" class="notice notice-error">
      {{ projectError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="loadProject">重试</button>
    </div>

    <template v-else>
      <header class="page-head">
        <div>
          <h1 class="page-title">{{ project?.projectName || '项目详情' }}</h1>
          <p class="page-sub project-meta">
            <span>招标人：{{ project?.tenderer || '未填写' }}</span>
            <span>投标截止：{{ project?.bidDeadline ? fmtDateTime(project.bidDeadline) : '未设置' }}</span>
            <span class="state" :class="`tone-${project ? projectStatusTone(project.status) : 'muted'}`">
              {{ project ? PROJECT_STATUS[project.status] : '…' }}
            </span>
          </p>
        </div>
        <div class="head-actions">
          <button class="btn btn-ghost" type="button" @click="reloadAll">刷新</button>
          <button class="btn btn-primary" type="button" :disabled="!project" @click="formOpen = true">
            编辑项目
          </button>
        </div>
      </header>

      <section class="figures" aria-label="项目统计">
        <div class="figure">
          <div class="figure-value">{{ stats?.taskCount ?? 0 }}</div>
          <div class="figure-label">审查任务</div>
        </div>
        <div class="figure">
          <div class="figure-value">{{ stats?.doneCount ?? 0 }}</div>
          <div class="figure-label">已完成任务</div>
        </div>
        <div class="figure">
          <div class="figure-value">{{ stats?.issueCount ?? 0 }}</div>
          <div class="figure-label">问题总数</div>
        </div>
        <div class="figure">
          <div class="figure-value tone-seal">{{ fatal }}</div>
          <div class="figure-label">致命问题</div>
        </div>
        <div class="figure">
          <div class="figure-value tone-ochre">{{ major }}</div>
          <div class="figure-label">严重问题</div>
        </div>
        <div class="figure">
          <div class="figure-value tone-muted">{{ minor }}</div>
          <div class="figure-label">一般问题</div>
        </div>
      </section>

      <section class="sheet-panel">
        <div class="sec-head">
          <h2 class="sec-title">投标文件</h2>
          <div class="sec-actions">
            <input
              ref="fileInput"
              class="sr-only"
              type="file"
              accept=".pdf,.docx,.doc"
              @change="onFilePicked"
            />
            <button class="btn btn-primary btn-sm" type="button" :disabled="uploading" @click="pickFile">
              {{ uploading ? '上传中…' : '上传投标文件' }}
            </button>
          </div>
        </div>

        <p v-if="uploading" class="loading-line">{{ uploadLabel }}</p>
        <p v-if="uploadError" class="error-text" role="alert">{{ uploadError }}</p>

        <div v-if="docsLoading" class="loading-line">正在读取文档清单…</div>
        <div v-else-if="!documents.length" class="empty">
          <p class="empty-title">还没有投标文件</p>
          <p>上传 PDF、DOCX 或 DOC 格式的投标文件（单份不超过 100 MB），随后即可发起审查。</p>
          <button class="btn btn-primary" type="button" :disabled="uploading" @click="pickFile">上传投标文件</button>
        </div>

        <div v-else class="ledger-wrap">
          <table class="ledger">
            <thead>
              <tr>
                <th>文件名</th>
                <th>大小</th>
                <th>页数</th>
                <th>版本</th>
                <th>解析状态</th>
                <th>上传时间</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="d in documents" :key="d.id">
                <td class="doc-name">{{ d.fileName }}</td>
                <td class="num">{{ fmtSize(d.fileSize) }}</td>
                <td class="num">{{ d.pageCount ?? '—' }}</td>
                <td class="num">v{{ d.version ?? 1 }}</td>
                <td>
                  <span class="state" :class="`tone-${parseStatusTone(d.parseStatus)}`">
                    {{ PARSE_STATUS[d.parseStatus] || '未知' }}
                  </span>
                </td>
                <td class="num muted">{{ fmtDateTime(d.createdAt) }}</td>
                <td class="actions">
                  <button
                    class="btn btn-sm btn-primary"
                    type="button"
                    :disabled="startingId !== null"
                    @click="startReview(d)"
                  >
                    {{ startingId === d.id ? '提交中…' : '发起审查' }}
                  </button>
                  <button class="btn btn-sm btn-danger" type="button" @click="askDeleteDoc(d)">删除</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section class="sheet-panel">
        <div class="sec-head">
          <h2 class="sec-title">审查任务</h2>
          <div class="sec-actions">
            <button class="btn btn-sm btn-ghost" type="button" @click="reloadAll">刷新状态</button>
          </div>
        </div>

        <div v-if="tasksLoading" class="loading-line">正在调取审查任务…</div>
        <div v-else-if="tasksError" class="notice notice-error">
          {{ tasksError }}
          <button class="btn btn-sm btn-ghost" type="button" @click="loadTasks">重试</button>
        </div>
        <div v-else-if="!tasks.length" class="empty">
          <p class="empty-title">还没有审查任务</p>
          <p>在上方文档清单里选择一份投标文件，点击「发起审查」。</p>
        </div>

        <div v-else class="ledger-wrap">
          <table class="ledger">
            <thead>
              <tr>
                <th>任务</th>
                <th>投标文件</th>
                <th>状态</th>
                <th>进度</th>
                <th>问题 / 致命</th>
                <th>发起时间</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="t in tasks" :key="t.id">
                <td class="num">
                  <router-link :to="`/review-tasks/${t.id}`" class="task-link">#{{ t.id }}</router-link>
                </td>
                <td>{{ taskDocName(t) }}</td>
                <td>
                  <span class="state" :class="`tone-${taskToneOf(t)}`">
                    {{ TASK_STATUS[t.status] || '未知' }}
                  </span>
                </td>
                <td class="num progress-cell">
                  <span class="bar"><i :style="{ width: `${Math.min(100, t.progress || 0)}%` }"></i></span>
                  <span>{{ t.progress ?? 0 }}%</span>
                </td>
                <td class="num">
                  {{ t.issueCount ?? 0 }}
                  <span v-if="(t.fatalCount ?? 0) > 0" class="tone-seal fatal-count">/ {{ t.fatalCount }} 致命</span>
                </td>
                <td class="num muted">{{ fmtDateTime(t.createdAt) }}</td>
                <td class="actions">
                  <router-link class="btn btn-sm btn-ghost" :to="`/review-tasks/${t.id}`">查看</router-link>
                  <button
                    v-if="[0, 1, 2].includes(t.status)"
                    class="btn btn-sm btn-ghost"
                    type="button"
                    :disabled="cancellingId === t.id"
                    @click="cancelTask(t)"
                  >
                    {{ cancellingId === t.id ? '取消中…' : '取消' }}
                  </button>
                  <button
                    v-if="t.status === 4"
                    class="btn btn-sm btn-primary"
                    type="button"
                    :disabled="retryingId === t.id"
                    @click="retryTask(t)"
                  >
                    {{ retryingId === t.id ? '提交中…' : '重试' }}
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section v-if="ruleHits.length" class="sheet-panel">
        <div class="sec-head">
          <h2 class="sec-title">规则命中</h2>
        </div>
        <ul class="rule-hits">
          <li v-for="r in ruleHits" :key="r.ruleCode">
            <span class="rule-name">{{ ruleName(r.ruleCode) }}</span>
            <span class="rule-count">{{ r.count }}</span>
          </li>
        </ul>
      </section>
    </template>

    <ProjectFormDialog
      :open="formOpen"
      :project="project"
      @update:open="formOpen = $event"
      @saved="onProjectSaved"
    />

    <UiDialog :open="!!deleteDoc" title="删除投标文件" width="440px" @update:open="deleteDoc = null">
      <p>确认删除「{{ deleteDoc?.fileName }}」？文件对象会一并从存储中移除，已有审查任务的问题清单不受影响。</p>
      <p v-if="deleteDocError" class="error-text" role="alert">{{ deleteDocError }}</p>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="deleteDoc = null">取消</button>
        <button class="btn btn-primary" type="button" :disabled="deletingDocBusy" @click="confirmDeleteDoc">
          {{ deletingDocBusy ? '删除中…' : '确认删除' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.project-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 22px;
}

.doc-name {
  font-weight: 600;
  word-break: break-all;
}

.task-link {
  font-weight: 600;
}

.progress-cell {
  white-space: nowrap;
}

.bar {
  display: inline-block;
  width: 64px;
  height: 6px;
  margin-right: 8px;
  vertical-align: middle;
  background: var(--paper-deep);
  border-radius: 1px;
  overflow: hidden;
}

.bar i {
  display: block;
  height: 100%;
  background: var(--proof);
  transition: width 0.3s ease;
}

.fatal-count {
  font-size: 12px;
}

.rule-hits {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 0 28px;
}

.rule-hits li {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  padding: 9px 0;
  border-bottom: 1px dashed var(--rule-soft);
}

.rule-name {
  font-size: 13.5px;
}

.rule-count {
  font-family: var(--font-num);
  font-size: 18px;
  color: var(--ink-2);
}

@media (prefers-reduced-motion: reduce) {
  .bar i {
    transition: none;
  }
}
</style>
