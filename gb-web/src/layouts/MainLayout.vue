<template>
  <el-container class="layout-root">
    <el-aside :width="collapsed ? '64px' : '236px'" class="layout-aside">
      <div class="brand" :class="{ collapsed }">
        <div class="brand-logo">
          <el-icon :size="20" color="#ffffff"><Monitor /></el-icon>
        </div>
        <div v-show="!collapsed" class="brand-text">
          <div class="brand-title">国标视频联网平台</div>
          <div class="brand-sub">GB/T 28181 · 2011/2016/2022</div>
        </div>
      </div>

      <el-scrollbar class="menu-scroll">
        <el-menu
          :default-active="route.path"
          :default-openeds="defaultOpenGroups"
          :collapse="collapsed"
          :collapse-transition="false"
          router
          background-color="transparent"
          text-color="#94a3b8"
          active-text-color="#38bdf8"
          class="side-menu"
        >
          <el-menu-item index="/dashboard">
            <el-icon><DataAnalysis /></el-icon>
            <template #title>运行总览</template>
          </el-menu-item>

          <el-sub-menu index="grp-video">
            <template #title>
              <el-icon><VideoCamera /></el-icon>
              <span>视频监控中心</span>
            </template>
            <el-menu-item index="/preview">
              <el-icon><Monitor /></el-icon><span>实时预览</span>
            </el-menu-item>
            <el-menu-item index="/tvwall">
              <el-icon><Grid /></el-icon><span>电视墙指挥</span>
            </el-menu-item>
            <el-menu-item index="/gis-map">
              <el-icon><MapLocation /></el-icon><span>电子地图指挥</span>
            </el-menu-item>
            <el-menu-item index="/playback">
              <el-icon><Film /></el-icon><span>融合录像回放</span>
            </el-menu-item>
            <el-menu-item index="/cloud-records">
              <el-icon><Files /></el-icon><span>云端录像计划</span>
            </el-menu-item>
          </el-sub-menu>

          <el-sub-menu index="grp-access">
            <template #title>
              <el-icon><Cpu /></el-icon>
              <span>资源接入与编排</span>
            </template>
            <el-menu-item index="/devices">
              <el-icon><Camera /></el-icon><span>国标设备接入</span>
            </el-menu-item>
            <el-menu-item index="/sdk-devices">
              <el-icon><SetUp /></el-icon><span>SDK/多厂商接入</span>
            </el-menu-item>
            <el-menu-item index="/sub-platforms">
              <el-icon><Download /></el-icon><span>下级平台接入</span>
            </el-menu-item>
            <el-menu-item index="/catalog">
              <el-icon><FolderOpened /></el-icon><span>虚拟目录编排</span>
            </el-menu-item>
          </el-sub-menu>

          <el-sub-menu index="grp-cascade">
            <template #title>
              <el-icon><Share /></el-icon>
              <span>级联与流媒体</span>
            </template>
            <el-menu-item index="/cascade">
              <el-icon><Upload /></el-icon><span>级联推送上级</span>
            </el-menu-item>
            <el-menu-item index="/streams">
              <el-icon><Connection /></el-icon><span>活跃流与节点</span>
            </el-menu-item>
          </el-sub-menu>

          <el-sub-menu index="grp-ops">
            <template #title>
              <el-icon><Odometer /></el-icon>
              <span>智能运维与告警</span>
            </template>
            <el-menu-item index="/vqd">
              <el-icon><DataLine /></el-icon><span>质量诊断报表</span>
            </el-menu-item>
            <el-menu-item index="/alarms">
              <el-icon><Bell /></el-icon><span>告警中心</span>
            </el-menu-item>
          </el-sub-menu>

          <el-sub-menu index="grp-sys">
            <template #title>
              <el-icon><Lock /></el-icon>
              <span>系统与安全合规</span>
            </template>
            <el-menu-item index="/system-config">
              <el-icon><Setting /></el-icon><span>系统配置中心</span>
            </el-menu-item>
            <el-menu-item index="/rbac">
              <el-icon><UserFilled /></el-icon><span>租户与三员权限</span>
            </el-menu-item>
            <el-menu-item index="/license">
              <el-icon><Key /></el-icon><span>授权与开放平台</span>
            </el-menu-item>
            <el-menu-item index="/audit">
              <el-icon><DocumentChecked /></el-icon><span>安全审计日志</span>
            </el-menu-item>
          </el-sub-menu>
        </el-menu>
      </el-scrollbar>
    </el-aside>

    <el-container class="right-shell">
      <el-header class="layout-header">
        <div class="header-left">
          <el-button class="collapse-btn" text @click="collapsed = !collapsed">
            <el-icon :size="18">
              <Expand v-if="collapsed" />
              <Fold v-else />
            </el-icon>
          </el-button>
          <el-breadcrumb separator="/">
            <el-breadcrumb-item>{{ route.meta.group || '控制台' }}</el-breadcrumb-item>
            <el-breadcrumb-item>
              <span class="crumb-current">{{ route.meta.title || '首页' }}</span>
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <!-- 超管多租户视角切换器（后端强制仅 ADMIN 可用 X-Tenant-Id 切换，非超管只显示锁定租户） -->
          <div v-if="isSuperAdmin" class="tenant-switcher">
            <span class="tenant-label">租户视角</span>
            <el-select
              v-model="activeTenantId"
              size="small"
              style="width: 175px"
              @change="onTenantSwitch"
            >
              <el-option label="全部租户（全局视角）" value="ALL" />
              <el-option
                v-for="t in tenants"
                :key="t.id"
                :label="`${t.tenantName} (${t.tenantCode})`"
                :value="String(t.id)"
              />
            </el-select>
          </div>
          <div v-else class="tenant-locked-pill">
            租户隔离: #{{ authStore.user?.tenantId || '1' }}
          </div>

          <div class="ws-pill" :class="{ online: wsConnected }">
            <span class="ws-dot" />
            <span>{{ wsConnected ? '实时告警已连接' : '告警离线' }}</span>
          </div>

          <el-dropdown trigger="click" @command="onUserCommand">
            <div class="user-chip">
              <div class="avatar">{{ (authStore.user?.nickname || authStore.user?.username || 'A').slice(0, 1).toUpperCase() }}</div>
              <div class="user-meta">
                <div class="user-name">{{ authStore.user?.nickname || authStore.user?.username || '管理员' }}</div>
                <div class="user-role">{{ authStore.user?.roleCode || 'ADMIN' }}</div>
              </div>
              <el-icon :size="12" color="#64748b"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="config">系统配置中心</el-dropdown-item>
                <el-dropdown-item command="rbac">租户与权限管理</el-dropdown-item>
                <el-dropdown-item command="license">商业授权与指纹</el-dropdown-item>
                <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="layout-main">
        <router-view :key="tenantViewKey" />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElNotification } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { rbacApi, type SysTenant } from '@/api/gb'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const collapsed = ref(false)
