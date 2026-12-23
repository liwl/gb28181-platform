<template>
  <div class="screen-root">
    <!-- 顶部极简指挥抬头栏（可隐藏或自动贴顶） -->
    <div class="screen-header">
      <div class="header-left">
        <span class="live-dot" :class="{ online: wsOnline }" />
        <span class="wall-title">{{ wallName || '国标视频指挥电视墙' }}</span>
        <span class="wall-code-tag">{{ wallCode }}</span>
      </div>
      <div class="header-right">
        <span class="clock">{{ clockText }}</span>
        <el-button size="small" plain @click="toggleFullscreen">全屏</el-button>
      </div>
    </div>

    <!-- 鉴权错误提示 -->
    <div v-if="errorText" class="screen-error">
      <el-icon :size="36" color="#f87171"><WarningFilled /></el-icon>
      <div>{{ errorText }}</div>
    </div>

    <!-- 无边框电视墙拼接矩阵 -->
    <div v-else class="screen-matrix" :style="matrixStyle">
      <div
        v-for="screen in screens"
        :key="screen.screenIndex"
        class="matrix-cell"
        :style="windowGridStyle(screen.split)"
      >
        <div
          v-for="(win, wIdx) in screen.windows.slice(0, screen.split)"
          :key="`${screen.screenIndex}-${wIdx}`"
          class="matrix-win"
        >
          <GbVideoPlayer
            :play-info="win.playInfo"
            :loading="win.loading"
            :title="win.title || `屏${screen.screenIndex + 1}-窗${wIdx + 1}`"
            default-mode="ws-flv"
            :hide-controls="true"
            @retry="reloadWindow(screen.screenIndex, wIdx)"
          />
        </div>
      </div>
    </div>

    <!-- 告警联动自动弹屏浮窗 -->
    <div v-if="alarmPopup" class="alarm-popup-overlay">
      <div class="alarm-popup-card">
        <div class="alarm-popup-head">
          <span>🚨 告警联动弹屏 · {{ alarmPopup.ruleName }}（{{ alarmPopup.alarmDesc }}）</span>
          <el-button size="small" type="danger" plain @click="closeAlarmPopup">关闭弹屏</el-button>
        </div>
        <div class="alarm-popup-video">
          <GbVideoPlayer
            :play-info="alarmPopup.playInfo"
            :loading="alarmPopup.loading"
            :title="`${alarmPopup.deviceId} / ${alarmPopup.channelId}`"
            default-mode="webrtc"
          />
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import axios from 'axios'
import GbVideoPlayer from '@/components/GbVideoPlayer.vue'
import type { PlayUrlResult } from '@/api/gb'

interface ScreenWindowRuntime {
  deviceId: string
  channelId: string
  title: string
  streamNumber: number
  loading: boolean
  playInfo: PlayUrlResult | null
}

interface ScreenCellRuntime {
  screenIndex: number
  split: 1 | 4 | 9
  windows: ScreenWindowRuntime[]
}

const route = useRoute()
const wallCode = String(route.params.wallCode || '')
const token = String(route.query.token || '')

const wallName = ref('')
const rowsCount = ref(2)
const colsCount = ref(2)
const errorText = ref('')
const wsOnline = ref(false)
const clockText = ref('')
const screens = ref<ScreenCellRuntime[]>([])

const alarmPopup = ref<{
  ruleName: string
  alarmDesc: string
  deviceId: string
  channelId: string
  loading: boolean
  playInfo: PlayUrlResult | null
} | null>(null)

let ws: WebSocket | null = null
let clockTimer: number | null = null
let pingTimer: number | null = null
let reconnectTimer: number | null = null

const matrixStyle = computed(() => ({
  gridTemplateColumns: `repeat(${colsCount.value}, 1fr)`,
  gridTemplateRows: `repeat(${rowsCount.value}, 1fr)`
}))

function windowGridStyle(split: 1 | 4 | 9) {
  const c = Math.sqrt(split)
  return {
    gridTemplateColumns: `repeat(${c}, 1fr)`,
    gridTemplateRows: `repeat(${c}, 1fr)`
  }
}

function emptyWin(): ScreenWindowRuntime {
  return { deviceId: '', channelId: '', title: '', streamNumber: 1, loading: false, playInfo: null }
}

