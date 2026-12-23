<template>
  <div class="preview-layout" :class="{ 'ptz-collapsed': ptzCollapsed }">
    <!-- 左侧设备/编排目录树 -->
    <div class="side-panel">
      <div class="panel-header">
        <el-radio-group v-model="treeMode" size="small">
          <el-radio-button value="device">按设备</el-radio-button>
          <el-radio-button value="catalog">按编排目录</el-radio-button>
        </el-radio-group>
        <el-button link type="primary" size="small" :loading="treeLoading" @click="loadTree">刷新</el-button>
      </div>

      <div class="tree-filter-bar">
        <el-input
          v-model="searchKey"
          placeholder="搜索设备/目录/通道"
          size="small"
          clearable
        />
        <div class="tree-sub-tools">
          <el-checkbox v-model="onlyOnline" size="small">仅看在线</el-checkbox>
          <div class="tree-expand-btns">
            <el-button link size="small" @click="setAllExpanded(true)">展开</el-button>
            <el-button link size="small" @click="setAllExpanded(false)">折叠</el-button>
          </div>
        </div>
      </div>

      <!-- 按设备模式 -->
      <div v-if="treeMode === 'device'" class="tree-scroll">
        <div v-for="dev in filteredTree" :key="dev.deviceId" class="device-group">
          <div class="device-row" @click="toggleGroup(`dev:${dev.deviceId}`)">
            <el-icon class="expand-arrow" :class="{ open: isGroupExpanded(`dev:${dev.deviceId}`) }">
              <ArrowRight />
            </el-icon>
            <span class="status-dot" :class="dev.onlineStatus === 1 ? 'on' : 'off'" />
            <span class="dev-name" :title="`${dev.deviceName || dev.deviceId} (${dev.deviceId})`">
              {{ dev.deviceName || dev.deviceId }}
            </span>
            <span class="count-pill">
              {{ countOnline(dev.channels) }}/{{ dev.channels.length }}
            </span>
            <el-button
              v-if="dev.channels.length > 0"
              link
              size="small"
              type="primary"
              title="批量播放该设备在线通道"
              @click.stop="playBatch(dev.channels.map(c => ({ deviceId: dev.deviceId, channelId: c.channelId, title: c.channelName || c.channelId, onlineStatus: c.onlineStatus, ptzType: c.ptzType })))"
            >
              全播
            </el-button>
          </div>

          <div v-show="isGroupExpanded(`dev:${dev.deviceId}`)" class="channel-list">
            <div
              v-for="ch in dev.channels"
              :key="ch.channelId"
              class="channel-row"
              :class="{ 'is-playing': playingPaneMap.has(`${dev.deviceId}:${ch.channelId}`) }"
              draggable="true"
              @dragstart="onChannelDragStart($event, dev.deviceId, ch.channelId, ch.channelName || ch.channelId, ch.ptzType)"
              @dblclick="playChannel(dev.deviceId, ch.channelId, ch.channelName || ch.channelId, undefined, ch.ptzType)"
            >
              <span class="status-dot" :class="ch.onlineStatus === 1 ? 'on' : 'off'" />
              <span class="ch-type-tag" :title="ptzTypeLabel(ch.ptzType)">
                {{ isPtzCapable(ch.ptzType) ? '球' : '枪' }}
              </span>
              <span class="ch-name" :title="ch.channelId">{{ ch.channelName || ch.channelId }}</span>
              <span
                v-if="playingPaneMap.has(`${dev.deviceId}:${ch.channelId}`)"
                class="playing-badge"
              >
                #{{ playingPaneMap.get(`${dev.deviceId}:${ch.channelId}`) }}
              </span>
              <el-button
                link
                size="small"
                type="primary"
                @click.stop="playChannel(dev.deviceId, ch.channelId, ch.channelName || ch.channelId, undefined, ch.ptzType)"
              >
                播放
              </el-button>
            </div>
            <div v-if="dev.channels.length === 0" class="empty-ch">暂无通道，请在设备页同步目录</div>
          </div>
        </div>
        <el-empty v-if="filteredTree.length === 0" description="暂无匹配设备" :image-size="60" />
      </div>

      <!-- 按编排目录模式 -->
      <div v-else class="tree-scroll">
        <div
          v-for="grp in flatCatalogGroups"
          :key="grp.id"
          class="device-group"
          :style="{ paddingLeft: `${grp.depth * 10}px` }"
        >
          <div class="device-row" @click="toggleGroup(`cat:${grp.id}`)">
            <el-icon class="expand-arrow" :class="{ open: isGroupExpanded(`cat:${grp.id}`) }">
              <ArrowRight />
            </el-icon>
            <el-icon color="#38bdf8"><FolderOpened /></el-icon>
            <span class="dev-name" :title="grp.groupCode">{{ grp.groupName }}</span>
            <span class="count-pill">{{ countOnline(grp.channels) }}/{{ grp.channels.length }}</span>
            <el-button
              v-if="grp.channels.length > 0"
              link
              size="small"
              type="primary"
              title="批量播放该目录在线通道"
              @click.stop="playBatch(grp.channels.map(c => ({ deviceId: c.deviceId, channelId: c.channelId, title: c.displayName, onlineStatus: c.onlineStatus, ptzType: c.ptzType })))"
            >
              全播
            </el-button>
          </div>

          <div v-show="isGroupExpanded(`cat:${grp.id}`)" class="channel-list">
            <div
              v-for="ch in grp.channels"
              :key="ch.relId"
              class="channel-row"
              :class="{ 'is-playing': playingPaneMap.has(`${ch.deviceId}:${ch.channelId}`) }"
              draggable="true"
              @dragstart="onChannelDragStart($event, ch.deviceId, ch.channelId, ch.displayName, ch.ptzType)"
              @dblclick="playChannel(ch.deviceId, ch.channelId, ch.displayName, undefined, ch.ptzType)"
            >
              <span class="status-dot" :class="ch.onlineStatus === 1 ? 'on' : 'off'" />
              <span class="ch-type-tag" :title="ptzTypeLabel(ch.ptzType)">
                {{ isPtzCapable(ch.ptzType) ? '球' : '枪' }}
              </span>
              <span class="ch-name" :title="ch.channelId">{{ ch.displayName }}</span>
              <span
                v-if="playingPaneMap.has(`${ch.deviceId}:${ch.channelId}`)"
                class="playing-badge"
              >
                #{{ playingPaneMap.get(`${ch.deviceId}:${ch.channelId}`) }}
              </span>
              <el-button
                link
                size="small"
                type="primary"
                @click.stop="playChannel(ch.deviceId, ch.channelId, ch.displayName, undefined, ch.ptzType)"
              >
                播放
              </el-button>
            </div>
          </div>
        </div>
        <el-empty v-if="flatCatalogGroups.length === 0" description="暂无编排目录，请先前往「目录编排」配置" :image-size="60" />
      </div>
    </div>

    <!-- 中间多分屏预览区 -->
    <div class="center-panel">
      <div class="split-toolbar">
        <div class="toolbar-group">
          <el-radio-group v-model="splitCount" size="small" @change="onSplitChange">
            <el-radio-button :value="1">1</el-radio-button>
            <el-radio-button :value="2">2</el-radio-button>
            <el-radio-button :value="4">4</el-radio-button>
            <el-radio-button :value="6">6</el-radio-button>
            <el-radio-button :value="8">8</el-radio-button>
            <el-radio-button :value="9">9</el-radio-button>
            <el-radio-button :value="16">16</el-radio-button>
          </el-radio-group>

          <el-select v-model="defaultProtocol" size="small" style="width: 112px" title="默认播放协议">
            <el-option value="webrtc" label="WebRTC" />
            <el-option value="ws-flv" label="WS-FLV" />
            <el-option value="http-flv" label="HTTP-FLV" />
            <el-option value="jessibuca" label="H.265 软解" />
          </el-select>

          <el-select v-model="streamNumber" size="small" style="width: 104px" @change="onGlobalStreamChange">
            <el-option :value="0" label="主码流 (0)" />
            <el-option :value="1" label="子码流 (1)" />
          </el-select>

          <el-tag v-if="maximizedIndex !== null" size="small" type="warning" closable @close="maximizedIndex = null">
            放大 #{{ maximizedIndex + 1 }}
          </el-tag>
        </div>

        <div class="toolbar-group">
          <el-button size="small" :type="watermarkEnabled ? 'primary' : undefined" plain @click="watermarkEnabled = !watermarkEnabled">
            {{ watermarkEnabled ? '水印开' : '水印关' }}
          </el-button>
          <el-button size="small" plain @click="openPresetDialog">视图预案</el-button>
          <el-button size="small" :type="patrolActive ? 'success' : undefined" plain @click="openPatrolDialog">
            {{ patrolActive ? '轮巡中' : '定时轮巡' }}
          </el-button>
          <el-button size="small" plain @click="toggleWallFullscreen">整墙全屏</el-button>
          <el-button size="small" plain @click="ptzCollapsed = !ptzCollapsed">
            {{ ptzCollapsed ? '展开云台' : '收起云台' }}
          </el-button>
          <el-button size="small" type="danger" plain @click="stopAll">全关</el-button>
        </div>
      </div>

      <!-- 轮巡运行状态条 -->
      <div v-if="patrolActive && activePatrolPlan" class="patrol-banner">
        <div class="patrol-info">
          <span class="patrol-dot" :class="{ paused: patrolPaused }" />
          <span>
            正在轮巡「{{ activePatrolPlan.name }}」 · 第 {{ patrolPageIndex + 1 }}/{{ patrolTotalPages }} 组
            （{{ patrolPaused ? '已暂停' : `${patrolCountdown}s 后切下一组` }}）
          </span>
        </div>
        <div class="patrol-btns">
          <el-button size="small" plain @click="stepPatrol(-1)">上一组</el-button>
          <el-button size="small" plain @click="togglePatrolPause">{{ patrolPaused ? '继续' : '暂停' }}</el-button>
          <el-button size="small" plain @click="stepPatrol(1)">下一组</el-button>
          <el-button size="small" type="danger" plain @click="stopPatrol">停止轮巡</el-button>
        </div>
      </div>

      <div ref="gridRef" class="video-grid" :style="gridStyle">
        <div
          v-for="(pane, idx) in visiblePanes"
          :key="pane.uid"
          class="grid-cell"
          :style="cellStyle(idx)"
          v-show="maximizedIndex === null || maximizedIndex === idx"
        >
          <GbVideoPlayer
            :play-info="pane.playInfo"
            :title="pane.title"
            :loading="pane.loading"
            :active="selectedIndex === idx"
            :pane-index="idx"
            :default-mode="defaultProtocol"
            :stream-number="pane.streamNumber"
            :cloud-recording="pane.cloudRecording"
            :can-cloud-record="canManageDevice"
            :show-extra-actions="Boolean(pane.deviceId && pane.channelId)"
            :draggable-pane="true"
            :force-muted="audioOwnerUid !== null && audioOwnerUid !== pane.uid"
            :watermark-text="watermarkText"
            @select="selectedIndex = idx"
            @dblclick-pane="toggleMaximize(idx)"
            @close="stopPane(idx)"
            @retry="retryPane(idx)"
            @switch-stream="(sn) => switchPaneStream(idx, sn)"
            @toggle-cloud-record="toggleCloudRecord(idx)"
            @open-playback="goPlayback(pane)"
            @device-snapshot="triggerDeviceSnapshot(pane)"
            @audio-activate="audioOwnerUid = pane.uid"
            @drop-channel="(payload) => playChannel(payload.deviceId, payload.channelId, payload.title, idx)"
            @swap-pane="(fromIdx) => swapPanes(fromIdx, idx)"
          />
        </div>
      </div>
    </div>

    <!-- 右侧专业 8方向 PTZ + 预置位命名 + 语音对讲面板 -->
    <div v-show="!ptzCollapsed" class="ptz-shell">
      <PtzControlPanel
        :device-id="activePane?.deviceId || ''"
        :channel-id="activePane?.channelId || ''"
        :channel-title="activePane?.title || ''"
        :ptz-type="activePane?.ptzType"
        :can-ptz="canPtz"
      />
    </div>

    <!-- 视图预案收藏管理弹窗 -->
    <el-dialog v-model="presetDialogVisible" title="视图预案收藏（一键保存/恢复多画面布局）" width="560px">
      <div class="preset-save-bar">
        <el-input v-model="newPresetName" placeholder="输入预案名称，如：出入口重点4分屏" size="small" clearable />
        <el-button type="primary" size="small" @click="saveCurrentAsPreset">保存当前画面</el-button>
      </div>
      <el-table :data="viewPresets" size="small" border style="margin-top: 12px" max-height="300">
        <el-table-column prop="name" label="预案名称" min-width="150" />
        <el-table-column label="布局" width="76">
          <template #default="{ row }">{{ row.splitCount }} 分屏</template>
        </el-table-column>
        <el-table-column label="通道数" width="76">
          <template #default="{ row }">{{ row.panes.filter(Boolean).length }} 路</template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="保存时间" width="145" />
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="applyViewPreset(row)">加载</el-button>
            <el-button link type="danger" size="small" @click="deleteViewPreset(row.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 定时轮巡方案配置弹窗 -->
    <el-dialog v-model="patrolDialogVisible" title="视频预案定时轮巡配置" width="680px">
      <div class="patrol-form">
        <div class="patrol-form-row">
          <el-input v-model="patrolForm.name" placeholder="轮巡方案名称，如：全园区30秒轮巡" size="small" style="flex: 1" />
          <el-select v-model="patrolForm.splitCount" size="small" style="width: 105px">
            <el-option :value="1" label="1 分屏" />
            <el-option :value="4" label="4 分屏" />
            <el-option :value="6" label="6 分屏" />
            <el-option :value="9" label="9 分屏" />
          </el-select>
          <el-input-number v-model="patrolForm.intervalSec" :min="5" :max="600" size="small" style="width: 120px" />
          <span style="font-size: 12px; color: #94a3b8">秒/组</span>
        </div>

        <div class="patrol-pick-row">
          <el-select
            v-model="patrolSelectedKeys"
            multiple
            filterable
            collapse-tags
            collapse-tags-tooltip
            placeholder="勾选参与轮巡的通道（支持多选搜索）"
            size="small"
            style="flex: 1"
          >
            <el-option
              v-for="ch in allSelectableChannels"
              :key="ch.key"
              :label="`${ch.title} (${ch.onlineStatus === 1 ? '在线' : '离线'})`"
              :value="ch.key"
            />
          </el-select>
          <el-button size="small" plain @click="selectAllOnlineForPatrol">全选在线</el-button>
          <el-button size="small" type="primary" @click="savePatrolPlanItem">保存方案</el-button>
        </div>
      </div>

      <el-table :data="patrolPlans" size="small" border style="margin-top: 12px" max-height="260">
        <el-table-column prop="name" label="方案名称" min-width="150" />
        <el-table-column label="配置" width="145">
          <template #default="{ row }">
            {{ row.splitCount }}分屏 / {{ row.intervalSec }}s / {{ row.channels.length }}路
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="145" />
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="success" size="small" @click="startPatrol(row)">启动</el-button>
            <el-button link type="danger" size="small" @click="deletePatrolPlan(row.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import GbVideoPlayer, { type PlayerProtocol } from '@/components/GbVideoPlayer.vue'
