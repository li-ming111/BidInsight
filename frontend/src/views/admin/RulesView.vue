<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { api } from '../../api/http'
import type { RuleConfigResp } from '../../api/types'
import Seal from '../../components/Seal.vue'
import UiDialog from '../../components/UiDialog.vue'
import { toast } from '../../toast'
import { RULE_TYPE, SEVERITY, severityTone } from '../../utils/format'

const rules = ref<RuleConfigResp[]>([])
const loading = ref(true)
const loadError = ref('')

const editing = ref<RuleConfigResp | null>(null)
const form = reactive({ severity: 1, enabled: 1, configJson: '' })
const formError = ref('')
const saving = ref(false)

const toggleBusy = ref<number | null>(null)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    rules.value = (await api.get<RuleConfigResp[]>('/api/admin/rules')) || []
  } catch (e: any) {
    loadError.value = e?.message || '规则列表加载失败'
  } finally {
    loading.value = false
  }
}

function openEdit(r: RuleConfigResp) {
  editing.value = r
  form.severity = r.severity || 1
  form.enabled = r.enabled ?? 1
  form.configJson = r.configJson || '{}'
  formError.value = ''
}

function prettyJson(raw?: string | null) {
  try {
    return JSON.stringify(JSON.parse(raw || '{}'))
  } catch {
    return raw || ''
  }
}

async function save() {
  if (!editing.value) return
  formError.value = ''
  const raw = form.configJson.trim() || '{}'
  try {
    JSON.parse(raw)
  } catch {
    formError.value = '参数配置不是合法的 JSON，请检查引号、逗号和括号是否配对'
    return
  }
  saving.value = true
  try {
    const updated = await api.put<RuleConfigResp>(`/api/admin/rules/${editing.value.id}`, {
      severity: Number(form.severity),
      enabled: Number(form.enabled),
      configJson: raw,
    })
    replace(updated)
    toast.ok(`已保存规则「${editing.value.ruleName}」`)
    editing.value = null
  } catch (e: any) {
    formError.value = e?.message || '保存失败，请稍后重试'
  } finally {
    saving.value = false
  }
}

async function quickToggle(r: RuleConfigResp) {
  toggleBusy.value = r.id
  const next = r.enabled === 1 ? 0 : 1
  try {
    const updated = await api.put<RuleConfigResp>(`/api/admin/rules/${r.id}`, { enabled: next })
    replace(updated)
    toast.ok(next === 1 ? `已启用「${r.ruleName}」` : `已停用「${r.ruleName}」，后续审查不再执行该规则`)
  } catch (e: any) {
    toast.err(e?.message || '操作失败')
  } finally {
    toggleBusy.value = null
  }
}

function replace(updated: RuleConfigResp | null) {
  if (!updated) return
  const idx = rules.value.findIndex((x) => x.id === updated.id)
  if (idx !== -1) rules.value[idx] = updated
}

onMounted(load)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">审查规则</h1>
        <p class="page-sub">调整每条规则的可执行开关、严重级别与阈值参数；保存后对之后发起的审查生效。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost" type="button" @click="load">刷新</button>
      </div>
    </header>

    <div v-if="loading" class="loading-line">正在读取规则配置…</div>
    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="load">重试</button>
    </div>
    <div v-else-if="!rules.length" class="empty">
      <p class="empty-title">没有规则记录</p>
      <p>请确认数据库已初始化规则种子数据。</p>
    </div>

    <div v-else class="ledger-wrap">
      <table class="ledger">
        <thead>
          <tr>
            <th>规则名称</th>
            <th>规则类型</th>
            <th>严重级别</th>
            <th>参数配置</th>
            <th>启用状态</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in rules" :key="r.id" :class="{ 'row-off': r.enabled !== 1 }">
            <td class="rule-name">{{ r.ruleName }}</td>
            <td>{{ RULE_TYPE[r.ruleType] || '其他' }}</td>
            <td>
              <Seal :text="SEVERITY[r.severity] || '未知'" :tone="severityTone(r.severity ?? 3)" :solid="r.severity === 1" />
            </td>
            <td class="config-cell"><code class="config-json">{{ prettyJson(r.configJson) }}</code></td>
            <td>
              <span class="state" :class="r.enabled === 1 ? 'tone-pine' : 'tone-muted'">
                {{ r.enabled === 1 ? '已启用' : '已停用' }}
              </span>
            </td>
            <td class="actions">
              <button class="btn btn-sm btn-ghost" type="button" @click="openEdit(r)">编辑</button>
              <button
                class="btn btn-sm btn-ghost"
                type="button"
                :disabled="toggleBusy === r.id"
                @click="quickToggle(r)"
              >
                {{ toggleBusy === r.id ? '处理中…' : r.enabled === 1 ? '停用' : '启用' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <UiDialog :open="!!editing" :title="`编辑规则：${editing?.ruleName || ''}`" width="560px" @update:open="editing = null">
      <form v-if="editing" class="form-grid" @submit.prevent="save">
        <div class="meta-grid">
          <div class="meta-item">
            <span class="meta-label">规则编码</span>
            <code class="meta-val">{{ editing.ruleCode }}</code>
          </div>
          <div class="meta-item">
            <span class="meta-label">规则类型</span>
            <span class="meta-val">{{ RULE_TYPE[editing.ruleType] || '其他' }}</span>
          </div>
        </div>
        <div class="form-row">
          <div class="field">
            <label for="rule-sev">严重级别</label>
            <select id="rule-sev" v-model.number="form.severity" class="input">
              <option v-for="(text, code) in SEVERITY" :key="code" :value="Number(code)">{{ text }}</option>
            </select>
          </div>
          <div class="field">
            <label for="rule-enabled">启用状态</label>
            <select id="rule-enabled" v-model.number="form.enabled" class="input">
              <option :value="1">启用</option>
              <option :value="0">停用</option>
            </select>
          </div>
        </div>
        <div class="field">
          <label for="rule-config">参数配置（JSON）</label>
          <textarea id="rule-config" v-model="form.configJson" class="input json-input" rows="8" spellcheck="false" />
          <p class="hint">例如页数规则可配置 <code>{"maxPages": 300, "minPages": 100}</code>，密码时间规则可配置 <code>{"maxDaysBeforeDeadline": 30}</code>。</p>
        </div>
        <p v-if="formError" class="error-text" role="alert">{{ formError }}</p>
      </form>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="editing = null">取消</button>
        <button class="btn btn-primary" type="button" :disabled="saving" @click="save">
          {{ saving ? '保存中…' : '保存规则' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.rule-name {
  font-weight: 600;
}

.row-off td {
  color: var(--ink-3);
}

.config-cell {
  max-width: 340px;
}

.config-json {
  display: block;
  font-family: var(--font-code);
  font-size: 12px;
  line-height: 1.5;
  color: var(--ink-2);
  word-break: break-all;
}

.meta-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  padding: 10px 12px;
  background: var(--paper);
  border: 1px solid var(--rule-soft);
}

.meta-label {
  display: block;
  font-size: 12px;
  color: var(--ink-3);
  margin-bottom: 3px;
}

.meta-val {
  font-size: 13px;
  color: var(--ink-2);
}

.json-input {
  font-family: var(--font-code);
  font-size: 12.5px;
  line-height: 1.55;
  resize: vertical;
}

.hint code {
  font-family: var(--font-code);
  font-size: 11.5px;
  color: var(--ink-2);
}
</style>