async function fetchScreenPlayUrl(deviceId: string, channelId: string, streamNumber = 1): Promise<PlayUrlResult | null> {
  try {
    const resp = await axios.post(
      `/api/v1/tvwall/screen/${encodeURIComponent(wallCode)}/play/${deviceId}/${channelId}`,
      null,
      { params: { token, streamNumber } }
    )
    if (resp.data?.code === 0 && resp.data?.data) {
      return resp.data.data as PlayUrlResult
    }
  } catch {
    // ignore
  }
  return null
}

async function applyLayoutJson(layoutJson?: string, rows?: number, cols?: number) {
  if (rows && rows > 0) rowsCount.value = rows
  if (cols && cols > 0) colsCount.value = cols
  const total = Math.max(1, rowsCount.value * colsCount.value)
  let parsed: { screens?: Array<{ split?: number; windows?: Array<{ deviceId?: string; channelId?: string; title?: string; streamNumber?: number } | null> }> } = {}
  if (layoutJson) {
    try {
      parsed = JSON.parse(layoutJson)
    } catch {
      parsed = {}
    }
  }

  const nextScreens: ScreenCellRuntime[] = []
  const playTasks: Array<() => Promise<void>> = []

  for (let i = 0; i < total; i++) {
    const src = parsed.screens?.[i]
    const split = (src?.split === 4 || src?.split === 9 ? src.split : 1) as 1 | 4 | 9
    const prevScreen = screens.value[i]
    const wins: ScreenWindowRuntime[] = Array.from({ length: 9 }, (_, wIdx) => {
      const slot = src?.windows?.[wIdx]
      if (!slot || !slot.deviceId || !slot.channelId) {
        return emptyWin()
      }
      const prevWin = prevScreen?.windows?.[wIdx]
      if (
        prevWin &&
        prevWin.deviceId === slot.deviceId &&
        prevWin.channelId === slot.channelId &&
        prevWin.playInfo
      ) {
        return prevWin
      }
      const runtimeWin: ScreenWindowRuntime = {
        deviceId: slot.deviceId,
        channelId: slot.channelId,
        title: slot.title || slot.channelId,
        streamNumber: slot.streamNumber ?? (split >= 4 ? 1 : 0),
        loading: true,
        playInfo: null
      }
      if (wIdx < split) {
        playTasks.push(async () => {
          runtimeWin.playInfo = await fetchScreenPlayUrl(runtimeWin.deviceId, runtimeWin.channelId, runtimeWin.streamNumber)
          runtimeWin.loading = false
        })
      }
      return runtimeWin
    })
    nextScreens.push({ screenIndex: i, split, windows: wins })
  }

  screens.value = nextScreens
  await Promise.all(playTasks.map((fn) => fn()))
}

async function reloadWindow(screenIndex: number, wIdx: number) {
  const win = screens.value[screenIndex]?.windows?.[wIdx]
  if (!win || !win.deviceId || !win.channelId) return
  win.loading = true
  win.playInfo = await fetchScreenPlayUrl(win.deviceId, win.channelId, win.streamNumber)
  win.loading = false
}

async function handleAlarmPopup(data: { deviceId?: string; channelId?: string; ruleName?: string; alarmDesc?: string }) {
  if (!data.deviceId || !data.channelId) return
  alarmPopup.value = {
    ruleName: data.ruleName || '告警联动',
    alarmDesc: data.alarmDesc || '触发设备告警',
    deviceId: data.deviceId,
    channelId: data.channelId,
    loading: true,
    playInfo: null
  }
  const url = await fetchScreenPlayUrl(data.deviceId, data.channelId, 0)
  if (alarmPopup.value && alarmPopup.value.channelId === data.channelId) {
    alarmPopup.value.playInfo = url
    alarmPopup.value.loading = false
  }
}

function closeAlarmPopup() {
  alarmPopup.value = null
}

function connectWs() {
  if (!wallCode) return
  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  ws = new WebSocket(`${proto}//${window.location.host}/ws/tvwall?wallCode=${encodeURIComponent(wallCode)}&role=screen`)
  ws.onopen = () => {
    wsOnline.value = true
  }
  ws.onclose = () => {
    wsOnline.value = false
    reconnectTimer = window.setTimeout(connectWs, 3000)
  }
  ws.onmessage = async (evt) => {
    try {
      const msg = JSON.parse(evt.data)
      if (msg.type === 'ALARM_POPUP') {
        await handleAlarmPopup(msg.data || {})
      } else if (
        msg.type === 'WALL_SYNC' ||
        msg.type === 'WINDOW_PLAY' ||
        msg.type === 'WINDOW_STOP' ||
        msg.type === 'WALL_CLEAR' ||
        msg.type === 'SCENE_APPLY'
      ) {
        if (msg.data?.wallName) wallName.value = msg.data.wallName
        await applyLayoutJson(msg.data?.layoutJson, msg.data?.rowsCount, msg.data?.colsCount)
      }
    } catch {
      // ignore
    }
  }
}