import PtzControlPanel from '@/components/PtzControlPanel.vue'
import { useAuthStore } from '@/stores/auth'
import {
  catalogApi,
  cloudRecordApi,
  controlApi,
  deviceApi,
  streamApi,
  type CatalogTreeNode,
  type DeviceTreeNode,
  type PlayUrlResult
} from '@/api/gb'
import {
  createPatrolPlan,
  createViewPreset,
  fetchPatrolPlans,
  fetchViewPresets,
  removePatrolPlan,
  removeViewPreset,
  type PatrolPlan,
  type PreviewChannelRef,
  type ViewLayoutPreset
} from '@/utils/previewStorage'

type SplitCount = 1 | 2 | 4 | 6 | 8 | 9 | 16

interface PaneState {
  uid: number
  deviceId: string
  channelId: string
  title: string
  ptzType?: number
  streamNumber: number
  loading: boolean
  cloudRecording: boolean
  playInfo: PlayUrlResult | null
}

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const userKey = computed(() => authStore.user?.username || 'default')
const canLive = computed(() => authStore.hasPermission('video:live'))
const canPtz = computed(() => authStore.hasPermission('video:ptz'))
const canManageDevice = computed(() => authStore.hasPermission('device:manage'))

const treeMode = ref<'device' | 'catalog'>('device')
const treeLoading = ref(false)
const tree = ref<DeviceTreeNode[]>([])
const catalogTree = ref<CatalogTreeNode[]>([])
const searchKey = ref('')
const onlyOnline = ref(false)
const collapsedGroups = reactive<Record<string, boolean>>({})