const wsConnected = ref(false)
const defaultOpenGroups = ['grp-video', 'grp-access']
const tenants = ref<SysTenant[]>([])
const activeTenantId = ref<string>(localStorage.getItem('gb_active_tenant_id') || 'ALL')
const tenantViewKey = ref(0)
let ws: WebSocket | null = null

const isSuperAdmin = computed(() => (authStore.user?.roleCode || 'ADMIN').toUpperCase() === 'ADMIN')

async function loadTenantsIfSuperAdmin() {
  if (!isSuperAdmin.value) return
  try {
    tenants.value = await rbacApi.listTenants()
  } catch {
    // 忽略非超管或无权限拉取租户列表
  }
}

function onTenantSwitch(val: string) {
  if (!val || val === 'ALL') {
    localStorage.removeItem('gb_active_tenant_id')
    ElMessage.success('已切换为【全部租户全局视角】')
  } else {
    localStorage.setItem('gb_active_tenant_id', val)
    const found = tenants.value.find((t) => String(t.id) === val)
    ElMessage.success(`已切换租户 SQL 隔离视角：${found?.tenantName || val}`)
  }
  tenantViewKey.value++
}

function connectAlarmWs() {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  ws = new WebSocket(`${protocol}//${window.location.host}/ws/alarm`)
  ws.onopen = () => {
    wsConnected.value = true
  }
  ws.onclose = () => {
    wsConnected.value = false
  }
  ws.onmessage = (evt) => {
    try {
      const payload = JSON.parse(evt.data)
      if (payload.type === 'ALARM' && payload.data) {
        const alarm = payload.data
        const canLinkVideo = Boolean(alarm.deviceId && alarm.channelId)
        const notify = ElNotification({
          title: `设备告警 [${alarm.deviceId}]`,
          message: canLinkVideo
            ? `${alarm.alarmDesc || '触发设备告警'}（通道: ${alarm.channelId}）· 点击立即联动预览`
            : `${alarm.alarmDesc || '触发设备告警'} (通道: ${alarm.channelId || '-'})`,
          type: 'warning',
          duration: 6000,
          onClick: () => {
            if (!canLinkVideo) return
            notify.close()
            router.push({
              path: '/preview',
              query: {
                deviceId: alarm.deviceId,
                channelId: alarm.channelId,
                title: alarm.channelId,
                alarm: '1',
                alarmDesc: alarm.alarmDesc || '触发设备告警',
                ts: String(Date.now())
              }
            })
          }
        })
      }
    } catch {
      // ignore invalid message
    }
  }
}