function toggleFullscreen() {
  if (document.fullscreenElement) {
    document.exitFullscreen().catch(() => undefined)
  } else {
    document.documentElement.requestFullscreen().catch(() => undefined)
  }
}

async function bootstrap() {
  if (!wallCode || !token) {
    errorText.value = '缺少电视墙编码或投屏访问口令 (token)'
    return
  }
  try {
    const resp = await axios.get(`/api/v1/tvwall/screen/${encodeURIComponent(wallCode)}`, {
      params: { token }
    })
    if (resp.data?.code !== 0 || !resp.data?.data) {
      errorText.value = resp.data?.message || '电视墙大屏口令校验失败'
      return
    }
    const data = resp.data.data
    wallName.value = data.wallName
    await applyLayoutJson(data.layoutJson, data.rowsCount, data.colsCount)
    connectWs()
  } catch (err: unknown) {
    errorText.value = err instanceof Error ? err.message : '连接电视墙服务端失败'
  }
}

onMounted(() => {
  clockText.value = new Date().toLocaleString()
  clockTimer = window.setInterval(() => {
    clockText.value = new Date().toLocaleString()
  }, 1000)
  pingTimer = window.setInterval(() => {
    if (ws && ws.readyState === WebSocket.OPEN) ws.send('ping')
  }, 20_000)
  bootstrap()
})

onBeforeUnmount(() => {
  if (clockTimer !== null) clearInterval(clockTimer)
  if (pingTimer !== null) clearInterval(pingTimer)
  if (reconnectTimer !== null) clearTimeout(reconnectTimer)
  if (ws) {
    ws.onclose = null
    ws.close()
    ws = null
  }
})
</script>

<style scoped>
.screen-root {
  width: 100vw;
  height: 100vh;
  background: #020617;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  position: relative;
}

.screen-header {
  height: 40px;
  padding: 0 16px;
  background: linear-gradient(90deg, #0b1426 0%, #10203a 50%, #0b1426 100%);
  border-bottom: 1px solid #1d3254;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-shrink: 0;
}

.header-left,
.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.live-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #64748b;
}

.live-dot.online {
  background: #22c55e;
  box-shadow: 0 0 10px #22c55e;
}

.wall-title {
  font-size: 15px;
  font-weight: 700;
  color: #f1f5f9;
  letter-spacing: 0.5px;
}

.wall-code-tag {
  font-size: 11px;
  color: #38bdf8;
  padding: 1px 6px;
  border-radius: 3px;
  background: rgba(56, 189, 248, 0.14);
  border: 1px solid rgba(56, 189, 248, 0.35);
}

.clock {
  font-family: monospace;
  font-size: 13px;
  color: #94a3b8;
}

.screen-error {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: #f87171;
  font-size: 15px;
}

.screen-matrix {
  flex: 1;
  display: grid;
  gap: 4px;
  padding: 4px;
  min-height: 0;
}

.matrix-cell {
  display: grid;
  gap: 3px;
  background: #091121;
  border: 1px solid #1b2c48;
  min-width: 0;
  min-height: 0;
}

.matrix-win {
  min-width: 0;
  min-height: 0;
}

.alarm-popup-overlay {
  position: absolute;
  right: 20px;
  bottom: 20px;
  width: 520px;
  height: 340px;
  z-index: 30;
}

.alarm-popup-card {
  width: 100%;
  height: 100%;
  background: #0f172a;
  border: 2px solid #ef4444;
  border-radius: 8px;
  box-shadow: 0 10px 40px rgba(239, 68, 68, 0.4);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.alarm-popup-head {
  padding: 8px 12px;
  background: rgba(239, 68, 68, 0.22);
  color: #fecaca;
  font-size: 13px;
  font-weight: 600;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.alarm-popup-video {
  flex: 1;
  min-height: 0;
}
</style>