const splitCount = ref<SplitCount>(4)
const defaultProtocol = ref<PlayerProtocol>('webrtc')
const streamNumber = ref<number>(0)
const selectedIndex = ref(0)
const maximizedIndex = ref<number | null>(null)
const ptzCollapsed = ref(false)
const audioOwnerUid = ref<number | null>(null)
const gridRef = ref<HTMLElement | null>(null)

// 动态防泄密水印
const watermarkEnabled = ref(true)
const watermarkClock = ref(formatShortTime(new Date()))
let watermarkTimer: number | null = null
const watermarkText = computed(() => {
  if (!watermarkEnabled.value) return ''
  const who = authStore.user?.nickname || authStore.user?.username || 'operator'
  return `${who} · ${watermarkClock.value}`
})

// 视图预案收藏
const presetDialogVisible = ref(false)
const newPresetName = ref('')
const viewPresets = ref<ViewLayoutPreset[]>([])

// 定时轮巡
const patrolDialogVisible = ref(false)
const patrolPlans = ref<PatrolPlan[]>([])
const patrolForm = reactive<{ name: string; splitCount: SplitCount; intervalSec: number }>({
  name: '',
  splitCount: 4,
  intervalSec: 30
})
const patrolSelectedKeys = ref<string[]>([])
const activePatrolPlan = ref<PatrolPlan | null>(null)
const patrolActive = ref(false)
const patrolPaused = ref(false)
const patrolPageIndex = ref(0)
const patrolCountdown = ref(0)
let patrolTimer: number | null = null