async function onUserCommand(cmd: string) {
  if (cmd === 'logout') {
    await authStore.logout()
    router.push('/login')
  } else if (cmd === 'config') {
    router.push('/system-config')
  } else if (cmd === 'rbac') {
    router.push('/rbac')
  } else if (cmd === 'license') {
    router.push('/license')
  }
}

onMounted(async () => {
  connectAlarmWs()
  await authStore.refreshMe()
  await loadTenantsIfSuperAdmin()
})
onBeforeUnmount(() => {
  if (ws) {
    ws.close()
    ws = null
  }
})
</script>

<style scoped>
.layout-root {
  width: 100%;
  height: 100%;
  background: var(--gb-bg-base);
}

.layout-aside {
  background: linear-gradient(180deg, #0d1629 0%, #09101f 100%);
  border-right: 1px solid #1a2942;
  display: flex;
  flex-direction: column;
  transition: width 0.22s ease;
  overflow: hidden;
}

.brand {
  height: 60px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  gap: 11px;
  border-bottom: 1px solid #1a2942;
  flex-shrink: 0;
}

.brand.collapsed {
  justify-content: center;
  padding: 0;
}

.brand-logo {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: linear-gradient(135deg, #0284c7 0%, #38bdf8 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 4px 14px rgba(56, 189, 248, 0.35);
  flex-shrink: 0;
}

.brand-title {
  font-size: 15px;
  font-weight: 700;
  color: #f1f5f9;
  letter-spacing: 0.3px;
}

.brand-sub {
  font-size: 11px;
  color: #64748b;
  margin-top: 1px;
}

.menu-scroll {
  flex: 1;
  padding: 8px 6px;
}

.side-menu {
  border-right: none;
}

:deep(.el-menu-item),
:deep(.el-sub-menu__title) {
  height: 42px;
  line-height: 42px;
  border-radius: 7px;
  margin-bottom: 3px;
  font-size: 13.5px;
}

:deep(.el-sub-menu .el-menu-item) {
  height: 38px;
  line-height: 38px;
  font-size: 13px;
  padding-left: 44px !important;
}

:deep(.el-menu-item:hover),
:deep(.el-sub-menu__title:hover) {
  background: rgba(56, 189, 248, 0.08) !important;
  color: #e2e8f0 !important;
}

:deep(.el-menu-item.is-active) {
  background: linear-gradient(90deg, rgba(14, 165, 233, 0.22) 0%, rgba(14, 165, 233, 0.04) 100%) !important;
  color: #38bdf8 !important;
  font-weight: 600;
  box-shadow: inset 3px 0 0 #38bdf8;
}

.right-shell {
  min-width: 0;
}

.layout-header {
  height: 60px;
  background: rgba(13, 22, 41, 0.85);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid #1a2942;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
}

.header-left,
.header-right {
  display: flex;
  align-items: center;
  gap: 14px;
}

.collapse-btn {
  padding: 6px;
  color: #94a3b8;
}

.collapse-btn:hover {
  color: #38bdf8;
}

.crumb-current {
  color: #f1f5f9;
  font-weight: 600;
}

.tenant-switcher {
  display: flex;
  align-items: center;
  gap: 8px;
}

.tenant-label {
  font-size: 12px;
  color: #94a3b8;
  white-space: nowrap;
}

.tenant-locked-pill {
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  color: #38bdf8;
  background: rgba(56, 189, 248, 0.1);
  border: 1px solid rgba(56, 189, 248, 0.3);
}

.ws-pill {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 4px 11px;
  border-radius: 999px;
  font-size: 12px;
  color: #94a3b8;
  background: rgba(30, 41, 59, 0.7);
  border: 1px solid #334155;
}

.ws-pill.online {
  color: #4ade80;
  background: rgba(34, 197, 94, 0.1);
  border-color: rgba(34, 197, 94, 0.35);
}

.ws-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: currentColor;
  box-shadow: 0 0 8px currentColor;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 4px 10px 4px 5px;
  border-radius: 999px;
  background: rgba(30, 41, 59, 0.65);
  border: 1px solid #243652;
  cursor: pointer;
  transition: border-color 0.2s;
}

.user-chip:hover {
  border-color: #38bdf8;
}

.avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: linear-gradient(135deg, #0ea5e9, #6366f1);
  color: #fff;
  font-size: 13px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.user-meta {
  line-height: 1.2;
}

.user-name {
  font-size: 13px;
  color: #e2e8f0;
  font-weight: 500;
}

.user-role {
  font-size: 10px;
  color: #64748b;
}

.layout-main {
  background: var(--gb-bg-base);
  padding: 18px 20px;
  overflow: auto;
}
</style>
