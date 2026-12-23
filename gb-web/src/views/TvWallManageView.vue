<template>
  <div class="tvwall-page">
    <el-tabs v-model="activeTab" class="wall-tabs">
      <!-- Tab 1: 电视墙拼接调度与双屏协同 -->
      <el-tab-pane label="电视墙调度指挥" name="console">
        <div class="wall-console-layout">
          <!-- 左侧通道列表 -->
          <div class="wall-side">
            <div class="panel-head">
              <span>可上墙视频通道</span>
              <el-button link type="primary" size="small" @click="loadDevices">刷新</el-button>
            </div>
            <el-input v-model="chKeyword" size="small" placeholder="搜索设备/通道" clearable style="margin-bottom: 8px" />
            <div class="ch-scroll">
              <div v-for="dev in filteredDevices" :key="dev.deviceId" class="dev-block">
                <div class="dev-title">
                  <span class="dot" :class="dev.onlineStatus === 1 ? 'on' : 'off'" />
                  <span class="ellipsis">{{ dev.deviceName || dev.deviceId }}</span>
                </div>
                <div
                  v-for="ch in dev.channels"
                  :key="ch.channelId"
                  class="ch-item"
                  draggable="true"
                  @dragstart="onDragChannel($event, dev.deviceId, ch.channelId, ch.channelName || ch.channelId)"
                  @dblclick="assignToSelectedWindow(dev.deviceId, ch.channelId, ch.channelName || ch.channelId)"
                >
                  <span class="dot" :class="ch.onlineStatus === 1 ? 'on' : 'off'" />
                  <span class="ellipsis" :title="ch.channelId">{{ ch.channelName || ch.channelId }}</span>
                  <el-button
                    link
                    type="primary"
                    size="small"
                    @click.stop="assignToSelectedWindow(dev.deviceId, ch.channelId, ch.channelName || ch.channelId)"
                  >
                    上墙
                  </el-button>
                </div>
              </div>
              <el-empty v-if="filteredDevices.length === 0" description="暂无通道" :image-size="50" />
            </div>
          </div>

          <!-- 中间拼接屏可视化矩阵 -->
          <div class="wall-main">
            <div class="wall-toolbar">
              <div class="toolbar-left">
                <el-select
                  v-model="selectedWallId"
                  size="small"
                  placeholder="选择电视墙"
                  style="width: 190px"
                  @change="onSelectWall"
                >
                  <el-option
                    v-for="w in walls"
                    :key="w.id"
                    :label="`${w.wallName} (${w.rowsCount}×${w.colsCount})`"
                    :value="w.id!"
                  />
                </el-select>
                <el-button size="small" type="primary" plain @click="openWallDialog()">+ 新建电视墙</el-button>
                <el-button v-if="currentWall" size="small" plain @click="openWallDialog(currentWall)">编辑矩阵</el-button>
                <el-tag v-if="currentWall" size="small" :type="currentWall.wallType === 'HARDWARE_DECODER' ? 'warning' : 'success'" effect="plain">
                  {{ currentWall.wallType === 'HARDWARE_DECODER' ? '硬解码器墙' : 'Web 软电视墙' }}
                </el-tag>
                <el-tag v-if="currentWall" size="small" type="info" effect="plain">
                  大屏在线：{{ onlineScreens }} 台
                </el-tag>
              </div>

              <div v-if="currentWall" class="toolbar-right">
                <el-button size="small" type="success" @click="openScreenWindow">打开大屏展示端</el-button>
                <el-button size="small" plain @click="copyScreenUrl">复制投屏链接</el-button>
                <el-button size="small" type="danger" plain @click="clearWholeWall">整墙清屏</el-button>
              </div>
            </div>

            <div v-if="currentWall" class="matrix-stage" :style="matrixGridStyle">
              <div
                v-for="screen in layoutModel.screens"
                :key="screen.screenIndex"
                class="physical-screen"
                :class="{ selected: selectedTarget.screenIndex === screen.screenIndex }"
                @click="selectedTarget.screenIndex = screen.screenIndex"
              >
                <div class="screen-head">
                  <span class="screen-label">屏幕 #{{ screen.screenIndex + 1 }}</span>
                  <div class="screen-tools">
                    <el-select
                      v-if="currentWall.wallType === 'HARDWARE_DECODER'"
                      v-model="screen.decoderId"
                      size="small"
                      placeholder="绑定解码器"
                      clearable
                      style="width: 118px"
                      @change="syncWallLayout('WALL_SYNC')"
                    >
                      <el-option v-for="d in decoders" :key="d.id" :label="d.decoderName" :value="d.id!" />
                    </el-select>
                    <el-radio-group
                      v-model="screen.split"
                      size="small"
                      @change="onScreenSplitChange(screen)"
                    >
                      <el-radio-button :value="1">1</el-radio-button>
                      <el-radio-button :value="4">4</el-radio-button>
                      <el-radio-button :value="9">9</el-radio-button>
                    </el-radio-group>
                  </div>
                </div>

                <div class="screen-windows" :style="windowGridStyle(screen.split)">
                  <div
                    v-for="(win, wIdx) in screen.windows.slice(0, screen.split)"
                    :key="wIdx"
                    class="win-slot"
                    :class="{
                      active: selectedTarget.screenIndex === screen.screenIndex && selectedTarget.windowNo === wIdx,
                      filled: Boolean(win)
                    }"
                    @click.stop="selectTarget(screen.screenIndex, wIdx)"
                    @dragover.prevent
                    @drop.prevent="onDropToWindow($event, screen.screenIndex, wIdx)"
                  >
                    <template v-if="win">
                      <div class="win-title" :title="win.channelId">{{ win.title }}</div>
                      <div class="win-sub">{{ win.channelId }}</div>
                      <el-button
                        class="win-clear"
                        link
                        type="danger"
                        size="small"
                        @click.stop="clearWindow(screen.screenIndex, wIdx)"
                      >
                        下墙
                      </el-button>
                    </template>
                    <div v-else class="win-empty">
                      <span>窗 {{ wIdx + 1 }} · 拖入通道</span>
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <div v-else class="wall-empty">
              <el-empty description="尚未创建电视墙，请先点击「+ 新建电视墙」">
                <el-button type="primary" @click="openWallDialog()">立即创建</el-button>
              </el-empty>
            </div>
          </div>

          <!-- 右侧场景预案与轮巡控制 -->
          <div class="wall-scenes">
            <div class="panel-head">
              <span>电视墙场景预案</span>
            </div>
            <div class="scene-save-box">
              <el-input v-model="newSceneName" size="small" placeholder="输入场景名称，如：日常值班" clearable />
              <el-button size="small" type="primary" :disabled="!currentWall" @click="saveCurrentScene">
                保存当前上墙布局
              </el-button>
            </div>

            <div class="scene-list">
              <div v-for="sc in scenes" :key="sc.id" class="scene-card">
                <div class="scene-name">{{ sc.sceneName }}</div>
                <div class="scene-actions">
                  <el-button size="small" type="primary" link @click="applyScene(sc)">一键切换上墙</el-button>
                  <el-button size="small" type="danger" link @click="deleteScene(sc)">删除</el-button>
                </div>
              </div>
              <el-empty v-if="scenes.length === 0" description="暂无场景预案" :image-size="48" />
            </div>

            <el-divider />
            <div class="panel-head"><span>场景定时轮巡</span></div>
            <div class="scene-patrol-box">
              <div style="display: flex; align-items: center; gap: 6px; font-size: 12px; color: #94a3b8">
                <span>间隔(秒):</span>
                <el-input-number v-model="scenePatrolSec" :min="5" :max="600" size="small" style="width: 100px" />
              </div>
              <el-button
                size="small"
                :type="scenePatrolling ? 'danger' : 'success'"
                plain
                style="width: 100%"
                :disabled="scenes.length < 2"
                @click="toggleScenePatrol"
              >
                {{ scenePatrolling ? '停止场景轮巡' : '启动多场景自动轮巡' }}
              </el-button>
            </div>
          </div>
        </div>
      </el-tab-pane>

      <!-- Tab 2: 硬件解码器 SPI 驱动与设备管理 -->
      <el-tab-pane label="硬件解码器管理 (SPI)" name="decoders">
        <div class="gb-page-card" style="margin-bottom: 12px">
          <div class="gb-toolbar" style="margin-bottom: 8px">
            <span style="font-weight: 600">已加载硬件解码器 SPI 驱动（支持海康 / 大华 / 国标解码器扩展）</span>
            <el-tag size="small" type="success" effect="plain">{{ decoderDrivers.length }} 个驱动就绪</el-tag>
          </div>
          <div class="driver-grid">
            <div v-for="d in decoderDrivers" :key="d.vendorCode" class="driver-card">
              <div class="driver-head">
                <b>{{ d.vendorName }}</b>
                <el-tag size="small" effect="plain">{{ d.vendorCode }}</el-tag>
              </div>
              <div class="driver-desc">{{ d.description }}</div>
            </div>
          </div>
        </div>

        <div class="gb-page-card">
          <div class="gb-toolbar">
            <span style="font-weight: 600">接入的硬件解码器列表</span>
            <el-button type="primary" size="small" @click="openDecoderDialog()">+ 新增硬件解码器</el-button>
          </div>
          <el-table :data="decoders" border stripe size="small">
            <el-table-column prop="decoderName" label="解码器名称" min-width="140" />
            <el-table-column prop="vendorCode" label="厂商驱动" width="150" />
            <el-table-column label="管理地址" width="160">
              <template #default="{ row }">{{ row.hostIp }}:{{ row.managePort }}</template>
            </el-table-column>
            <el-table-column prop="outputChannels" label="HDMI输出口数" width="115" />
            <el-table-column prop="gbDeviceId" label="国标解码器ID" width="185" />
            <el-table-column label="在线状态" width="90">
              <template #default="{ row }">
                <el-tooltip :disabled="!row.lastError" :content="row.lastError || ''">
                  <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
                    {{ row.onlineStatus === 1 ? '在线' : '离线' }}
                  </el-tag>
                </el-tooltip>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="210" fixed="right">
              <template #default="{ row }">
                <el-button link type="success" size="small" @click="probeDecoder(row)">连通探测</el-button>
                <el-button link type="primary" size="small" @click="openDecoderDialog(row)">编辑</el-button>
                <el-button link type="danger" size="small" @click="deleteDecoder(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 新建/编辑电视墙弹窗 -->
    <el-dialog v-model="wallDialogVisible" :title="wallForm.id ? '编辑电视墙配置' : '新建电视墙'" width="480px">
      <el-form :model="wallForm" label-width="105px" size="small">
        <el-form-item label="电视墙名称"><el-input v-model="wallForm.wallName" placeholder="如：总控中心主电视墙" /></el-form-item>
        <el-form-item label="电视墙类型">
          <el-radio-group v-model="wallForm.wallType">
            <el-radio value="WEB_WALL">Web 软电视墙（双屏控屏）</el-radio>
            <el-radio value="HARDWARE_DECODER">硬解码器拼控墙</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="物理屏行数"><el-input-number v-model="wallForm.rowsCount" :min="1" :max="4" /></el-form-item>
        <el-form-item label="物理屏列数"><el-input-number v-model="wallForm.colsCount" :min="1" :max="4" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="wallForm.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="wallForm.id" type="danger" plain @click="deleteCurrentWall">删除电视墙</el-button>
        <el-button @click="wallDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveWall">保存</el-button>
      </template>
    </el-dialog>

    <!-- 新增/编辑硬件解码器弹窗 -->
    <el-dialog v-model="decoderDialogVisible" :title="decoderForm.id ? '编辑硬件解码器' : '新增硬件解码器'" width="500px">
      <el-form :model="decoderForm" label-width="115px" size="small">
        <el-form-item label="解码器名称"><el-input v-model="decoderForm.decoderName" placeholder="如：指挥大厅1号海康解码器" /></el-form-item>
        <el-form-item label="厂商驱动">
          <el-select v-model="decoderForm.vendorCode" style="width: 100%" @change="onDecoderVendorChange">
            <el-option v-for="d in decoderDrivers" :key="d.vendorCode" :label="d.vendorName" :value="d.vendorCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="IP 地址"><el-input v-model="decoderForm.hostIp" placeholder="192.168.1.200" /></el-form-item>
        <el-form-item label="管理端口"><el-input-number v-model="decoderForm.managePort" :min="1" :max="65535" /></el-form-item>
        <el-form-item label="输出口数量"><el-input-number v-model="decoderForm.outputChannels" :min="1" :max="32" /></el-form-item>
        <el-form-item label="国标编码(可选)"><el-input v-model="decoderForm.gbDeviceId" placeholder="20位国标解码器ID" /></el-form-item>
        <el-form-item label="账号"><el-input v-model="decoderForm.username" /></el-form-item>
        <el-form-item label="密码"><el-input v-model="decoderForm.password" type="password" show-password /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="decoderDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveDecoder">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  deviceApi,
  tvWallApi,
  type DecoderDriverDescriptor,
  type DeviceTreeNode,
  type GbDecoderDevice,
  type GbTvWall,
  type GbTvWallScene
} from '@/api/gb'

