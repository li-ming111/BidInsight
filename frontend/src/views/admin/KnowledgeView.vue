<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { api } from '../../api/http'
import type { KnowledgeDocResp } from '../../api/types'
import UiDialog from '../../components/UiDialog.vue'
import { toast } from '../../toast'
import { DOC_TYPE, KNOWLEDGE_STATUS, fmtDateTime } from '../../utils/format'

const docs = ref<KnowledgeDocResp[]>([])
const loading = ref(true)
const loadError = ref('')

const dialogOpen = ref(false)
const editing = ref<KnowledgeDocResp | null>(null)
const form = reactive({ title: '', docType: 1, content: '' })
const formError = ref('')
const saving = ref(false)

const deleteTarget = ref<KnowledgeDocResp | null>(null)
const deleting = ref(false)
const deleteError = ref('')

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    docs.value = (await api.get<KnowledgeDocResp[]>('/api/admin/knowledge')) || []
  } catch (e: any) {
    loadError.value = e?.message || '知识库列表加载失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  form.title = ''
  form.docType = 1
  form.content = ''
  formError.value = ''
  dialogOpen.value = true
}

function openEdit(d: KnowledgeDocResp) {
  editing.value = d
  form.title = d.title
  form.docType = d.docType
  form.content = ''
  formError.value = ''
  dialogOpen.value = true
}

async function save() {
  formError.value = ''
  if (!form.title.trim()) {
    formError.value = '标题不能为空'
    return
  }
  if (!form.content.trim()) {
    formError.value = '知识正文不能为空'
    return
  }
  saving.value = true
  try {
    const body = { title: form.title.trim(), docType: Number(form.docType), content: form.content.trim() }
    if (editing.value) {
      await api.put<KnowledgeDocResp>(`/api/admin/knowledge/${editing.value.id}`, body)
      toast.ok(`已更新「${body.title}」`)
    } else {
      await api.post<KnowledgeDocResp>('/api/admin/knowledge', body)
      toast.ok(`已收录「${body.title}」`)
    }
    dialogOpen.value = false
    await load()
  } catch (e: any) {
    formError.value = e?.message || '保存失败，请稍后重试'
  } finally {
    saving.value = false
  }
}

function askDelete(d: KnowledgeDocResp) {
  deleteError.value = ''
  deleteTarget.value = d
}

async function confirmDelete() {
  if (!deleteTarget.value) return
  deleting.value = true
  deleteError.value = ''
  const name = deleteTarget.value.title
  try {
    await api.del(`/api/admin/knowledge/${deleteTarget.value.id}`)
    deleteTarget.value = null
    toast.ok(`已删除「${name}」`)
    await load()
  } catch (e: any) {
    deleteError.value = e?.message || '删除失败，请稍后重试'
  } finally {
    deleting.value = false
  }
}

function statusTone(s: number) {
  if (s === 1) return 'pine'
  if (s === 2) return 'seal'
  return 'ochre'
}

onMounted(load)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">知识库</h1>
        <p class="page-sub">维护智能问答使用的法规、范本与规范正文。每次保存后系统会自动重建向量索引。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost" type="button" @click="load">刷新</button>
        <button class="btn btn-primary" type="button" @click="openCreate">收录知识文档</button>
      </div>
    </header>

    <div v-if="loading" class="loading-line">正在读取知识库…</div>
    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="load">重试</button>
    </div>
    <div v-else-if="!docs.length" class="empty">
      <p class="empty-title">知识库还是空的</p>
      <p>收录法规或规范正文后，智能问答才能检索到原文并给出引用出处。</p>
      <button class="btn btn-primary" type="button" @click="openCreate">收录知识文档</button>
    </div>

    <div v-else class="ledger-wrap">
      <table class="ledger">
        <thead>
          <tr>
            <th>标题</th>
            <th>类型</th>
            <th>分块数</th>
            <th>索引状态</th>
            <th>收录时间</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="d in docs" :key="d.id">
            <td class="doc-title">{{ d.title }}</td>
            <td>{{ DOC_TYPE[d.docType] || '其他' }}</td>
            <td class="num">{{ d.chunkCount ?? 0 }}</td>
            <td>
              <span class="state" :class="`tone-${statusTone(d.status)}`">{{ KNOWLEDGE_STATUS[d.status] || '未知' }}</span>
            </td>
            <td class="num muted">{{ fmtDateTime(d.createdAt) }}</td>
            <td class="actions">
              <button class="btn btn-sm btn-ghost" type="button" @click="openEdit(d)">编辑</button>
              <button class="btn btn-sm btn-danger" type="button" @click="askDelete(d)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <UiDialog
      :open="dialogOpen"
      :title="editing ? '编辑知识文档' : '收录知识文档'"
      width="640px"
      @update:open="dialogOpen = $event"
    >
      <form class="form-grid" @submit.prevent="save">
        <div class="form-row">
          <div class="field">
            <label for="kb-title">标题</label>
            <input id="kb-title" v-model="form.title" class="input" maxlength="255" placeholder="例如：《招标投标法实施条例》节选" />
          </div>
          <div class="field">
            <label for="kb-type">文档类型</label>
            <select id="kb-type" v-model.number="form.docType" class="input">
              <option v-for="(text, code) in DOC_TYPE" :key="code" :value="Number(code)">{{ text }}</option>
            </select>
          </div>
        </div>
        <div class="field">
          <label for="kb-content">知识正文</label>
          <textarea
            id="kb-content"
            v-model="form.content"
            class="input kb-content"
            rows="12"
            placeholder="粘贴条文或规范正文。系统会按段落切块并向量化，供智能问答检索引用。"
          />
        </div>
        <p v-if="formError" class="error-text" role="alert">{{ formError }}</p>
        <p v-if="editing" class="hint">
          接口不返回已存正文，编辑时需要粘贴完整的新正文；保存后会整体替换（当前 {{ editing.chunkCount ?? 0 }} 个分块）并重新索引。
        </p>
      </form>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="dialogOpen = false">取消</button>
        <button class="btn btn-primary" type="button" :disabled="saving" @click="save">
          {{ saving ? '保存并索引中…' : editing ? '保存修改' : '保存并索引' }}
        </button>
      </template>
    </UiDialog>

    <UiDialog :open="!!deleteTarget" title="删除知识文档" width="440px" @update:open="deleteTarget = null">
      <p>确认删除「{{ deleteTarget?.title }}」？删除后会立即重建索引，智能问答将不再引用该文档。</p>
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
.doc-title {
  font-weight: 600;
  max-width: 380px;
}

.kb-content {
  font-size: 13px;
  line-height: 1.7;
  resize: vertical;
}
</style>
