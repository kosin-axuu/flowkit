<template>
  <el-result icon="warning" title="无法访问"
             sub-title="页面不存在、权限不足或登录已失效，请检查地址或联系管理员分配菜单权限。">
    <template #extra>
      <el-button @click="$router.push('/dashboard')">回驾驶舱</el-button>
      <el-button type="primary" @click="$router.push('/login')">回登录页</el-button>
    </template>
  </el-result>
</template>