interface WallWindowSlot {
  deviceId: string
  channelId: string
  title: string
  streamNumber?: number
}

interface WallScreenCell {
  screenIndex: number
  split: 1 | 4 | 9
  decoderId?: string
  outputChannel?: number
  windows: Array<WallWindowSlot | null>
}

interface WallLayoutModel {
  screens: WallScreenCell[]
}

const activeTab = ref('console')
const devices = ref<DeviceTreeNode[]>([])
const chKeyword = ref('')
const walls = ref<GbTvWall[]>([])
const selectedWallId = ref('')
const scenes = ref<GbTvWallScene[]>([])
const newSceneName = ref('')
const onlineScreens = ref(0)

const decoderDrivers = ref<DecoderDriverDescriptor[]>([])
const decoders = ref<GbDecoderDevice[]>([])

const selectedTarget = reactive({ screenIndex: 0, windowNo: 0 })
const layoutModel = reactive<WallLayoutModel>({ screens: [] })

const wallDialogVisible = ref(false)
const wallForm = reactive<GbTvWall>({
  wallName: '',
  wallType: 'WEB_WALL',
  rowsCount: 2,
  colsCount: 2,
  remark: ''
})

const decoderDialogVisible = ref(false)
const decoderForm = reactive<GbDecoderDevice>({
  decoderName: '',
  vendorCode: 'GB28181_DECODER',
  hostIp: '',
  managePort: 5060,
  outputChannels: 4,
  username: 'admin',
  password: '',
  gbDeviceId: ''
})

