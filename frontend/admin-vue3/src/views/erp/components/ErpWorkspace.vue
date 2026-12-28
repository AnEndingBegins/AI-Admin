<script setup lang="ts">
import { checkPermi } from '@/utils/permission'
import { ElButton } from 'element-plus'
import { useRouter } from 'vue-router'

defineProps<{ section: 'forecast' | 'home' | 'stock'; title: string; description: string }>()
const router = useRouter()
const canForecast = computed(
  () =>
    router
      .resolve('/erp/stock/smart-replenishment')
      .matched.some((route) => route.path === '/erp/stock/smart-replenishment') &&
    checkPermi(['erp:stock:query']) &&
    checkPermi(['erp:sale-out:query'])
)
</script>

<template>
  <div class="erp-preview">
    <header :class="['preview-hero', { 'preview-hero--home': section === 'home' }]">
      <div class="preview-hero__text">
        <h1>{{ title }}</h1>
        <p>{{ description }}</p>
      </div>
      <div v-if="section === 'home'" class="preview-actions">
        <el-button
          v-if="checkPermi(['erp:stock:query'])"
          class="hero-secondary"
          @click="router.push('/erp/stock/stock')"
          ><Icon icon="ep:box" /> 查看库存</el-button
        >
        <el-button
          v-if="canForecast"
          class="hero-primary"
          @click="router.push('/erp/stock/smart-replenishment')"
          ><Icon icon="ep:trend-charts" /> 智能补货</el-button
        >
      </div>
      <slot v-else name="actions"></slot>
    </header>
    <slot></slot>
  </div>
</template>

<style src="./workspace.css"></style>
