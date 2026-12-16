<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { api } from '../api/http'
import { openSse } from '../api/sse'
import type {
  ChatMessageResp,
  ChatSessionResp,
  Citation,
  PageResp,
  ProjectResp,
} from '../api/types'
import UiDialog from '../components/UiDialog.vue'
import { toast } from '../toast'
import { fmtDateTime } from '../utils/format'

interface UiCitation {
  page_no?: number | null
  chapter?: string | null
  snippet?: string | null
}

interface UiMessage {
  key: string
  role: string
  content: string
  citations: UiCitation[]
  pending?: boolean
  failed?: boolean
  savedId?: number
}

const SUGGESTIONS = [
  '投标文件对目录顺序有什么要求？',
  '投标截止时间前后签章材料要注意什么？',
  '商务标和技术标混装会带来哪些风险？',
]

const sessions = ref<ChatSessionResp[]>([])
const sessionTotal = ref(0)
const sessionPage = ref(1)
const sessionsLoading = ref(true)
const sessionError = ref('')
const activeId = ref<number | null>(null)
const messages = ref<UiMessage[]>([])
const messagesLoading = ref(false)
const messagesError = ref('')

const projects = ref<ProjectResp[]>([])
const newProjectId = ref<number | ''>('')
const creating = ref(false)

const question = ref('')
const asking = ref(false)
const askError = ref('')

const scrollBox = ref<HTMLElement | null>(null)
const inputBox = ref<HTMLTextAreaElement | null>(null)

const deleteTarget = ref<ChatSessionResp | null>(null)
const deleting = ref(false)
const deleteError = ref('')

const activeSession = computed(() => sessions.value.find((s) => s.id === activeId.value) || null)
const canSend = computed(() => !asking.value && !!question.value.trim() && activeId.value !== null)

let streamController: AbortController | null = null
let disposed = false
let keySeed = 0
function nextKey() {
  keySeed += 1
  return `m-${Date.now()}-${keySeed}`
}

function parseCitations(raw?: string | null): UiCitation[] {
  if (!raw) return []
  try {
    const parsed = JSON.parse(raw)
    if (!Array.isArray(parsed)) return []
    return parsed.filter((c) => c && typeof c === 'object').map((c: Citation) => ({
      page_no: c.page_no,
      chapter: c.chapter,
      snippet: c.snippet,
    }))
  } catch {
    return []
  }
}

function mapHistory(list: ChatMessageResp[]): UiMessage[] {
  return list.map((m) => ({
    key: `h-${m.id}`,
    role: m.role,
    content: m.content || '',
    citations: parseCitations(m.citations),
    savedId: m.id,
  }))
}

async function scrollToBottom() {
  await nextTick()
  const el = scrollBox.value
  if (el) el.scrollTop = el.scrollHeight
}

async function loadSessions(keepActive = true) {
  sessionsLoading.value = true
  sessionError.value = ''
  try {
    const resp = await api.get<PageResp<ChatSessionResp>>(
      `/api/chat/sessions?page=${sessionPage.value}&size=20`
    )
    sessions.value = resp.records || []
    sessionTotal.value = resp.total || 0
    if (keepActive && activeId.value && !sessions.value.some((s) => s.id === activeId.value)) {
      activeId.value = null
      messages.value = []
    }
  } catch (e: any) {
    sessionError.value = e?.message || '对话列表加载失败'
  } finally {
    sessionsLoading.value = false
  }
}

async function loadProjects() {
  try {
    const resp = await api.get<PageResp<ProjectResp>>('/api/projects?page=1&size=100')
    projects.value = resp.records || []
  } catch {
    projects.value = []
  }
}

async function selectSession(id: number) {
  if (asking.value) {
    toast.info('请等待当前回答完成')
    return
  }
  if (activeId.value === id && messages.value.length) return
  activeId.value = id
  messagesError.value = ''
  messagesLoading.value = true
  messages.value = []
  try {
    const list = await api.get<ChatMessageResp[]>(`/api/chat/sessions/${id}/messages`)
    if (activeId.value !== id) return
    messages.value = mapHistory(list || [])
    await scrollToBottom()
  } catch (e: any) {
    messagesError.value = e?.message || '消息记录加载失败'
  } finally {
    messagesLoading.value = false
  }
}