// 场景轮巡
const scenePatrolSec = ref(30)
const scenePatrolling = ref(false)
let scenePatrolIdx = 0
let scenePatrolTimer: number | null = null
let ws: WebSocket | null = null

const currentWall = computed(() => walls.value.find((w) => w.id === selectedWallId.value) || null)

const filteredDevices = computed(() => {
  const key = chKeyword.value.trim().toLowerCase()
  if (!key) return devices.value
  return devices.value
    .map((d) => ({
      ...d,
      channels: d.channels.filter(
        (c) =>
          (c.channelName || '').toLowerCase().includes(key) ||
          c.channelId.toLowerCase().includes(key) ||
          (d.deviceName || '').toLowerCase().includes(key)
      )
    }))
    .filter((d) => d.channels.length > 0)
})

const matrixGridStyle = computed(() => {
  const cols = currentWall.value?.colsCount || 2
  const rows = currentWall.value?.rowsCount || 2
  return {
    gridTemplateColumns: `repeat(${cols}, 1fr)`,
    gridTemplateRows: `repeat(${rows}, 1fr)`
  }
})

function windowGridStyle(split: 1 | 4 | 9) {
  const cols = Math.sqrt(split)
  return {
    gridTemplateColumns: `repeat(${cols}, 1fr)`,
    gridTemplateRows: `repeat(${cols}, 1fr)`
  }
}

