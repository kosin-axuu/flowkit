<template>
  <el-empty :description="title + ' 建设中 —— 该页面属二期 M8/M9，菜单与路由已由后端驱动点亮，功能随里程碑交付'">
    <el-button type="primary" @click="$router.push('/dashboard')">回驾驶舱</el-button>
  </el-empty>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
const route = useRoute()
const title = computed(() => (route.meta.title as string) || '页面')
</script>