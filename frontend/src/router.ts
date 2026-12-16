import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { auth, isAdmin } from './auth'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('./views/LoginView.vue'),
    meta: { public: true, title: '登录' },
  },
  {
    path: '/',
    component: () => import('./components/AppShell.vue'),
    children: [
      { path: '', redirect: () => (isAdmin() ? '/dashboard' : '/projects') },
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('./views/DashboardView.vue'),
        meta: { admin: true, title: '工作台' },
      },
      {
        path: 'projects',
        name: 'projects',
        component: () => import('./views/ProjectsView.vue'),
        meta: { title: '项目卷宗' },
      },
      {
        path: 'projects/:id',
        name: 'project-detail',
        component: () => import('./views/ProjectDetailView.vue'),
        meta: { title: '项目详情' },
      },
      {
        path: 'review-tasks/:id',
        name: 'review-task',
        component: () => import('./views/ReviewTaskView.vue'),
        meta: { title: '审查任务' },
      },
      {
        path: 'chat',
        name: 'chat',
        component: () => import('./views/ChatView.vue'),
        meta: { title: '智能问答' },
      },
      {
        path: 'notifications',
        name: 'notifications',
        component: () => import('./views/NotificationsView.vue'),
        meta: { title: '消息通知' },
      },
      {
        path: 'admin/rules',
        name: 'admin-rules',
        component: () => import('./views/admin/RulesView.vue'),
        meta: { admin: true, title: '审查规则' },
      },
      {
        path: 'admin/knowledge',
        name: 'admin-knowledge',
        component: () => import('./views/admin/KnowledgeView.vue'),
        meta: { admin: true, title: '知识库' },
      },
      {
        path: 'admin/users',
        name: 'admin-users',
        component: () => import('./views/admin/UsersView.vue'),
        meta: { admin: true, title: '用户' },
      },
      {
        path: 'admin/audit-logs',
        name: 'admin-audit-logs',
        component: () => import('./views/admin/AuditLogsView.vue'),
        meta: { admin: true, title: '操作日志' },
      },
      {
        path: 'admin/security',
        name: 'admin-security',
        component: () => import('./views/admin/SecurityView.vue'),
        meta: { admin: true, title: '登录与在线' },
      },
    ],
  },
  { path: '/:pathMatch(.*)*', redirect: '/' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach((to) => {
  if (to.meta.public) {
    if (auth.token && to.path === '/login') {
      return isAdmin() ? '/dashboard' : '/projects'
    }
    return true
  }
  if (!auth.token) {
    return { path: '/login', query: to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : undefined }
  }
  if (to.meta.admin && !isAdmin()) {
    return '/projects'
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 标勘智审` : '标勘智审'
})

export default router