function buildDefaultLayout(rows: number, cols: number): WallLayoutModel {
  const total = Math.max(1, rows * cols)
  return {
    screens: Array.from({ length: total }, (_, idx) => ({
      screenIndex: idx,
      split: 1,
      outputChannel: idx + 1,
      windows: Array.from({ length: 9 }, () => null)
    }))
  }
}

function hydrateLayout(wall: GbTvWall) {
  const total = Math.max(1, (wall.rowsCount || 2) * (wall.colsCount || 2))
  let parsed: WallLayoutModel | null = null
  if (wall.layoutJson) {
    try {
      parsed = JSON.parse(wall.layoutJson) as WallLayoutModel
    } catch {
      parsed = null
    }
  }
  const screens: WallScreenCell[] = []
  for (let i = 0; i < total; i++) {
    const src = parsed?.screens?.[i]
    const split = (src?.split === 4 || src?.split === 9 ? src.split : 1) as 1 | 4 | 9
    const wins: Array<WallWindowSlot | null> = Array.from({ length: 9 }, (_, wIdx) => src?.windows?.[wIdx] || null)
    screens.push({
      screenIndex: i,
      split,
      decoderId: src?.decoderId,
      outputChannel: src?.outputChannel || i + 1,
      windows: wins
    })
  }
  layoutModel.screens = screens
  selectedTarget.screenIndex = 0
  selectedTarget.windowNo = 0
}

