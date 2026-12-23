import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '@/layouts/MainLayout.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      name: 'Login',
      component: () => import('@/views/LoginView.vue'),
      meta: { public: true }
    },
    {
      path: '/embed/player',
      name: 'EmbedPlayer',
      component: () => import('@/views/EmbedPlayerView.vue'),
      meta: { public: true }
    },
    {
      path: '/tvwall-screen/:wallCode',
      name: 'TvWallScreen',
      component: () => import('@/views/TvWallScreenView.vue'),
      meta: { public: true }
    },
    {
      path: '/',
      component: MainLayout,
      redirect: '/dashboard',
      children: [
        { path: 'dashboard', name: 'Dashboard', component: () => import('@/views/DashboardView.vue'), meta: { title: '运行总览', group: '工作台' } },
        { path: 'preview', name: 'LivePreview', component: () => import('@/views/LivePreviewView.vue'), meta: { title: '实时预览', group: '视频监控中心' } },
        { path: 'tvwall', name: 'TvWallManage', component: () => import('@/views/TvWallManageView.vue'), meta: { title: '电视墙指挥', group: '视频监控中心' } },
        { path: 'gis-map', name: 'GisMapCommand', component: () => import('@/views/GisMapCommandView.vue'), meta: { title: '电子地图指挥', group: '视频监控中心' } },
        { path: 'playback', name: 'Playback', component: () => import('@/views/PlaybackView.vue'), meta: { title: '融合录像回放', group: '视频监控中心' } },
        { path: 'cloud-records', name: 'CloudRecords', component: () => import('@/views/CloudRecordView.vue'), meta: { title: '云端录像计划', group: '视频监控中心' } },
        { path: 'devices', name: 'Devices', component: () => import('@/views/DeviceManageView.vue'), meta: { title: '国标设备接入', group: '资源接入与编排' } },
        { path: 'sdk-devices', name: 'SdkDevices', component: () => import('@/views/SdkDeviceView.vue'), meta: { title: 'SDK/多厂商接入', group: '资源接入与编排' } },
        { path: 'sub-platforms', name: 'SubPlatforms', component: () => import('@/views/SubPlatformView.vue'), meta: { title: '下级平台接入', group: '资源接入与编排' } },
        { path: 'catalog', name: 'Catalog', component: () => import('@/views/CatalogOrchestrationView.vue'), meta: { title: '虚拟目录编排', group: '资源接入与编排' } },
        { path: 'cascade', name: 'Cascade', component: () => import('@/views/CascadeManageView.vue'), meta: { title: '级联推送上级', group: '级联与流媒体' } },
        { path: 'streams', name: 'Streams', component: () => import('@/views/StreamMediaView.vue'), meta: { title: '活跃流与节点', group: '级联与流媒体' } },
        { path: 'vqd', name: 'VqdReport', component: () => import('@/views/VqdReportView.vue'), meta: { title: '质量诊断报表', group: '智能运维与告警' } },
        { path: 'alarms', name: 'Alarms', component: () => import('@/views/AlarmCenterView.vue'), meta: { title: '告警中心', group: '智能运维与告警' } },
        { path: 'system-config', name: 'SystemConfig', component: () => import('@/views/SystemConfigView.vue'), meta: { title: '系统配置中心', group: '系统与安全合规' } },
        { path: 'rbac', name: 'RbacManage', component: () => import('@/views/RbacManageView.vue'), meta: { title: '租户与三员权限', group: '系统与安全合规' } },
        { path: 'license', name: 'LicenseOpenApi', component: () => import('@/views/LicenseAndOpenApiView.vue'), meta: { title: '授权与开放平台', group: '系统与安全合规' } },
        { path: 'audit', name: 'AuditLogs', component: () => import('@/views/AuditLogView.vue'), meta: { title: '安全审计日志', group: '系统与安全合规' } }
      ]
    }
  ]
})

router.beforeEach((to) => {
  const token = localStorage.getItem('gb_token')
  if (!to.meta.public && !token) {
    return '/login'
  }
  if (to.path === '/login' && token) {
    return '/dashboard'
  }
  return true
})

export default router
