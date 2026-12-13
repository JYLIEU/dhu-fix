import { mergeConfig } from 'vite'
import sharedConfig from './vite.config'

// Only the M1 local launcher uses this override.
export default mergeConfig(sharedConfig, {
  server: {
    proxy: {
      '/api': { target: 'http://localhost:8080' }
    }
  }
})
