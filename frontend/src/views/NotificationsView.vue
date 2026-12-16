<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api/http'
import type { NotificationResp, PageResp } from '../api/types'
import UiPagination from '../components/UiPagination.vue'
import { refreshUnread } from '../notify'
import { toast } from '../toast'
import { NOTIFY_TYPE, fmtDateTime } from '../utils/format'

const PAGE_SIZE = 15
const router = useRouter()

const page = ref(1)
const total = ref(0)
const records = ref<NotificationResp[]>([])
const loading = ref(true)
const loadError = ref('')

const unreadOnly = ref(false)
const markingAll = ref(false)
const markingId = ref<number | null>(null)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const flag = unreadOnly.value ? '&readFlag=0' : ''
    const resp = await api.get<PageResp<NotificationResp>>(
      `/api/notifications?page=${page.value}&size=${PAGE_SIZE}${flag}`
    )
    records.value = resp.records || []
    total.value = resp.total || 0
    if (!records.value.length && page.value > 1 && total.value > 0) {
      page.value -= 1
      await load()
    }
  } catch (e: any) {
    loadError.value = e?.message || '通知加载失败'
  } finally {
    loading.value = false
  }
  refreshUnread()
}

async function switchTab(unread: boolean) {
  if (unreadOnly.value === unread) return
  unreadOnly.value = unread
  page.value = 1
  await load()
}

function changePage(p: number) {
  page.value = p
  load()
}

async function markAll() {
  markingAll.value = true
  try {
    const n = await api.put<number>('/api/notifications/read-all')
    toast.ok(n ? `已将 ${n} 条通知标为已读` : '没有未读通知')
    await load()
  } catch (e: any) {
    toast.err(e?.message || '操作失败')
  } finally {
    markingAll.value = false
  }
}

async function markOne(n: NotificationResp) {
  if (n.readFlag === 1) return
  markingId.value = n.id
  try {
    await api.put(`/api/notifications/${n.id}/read`)
    await load()
  } catch (e: any) {
    toast.err(e?.message || '标记已读失败')
  } finally {
    markingId.value = null
  }
}

async function openNotification(n: NotificationResp) {
  if (n.readFlag !== 1) await markOne(n)
  if ((n.type === 2 || n.type === 3) && n.bizId) {
    await router.push(`/review-tasks/${n.bizId}`)
  }
}

function typeTone(t: number) {
  if (t === 3) return 'seal'
  if (t === 2) return 'pine'
  return 'proof'
}

onMounted(load)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">消息通知</h1>
        <p class="page-sub">审查完成、任务失败和系统通知都会汇总在这里。点击审查完成通知可直接打开对应任务。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost" type="button" :disabled="markingAll" @click="markAll">
          {{ markingAll ? '处理中…' : '全部标为已读' }}
        </button>
      </div>
    </header>

    <div class="seg" role="tablist" aria-label="通知筛选">
      <button
        class="seg-btn"
        :class="{ active: !unreadOnly }"
        type="button"
        role="tab"
        :aria-selected="!unreadOnly"
        @click="switchTab(false)"
      >
        全部
      </button>
      <button
        class="seg-btn"
        :class="{ active: unreadOnly }"
        type="button"
        role="tab"
        :aria-selected="unreadOnly"
        @click="switchTab(true)"
      >
        未读
      </button>
    </div>

    <div v-if="loading" class="loading-line">正在读取通知…</div>
    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="load">重试</button>
    </div>
    <div v-else-if="!records.length" class="empty">
      <p class="empty-title">{{ unreadOnly ? '没有未读通知' : '通知列表为空' }}</p>
      <p v-if="unreadOnly">所有通知都已读过，切换到「全部」可以查看历史记录。</p>
      <p v-else>发起一次审查后，任务完成或失败的通知会出现在这里。</p>
    </div>

    <template v-else>
      <ul class="notify-list">
        <li
          v-for="n in records"
          :key="n.id"
          class="notify-item"
          :class="{ unread: n.readFlag !== 1 }"
        >
          <span class="notify-bar" aria-hidden="true"></span>
          <div class="notify-body">
            <div class="notify-top">
              <span class="notify-type" :class="`tone-${typeTone(n.type)}`">{{ NOTIFY_TYPE[n.type] || '通知' }}</span>
              <span class="notify-title">{{ n.title }}</span>
              <span v-if="n.readFlag !== 1" class="notify-dot" aria-label="未读"></span>
            </div>
            <p class="notify-text">{{ n.content }}</p>
            <div class="notify-foot">
              <span class="notify-time">{{ fmtDateTime(n.createdAt) }}</span>
              <button
                v-if="(n.type === 2 || n.type === 3) && n.bizId"
                class="btn btn-sm btn-text"
                type="button"
                @click="openNotification(n)"
              >
                查看审查任务
              </button>
              <button
                v-if="n.readFlag !== 1"
                class="btn btn-sm btn-text"
                type="button"
                :disabled="markingId === n.id"
                @click="markOne(n)"
              >
                {{ markingId === n.id ? '处理中…' : '标为已读' }}
              </button>
            </div>
          </div>
        </li>
      </ul>
      <UiPagination :page="page" :size="PAGE_SIZE" :total="total" @change="changePage" />
    </template>
  </div>
</template>

<style scoped>
.seg {
  display: inline-flex;
  margin-bottom: 18px;
  border: 1px solid var(--ink);
  border-radius: var(--radius);
  overflow: hidden;
}

.seg-btn {
  padding: 6px 18px;
  font-size: 13px;
  background: var(--sheet);
  border: 0;
  cursor: pointer;
}

.seg-btn + .seg-btn {
  border-left: 1px solid var(--ink);
}

.seg-btn.active {
  background: var(--ink);
  color: var(--sheet);
  font-weight: 600;
}

.notify-list {
  display: grid;
  gap: 10px;
}

.notify-item {
  display: flex;
  gap: 14px;
  padding: 14px 16px 12px 14px;
  background: var(--sheet);
  border: 1px solid var(--rule);
  border-radius: var(--radius);
}

.notify-item.unread {
  border-color: var(--ink-4);
  background: #ffffff;
}

.notify-bar {
  flex: none;
  width: 4px;
  border-radius: 1px;
  background: transparent;
}

.notify-item.unread .notify-bar {
  background: var(--seal);
}

.notify-body {
  flex: 1;
  min-width: 0;
}

.notify-top {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 10px;
}

.notify-type {
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.06em;
}

.notify-title {
  font-weight: 600;
  font-size: 14px;
}

.notify-item:not(.unread) .notify-title {
  font-weight: 500;
  color: var(--ink-2);
}

.notify-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--seal);
}

.notify-text {
  margin-top: 5px;
  font-size: 13.5px;
  color: var(--ink-2);
  line-height: 1.65;
}

.notify-foot {
  margin-top: 8px;
  display: flex;
  align-items: center;
  gap: 12px;
}

.notify-time {
  font-family: var(--font-num);
  font-size: 12.5px;
  color: var(--ink-4);
  font-variant-numeric: tabular-nums;
}
</style>