function connectConsoleWs(wallCode: string) {
  if (ws) {
    ws.close()
    ws = null
  }
  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  ws = new WebSocket(`${proto}//${window.location.host}/ws/tvwall?wallCode=${encodeURIComponent(wallCode)}&role=console`)
  ws.onmessage = (evt) => {
    try {
      const msg = JSON.parse(evt.data)
      if (msg.type === 'PRESENCE' && typeof msg.data?.onlineScreens === 'number') {
        onlineScreens.value = msg.data.onlineScreens
      }
    } catch {
      // ignore
    }
  }
}

async function loadDevices() {
  devices.value = await deviceApi.tree()
}

async function loadWalls() {
  walls.value = await tvWallApi.listWalls()
  if (walls.value.length > 0) {
    if (!selectedWallId.value || !walls.value.some((w) => w.id === selectedWallId.value)) {
      selectedWallId.value = walls.value[0].id!
    }
    await onSelectWall()
  }
}

async function loadDecoders() {
  const [drivers, list] = await Promise.all([
    tvWallApi.listDecoderDrivers(),
    tvWallApi.listDecoders()
  ])
  decoderDrivers.value = drivers
  decoders.value = list
}

async function onSelectWall() {
  stopScenePatrol()
  const wall = currentWall.value
  if (!wall) return
  onlineScreens.value = wall.onlineScreens || 0
  hydrateLayout(wall)
  scenes.value = await tvWallApi.listScenes(wall.id!)
  if (wall.wallCode) {
    connectConsoleWs(wall.wallCode)
  }
}

function selectTarget(screenIndex: number, windowNo: number) {
  selectedTarget.screenIndex = screenIndex
  selectedTarget.windowNo = windowNo
}

function onDragChannel(e: DragEvent, deviceId: string, channelId: string, title: string) {
  e.dataTransfer?.setData('application/gb-tvwall-ch', JSON.stringify({ deviceId, channelId, title }))
}

function onDropToWindow(e: DragEvent, screenIndex: number, windowNo: number) {
  const raw = e.dataTransfer?.getData('application/gb-tvwall-ch')
  if (!raw) return
  try {
    const item = JSON.parse(raw)
    if (item.deviceId && item.channelId) {
      putChannelToWindow(screenIndex, windowNo, item.deviceId, item.channelId, item.title)
    }
  } catch {
    // ignore
  }
}

