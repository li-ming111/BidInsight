<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import UiDialog from './UiDialog.vue'
import { api } from '../api/http'
import { toast } from '../toast'
import { PROJECT_STATUS, fmtDateTime, toApiDateTime, toInputDateTime } from '../utils/format'
import type { ProjectResp } from '../api/types'

const props = defineProps<{ open: boolean; project: ProjectResp | null }>()
const emit = defineEmits<{
  (e: 'update:open', v: boolean): void
  (e: 'saved', p: ProjectResp): void
}>()

const form = reactive({
  projectName: '',
  tenderer: '',
  bidDeadline: '',
  description: '',
  status: 0,
})
const error = ref('')
const saving = ref(false)
const isEdit = ref(false)
const original = ref<ProjectResp | null>(null)

watch(
  () => props.open,
  (v) => {
    if (!v) return
    error.value = ''
    saving.value = false
    isEdit.value = !!props.project
    original.value = props.project
    form.projectName = props.project?.projectName || ''
    form.tenderer = props.project?.tenderer || ''
    form.bidDeadline = toInputDateTime(props.project?.bidDeadline)
    form.description = props.project?.description || ''
    form.status = props.project?.status ?? 0
  },
  { immediate: true }
)

function header() {
  const uuid = (crypto as any).randomUUID
  return { 'Idempotency-Key': uuid ? uuid.call(crypto) : `${Date.now()}-${Math.random().toString(16).slice(2)}` }
}

async function submit() {
  error.value = ''
  if (!form.projectName.trim()) {
    error.value = '项目名称不能为空'
    return
  }
  saving.value = true
  try {
    const payload = {
      projectName: form.projectName.trim(),
      tenderer: form.tenderer.trim() || null,
      bidDeadline: toApiDateTime(form.bidDeadline),
      description: form.description.trim() || null,
    }
    let saved: ProjectResp
    if (isEdit.value && props.project) {
      saved = await api.put<ProjectResp>(`/api/projects/${props.project.id}`, payload)
      if (Number(form.status) !== props.project.status) {
        saved = await api.put<ProjectResp>(`/api/projects/${props.project.id}/status`, {
          status: Number(form.status),
        })
      }
      toast.ok(`已保存项目「${saved.projectName}」`)
    } else {
      saved = await api.post<ProjectResp>('/api/projects', payload, header())
      toast.ok(`已创建项目「${saved.projectName}」`)
    }
    emit('saved', saved)
    emit('update:open', false)
  } catch (e: any) {
    error.value = e?.message || '保存失败，请稍后重试'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <UiDialog
    :open="open"
    :title="isEdit ? '编辑项目信息' : '新建投标项目'"
    width="520px"
    @update:open="emit('update:open', $event)"
  >
    <form class="form-grid" @submit.prevent="submit">
      <div class="field">
        <label for="pf-name">项目名称</label>
        <input
          id="pf-name"
          v-model="form.projectName"
          class="input"
          maxlength="200"
          placeholder="例如：哈尔滨智慧园区弱电工程"
        />
      </div>
      <div class="form-row">
        <div class="field">
          <label for="pf-tenderer">招标人</label>
          <input id="pf-tenderer" v-model="form.tenderer" class="input" maxlength="200" placeholder="选填" />
        </div>
        <div class="field">
          <label for="pf-deadline">投标截止时间</label>
          <input id="pf-deadline" v-model="form.bidDeadline" class="input" type="datetime-local" />
        </div>
      </div>
      <div v-if="isEdit" class="field">
        <label for="pf-status">项目状态</label>
        <select id="pf-status" v-model.number="form.status" class="input">
          <option v-for="(text, code) in PROJECT_STATUS" :key="code" :value="Number(code)">{{ text }}</option>
        </select>
      </div>
      <div class="field">
        <label for="pf-desc">项目说明</label>
        <textarea
          id="pf-desc"
          v-model="form.description"
          class="input"
          rows="3"
          maxlength="500"
          placeholder="选填，记录招标范围或注意事项"
        />
      </div>
      <p v-if="isEdit && original?.bidDeadline" class="hint">
        当前截止时间为 {{ fmtDateTime(original.bidDeadline) }}，修改后密码时效类规则会按新时间计算。
      </p>
      <p v-if="error" class="error-text">{{ error }}</p>
    </form>
    <template #footer>
      <button class="btn btn-ghost" type="button" @click="emit('update:open', false)">取消</button>
      <button class="btn btn-primary" type="button" :disabled="saving" @click="submit">
        {{ saving ? '保存中…' : isEdit ? '保存修改' : '创建项目' }}
      </button>
    </template>
  </UiDialog>
</template>
