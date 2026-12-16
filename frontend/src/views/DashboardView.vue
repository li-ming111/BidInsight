<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '../api/http'
import type { DashboardResp } from '../api/types'
import { fmtDate, ruleName, sevCount } from '../utils/format'

const days = ref(7)
const data = ref<DashboardResp | null>(null)
const loading = ref(true)
const loadError = ref('')

interface TrendBar {
  day: string
  label: string
  count: number
}

const trendBars = computed<TrendBar[]>(() => {
  const map = new Map<string, number>()
  for (const p of data.value?.trend || []) map.set(p.day.slice(0, 10), p.count)
  const bars: TrendBar[] = []
  const today = new Date()
  for (let i = days.value - 1; i >= 0; i--) {
    const d = new Date(today.getFullYear(), today.getMonth(), today.getDate() - i)
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    bars.push({
      day: key,
      label: `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`,
      count: map.get(key) || 0,
    })
  }
  return bars
})

const trendMax = computed(() => Math.max(1, ...trendBars.value.map((b) => b.count)))
const trendTotal = computed(() => trendBars.value.reduce((sum, b) => sum + b.count, 0))

const severityRows = computed(() => {
  const dist = data.value?.severityDistribution
  const fatal = sevCount(dist, 1)
  const major = sevCount(dist, 2)
  const minor = sevCount(dist, 3)
  const max = Math.max(1, fatal, major, minor)
  return [
    { sev: 1, label: '致命', count: fatal, tone: 'seal', pct: Math.round((fatal / max) * 100) },
    { sev: 2, label: '严重', count: major, tone: 'ochre', pct: Math.round((major / max) * 100) },
    { sev: 3, label: '一般', count: minor, tone: 'muted', pct: Math.round((minor / max) * 100) },
  ]
})

const topRules = computed(() => {
  const list = data.value?.topRules || []
  const max = Math.max(1, ...list.map((r) => r.count))
  return list.map((r) => ({
    code: r.ruleCode,
    name: ruleName(r.ruleCode),
    count: r.count,
    pct: Math.round((r.count / max) * 100),
  }))
})

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    data.value = await api.get<DashboardResp>(`/api/dashboard?days=${days.value}`)
  } catch (e: any) {
    loadError.value = e?.message || '看板数据加载失败'
  } finally {
    loading.value = false
  }
}

function pickDays(d: number) {
  if (days.value === d) return
  days.value = d
  load()
}

onMounted(load)
</script>

<template>
  <div class="view">
    <header class="page-head">
      <div>
        <h1 class="page-title">工作台</h1>
        <p class="page-sub">平台整体运行概况：项目与文档规模、审查产出问题、问题趋势及命中最多的规则。</p>
      </div>
      <div class="head-actions">
        <div class="seg" role="group" aria-label="趋势区间">
          <button
            v-for="d in [7, 14, 30]"
            :key="d"
            class="seg-btn"
            :class="{ active: days === d }"
            type="button"
            @click="pickDays(d)"
          >
            近 {{ d }} 天
          </button>
        </div>
        <button class="btn btn-ghost" type="button" @click="load">刷新</button>
      </div>
    </header>

    <div v-if="loading" class="loading-line">正在汇总看板数据…</div>
    <div v-else-if="loadError" class="notice notice-error">
      {{ loadError }}
      <button class="btn btn-sm btn-ghost" type="button" @click="load">重试</button>
    </div>

    <template v-else-if="data">
      <section class="figures" aria-label="平台总量">
        <div class="figure">
          <div class="figure-value">{{ data.projectCount }}</div>
          <div class="figure-label">项目总数</div>
        </div>
        <div class="figure">
          <div class="figure-value">{{ data.documentCount }}</div>
          <div class="figure-label">投标文件</div>
        </div>
        <div class="figure">
          <div class="figure-value">{{ data.taskCount }}</div>
          <div class="figure-label">审查任务</div>
        </div>
        <div class="figure">
          <div class="figure-value tone-seal">{{ data.issueCount }}</div>
          <div class="figure-label">累计问题</div>
        </div>
        <div class="figure">
          <div class="figure-value">{{ data.userCount }}</div>
          <div class="figure-label">平台用户</div>
        </div>
      </section>

      <div class="dash-grid">
        <section class="sheet-panel trend-panel">
          <div class="sec-head">
            <h2 class="sec-title">问题产生趋势</h2>
            <span class="sec-note">近 {{ days }} 天共 {{ trendTotal }} 个问题</span>
          </div>
          <div class="trend-chart" role="img" :aria-label="`近 ${days} 天每日问题数柱状图`">
            <div v-for="b in trendBars" :key="b.day" class="trend-col" :title="`${b.day}：${b.count} 个问题`">
              <span class="trend-val" :class="{ zero: b.count === 0 }">{{ b.count }}</span>
              <div class="trend-slot">
                <i :style="{ height: `${b.count === 0 ? 0 : Math.max(4, (b.count / trendMax) * 100)}%` }"></i>
              </div>
              <span class="trend-day">{{ b.label }}</span>
            </div>
          </div>
          <p v-if="trendTotal === 0" class="hint trend-empty">区间内还没有产生审查问题，完成一次审查后此处会出现柱形。</p>
        </section>

        <section class="sheet-panel sev-panel">
          <div class="sec-head">
            <h2 class="sec-title">严重度分布</h2>
          </div>
          <ul class="sev-rows">
            <li v-for="r in severityRows" :key="r.sev">
              <span class="sev-label" :class="`tone-${r.tone}`">{{ r.label }}</span>
              <div class="sev-track"><i :class="`bg-${r.tone}`" :style="{ width: `${r.pct}%` }"></i></div>
              <span class="sev-count">{{ r.count }}</span>
            </li>
          </ul>
          <p class="hint">致命问题会直接导致废标，建议优先复核确认。</p>
        </section>
      </div>

      <section class="sheet-panel">
        <div class="sec-head">
          <h2 class="sec-title">命中规则排行</h2>
          <span class="sec-note">全部历史审查累计</span>
        </div>
        <div v-if="!topRules.length" class="empty">
          <p class="empty-title">暂无规则命中记录</p>
          <p>完成一次审查后，这里会按命中次数列出前 10 条规则。</p>
        </div>
        <div v-else class="ledger-wrap">
          <table class="ledger">
            <thead>
              <tr>
                <th style="width: 56px">序</th>
                <th>审查规则</th>
                <th style="width: 42%">占比</th>
                <th style="width: 90px">命中次数</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(r, idx) in topRules" :key="r.code">
                <td class="num muted">{{ idx + 1 }}</td>
                <td class="rule-name">{{ r.name }}</td>
                <td>
                  <div class="rule-track"><i :style="{ width: `${r.pct}%` }"></i></div>
                </td>
                <td class="num rule-count">{{ r.count }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <p v-if="data" class="dash-stamp">数据截至 {{ fmtDate(new Date().toISOString().slice(0, 10)) }}</p>
    </template>
  </div>
</template>

<style scoped>
.seg {
  display: inline-flex;
  border: 1px solid var(--ink);
  border-radius: var(--radius);
  overflow: hidden;
}

.seg-btn {
  padding: 6px 12px;
  font-size: 13px;
  background: var(--sheet);
  border: 0;
  cursor: pointer;
  white-space: nowrap;
}

.seg-btn + .seg-btn {
  border-left: 1px solid var(--rule);
}

.seg-btn.active {
  background: var(--ink);
  color: var(--sheet);
  font-weight: 600;
}

.sec-note {
  font-size: 12.5px;
  color: var(--ink-3);
}

.dash-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(0, 1fr);
  gap: 22px;
  align-items: stretch;
}

