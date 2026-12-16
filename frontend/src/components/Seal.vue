<script setup lang="ts">
withDefaults(defineProps<{ text: string; tone?: string; solid?: boolean; large?: boolean }>(), {
  tone: 'seal',
  solid: false,
  large: false,
})
</script>

<template>
  <span class="seal" :class="[`tone-${tone}`, { 'is-solid': solid, 'is-large': large }]">{{ text }}</span>
</template>