async function createSession() {
  if (creating.value) return
  creating.value = true
  sessionError.value = ''
  try {
    const body: Record<string, unknown> = {}
    if (newProjectId.value !== '') body.projectId = Number(newProjectId.value)
    const id = await api.post<number>('/api/chat/sessions', body)
    toast.ok('已新建对话')
    sessionPage.value = 1
    await loadSessions(false)
    newProjectId.value = ''
    await selectSession(id)
    inputBox.value?.focus()
  } catch (e: any) {
    sessionError.value = e?.message || '新建对话失败'
  } finally {
    creating.value = false
  }
}

function useSuggestion(text: string) {
  question.value = text
  ask()
}

async function ask() {
  const text = question.value.trim()
  const sid = activeId.value
  if (!text || sid === null || asking.value) return
  askError.value = ''
  const history = messages.value
    .filter((m) => !m.pending && !m.failed && (m.role === 'user' || m.role === 'assistant'))
    .slice(-10)
    .map((m) => ({ role: m.role, content: m.content }))

  question.value = ''
  asking.value = true
  messages.value.push({ key: nextKey(), role: 'user', content: text, citations: [] })
  const answer: UiMessage = { key: nextKey(), role: 'assistant', content: '', citations: [], pending: true }
  messages.value.push(answer)
  await scrollToBottom()

  const controller = new AbortController()
  streamController = controller
  let received = false
  let doneCitations: UiCitation[] = []
  try {
    await openSse('/api/chat/stream', {
      method: 'POST',
      body: { sessionId: sid, question: text, history },
      signal: controller.signal,
      onEvent(event, data) {
        if (disposed) return
        if (event === 'answer') {
          try {
            const delta = JSON.parse(data)?.delta
            if (typeof delta === 'string' && delta) {
              answer.content += delta
              received = true
              scrollToBottom()
            }
          } catch {
            /* ignore */
          }
        } else if (event === 'done') {
          try {
            const cits = JSON.parse(data)?.citations
            if (Array.isArray(cits)) doneCitations = cits
          } catch {
            /* ignore */
          }
        }
      },
    })
    if (disposed) return
    if (!answer.content.trim()) {
      answer.failed = true
      answer.content = '未收到回答内容。知识库可能还没有可用资料，换一种问法或稍后重试。'
      askError.value = '本次没有返回回答，请重试'
    } else {
      if (doneCitations.length) answer.citations = doneCitations
      if (!askError.value) toast.ok('回答完成')
    }
  } catch (e: any) {
    if (e?.name === 'AbortError' || disposed) return
    if (answer.content.trim()) {
      answer.content += '\n\n（回答中断，以上内容可能不完整）'
    } else {
      answer.content = e?.message || '连接中断，请稍后重试'
      answer.failed = true
    }
    askError.value = e?.message || '回答生成失败'
  } finally {
    answer.pending = false
    asking.value = false
    streamController = null
    if (!disposed) await scrollToBottom()
  }
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault()
    if (canSend.value) ask()
  }
}

function askDelete(s: ChatSessionResp) {
  deleteError.value = ''
  deleteTarget.value = s
}

async function confirmDelete() {
  if (!deleteTarget.value) return
  deleting.value = true
  deleteError.value = ''
  const id = deleteTarget.value.id
  try {
    await api.del(`/api/chat/sessions/${id}`)
    deleteTarget.value = null
    toast.ok('已删除对话')
    if (activeId.value === id) {
      streamController?.abort()
      activeId.value = null
      messages.value = []
    }
    await loadSessions()
  } catch (e: any) {
    deleteError.value = e?.message || '删除失败，请稍后重试'
  } finally {
    deleting.value = false
  }
}

function sessionTitle(s: ChatSessionResp) {
  return s.title || '未命名对话'
}

function projectName(id?: number | null) {
  if (!id) return '通用'
  return projects.value.find((p) => p.id === id)?.projectName || `项目 #${id}`
}

onMounted(() => {
  loadSessions(false)
  loadProjects()
})

