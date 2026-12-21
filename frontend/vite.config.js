import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 8080 可能被其他课程项目占用；当前 TokenBench 本机联调使用 8081，
// 需要切回默认端口时可用 VITE_BACKEND_URL=http://localhost:8080 npm run dev。
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.VITE_BACKEND_URL || 'http://localhost:8081',
        changeOrigin: true
      }
    }
  }
})
