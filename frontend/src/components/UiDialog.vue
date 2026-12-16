<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'

const props = withDefaults(defineProps<{ open: boolean; title: string; width?: string }>(), {
  width: '480px',
})
const emit = defineEmits<{ (e: 'update:open', v: boolean): void }>()
const panel = ref<HTMLElement | null>(null)
let listening = false

function close() {
  emit('update:open', false)
}

function onKey(e: KeyboardEvent) {
  if (e.key === 'Escape' && props.open) close()
}

function bind(active: boolean) {
  if (active && !listening) {
    document.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    listening = true
  } else if (!active && listening) {
    document.removeEventListener('keydown', onKey)
    document.body.style.overflow = ''
    listening = false
  }
}

watch(
  () => props.open,
  async (v) => {
    bind(v)
    if (v) {
      await nextTick()
      const el = panel.value?.querySelector<HTMLElement>(
        '.modal-body input:not([type="hidden"]), .modal-body textarea, .modal-body select, .modal-body button'
      )
      el?.focus()
    }
  },
  { immediate: true }
)

onBeforeUnmount(() => bind(false))
</script>

<template>
  <Teleport to="body">
    <Transition name="dialog">
      <div v-if="open" class="modal-mask" @mousedown.self="close">
        <div ref="panel" class="modal" role="dialog" aria-modal="true" :aria-label="title" :style="{ width }">
          <header class="modal-head">
            <h2 class="modal-title">{{ title }}</h2>
            <button class="modal-x" type="button" aria-label="关闭" @click="close">×</button>
          </header>
          <div class="modal-body">
            <slot />
          </div>
          <footer v-if="$slots.footer" class="modal-foot">
            <slot name="footer" />
          </footer>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>
