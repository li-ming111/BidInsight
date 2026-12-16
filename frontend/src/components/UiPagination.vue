<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ page: number; size: number; total: number }>()
const emit = defineEmits<{ (e: 'change', page: number): void }>()

const pages = computed(() => Math.max(1, Math.ceil(props.total / props.size)))

function go(p: number) {
  if (p >= 1 && p <= pages.value && p !== props.page) emit('change', p)
}
</script>

<template>
  <div v-if="total > 0" class="pager">
    <span class="pager-info">共 {{ total }} 条，第 {{ page }} / {{ pages }} 页</span>
    <div class="pager-btns">
      <button class="btn btn-sm btn-ghost" type="button" :disabled="page <= 1" @click="go(page - 1)">上一页</button>
      <button class="btn btn-sm btn-ghost" type="button" :disabled="page >= pages" @click="go(page + 1)">下一页</button>
    </div>
  </div>
</template>
