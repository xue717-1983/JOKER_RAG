import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { QA_PROXY_TIMEOUT_MS } from './src/constants/qa'

// https://vite.dev/config/
const apiProxyTarget = process.env.VITE_DEV_PROXY_TARGET ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [vue()],
  server: {
    proxy: {
      '/api/qa/ask': {
        target: apiProxyTarget,
        changeOrigin: true,
        timeout: QA_PROXY_TIMEOUT_MS,
        proxyTimeout: QA_PROXY_TIMEOUT_MS,
      },
      '/api': {
        target: apiProxyTarget,
        changeOrigin: true,
      },
    },
  },
})
