<script setup lang="ts">
import { dismiss, toasts } from '../toast'
</script>

<template>
  <Teleport to="body">
    <div class="toast-host" role="status" aria-live="polite">
      <TransitionGroup name="toast">
        <div
          v-for="t in toasts"
          :key="t.id"
          class="toast"
          :class="`toast-${t.kind}`"
          role="button"
          tabindex="0"
          :title="'点击关闭'"
          @click="dismiss(t.id)"
          @keydown.enter="dismiss(t.id)"
        >
          {{ t.text }}
        </div>
      </TransitionGroup>
    </div>
  </Teleport>
</template>
