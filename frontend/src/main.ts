import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { onUnauthorized } from './api/http'
import { clearSession } from './auth'
import { refreshUnread } from './notify'
import './styles/main.css'

onUnauthorized(() => {
  clearSession()
  refreshUnread()
  const current = router.currentRoute.value
  if (current.path !== '/login') {
    router.replace({ path: '/login', query: { redirect: current.fullPath } })
  }
})

createApp(App).use(router).mount('#app')
