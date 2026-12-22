import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

// 开发期代理：/api -> axuu-flowkit-admin(:10083)；生产 build 产物拷入 admin static 后同源，无需代理
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) }
  },
  server: {
    port: 5173,
    proxy: {
      '/api': { target: 'http://localhost:10083', changeOrigin: true }
    }
  },
  build: { chunkSizeWarningLimit: 1600 }
})