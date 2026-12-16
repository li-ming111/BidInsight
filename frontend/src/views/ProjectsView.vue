<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '../api/http'
import type { PageResp, ProjectResp } from '../api/types'
import ProjectFormDialog from '../components/ProjectFormDialog.vue'
import UiDialog from '../components/UiDialog.vue'
import UiPagination from '../components/UiPagination.vue'
import { toast } from '../toast'
import { PROJECT_STATUS, fmtDate, fmtDateTime, projectStatusTone } from '../utils/format'

const PAGE_SIZE = 10

const page = ref(1)
const total = ref(0)
const records = ref<ProjectResp[]>([])
const loading = ref(true)
const loadError = ref('')

const formOpen = ref(false)
const editing = ref<ProjectResp | null>(null)

const deleting = ref<ProjectResp | null>(null)
const deleteError = ref('')
const deletingBusy = ref(false)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const resp = await api.get<PageResp<ProjectResp>>(`/api/projects?page=${page.value}&size=${PAGE_SIZE}`)
    records.value = resp.records || []
    total.value = resp.total || 0
    if (!records.value.length && page.value > 1 && total.value > 0) {
      page.value -= 1
      await load()
    }
  } catch (e: any) {
    loadError.value = e?.message || '项目列表加载失败'
  } finally {
    loading.value = false
  }
}

function changePage(p: number) {
  page.value = p
  load()
}

function openCreate() {
  editing.value = null
  formOpen.value = true
}

function openEdit(p: ProjectResp) {
  editing.value = p
  formOpen.value = true
}

function onSaved(p: ProjectResp) {
  if (editing.value) {
    const idx = records.value.findIndex((r) => r.id === p.id)
    if (idx !== -1) records.value[idx] = p
  } else {
    page.value = 1
    load()
  }
}

function askDelete(p: ProjectResp) {
  deleteError.value = ''
  deleting.value = p
}

async function confirmDelete() {
  if (!deleting.value) return
  deletingBusy.value = true
  deleteError.value = ''
  const name = deleting.value.projectName
  try {
    await api.del(`/api/projects/${deleting.value.id}`)
    deleting.value = null
    toast.ok(`已删除项目「${name}」`)
    await load()
  } catch (e: any) {
    deleteError.value = e?.message || '删除失败，请稍后重试'
  } finally {
    deletingBusy.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">项目卷宗</h1>
        <p class="page-sub">按投标项目归集投标文件、审查任务与问题清单。每个项目对应一次投标。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-primary" type="button" @click="openCreate">新建项目</button>
      </div>
    </header>

    <div v-if="loading" class="loading-line">正在调取项目卷宗…</div>

    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="load">重试</button>
    </div>

    <template v-else>
      <div v-if="!records.length" class="empty">
        <p class="empty-title">还没有项目</p>
        <p>先新建一个投标项目，再把投标文件传进来，就能发起审查。</p>
        <button class="btn btn-primary" type="button" @click="openCreate">新建项目</button>
      </div>

      <template v-else>
        <div class="ledger-wrap">
          <table class="ledger">
            <thead>
              <tr>
                <th>项目名称</th>
                <th>招标人</th>
                <th>投标截止时间</th>
                <th>状态</th>
                <th>创建时间</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="p in records" :key="p.id">
                <td>
                  <router-link :to="`/projects/${p.id}`" class="project-link">{{ p.projectName }}</router-link>
                </td>
                <td>{{ p.tenderer || '未填写' }}</td>
                <td class="num">{{ p.bidDeadline ? fmtDate(p.bidDeadline) : '未设置' }}</td>
                <td>
                  <span class="state" :class="`tone-${projectStatusTone(p.status)}`">
                    {{ PROJECT_STATUS[p.status] || '未知' }}
                  </span>
                </td>
                <td class="num muted">{{ fmtDateTime(p.createdAt) }}</td>
                <td class="actions">
                  <router-link class="btn btn-sm btn-ghost" :to="`/projects/${p.id}`">打开</router-link>
                  <button class="btn btn-sm btn-ghost" type="button" @click="openEdit(p)">编辑</button>
                  <button class="btn btn-sm btn-danger" type="button" @click="askDelete(p)">删除</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <UiPagination :page="page" :size="PAGE_SIZE" :total="total" @change="changePage" />
      </template>
    </template>

    <ProjectFormDialog :open="formOpen" :project="editing" @update:open="formOpen = $event" @saved="onSaved" />

    <UiDialog :open="!!deleting" title="删除项目" width="440px" @update:open="deleting = null">
      <p>确认删除项目「{{ deleting?.projectName }}」？删除后项目不再出现在卷宗列表中，历史审查记录仍保留在数据库中。</p>
      <p v-if="deleteError" class="error-text" role="alert">{{ deleteError }}</p>
      <template #footer>
        <button class="btn btn-ghost" type="button" @click="deleting = null">取消</button>
        <button class="btn btn-primary" type="button" :disabled="deletingBusy" @click="confirmDelete">
          {{ deletingBusy ? '删除中…' : '确认删除' }}
        </button>
      </template>
    </UiDialog>
  </div>
</template>

<style scoped>
.project-link {
  color: var(--ink);
  font-weight: 600;
}

.project-link:hover {
  color: var(--seal);
}
</style>