function assignToSelectedWindow(deviceId: string, channelId: string, title: string) {
  putChannelToWindow(selectedTarget.screenIndex, selectedTarget.windowNo, deviceId, channelId, title)
}

async function putChannelToWindow(
  screenIndex: number,
  windowNo: number,
  deviceId: string,
  channelId: string,
  title: string
) {
  const screen = layoutModel.screens[screenIndex]
  if (!screen || !currentWall.value) return
  screen.windows[windowNo] = { deviceId, channelId, title, streamNumber: screen.split >= 4 ? 1 : 0 }
  const res = await syncWallLayout('WINDOW_PLAY', {
    screenIndex,
    windowNo,
    deviceId,
    channelId,
    title,
    streamNumber: screen.split >= 4 ? 1 : 0,
    decoderId: screen.decoderId,
    outputChannel: screen.outputChannel || screenIndex + 1
  })
  ElMessage.success(res?.decoderMessage || `已上墙至 屏幕#${screenIndex + 1}-窗${windowNo + 1}`)
}

async function clearWindow(screenIndex: number, windowNo: number) {
  const screen = layoutModel.screens[screenIndex]
  if (!screen || !currentWall.value) return
  screen.windows[windowNo] = null
  await syncWallLayout('WINDOW_STOP', {
    screenIndex,
    windowNo,
    decoderId: screen.decoderId,
    outputChannel: screen.outputChannel || screenIndex + 1
  })
}

async function clearWholeWall() {
  if (!currentWall.value) return
  layoutModel.screens.forEach((s) => {
    s.windows = Array.from({ length: 9 }, () => null)
  })
  await syncWallLayout('WALL_CLEAR')
  ElMessage.success('已向大屏端下发整墙清屏指令')
}

async function onScreenSplitChange(screen: WallScreenCell) {
  if (selectedTarget.screenIndex === screen.screenIndex && selectedTarget.windowNo >= screen.split) {
    selectedTarget.windowNo = 0
  }
  await syncWallLayout('WALL_SYNC')
}

async function syncWallLayout(action: string, extra: Record<string, unknown> = {}) {
  if (!currentWall.value?.id) return null
  const json = JSON.stringify(layoutModel)
  currentWall.value.layoutJson = json
  const res = await tvWallApi.dispatch(currentWall.value.id, {
    action,
    layoutJson: json,
    ...extra
  })
  onlineScreens.value = res.onlineScreens
  return res
}

function buildScreenUrl() {
  if (!currentWall.value?.wallCode) return ''
  return `${window.location.origin}/tvwall-screen/${encodeURIComponent(currentWall.value.wallCode)}?token=${encodeURIComponent(currentWall.value.screenToken || '')}`
}

function openScreenWindow() {
  const url = buildScreenUrl()
  if (!url) return
  window.open(url, '_blank')
}

async function copyScreenUrl() {
  const url = buildScreenUrl()
  if (!url) return
  try {
    await navigator.clipboard.writeText(url)
    ElMessage.success('大屏展示端免登录投屏链接已复制，可直接在大屏电脑浏览器全屏打开')
  } catch {
    ElMessage.info(url)
  }
}

// ---------- 电视墙与场景 CRUD ----------
function openWallDialog(row?: GbTvWall) {
  Object.assign(wallForm, row ? { ...row } : {
    id: undefined,
    wallName: '',
    wallType: 'WEB_WALL',
    rowsCount: 2,
    colsCount: 2,
    remark: ''
  })
  wallDialogVisible.value = true
}

async function saveWall() {
  if (!wallForm.wallName.trim()) {
    ElMessage.warning('请填写电视墙名称')
    return
  }
  const payload: GbTvWall = {
    ...wallForm,
    layoutJson: wallForm.id ? wallForm.layoutJson : JSON.stringify(buildDefaultLayout(wallForm.rowsCount, wallForm.colsCount))
  }
  const saved = await tvWallApi.saveWall(payload)
  ElMessage.success('电视墙配置已保存')
  wallDialogVisible.value = false
  selectedWallId.value = String(saved.id)
  await loadWalls()
}