.dash-grid .sheet-panel {
  margin-bottom: 22px;
}

.trend-chart {
  display: flex;
  align-items: stretch;
  gap: 6px;
  height: 236px;
  padding-top: 4px;
}

.trend-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.trend-val {
  font-family: var(--font-num);
  font-size: 14px;
  line-height: 1;
  color: var(--ink-2);
  font-variant-numeric: tabular-nums;
}

.trend-val.zero {
  color: var(--ink-4);
}

.trend-slot {
  flex: 1;
  width: 100%;
  max-width: 34px;
  display: flex;
  align-items: flex-end;
  border-bottom: 1.5px solid var(--ink);
  background: linear-gradient(to top, transparent 0, transparent 100%);
}

.trend-slot i {
  display: block;
  width: 100%;
  background: var(--proof);
  border-radius: 1px 1px 0 0;
  transition: height 0.35s ease;
}

.trend-col:hover .trend-slot i {
  background: var(--proof-deep);
}

.trend-day {
  font-family: var(--font-num);
  font-size: 11.5px;
  color: var(--ink-3);
  white-space: nowrap;
}

.trend-empty {
  margin-top: 10px;
}

.sev-rows {
  display: grid;
  gap: 16px;
  margin-top: 6px;
}

.sev-rows li {
  display: grid;
  grid-template-columns: 42px 1fr 44px;
  align-items: center;
  gap: 10px;
}

.sev-label {
  font-size: 13px;
  font-weight: 600;
}

.sev-track,
.rule-track {
  height: 8px;
  background: var(--paper-deep);
  border-radius: 1px;
  overflow: hidden;
}

.sev-track i,
.rule-track i {
  display: block;
  height: 100%;
  transition: width 0.35s ease;
}

.bg-seal {
  background: var(--seal);
}

.bg-ochre {
  background: var(--ochre);
}

.bg-muted {
  background: var(--ink-4);
}

.rule-track i {
  background: var(--proof);
}

.sev-count,
.rule-count {
  text-align: right;
  font-family: var(--font-num);
  font-variant-numeric: tabular-nums;
}

.sev-count {
  font-size: 20px;
}

.rule-count {
  font-size: 16px;
  font-weight: 600;
}

.rule-name {
  font-weight: 600;
}

.dash-stamp {
  margin: -6px 0 0;
  text-align: right;
  font-size: 12px;
  color: var(--ink-4);
}

@media (max-width: 960px) {
  .dash-grid {
    grid-template-columns: 1fr;
    gap: 0;
  }
  .trend-chart {
    height: 200px;
  }
  .trend-col:nth-child(even) .trend-day {
    visibility: hidden;
  }
}

@media (prefers-reduced-motion: reduce) {
  .trend-slot i,
  .sev-track i,
  .rule-track i {
    transition: none;
  }
}
</style>
