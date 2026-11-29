<template>
  <!--
    列表首屏骨架屏：只在「首次加载、还没有任何数据」时出现，
    避免真实数据回来之前页面是一片空白（比转圈更接近最终布局，也不引起跳动）。
  -->
  <div class="list-skeleton" :class="[variant, { compact }]" aria-hidden="true">
    <div v-for="i in rows" :key="i" class="sk-item">
      <div class="skeleton sk-thumb"></div>
      <div class="sk-body">
        <div class="skeleton sk-line"></div>
        <div class="skeleton sk-line short"></div>
        <div class="skeleton sk-line tiny"></div>
      </div>
    </div>
  </div>
</template>

<script setup>
defineProps({
  /** 骨架条目数量 */
  rows: { type: Number, default: 3 },
  /** card：带缩略图的大卡片；row：消息/通知这类窄行 */
  variant: { type: String, default: 'card' },
  /** 更紧凑的内边距 */
  compact: { type: Boolean, default: false }
})
</script>

<style scoped>
.list-skeleton {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.sk-item {
  display: flex;
  gap: 12px;
  padding: 14px;
  background: #fff;
  border-radius: 14px;
}
.compact .sk-item {
  padding: 11px 14px;
}
.sk-thumb {
  width: 64px;
  height: 84px;
  flex: none;
  border-radius: 10px;
}
.row .sk-thumb {
  width: 44px;
  height: 44px;
  border-radius: 50%;
}
.sk-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding-top: 4px;
}
.sk-line {
  height: 13px;
  width: 100%;
}
.sk-line.short {
  width: 62%;
}
.sk-line.tiny {
  width: 38%;
  height: 11px;
}
</style>