const panes = reactive<PaneState[]>(
  Array.from({ length: 16 }, (_, i) => ({
    uid: i + 1,
    deviceId: '',
    channelId: '',
    title: '',
    ptzType: undefined,
    streamNumber: 0,
    loading: false,
    cloudRecording: false,
    playInfo: null
  }))
)

const visiblePanes = computed(() => panes.slice(0, splitCount.value))
const activePane = computed(() => panes[selectedIndex.value])

const playingPaneMap = computed(() => {
  const map = new Map<string, number>()
  visiblePanes.value.forEach((p, idx) => {
    if (p.deviceId && p.channelId && (p.playInfo || p.loading)) {
      map.set(`${p.deviceId}:${p.channelId}`, idx + 1)
    }
  })
  return map
})

const allSelectableChannels = computed(() => {
  const list: Array<PreviewChannelRef & { key: string; onlineStatus: number }> = []
  for (const dev of tree.value) {
    for (const ch of dev.channels) {
      list.push({
        key: `${dev.deviceId}::${ch.channelId}`,
        deviceId: dev.deviceId,
        channelId: ch.channelId,
        title: ch.channelName || ch.channelId,
        ptzType: ch.ptzType,
        onlineStatus: ch.onlineStatus
      })
    }
  }
  return list
})

const patrolTotalPages = computed(() => {
  if (!activePatrolPlan.value || activePatrolPlan.value.channels.length === 0) return 1
  return Math.max(1, Math.ceil(activePatrolPlan.value.channels.length / activePatrolPlan.value.splitCount))
})

const gridStyle = computed(() => {
  if (maximizedIndex.value !== null) {
    return {
      gridTemplateColumns: '1fr',
      gridTemplateRows: '1fr'
    }
  }
  switch (splitCount.value) {
    case 1:
      return { gridTemplateColumns: '1fr', gridTemplateRows: '1fr' }
    case 2:
      return { gridTemplateColumns: 'repeat(2, 1fr)', gridTemplateRows: '1fr' }
    case 4:
      return { gridTemplateColumns: 'repeat(2, 1fr)', gridTemplateRows: 'repeat(2, 1fr)' }
    case 6:
      return { gridTemplateColumns: 'repeat(3, 1fr)', gridTemplateRows: 'repeat(3, 1fr)' }
    case 8:
      return { gridTemplateColumns: 'repeat(4, 1fr)', gridTemplateRows: 'repeat(4, 1fr)' }
    case 9:
      return { gridTemplateColumns: 'repeat(3, 1fr)', gridTemplateRows: 'repeat(3, 1fr)' }
    case 16:
      return { gridTemplateColumns: 'repeat(4, 1fr)', gridTemplateRows: 'repeat(4, 1fr)' }
  }
})