onBeforeUnmount(() => {
  disposed = true
  streamController?.abort()
})
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">智能问答</h1>
        <p class="page-sub">基于法规知识库检索回答招标投标流程问题，每条回答附带原文出处，便于回溯核对。</p>
      </div>
      <div class="head-actions">
        <select v-model="newProjectId" class="input project-select" aria-label="关联项目">
          <option value="">不关联项目</option>
          <option v-for="p in projects" :key="p.id" :value="p.id">{{ p.projectName }}</option>
        </select>
        <button class="btn btn-primary" type="button" :disabled="creating" @click="createSession">
          {{ creating ? '新建中…' : '新建对话' }}
        </button>
      </div>
    </header>

    <div class="chat-layout">
      <aside class="session-panel" aria-label="对话列表">
        <div class="session-head">
          <span class="session-head-title">对话记录</span>
          <span class="session-count">{{ sessionTotal }}</span>
        </div>
        <div v-if="sessionsLoading" class="loading-line">正在读取对话…</div>
        <div v-else-if="sessionError" class="notice notice-error">
          {{ sessionError }}
          <button class="btn btn-sm btn-ghost" type="button" @click="loadSessions()">重试</button>
        </div>
        <div v-else-if="!sessions.length" class="session-empty">
          还没有对话。在上方选择是否关联项目，然后点击「新建对话」。
        </div>
        <ul v-else class="session-list">
          <li v-for="s in sessions" :key="s.id">
            <button
              class="session-item"
              :class="{ active: s.id === activeId }"
              type="button"
              :aria-current="s.id === activeId ? 'true' : undefined"
              @click="selectSession(s.id)"
            >
              <span class="session-title">{{ sessionTitle(s) }}</span>
              <span class="session-meta">{{ projectName(s.projectId) }}　{{ fmtDateTime(s.updatedAt || s.createdAt) }}</span>
            </button>
            <button
              class="session-del"
              type="button"
              :aria-label="`删除对话 ${sessionTitle(s)}`"
              title="删除对话"
              @click.stop="askDelete(s)"
            >
              ×
            </button>
          </li>
        </ul>
        <div v-if="sessionTotal > sessions.length" class="session-foot">
          <button class="btn btn-sm btn-ghost btn-block" type="button" @click="sessionPage += 1; loadSessions()">
            加载更多
          </button>
        </div>
      </aside>

      <section class="chat-main" aria-label="对话内容">
        <div v-if="activeId === null" class="chat-placeholder">
          <p class="placeholder-title">选择或新建一个对话</p>
          <p>在左侧点开一条对话记录，或点击右上角「新建对话」开始提问。回答会检索法规知识库并标注出处。</p>
        </div>

        <template v-else>
          <div class="chat-topbar">
            <div class="chat-title-wrap">
              <span class="chat-session-title">{{ activeSession ? sessionTitle(activeSession) : '对话' }}</span>
              <span v-if="activeSession" class="chat-session-meta">关联：{{ projectName(activeSession.projectId) }}</span>
            </div>
          </div>

          <div ref="scrollBox" class="chat-scroll" aria-live="polite">
            <div v-if="messagesLoading" class="loading-line">正在读取消息记录…</div>
            <div v-else-if="messagesError" class="notice notice-error">
              {{ messagesError }}
              <button class="btn btn-sm btn-ghost" type="button" @click="activeId && selectSession(activeId)">重试</button>
            </div>
            <div v-else-if="!messages.length" class="chat-hello">
              <p class="placeholder-title">开始提问</p>
              <p>围绕招标投标法规和投标文件编制提出问题，回答会给出知识库出处。</p>
              <ul class="suggestion-list">
                <li v-for="s in SUGGESTIONS" :key="s">
                  <button class="suggestion" type="button" @click="useSuggestion(s)">{{ s }}</button>
                </li>
              </ul>
            </div>

            <template v-else>
              <article
                v-for="m in messages"
                :key="m.key"
                class="msg"
                :class="[m.role === 'user' ? 'msg-user' : 'msg-assistant', { 'msg-failed': m.failed }]"
              >
                <div class="msg-role">{{ m.role === 'user' ? '我' : '智审助手' }}</div>
                <div class="msg-bubble">
                  <p class="msg-text">{{ m.content }}<span v-if="m.pending" class="caret" aria-hidden="true"></span></p>
                  <p v-if="m.pending && !m.content" class="msg-waiting">正在检索知识库并组织回答…</p>
                  <ul v-if="m.citations.length" class="citations">
                    <li v-for="(c, idx) in m.citations" :key="idx">
                      <span class="cite-loc">
                        <template v-if="c.chapter">{{ c.chapter }}</template>
                        <template v-if="c.chapter && c.page_no != null">　</template>
                        <template v-if="c.page_no != null">第 {{ c.page_no }} 页</template>
                      </span>
                      <span v-if="c.snippet" class="cite-snippet">{{ c.snippet }}</span>
                    </li>
                  </ul>
                </div>
              </article>
            </template>
          </div>

          <form class="composer" @submit.prevent="canSend && ask()">
            <textarea
              ref="inputBox"
              v-model="question"
              class="input composer-input"
              rows="2"
              maxlength="1000"
              placeholder="输入问题，Enter 发送，Shift+Enter 换行"
              aria-label="输入问题"
              @keydown="onKeydown"
            />
            <div class="composer-side">
              <button class="btn btn-primary" type="submit" :disabled="!canSend">
                {{ asking ? '回答中…' : '发送' }}
              </button>
            </div>
          </form>
          <p v-if="askError" class="error-text composer-error" role="alert">{{ askError }}</p>
        </template>
      </section>
    </div>

    <UiDialog :open="!!deleteTarget" title="删除对话" width="420px" @update:open="deleteTarget = null">
      <p>确认删除对话「{{ deleteTarget ? sessionTitle(deleteTarget) : '' }}」？对话中的全部消息会一并删除。</p>
      <p v-if="deleteError" class="error-text" role="alert">{{ deleteError }}</p>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn btn-primary" type="button" :disabled="deleting" @click="confirmDelete">
          {{ deleting ? '删除中…' : '确认删除' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.project-select {
  width: 190px;
}

.chat-layout {
  display: grid;
  grid-template-columns: 264px minmax(0, 1fr);
  gap: 18px;
  align-items: stretch;
  min-height: 560px;
}

.session-panel {
  background: var(--sheet);
  border: 1px solid var(--rule);
  display: flex;
  flex-direction: column;
  min-height: 0;
  max-height: 640px;
}

.session-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 12px 14px;
  border-bottom: 1.5px solid var(--ink);
}

.session-head-title {
  font-family: var(--font-display);
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.06em;
}

.session-count {
  font-family: var(--font-num);
  font-size: 13px;
  color: var(--ink-3);
}

.session-panel .loading-line {
  padding: 14px;
}

.session-panel .notice {
  margin: 12px;
}

.session-empty {
  padding: 18px 14px;
  font-size: 13px;
  color: var(--ink-3);
}

.session-list {
  overflow-y: auto;
  flex: 1;
}

.session-list li {
  position: relative;
  display: flex;
  border-bottom: 1px solid var(--rule-soft);
}

.session-item {
  flex: 1;
  min-width: 0;
  text-align: left;
  padding: 10px 30px 10px 14px;
  background: transparent;
  border: 0;
  border-left: 3px solid transparent;
  cursor: pointer;
}

.session-item:hover {
  background: rgba(27, 35, 32, 0.035);
}

.session-item.active {
  border-left-color: var(--seal-bright);
  background: var(--seal-wash);
}

.session-title {
  display: block;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.session-meta {
  display: block;
  margin-top: 3px;
  font-size: 11.5px;
  color: var(--ink-4);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.session-del {
  position: absolute;
  top: 8px;
  right: 6px;
  width: 22px;
  height: 22px;
  padding: 0;
  line-height: 1;
  font-size: 15px;
  color: var(--ink-4);
  background: transparent;
  border: 0;
  border-radius: var(--radius);
  cursor: pointer;
}

.session-del:hover {
  color: var(--seal);
  background: var(--seal-wash);
}

.session-foot {
  padding: 10px 12px;
  border-top: 1px solid var(--rule-soft);
}

.chat-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 560px;
  max-height: 640px;
  background: var(--sheet);
  border: 1px solid var(--rule);
}

.chat-placeholder {
  margin: auto;
  padding: 36px 28px;
  max-width: 480px;
  text-align: left;
}

.placeholder-title {
  font-family: var(--font-display);
  font-size: 22px;
  font-weight: 700;
  margin-bottom: 10px;
}

.chat-placeholder p,
.chat-hello > p {
  color: var(--ink-3);
  font-size: 13.5px;
}

.suggestion-list {
  display: grid;
  gap: 8px;
  margin: 14px 0;
}

.suggestion {
  width: 100%;
  text-align: left;
  padding: 9px 12px;
  font-size: 13px;
  color: var(--proof-deep);
  background: var(--proof-wash);
  border: 1px solid transparent;
  border-radius: var(--radius);
  cursor: pointer;
}

.suggestion:hover {
  border-color: var(--proof);
}

.suggestion:disabled {
  opacity: 0.6;
  cursor: default;
}

.chat-topbar {
  padding: 12px 18px;
  border-bottom: 1.5px solid var(--ink);
}

.chat-session-title {
  font-family: var(--font-display);
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.03em;
}

.chat-session-meta {
  margin-left: 12px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.chat-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 16px;
  background: var(--sheet);
}

.chat-scroll .loading-line {
  padding: 6px 0;
}

.chat-hello {
  margin: auto;
  padding: 12px 4px;
  max-width: 480px;
}

.msg {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: 84%;
}

.msg-user {
  align-self: flex-end;
  align-items: flex-end;
}

.msg-assistant {
  align-self: flex-start;
  align-items: flex-start;
}

.msg-role {
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
  color: var(--ink-4);
}

.msg-bubble {
  padding: 10px 14px;
  font-size: 14px;
  line-height: 1.7;
  border-radius: var(--radius);
  border: 1px solid var(--rule);
  background: var(--paper);
}

.msg-user .msg-bubble {
  background: var(--proof);
  border-color: var(--proof);
  color: #f6f9fb;
}

.msg-assistant .msg-bubble {
  background: var(--sheet);
  border-color: var(--rule);
  border-left: 3px solid var(--pine);
}

.msg-failed .msg-bubble {
  border-left-color: var(--seal);
}

.msg-text {
  white-space: pre-wrap;
  word-break: break-word;
}

.msg-waiting {
  margin-top: 4px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.caret {
  display: inline-block;
  width: 7px;
  height: 1.05em;
  margin-left: 2px;
  vertical-align: -0.15em;
  background: var(--ink-3);
  animation: caret-blink 1s steps(2, start) infinite;
}

@keyframes caret-blink {
  to {
    visibility: hidden;
  }
}

.citations {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--rule);
  display: grid;
  gap: 6px;
}

.cite-loc {
  display: inline-block;
  font-size: 12px;
  font-weight: 600;
  color: var(--proof-deep);
  background: var(--proof-wash);
  padding: 0 6px;
  border-radius: var(--radius);
}

.cite-snippet {
  display: block;
  margin-top: 2px;
  font-size: 12.5px;
  color: var(--ink-3);
}

.composer {
  display: flex;
  gap: 10px;
  padding: 12px 14px;
  border-top: 1px solid var(--rule);
  background: var(--paper);
  align-items: stretch;
}

.composer-input {
  flex: 1;
  resize: none;
  min-height: 52px;
  max-height: 120px;
  background: var(--sheet);
}

.composer-side {
  display: flex;
  align-items: stretch;
}

.composer-side .btn {
  min-width: 84px;
}

.composer-error {
  padding: 0 16px 10px;
  background: var(--paper);
}

@media (max-width: 960px) {
  .project-select {
    width: 150px;
  }
  .chat-layout {
    grid-template-columns: 1fr;
    min-height: 0;
  }
  .session-panel {
    max-height: 230px;
  }
  .chat-main {
    min-height: 460px;
    max-height: 70vh;
  }
}

@media (max-width: 560px) {
  .project-select {
    display: none;
  }
  .chat-layout .btn-block {
    min-height: 32px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .caret {
    animation: none;
  }
}
</style>