async function deleteCurrentWall() {
  if (!wallForm.id) return
  await ElMessageBox.confirm(`确认删除电视墙「${wallForm.wallName}」及其场景预案？`, '提示', { type: 'warning' })
  await tvWallApi.deleteWall(wallForm.id)
  wallDialogVisible.value = false
  selectedWallId.value = ''
  await loadWalls()
}

async function saveCurrentScene() {
  if (!currentWall.value?.id) return
  const name = newSceneName.value.trim()
  if (!name) {
    ElMessage.warning('请填写场景名称')
    return
  }
  await tvWallApi.saveScene(currentWall.value.id, {
    sceneName: name,
    layoutJson: JSON.stringify(layoutModel),
    patrolInterval: scenePatrolSec.value
  })
  newSceneName.value = ''
  scenes.value = await tvWallApi.listScenes(currentWall.value.id)
  ElMessage.success(`电视墙场景「${name}」已保存`)
}

async function applyScene(sc: GbTvWallScene) {
  if (!currentWall.value?.id || !sc.id) return
  await tvWallApi.applyScene(currentWall.value.id, sc.id)
  currentWall.value.layoutJson = sc.layoutJson
  hydrateLayout(currentWall.value)
  ElMessage.success(`已切换电视墙场景「${sc.sceneName}」并同步至大屏端`)
}

async function deleteScene(sc: GbTvWallScene) {
  if (!sc.id || !currentWall.value?.id) return
  await tvWallApi.deleteScene(sc.id)
  scenes.value = await tvWallApi.listScenes(currentWall.value.id)
}

function toggleScenePatrol() {
  if (scenePatrolling.value) {
    stopScenePatrol()
    return
  }
  if (scenes.value.length < 2) return
  scenePatrolling.value = true
  scenePatrolIdx = 0
  applyScene(scenes.value[0])
  scenePatrolTimer = window.setInterval(() => {
    if (scenes.value.length === 0) return
    scenePatrolIdx = (scenePatrolIdx + 1) % scenes.value.length
    applyScene(scenes.value[scenePatrolIdx])
  }, scenePatrolSec.value * 1000)
}

function stopScenePatrol() {
  if (scenePatrolTimer !== null) {
    window.clearInterval(scenePatrolTimer)
    scenePatrolTimer = null
  }
  scenePatrolling.value = false
}

// ---------- 硬件解码器 CRUD ----------
function openDecoderDialog(row?: GbDecoderDevice) {
  Object.assign(decoderForm, row ? { ...row, password: '' } : {
    id: undefined,
    decoderName: '',
    vendorCode: 'GB28181_DECODER',
    hostIp: '',
    managePort: 5060,
    outputChannels: 4,
    username: 'admin',
    password: '',
    gbDeviceId: ''
  })
  decoderDialogVisible.value = true
}

function onDecoderVendorChange(code: string) {
  const found = decoderDrivers.value.find((d) => d.vendorCode === code)
  if (found) decoderForm.managePort = found.defaultPort
}

async function saveDecoder() {
  if (!decoderForm.decoderName || !decoderForm.hostIp) {
    ElMessage.warning('请填写解码器名称和 IP')
    return
  }
  await tvWallApi.saveDecoder({ ...decoderForm })
  ElMessage.success('硬件解码器已保存')
  decoderDialogVisible.value = false
  await loadDecoders()
}

async function probeDecoder(row: GbDecoderDevice) {
  if (!row.id) return
  const res = await tvWallApi.probeDecoder(row.id)
  if (res.online) ElMessage.success(res.message)
  else ElMessage.warning(res.message)
  await loadDecoders()
}

async function deleteDecoder(row: GbDecoderDevice) {
  if (!row.id) return
  await ElMessageBox.confirm(`确认删除解码器「${row.decoderName}」？`, '提示', { type: 'warning' })
  await tvWallApi.deleteDecoder(row.id)
  await loadDecoders()
}