function formatShortTime(d: Date) {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

function cellStyle(idx: number) {
  if (maximizedIndex.value !== null) return {}
  if (splitCount.value === 6 && idx === 0) {
    return { gridColumn: 'span 2', gridRow: 'span 2' }
  }
  if (splitCount.value === 8 && idx === 0) {
    return { gridColumn: 'span 3', gridRow: 'span 3' }
  }
  return {}
}

function isGroupExpanded(key: string) {
  return !collapsedGroups[key]
}

function toggleGroup(key: string) {
  collapsedGroups[key] = !collapsedGroups[key]
}

function setAllExpanded(expand: boolean) {
  if (treeMode.value === 'device') {
    for (const d of tree.value) {
      collapsedGroups[`dev:${d.deviceId}`] = !expand
    }
  } else {
    for (const g of flatCatalogGroups.value) {
      collapsedGroups[`cat:${g.id}`] = !expand
    }
  }
}

function countOnline(list: Array<{ onlineStatus: number }>) {
  return list.filter((i) => i.onlineStatus === 1).length
}

function isPtzCapable(ptzType?: number) {
  return ptzType === 1 || ptzType === 2 || ptzType === 4
}

function ptzTypeLabel(ptzType?: number) {
  switch (ptzType) {
    case 1: return '球机 (支持 PTZ)'
    case 2: return '半球 (支持 PTZ)'
    case 3: return '固定枪机'
    case 4: return '遥控枪机 (支持 PTZ)'
    default: return '未上报类型'
  }
}

const filteredTree = computed(() => {
  const key = searchKey.value.trim().toLowerCase()
  return tree.value
    .map((dev) => {
      const channels = dev.channels.filter((c) => {
        if (onlyOnline.value && c.onlineStatus !== 1) return false
        if (!key) return true
        return (
          (c.channelName || '').toLowerCase().includes(key) ||
          c.channelId.toLowerCase().includes(key) ||
          (dev.deviceName || '').toLowerCase().includes(key) ||
          dev.deviceId.toLowerCase().includes(key)
        )
      })
      return { ...dev, channels }
    })
    .filter((d) => {
      if (onlyOnline.value && d.onlineStatus !== 1 && d.channels.length === 0) return false
      if (!key) return !onlyOnline.value || d.channels.length > 0 || d.onlineStatus === 1
      return d.channels.length > 0 || (d.deviceName || '').toLowerCase().includes(key) || d.deviceId.toLowerCase().includes(key)
    })
})

const flatCatalogGroups = computed(() => {
  const key = searchKey.value.trim().toLowerCase()
  const out: Array<CatalogTreeNode & { depth: number }> = []
  function walk(nodes: CatalogTreeNode[], depth: number) {
    for (const n of nodes) {
      const matchedChannels = n.channels.filter((c) => {
        if (onlyOnline.value && c.onlineStatus !== 1) return false
        if (!key) return true
        return (
          c.displayName.toLowerCase().includes(key) ||
          c.channelId.toLowerCase().includes(key) ||
          n.groupName.toLowerCase().includes(key)
        )
      })
      if (!key || matchedChannels.length > 0 || n.groupName.toLowerCase().includes(key)) {
        if (!onlyOnline.value || matchedChannels.length > 0 || (n.children && n.children.length > 0)) {
          out.push({ ...n, channels: matchedChannels, depth })
        }
      }
      walk(n.children || [], depth + 1)
    }
  }
  walk(catalogTree.value, 0)
  return out
})

async function loadTree() {
  treeLoading.value = true
  try {
    const [devTree, catTree] = await Promise.all([
      deviceApi.tree(),
      catalogApi.tree().catch(() => [])
    ])
    tree.value = devTree
    catalogTree.value = catTree
  } finally {
    treeLoading.value = false
  }
}

function onChannelDragStart(e: DragEvent, deviceId: string, channelId: string, title: string, ptzType?: number) {
  e.dataTransfer?.setData(
    'application/gb-channel',
    JSON.stringify({ deviceId, channelId, title, ptzType })
  )
}

async function playChannel(
  deviceId: string,
  channelId: string,
  title: string,
  targetIdx?: number,
  ptzType?: number,
  overrideStreamNum?: number
) {
  if (!canLive.value) {
    ElMessage.warning('当前账号缺少实时预览权限 (video:live)')
    return
  }
  const idx =
    targetIdx !== undefined && targetIdx >= 0 && targetIdx < splitCount.value
      ? targetIdx
      : selectedIndex.value < splitCount.value
        ? selectedIndex.value
        : 0
  const pane = panes[idx]
  if (pane.playInfo) {
    await streamApi.stop(pane.playInfo.streamId).catch(() => undefined)
  }
  const reqStreamNum =
    overrideStreamNum !== undefined
      ? overrideStreamNum
      : splitCount.value >= 9
        ? 1
        : streamNumber.value

  pane.deviceId = deviceId
  pane.channelId = channelId
  pane.title = title
  pane.ptzType = ptzType
  pane.streamNumber = reqStreamNum
  pane.cloudRecording = false
  pane.loading = true
  pane.playInfo = null
  selectedIndex.value = idx

  try {
    pane.playInfo = await streamApi.startPlay(deviceId, channelId, reqStreamNum)
    if (targetIdx === undefined) {
      selectedIndex.value = (idx + 1) % splitCount.value
    }
  } finally {
    pane.loading = false
  }
}

async function playBatch(
  items: Array<{ deviceId: string; channelId: string; title: string; onlineStatus: number; ptzType?: number }>
) {
  const candidates = items.filter((i) => i.onlineStatus === 1)
  const list = candidates.length > 0 ? candidates : items
  if (list.length === 0) {
    ElMessage.info('没有可播放的通道')
    return
  }
  const count = Math.min(list.length, splitCount.value)
  maximizedIndex.value = null
  await Promise.all(
    list.slice(0, count).map((ch, idx) => playChannel(ch.deviceId, ch.channelId, ch.title, idx, ch.ptzType))
  )
}

async function retryPane(idx: number) {
  const pane = panes[idx]
  if (!pane?.deviceId || !pane?.channelId) return
  await playChannel(pane.deviceId, pane.channelId, pane.title, idx, pane.ptzType, pane.streamNumber)
}

async function switchPaneStream(idx: number, newStreamNum: number) {
  const pane = panes[idx]
  if (!pane?.deviceId || !pane?.channelId) return
  await playChannel(pane.deviceId, pane.channelId, pane.title, idx, pane.ptzType, newStreamNum)
  ElMessage.success(`窗格 #${idx + 1} 已切换至${newStreamNum === 0 ? '主码流(高清)' : '子码流(标清)'}`)
}

async function onGlobalStreamChange(val: number) {
  const pane = activePane.value
  if (pane?.playInfo && pane.deviceId && pane.channelId && pane.streamNumber !== val) {
    await switchPaneStream(selectedIndex.value, val)
  }
}

async function toggleCloudRecord(idx: number) {
  const pane = panes[idx]
  if (!pane?.deviceId || !pane?.channelId) return
  if (pane.cloudRecording) {
    await cloudRecordApi.stop(pane.deviceId, pane.channelId)
    pane.cloudRecording = false
    ElMessage.success(`已停止 ${pane.title} 云端录像`)
  } else {
    await cloudRecordApi.start(pane.deviceId, pane.channelId, 300)
    pane.cloudRecording = true
    ElMessage.success(`已开启 ${pane.title} 云端 MP4 录像`)
  }
}

function goPlayback(pane: PaneState) {
  if (!pane.deviceId || !pane.channelId) return
  router.push({
    path: '/playback',
    query: { deviceId: pane.deviceId, channelId: pane.channelId }
  })
}

async function triggerDeviceSnapshot(pane: PaneState) {
  if (!pane.deviceId || !pane.channelId) return
  try {
    const { value } = await ElMessageBox.prompt(
      '请输入 GB/T 28181-2022 设备抓拍图片回调上传地址 (UploadURL)',
      '设备端抓拍指令',
      {
        confirmButtonText: '下发抓拍',
        cancelButtonText: '取消',
        inputValue: `${window.location.origin}/api/v1/alarms/snapshot-upload`
      }
    )
    if (!value) return
    const sessionId = await controlApi.snapshot(pane.deviceId, pane.channelId, value)
    ElMessage.success(`已下发设备抓拍指令，SessionID: ${sessionId}`)
  } catch {
    // cancelled
  }
}

function swapPanes(fromIdx: number, toIdx: number) {
  if (fromIdx < 0 || toIdx < 0 || fromIdx >= splitCount.value || toIdx >= splitCount.value) return
  if (fromIdx === toIdx) return
  const temp = panes[fromIdx]
  panes[fromIdx] = panes[toIdx]
  panes[toIdx] = temp
  selectedIndex.value = toIdx
}

async function stopPane(idx: number) {
  const pane = panes[idx]
  if (!pane) return
  if (pane.cloudRecording && pane.deviceId && pane.channelId) {
    await cloudRecordApi.stop(pane.deviceId, pane.channelId).catch(() => undefined)
  }
  if (pane.playInfo) {
    await streamApi.stop(pane.playInfo.streamId).catch(() => undefined)
  }
  pane.playInfo = null
  pane.deviceId = ''
  pane.channelId = ''
  pane.title = ''
  pane.ptzType = undefined
  pane.cloudRecording = false
  if (maximizedIndex.value === idx) {
    maximizedIndex.value = null
  }
}

async function stopAll() {
  stopPatrol()
  maximizedIndex.value = null
  await Promise.all(
    panes.map((p, idx) => (p.playInfo ? stopPane(idx) : Promise.resolve()))
  )
}

function onSplitChange() {
  maximizedIndex.value = null
  if (selectedIndex.value >= splitCount.value) {
    selectedIndex.value = 0
  }
  if (splitCount.value >= 9 && defaultProtocol.value === 'http-flv') {
    defaultProtocol.value = 'ws-flv'
  }
}

watch(splitCount, (nextCount, prevCount) => {
  if (nextCount < prevCount) {
    for (let i = nextCount; i < prevCount; i++) {
      if (panes[i]?.playInfo) {
        stopPane(i)
      }
    }
  }
})

function toggleMaximize(idx: number) {
  selectedIndex.value = idx
  maximizedIndex.value = maximizedIndex.value === idx ? null : idx
}

function toggleWallFullscreen() {
  if (!gridRef.value) return
  if (document.fullscreenElement) {
    document.exitFullscreen().catch(() => undefined)
  } else {
    gridRef.value.requestFullscreen().catch(() => undefined)
  }
}

// ---------- 视图预案收藏（服务端持久化 + 本地兜底） ----------
async function openPresetDialog() {
  presetDialogVisible.value = true
  viewPresets.value = await fetchViewPresets(userKey.value)
}

async function saveCurrentAsPreset() {
  const name = newPresetName.value.trim()
  if (!name) {
    ElMessage.warning('请填写视图预案名称')
    return
  }
  const snap = visiblePanes.value.map((p) =>
    p.deviceId && p.channelId
      ? {
          deviceId: p.deviceId,
          channelId: p.channelId,
          title: p.title,
          ptzType: p.ptzType,
          streamNumber: p.streamNumber
        }
      : null
  )
  if (snap.every((x) => !x)) {
    ElMessage.warning('当前画面为空，请先开启至少一路预览再保存')
    return
  }
  const saved = await createViewPreset(
    {
      id: `vp_${Date.now()}`,
      name,
      splitCount: splitCount.value,
      panes: snap,
      isShared: 1,
      updatedAt: formatShortTime(new Date())
    },
    userKey.value
  )
  viewPresets.value = [saved, ...viewPresets.value]
  newPresetName.value = ''
  ElMessage.success(`视图预案「${name}」已持久化保存`)
}

async function applyViewPreset(preset: ViewLayoutPreset) {
  stopPatrol()
  presetDialogVisible.value = false
  maximizedIndex.value = null
  splitCount.value = preset.splitCount
  await Promise.all(
    preset.panes.slice(0, preset.splitCount).map((refItem, idx) => {
      if (refItem) {
        return playChannel(
          refItem.deviceId,
          refItem.channelId,
          refItem.title,
          idx,
          refItem.ptzType,
          refItem.streamNumber
        )
      }
      return stopPane(idx)
    })
  )
  ElMessage.success(`已加载视图预案「${preset.name}」`)
}

async function deleteViewPreset(id: string) {
  await removeViewPreset(id, userKey.value)
  viewPresets.value = viewPresets.value.filter((i) => i.id !== id)
}

// ---------- 定时轮巡（服务端持久化 + 本地兜底） ----------
async function openPatrolDialog() {
  patrolDialogVisible.value = true
  patrolPlans.value = await fetchPatrolPlans(userKey.value)
}

function selectAllOnlineForPatrol() {
  patrolSelectedKeys.value = allSelectableChannels.value
    .filter((c) => c.onlineStatus === 1)
    .map((c) => c.key)
}

async function savePatrolPlanItem() {
  const name = patrolForm.name.trim()
  if (!name) {
    ElMessage.warning('请填写轮巡方案名称')
    return
  }
  if (patrolSelectedKeys.value.length === 0) {
    ElMessage.warning('请至少选择 1 路通道')
    return
  }
  const map = new Map(allSelectableChannels.value.map((c) => [c.key, c]))
  const channels: PreviewChannelRef[] = patrolSelectedKeys.value
    .map((k) => map.get(k))
    .filter((x): x is PreviewChannelRef & { key: string; onlineStatus: number } => Boolean(x))
    .map(({ deviceId, channelId, title, ptzType }) => ({ deviceId, channelId, title, ptzType }))

  const saved = await createPatrolPlan(
    {
      id: `pt_${Date.now()}`,
      name,
      intervalSec: patrolForm.intervalSec,
      splitCount: patrolForm.splitCount,
      channels,
      isShared: 1,
      updatedAt: formatShortTime(new Date())
    },
    userKey.value
  )
  patrolPlans.value = [saved, ...patrolPlans.value]
  patrolForm.name = ''
  ElMessage.success(`轮巡方案「${name}」已持久化保存`)
}

async function deletePatrolPlan(id: string) {
  if (activePatrolPlan.value?.id === id) {
    stopPatrol()
  }
  await removePatrolPlan(id, userKey.value)
  patrolPlans.value = patrolPlans.value.filter((p) => p.id !== id)
}

async function startPatrol(plan: PatrolPlan) {
  if (plan.channels.length === 0) {
    ElMessage.warning('该轮巡方案没有通道')
    return
  }
  stopPatrol()
  patrolDialogVisible.value = false
  activePatrolPlan.value = plan
  patrolActive.value = true
  patrolPaused.value = false
  patrolPageIndex.value = 0
  splitCount.value = plan.splitCount
  maximizedIndex.value = null

  await renderPatrolPage(0)
  patrolCountdown.value = plan.intervalSec

  patrolTimer = window.setInterval(async () => {
    if (!patrolActive.value || patrolPaused.value || !activePatrolPlan.value) return
    patrolCountdown.value -= 1
    if (patrolCountdown.value <= 0) {
      await stepPatrol(1)
    }
  }, 1000)
}

async function renderPatrolPage(pageIdx: number) {
  const plan = activePatrolPlan.value
  if (!plan) return
  const size = plan.splitCount
  const start = pageIdx * size
  const slice = plan.channels.slice(start, start + size)
  await Promise.all(
    Array.from({ length: size }, (_, idx) => {
      const ch = slice[idx]
      if (ch) {
        return playChannel(ch.deviceId, ch.channelId, ch.title, idx, ch.ptzType)
      }
      return stopPane(idx)
    })
  )
}

async function stepPatrol(delta: number) {
  const plan = activePatrolPlan.value
  if (!plan) return
  const total = patrolTotalPages.value
  const next = (patrolPageIndex.value + delta + total) % total
  patrolPageIndex.value = next
  patrolCountdown.value = plan.intervalSec
  await renderPatrolPage(next)
}

function togglePatrolPause() {
  patrolPaused.value = !patrolPaused.value
}

function stopPatrol() {
  if (patrolTimer !== null) {
    window.clearInterval(patrolTimer)
    patrolTimer = null
  }
  patrolActive.value = false
  patrolPaused.value = false
  activePatrolPlan.value = null
}

// ---------- 告警联动 / 路由参数自动拉流 ----------
async function tryAutoPlayFromRoute() {
  const qDev = String(route.query.deviceId || '')
  const qCh = String(route.query.channelId || '')
  if (!qDev || !qCh) return
  const isAlarm = route.query.alarm === '1'
  const qTitle = String(route.query.title || qCh)
  if (isAlarm) {
    const desc = String(route.query.alarmDesc || '触发告警联动上墙')
    ElMessage.warning(`告警联动：正在调取通道 ${qTitle}（${desc}）`)
  }
  await playChannel(qDev, qCh, isAlarm ? `[告警] ${qTitle}` : qTitle, 0)
}

watch(
  () => `${route.query.deviceId || ''}:${route.query.channelId || ''}:${route.query.ts || ''}`,
  (val, oldVal) => {
    if (val && val !== oldVal && route.query.deviceId && route.query.channelId) {
      tryAutoPlayFromRoute()
    }
  }
)

onMounted(async () => {
  watermarkTimer = window.setInterval(() => {
    watermarkClock.value = formatShortTime(new Date())
  }, 30_000)
  await loadTree()
  await tryAutoPlayFromRoute()
})

onBeforeUnmount(() => {
  if (watermarkTimer !== null) {
    window.clearInterval(watermarkTimer)
    watermarkTimer = null
  }
  stopPatrol()
  stopAll()
})
</script>

<style scoped>
.preview-layout {
  display: grid;
  grid-template-columns: 276px 1fr 236px;
  gap: 12px;
  height: calc(100vh - 96px);
}

.preview-layout.ptz-collapsed {
  grid-template-columns: 276px 1fr;
}

.side-panel {
  background: #111827;
  border: 1px solid #1f2e47;
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.ptz-shell {
  min-width: 0;
  min-height: 0;
  height: 100%;
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13.5px;
  font-weight: 600;
  margin-bottom: 10px;
}

.tree-filter-bar {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 10px;
}

.tree-sub-tools {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.tree-expand-btns {
  display: flex;
  gap: 4px;
}

.tree-scroll {
  flex: 1;
  overflow-y: auto;
}

.device-group {
  margin-bottom: 8px;
}

.device-row {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  font-weight: 600;
  padding: 5px 4px;
  border-radius: 5px;
  cursor: pointer;
}

.device-row:hover {
  background: rgba(30, 41, 59, 0.7);
}

.expand-arrow {
  font-size: 12px;
  color: #64748b;
  transition: transform 0.16s;
  flex-shrink: 0;
}

.expand-arrow.open {
  transform: rotate(90deg);
}

.dev-name,
.ch-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.count-pill {
  font-size: 11px;
  color: #64748b;
  font-weight: 400;
  flex-shrink: 0;
}

.channel-list {
  padding-left: 14px;
  margin-top: 2px;
}

.channel-row {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  padding: 4px 6px;
  border-radius: 4px;
  cursor: pointer;
  border: 1px solid transparent;
}

.channel-row:hover {
  background: #1e293b;
}

.channel-row.is-playing {
  background: rgba(14, 165, 233, 0.14);
  border-color: rgba(56, 189, 248, 0.35);
}

.ch-type-tag {
  font-size: 10px;
  padding: 0 4px;
  border-radius: 3px;
  background: rgba(148, 163, 184, 0.15);
  color: #94a3b8;
  flex-shrink: 0;
}

.playing-badge {
  font-size: 10.5px;
  padding: 0 5px;
  border-radius: 3px;
  background: rgba(56, 189, 248, 0.25);
  color: #38bdf8;
  flex-shrink: 0;
}

.empty-ch {
  font-size: 11px;
  color: #64748b;
  padding: 4px 0;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.status-dot.on { background: #22c55e; }
.status-dot.off { background: #64748b; }

.center-panel {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.split-toolbar {
  background: #111827;
  border: 1px solid #1f2e47;
  border-radius: 8px;
  padding: 8px 12px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.toolbar-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.patrol-banner {
  background: rgba(14, 165, 233, 0.12);
  border: 1px solid rgba(56, 189, 248, 0.4);
  border-radius: 6px;
  padding: 6px 12px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12.5px;
  color: #e2e8f0;
}

.patrol-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.patrol-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #22c55e;
  box-shadow: 0 0 8px #22c55e;
}

.patrol-dot.paused {
  background: #f59e0b;
  box-shadow: 0 0 8px #f59e0b;
}

.patrol-btns {
  display: flex;
  gap: 6px;
}

.video-grid {
  flex: 1;
  display: grid;
  gap: 6px;
  min-height: 0;
  background: #020617;
  padding: 2px;
  border-radius: 6px;
}

.grid-cell {
  min-width: 0;
  min-height: 0;
}

.preset-save-bar {
  display: flex;
  gap: 8px;
}

.patrol-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.patrol-form-row,
.patrol-pick-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