onMounted(async () => {
  await Promise.all([loadDevices(), loadDecoders(), loadWalls()])
})

onBeforeUnmount(() => {
  stopScenePatrol()
  if (ws) {
    ws.close()
    ws = null
  }
})
</script>

<style scoped>
.tvwall-page {
  height: calc(100vh - 96px);
  display: flex;
  flex-direction: column;
}

.wall-tabs {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

:deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
}

:deep(.el-tab-pane) {
  height: 100%;
}

.wall-console-layout {
  display: grid;
  grid-template-columns: 260px 1fr 240px;
  gap: 12px;
  height: 100%;
}

.wall-side,
.wall-scenes {
  background: #111827;
  border: 1px solid #1f2e47;
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13.5px;
  font-weight: 600;
  margin-bottom: 10px;
}

.ch-scroll,
.scene-list {
  flex: 1;
  overflow-y: auto;
}

.dev-block {
  margin-bottom: 8px;
}

.dev-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  font-weight: 600;
  padding: 4px 2px;
}

.ch-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  padding: 4px 8px;
  border-radius: 4px;
  cursor: grab;
}

.ch-item:hover {
  background: #1e293b;
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.dot.on { background: #22c55e; }
.dot.off { background: #64748b; }

.ellipsis {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wall-main {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.wall-toolbar {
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

.toolbar-left,
.toolbar-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.matrix-stage {
  flex: 1;
  display: grid;
  gap: 10px;
  background: #060b16;
  border: 1px solid #1e293b;
  border-radius: 8px;
  padding: 10px;
  min-height: 0;
}

.physical-screen {
  background: #0f172a;
  border: 1px solid #263856;
  border-radius: 6px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-height: 0;
}

.physical-screen.selected {
  border-color: #38bdf8;
  box-shadow: 0 0 0 1px rgba(56, 189, 248, 0.35);
}

.screen-head {
  padding: 5px 8px;
  background: #162238;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.screen-label {
  font-weight: 600;
  color: #38bdf8;
}

.screen-tools {
  display: flex;
  align-items: center;
  gap: 6px;
}

.screen-windows {
  flex: 1;
  display: grid;
  gap: 4px;
  padding: 6px;
  min-height: 0;
}

.win-slot {
  position: relative;
  background: #020617;
  border: 1px dashed #334155;
  border-radius: 4px;
  padding: 6px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  text-align: center;
  cursor: pointer;
  overflow: hidden;
}

.win-slot.filled {
  border-style: solid;
  border-color: #0ea5e9;
  background: linear-gradient(135deg, rgba(14, 165, 233, 0.16), rgba(15, 23, 42, 0.95));
}

.win-slot.active {
  border-color: #38bdf8;
  box-shadow: inset 0 0 0 1px rgba(56, 189, 248, 0.6);
}

.win-title {
  font-size: 12px;
  font-weight: 600;
  color: #f1f5f9;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.win-sub {
  font-size: 10px;
  color: #94a3b8;
  margin-top: 2px;
}

.win-clear {
  position: absolute;
  top: 2px;
  right: 4px;
  font-size: 11px;
}

.win-empty {
  font-size: 11px;
  color: #475569;
}

.wall-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #0f172a;
  border-radius: 8px;
}

.scene-save-box,
.scene-patrol-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 10px;
}

.scene-card {
  background: #0f172a;
  border: 1px solid #1e293b;
  border-radius: 6px;
  padding: 8px 10px;
  margin-bottom: 8px;
}

.scene-name {
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
  margin-bottom: 4px;
}

.scene-actions {
  display: flex;
  justify-content: space-between;
}

.driver-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 10px;
}

.driver-card {
  background: #0f172a;
  border: 1px solid #1e3a5f;
  border-radius: 6px;
  padding: 10px 12px;
}

.driver-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 6px;
}

.driver-desc {
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.5;
}
</style>
