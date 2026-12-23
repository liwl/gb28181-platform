<template>
  <div
    ref="containerRef"
    class="gb-player"
    :class="{
      'is-active': active,
      'is-drag-over': isDragOver,
      'is-zooming': zoomEnabled
    }"
    :draggable="Boolean(playInfo && draggablePane)"
    @click="$emit('select')"
    @dblclick="onContainerDblClick"
    @dragstart="onDragStart"
    @dragover.prevent="onDragOver"
    @dragleave="isDragOver = false"
    @drop.prevent="onDrop"
    @wheel="onWheelZoom"
    @mousedown="onPanStart"
  >
    <div class="gb-video-stage" :style="stageTransformStyle">
      <video
        v-show="mode !== 'jessibuca' || !jessibucaActive"
        ref="videoRef"
        class="gb-video"
        :style="{ objectFit: fitMode }"
        autoplay
        playsinline
        :muted="muted"
      />
      <div
        v-show="mode === 'jessibuca' && jessibucaActive"
        ref="jessibucaHostRef"
        class="gb-jessibuca-host"
      />
    </div>

    <!-- 动态防泄密水印层（第二批将接入配置开关，先预留挂载点） -->
    <div v-if="watermarkText && playInfo" class="gb-watermark-layer" :style="watermarkStyle" />

    <!-- 空闲占位 -->
    <div v-if="!playInfo && !loading" class="gb-empty">
      <el-icon :size="28" color="#475569"><VideoCamera /></el-icon>
      <span>双击或拖拽左侧通道开启预览</span>
      <span v-if="paneIndex !== undefined" class="gb-pane-num">窗格 #{{ paneIndex + 1 }}</span>
    </div>

    <!-- 加载中 -->
    <div v-if="loading" class="gb-overlay">
      <el-icon class="is-loading" :size="28" color="#38bdf8"><Loading /></el-icon>
      <span>正在向设备请求拉流...</span>
    </div>

    <!-- 自动重连提示 -->
    <div v-if="reconnecting && !loading" class="gb-overlay">
      <el-icon class="is-loading" :size="26" color="#f59e0b"><Loading /></el-icon>
      <span>流连接中断，正在第 {{ reconnectAttempt }}/{{ maxReconnectAttempts }} 次重连...</span>
      <el-button size="small" plain @click.stop="manualRetry(true)">立即重连</el-button>
    </div>

    <!-- 错误提示 -->
    <div v-if="errorMsg && !loading && !reconnecting" class="gb-overlay gb-error">
      <span class="gb-error-text">{{ errorMsg }}</span>
      <div class="gb-error-actions">
        <el-button size="small" type="warning" plain @click.stop="manualRetry(true)">
          重新拉流
        </el-button>
        <el-button size="small" type="primary" plain @click.stop="cycleProtocol">
          切换至 {{ nextProtocolLabel }}
        </el-button>
      </div>
    </div>

    <!-- 顶部通道标题栏 -->
    <div v-if="playInfo" class="gb-header-bar">
      <div class="gb-header-left">
        <span v-if="paneIndex !== undefined" class="gb-index-pill">{{ paneIndex + 1 }}</span>
        <span class="gb-title" :title="title || playInfo.streamId">{{ title || playInfo.streamId }}</span>
        <span v-if="cloudRecording" class="gb-rec-pill" title="云端录像中">
          <i class="rec-dot" /> 云录
        </span>
        <span v-if="localRecording" class="gb-rec-pill local" title="本地录制中">
          <i class="rec-dot" /> {{ localRecElapsed }}
        </span>
        <span v-if="zoomScale > 1.01" class="gb-zoom-pill">{{ zoomScale.toFixed(1) }}x</span>
      </div>
      <div class="gb-header-right">
        <span v-if="streamNumber !== undefined" class="gb-badge stream-badge">
          {{ streamNumber === 0 ? '主码流' : '子码流' }}
        </span>
        <span class="gb-badge">{{ modeLabel }}</span>
      </div>
    </div>

    <!-- 流信息监控浮层 (OSD) -->
    <div v-if="playInfo && showStats" class="gb-stats-overlay" @click.stop>
      <div class="stats-row"><span>协议</span><b>{{ modeLabel }}</b></div>
      <div class="stats-row"><span>分辨率</span><b>{{ stats.resolution }}</b></div>
      <div class="stats-row"><span>帧率</span><b>{{ stats.fps }} fps</b></div>
      <div class="stats-row"><span>码率</span><b>{{ stats.bitrateKbps }} kbps</b></div>
      <div class="stats-row"><span>缓冲/丢包</span><b>{{ stats.bufferSec }}s / {{ stats.dropped }}</b></div>
      <div class="stats-row"><span>节点</span><b>{{ playInfo.mediaServerId || '-' }}</b></div>
    </div>

    <!-- 底部悬浮工具条 -->
    <div v-if="playInfo && !hideControls" class="gb-control-bar" @click.stop>
      <div class="gb-bar-left">
        <!-- 协议切换 -->
        <el-dropdown trigger="click" size="small" @command="onProtocolCommand">
          <el-button link size="small" class="bar-btn">{{ modeLabel }}</el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="webrtc" :disabled="!playInfo.webrtcUrl">
                WebRTC (超低延迟) {{ mode === 'webrtc' ? '✓' : '' }}
              </el-dropdown-item>
              <el-dropdown-item command="ws-flv" :disabled="!playInfo.wsFlvUrl">
                WS-FLV (多画面推荐) {{ mode === 'ws-flv' ? '✓' : '' }}
              </el-dropdown-item>
              <el-dropdown-item command="http-flv" :disabled="!playInfo.httpFlvUrl">
                HTTP-FLV {{ mode === 'http-flv' ? '✓' : '' }}
              </el-dropdown-item>
              <el-dropdown-item command="hls" :disabled="!playInfo.hlsUrl">
                HLS (m3u8) {{ mode === 'hls' ? '✓' : '' }}
              </el-dropdown-item>
              <el-dropdown-item command="jessibuca" :disabled="!playInfo.wsFlvUrl && !playInfo.httpFlvUrl">
                H.265 软解 (WASM) {{ mode === 'jessibuca' ? '✓' : '' }}
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>

        <!-- 主/子码流即时切换 -->
        <el-button
          v-if="streamNumber !== undefined && showExtraActions"
          link
          size="small"
          class="bar-btn"
          title="切换主/子码流"
          @click="$emit('switch-stream', streamNumber === 0 ? 1 : 0)"
        >
          {{ streamNumber === 0 ? '高清' : '标清' }}
        </el-button>

        <!-- 音量控制 -->
        <el-popover placement="top" :width="140" trigger="hover">
          <template #reference>
            <el-button link size="small" class="bar-btn" @click="toggleMute">
              {{ muted ? '静音' : `音量 ${Math.round(volume * 100)}%` }}
            </el-button>
          </template>
          <div class="volume-pop">
            <el-slider v-model="volumePercent" :min="0" :max="100" size="small" @input="onVolumeInput" />
          </div>
        </el-popover>

        <!-- 画面比例 -->
        <el-button link size="small" class="bar-btn" :title="`画面比例：${fitLabel}`" @click="cycleFitMode">
          {{ fitLabel }}
        </el-button>

        <!-- 电子放大 -->
        <el-button
          link
          size="small"
          class="bar-btn"
          :type="zoomEnabled ? 'primary' : undefined"
          title="电子放大（开启后滚轮缩放、拖动平移，双击复原）"
          @click="toggleZoomMode"
        >
          {{ zoomEnabled ? `缩放${zoomScale.toFixed(1)}x` : '放大' }}
        </el-button>
      </div>

      <div class="gb-bar-right">
        <el-button link size="small" class="bar-btn" title="刷新重连" @click="manualRetry(false)">刷新</el-button>
        <el-button link size="small" class="bar-btn" title="本地截图下载" @click="captureSnapshot">截图</el-button>
        <el-button
          link
          size="small"
          class="bar-btn"
          :type="localRecording ? 'danger' : undefined"
          title="浏览器本地录制 WebM"
          @click="toggleLocalRecord"
        >
          {{ localRecording ? '停录' : '本地录' }}
        </el-button>
        <el-button
          v-if="showExtraActions && canCloudRecord"
          link
          size="small"
          class="bar-btn"
          :type="cloudRecording ? 'danger' : undefined"
          title="开启/停止服务端云端 MP4 录像"
          @click="$emit('toggle-cloud-record')"
        >
          {{ cloudRecording ? '停云录' : '云录' }}
        </el-button>
        <el-button
          v-if="showExtraActions"
          link
          size="small"
          class="bar-btn"
          title="跳转到该通道历史录像回放"
          @click="$emit('open-playback')"
        >
          回放
        </el-button>
        <el-button
          link
          size="small"
          class="bar-btn"
          :type="showStats ? 'primary' : undefined"
          title="显示/隐藏流媒体统计与地址"
          @click="showStats = !showStats"
        >
          信息
        </el-button>
        <el-dropdown trigger="click" size="small" @command="onMoreCommand">
          <el-button link size="small" class="bar-btn">更多</el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-if="showExtraActions" command="device-snapshot">
                GB2022 设备端抓拍
              </el-dropdown-item>
              <el-dropdown-item command="copy-urls">查看/复制多协议流地址</el-dropdown-item>
              <el-dropdown-item command="fullscreen">单窗格全屏</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button link size="small" type="danger" class="bar-btn" @click="$emit('close')">关闭</el-button>
      </div>
    </div>

    <!-- 流地址查看与复制弹窗 -->
    <el-dialog
      v-model="urlDialogVisible"
      title="多协议流地址与会话信息"
      width="580px"
      append-to-body
      @click.stop
    >
      <div v-if="playInfo" class="url-list">
        <div v-for="item in streamUrlItems" :key="item.label" class="url-item">
          <div class="url-item-head">
            <span class="url-label">{{ item.label }}</span>
            <el-button link type="primary" size="small" @click="copyText(item.url)">复制</el-button>
          </div>
          <el-input :model-value="item.url" size="small" readonly />
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import mpegts from 'mpegts.js'
import { ElMessage } from 'element-plus'
import type { PlayUrlResult } from '@/api/gb'
import {
  detectHevcCapability,
  loadJessibucaRuntime,
  type JessibucaInstance
} from '@/utils/h265Decoder'

export type PlayerProtocol = 'webrtc' | 'ws-flv' | 'http-flv' | 'hls' | 'jessibuca'

const props = withDefaults(defineProps<{
  playInfo: PlayUrlResult | null
  title?: string
  active?: boolean
  loading?: boolean
  defaultMode?: PlayerProtocol
  paneIndex?: number
  streamNumber?: number
  cloudRecording?: boolean
  canCloudRecord?: boolean
  showExtraActions?: boolean
  draggablePane?: boolean
  hideControls?: boolean
  forceMuted?: boolean
  watermarkText?: string
}>(), {
  title: '',
  active: false,
  loading: false,
  defaultMode: 'webrtc',
  paneIndex: undefined,
  streamNumber: undefined,
  cloudRecording: false,
  canCloudRecord: true,
  showExtraActions: false,
  draggablePane: false,
  hideControls: false,
  forceMuted: false,
  watermarkText: ''
})

const emit = defineEmits<{
  (e: 'select'): void
  (e: 'dblclick-pane'): void
  (e: 'close'): void
  (e: 'retry'): void
  (e: 'switch-stream', streamNumber: number): void
  (e: 'toggle-cloud-record'): void
  (e: 'open-playback'): void
  (e: 'device-snapshot'): void
  (e: 'audio-activate'): void
  (e: 'drop-channel', payload: { deviceId: string; channelId: string; title: string }): void
  (e: 'swap-pane', fromIndex: number): void
}>()

const containerRef = ref<HTMLElement | null>(null)
const videoRef = ref<HTMLVideoElement | null>(null)
const jessibucaHostRef = ref<HTMLElement | null>(null)
const jessibucaActive = ref(false)
const mode = ref<PlayerProtocol>(props.defaultMode)
const muted = ref(true)
const volume = ref(0.8)
const volumePercent = ref(80)
const errorMsg = ref('')
const reconnecting = ref(false)
const reconnectAttempt = ref(0)
const maxReconnectAttempts = 3
const showStats = ref(false)
const urlDialogVisible = ref(false)
const isDragOver = ref(false)

// 画面比例
const fitMode = ref<'contain' | 'fill' | 'cover'>('contain')
const fitLabel = computed(() => {
  if (fitMode.value === 'contain') return '自适应'
  if (fitMode.value === 'fill') return '铺满'
  return '裁切'
})

// 电子放大与平移
const zoomEnabled = ref(false)
const zoomScale = ref(1)
const panX = ref(0)
const panY = ref(0)
let panning = false
let panStartX = 0
let panStartY = 0
let originPanX = 0
let originPanY = 0

// 本地录像状态
const localRecording = ref(false)
const localRecSec = ref(0)
let mediaRecorder: MediaRecorder | null = null
let recordedChunks: Blob[] = []
let localRecTimer: number | null = null

const localRecElapsed = computed(() => {
  const m = String(Math.floor(localRecSec.value / 60)).padStart(2, '0')
  const s = String(localRecSec.value % 60).padStart(2, '0')
  return `${m}:${s}`
})

// 实时流监控统计
const stats = reactive({
  resolution: '-',
  fps: 0,
  bitrateKbps: 0,
  bufferSec: '0.0',
  dropped: 0
})

let pc: RTCPeerConnection | null = null
let flvPlayer: mpegts.Player | null = null
let jessibucaPlayer: JessibucaInstance | null = null
let reconnectTimer: number | null = null
let statsTimer: number | null = null
let chaseTimer: number | null = null
let lastBytesReceived = 0
let lastStatsTimestamp = 0
let lastDecodedFrames = 0
let isDestroyed = false

const modeLabel = computed(() => {
  switch (mode.value) {
    case 'webrtc': return 'WebRTC'
    case 'ws-flv': return 'WS-FLV'
    case 'http-flv': return 'HTTP-FLV'
    case 'hls': return 'HLS'
    case 'jessibuca': return 'H.265'
  }
})

const nextProtocol = computed<PlayerProtocol>(() => {
  if (mode.value === 'webrtc') return 'ws-flv'
  if (mode.value === 'ws-flv') return 'jessibuca'
  if (mode.value === 'jessibuca') return 'http-flv'
  return 'webrtc'
})

const nextProtocolLabel = computed(() => {
  const map: Record<PlayerProtocol, string> = {
    webrtc: 'WebRTC',
    'ws-flv': 'WS-FLV',
    'http-flv': 'HTTP-FLV',
    hls: 'HLS',
    jessibuca: 'H.265 软解'
  }
  return map[nextProtocol.value]
})

const stageTransformStyle = computed(() => ({
  transform: `translate(${panX.value}px, ${panY.value}px) scale(${zoomScale.value})`,
  transformOrigin: 'center center'
}))

const watermarkStyle = computed(() => {
  if (!props.watermarkText) return {}
  const svg = `<svg xmlns='http://www.w3.org/2000/svg' width='260' height='140'>
    <text x='20' y='80' fill='rgba(255,255,255,0.16)' font-size='13' font-family='sans-serif' transform='rotate(-22 130 70)'>${escapeXml(props.watermarkText)}</text>
  </svg>`
  return {
    backgroundImage: `url("data:image/svg+xml;utf8,${encodeURIComponent(svg)}")`
  }
})

const streamUrlItems = computed(() => {
  const info = props.playInfo
  if (!info) return []
  return [
    { label: 'WebRTC 信令地址', url: info.webrtcUrl },
    { label: 'WS-FLV 地址', url: info.wsFlvUrl },
    { label: 'HTTP-FLV 地址', url: info.httpFlvUrl },
    { label: 'HLS (m3u8) 地址', url: info.hlsUrl },
    { label: 'RTSP 地址 (VLC)', url: info.rtspUrl }
  ].filter((x) => Boolean(x.url))
})

function escapeXml(str: string) {
  return str.replace(/[<>&'"]/g, (ch) => {
    if (ch === '<') return '&lt;'
    if (ch === '>') return '&gt;'
    if (ch === '&') return '&amp;'
    if (ch === "'") return '&apos;'
    return '&quot;'
  })
}

watch(
  () => props.defaultMode,
  (val) => {
    mode.value = val
  }
)

watch(
  () => props.forceMuted,
  (val) => {
    if (val) {
      muted.value = true
    }
  }
)

watch(
  () => props.playInfo,
  (val) => {
    stopLocalRecord(false)
    resetZoom()
    clearReconnectTimer()
    reconnectAttempt.value = 0
    reconnecting.value = false
    destroyPlayer()
    errorMsg.value = ''
    if (val) {
      startPlayback(val)
    }
  },
  { immediate: true }
)

async function startPlayback(info: PlayUrlResult) {
  destroyPlayer()
  errorMsg.value = ''
  resetStats()

  if (mode.value === 'webrtc') {
    await playWebRtc(info.webrtcUrl)
  } else if (mode.value === 'ws-flv') {
    playFlv(info.wsFlvUrl || info.httpFlvUrl)
  } else if (mode.value === 'http-flv') {
    playFlv(info.httpFlvUrl)
  } else if (mode.value === 'hls') {
    playHls(info.hlsUrl)
  } else if (mode.value === 'jessibuca') {
    await playJessibuca(info.wsFlvUrl || info.httpFlvUrl)
  }
  startMonitors()
}

/**
 * 原生 RTCPeerConnection 对接 ZLMediaKit WebRTC API（300ms 超低延迟）
 */
async function playWebRtc(webrtcUrl: string) {
  if (!webrtcUrl) {
    errorMsg.value = '缺少 WebRTC 播放地址'
    return
  }
  try {
    const peer = new RTCPeerConnection()
    pc = peer
    peer.addTransceiver('video', { direction: 'recvonly' })
    peer.addTransceiver('audio', { direction: 'recvonly' })

    peer.ontrack = (event) => {
      if (pc !== peer) return
      if (videoRef.value && event.streams[0]) {
        videoRef.value.srcObject = event.streams[0]
        videoRef.value.volume = volume.value
        videoRef.value.play().catch(() => undefined)
        reconnecting.value = false
        reconnectAttempt.value = 0
        errorMsg.value = ''
      }
    }

    peer.onconnectionstatechange = () => {
      if (pc !== peer) return
      if (peer.connectionState === 'connected') {
        reconnecting.value = false
        reconnectAttempt.value = 0
        errorMsg.value = ''
      } else if (peer.connectionState === 'failed' || peer.connectionState === 'disconnected') {
        scheduleReconnect('WebRTC 连接中断')
      }
    }

    const offer = await peer.createOffer()
    await peer.setLocalDescription(offer)

    const resp = await fetch(webrtcUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'text/plain;charset=utf-8' },
      body: offer.sdp
    })
    const data = await resp.json()
    if (pc !== peer) return
    if (data.code !== 0 || !data.sdp) {
      throw new Error(data.msg || 'ZLM WebRTC SDP 协商失败')
    }
    await peer.setRemoteDescription(new RTCSessionDescription({ type: 'answer', sdp: data.sdp }))
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : 'WebRTC 播放失败'
    scheduleReconnect(message)
  }
}

/**
 * mpegts.js WS-FLV / HTTP-FLV 播放（优先 WS-FLV 规避浏览器 HTTP/1.1 6 路并发上限）
 */
function playFlv(flvUrl: string) {
  if (!videoRef.value) return
  if (!flvUrl) {
    errorMsg.value = '缺少 FLV 播放地址'
    return
  }
  if (!mpegts.getFeatureList().mseLivePlayback) {
    errorMsg.value = '当前浏览器不支持 MSE FLV 播放'
    return
  }
  const player = mpegts.createPlayer(
    { type: 'flv', isLive: true, url: flvUrl },
    {
      enableWorker: true,
      enableStashBuffer: false,
      stashInitialSize: 128,
      liveBufferLatencyChasing: true,
      liveBufferLatencyMaxLatency: 2.5,
      liveBufferLatencyMinRemain: 0.4
    }
  )
  flvPlayer = player
  player.attachMediaElement(videoRef.value)
  videoRef.value.volume = volume.value
  player.load()

  player.on(mpegts.Events.STATISTICS_INFO, (info: Record<string, unknown>) => {
    if (flvPlayer !== player) return
    const speed = Number(info.speed || 0)
    if (speed > 0) {
      stats.bitrateKbps = Math.round(speed * 8)
    }
    const decoded = Number(info.decodedFrames || 0)
    if (decoded >= lastDecodedFrames) {
      lastDecodedFrames = decoded
    }
  })

  player.on(mpegts.Events.ERROR, (_errType: unknown, errDetail: unknown) => {
    if (flvPlayer !== player) return
    scheduleReconnect(`FLV 播放异常 (${String(errDetail || '网络或流中断')})`)
  })

  Promise.resolve(player.play())
    .then(() => {
      if (flvPlayer === player) {
        reconnecting.value = false
        reconnectAttempt.value = 0
        errorMsg.value = ''
      }
    })
    .catch(() => undefined)
}

/**
 * 原生 HLS 播放（适配 Safari 或支持原生 m3u8 的环境）
 */
function playHls(hlsUrl: string) {
  const video = videoRef.value
  if (!video) return
  if (!hlsUrl) {
    errorMsg.value = '缺少 HLS 播放地址'
    return
  }
  if (video.canPlayType('application/vnd.apple.mpegurl')) {
    video.src = hlsUrl
    video.volume = volume.value
    video.play().catch(() => undefined)
  } else {
    errorMsg.value = '当前浏览器不支持原生 HLS，请切换 WebRTC 或 WS-FLV'
  }
}

/**
 * H.265 (HEVC) 解码兜底引擎：优先加载离线 Jessibuca WASM 软解，未部署时探测浏览器原生 HEVC MSE 自动降级
 */
async function playJessibuca(streamUrl: string) {
  if (!streamUrl) {
    errorMsg.value = '缺少 FLV 流地址，无法启动 H.265 解码'
    return
  }
  const JessibucaCtor = await loadJessibucaRuntime()
  if (JessibucaCtor && jessibucaHostRef.value) {
    jessibucaActive.value = true
    const instance = new JessibucaCtor({
      container: jessibucaHostRef.value,
      decoder: '/jessibuca/decoder.js',
      videoBuffer: 0.3,
      isResize: true,
      useMSE: true,
      useWCS: true,
      autoWasm: true,
      hasAudio: true,
      operateBtns: {
        fullscreen: false,
        screenshot: false,
        play: false,
        audio: false
      }
    })
    jessibucaPlayer = instance
    instance.on('videoInfo', (info: unknown) => {
      const vi = info as { width?: number; height?: number }
      if (vi?.width && vi?.height) {
        stats.resolution = `${vi.width}×${vi.height}`
      }
    })
    instance.on('stats', (st: unknown) => {
      const s = st as { fps?: number; kBps?: number }
      if (typeof s?.fps === 'number') stats.fps = Math.round(s.fps)
      if (typeof s?.kBps === 'number') stats.bitrateKbps = Math.round(s.kBps * 8)
    })
    instance.on('error', (err: unknown) => {
      if (jessibucaPlayer !== instance) return
      scheduleReconnect(`H.265 WASM 播放异常 (${String(err || '流中断')})`)
    })
    if (muted.value) {
      instance.mute()
    } else {
      instance.cancelMute()
      instance.setVolume(volume.value)
    }
    try {
      await instance.play(streamUrl)
      reconnecting.value = false
      reconnectAttempt.value = 0
      errorMsg.value = ''
    } catch (err: unknown) {
      scheduleReconnect(err instanceof Error ? err.message : 'H.265 WASM 播放失败')
    }
    return
  }

  // 未部署离线 /jessibuca/jessibuca.js 时，检查浏览器原生 HEVC MSE 能力并降级至 Enhanced-FLV
  jessibucaActive.value = false
  const cap = await detectHevcCapability()
  if (cap.mseHevc || cap.webCodecsHevc) {
    ElMessage.info('未检测到离线 Jessibuca WASM 包，已自动使用浏览器原生 HEVC 硬解播放')
    playFlv(streamUrl)
  } else {
    errorMsg.value = '当前浏览器不支持原生 H.265，请将 Jessibuca 离线包放入 public/jessibuca/ 目录启用 WASM 软解'
  }
}

/**
 * 指数退避自动重连
 */
function scheduleReconnect(reason: string) {
  if (isDestroyed || !props.playInfo) return
  if (reconnectAttempt.value >= maxReconnectAttempts) {
    reconnecting.value = false
    errorMsg.value = `${reason}（已重试 ${maxReconnectAttempts} 次失败）`
    return
  }
  clearReconnectTimer()
  reconnectAttempt.value += 1
  reconnecting.value = true
  errorMsg.value = ''
  const delayMs = 1500 * Math.pow(2, reconnectAttempt.value - 1)
  reconnectTimer = window.setTimeout(() => {
    if (isDestroyed || !props.playInfo) return
    startPlayback(props.playInfo)
  }, delayMs)
}

function clearReconnectTimer() {
  if (reconnectTimer !== null) {
    window.clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
}

function manualRetry(requestFreshUrl: boolean) {
  clearReconnectTimer()
  reconnectAttempt.value = 0
  reconnecting.value = false
  errorMsg.value = ''
  if (requestFreshUrl) {
    emit('retry')
  } else if (props.playInfo) {
    startPlayback(props.playInfo)
  }
}

function onProtocolCommand(cmd: string) {
  const target = cmd as PlayerProtocol
  if (mode.value === target) return
  mode.value = target
  clearReconnectTimer()
  reconnectAttempt.value = 0
  reconnecting.value = false
  if (props.playInfo) {
    startPlayback(props.playInfo)
  }
}

function cycleProtocol() {
  onProtocolCommand(nextProtocol.value)
}

function toggleMute() {
  muted.value = !muted.value
  if (jessibucaPlayer) {
    if (muted.value) {
      jessibucaPlayer.mute()
    } else {
      jessibucaPlayer.cancelMute()
      jessibucaPlayer.setVolume(volume.value)
    }
  }
  if (!muted.value) {
    if (videoRef.value) {
      videoRef.value.volume = volume.value
    }
    emit('audio-activate')
  }
}

function onVolumeInput(val: number | number[]) {
  const num = Array.isArray(val) ? val[0] : val
  volume.value = Math.max(0, Math.min(1, num / 100))
  if (videoRef.value) {
    videoRef.value.volume = volume.value
  }
  if (jessibucaPlayer) {
    jessibucaPlayer.setVolume(volume.value)
    if (volume.value === 0) jessibucaPlayer.mute()
    else jessibucaPlayer.cancelMute()
  }
  if (volume.value > 0 && muted.value) {
    muted.value = false
    emit('audio-activate')
  } else if (volume.value === 0) {
    muted.value = true
  }
}

function cycleFitMode() {
  if (fitMode.value === 'contain') fitMode.value = 'fill'
  else if (fitMode.value === 'fill') fitMode.value = 'cover'
  else fitMode.value = 'contain'
}

// ---------- 电子放大 ----------
function toggleZoomMode() {
  zoomEnabled.value = !zoomEnabled.value
  if (!zoomEnabled.value) {
    resetZoom()
  } else if (zoomScale.value <= 1) {
    zoomScale.value = 1.5
  }
}

function resetZoom() {
  zoomScale.value = 1
  panX.value = 0
  panY.value = 0
}

function onWheelZoom(e: WheelEvent) {
  if (!zoomEnabled.value || !props.playInfo) return
  e.preventDefault()
  const delta = e.deltaY < 0 ? 0.25 : -0.25
  const next = Math.max(1, Math.min(4, Number((zoomScale.value + delta).toFixed(2))))
  zoomScale.value = next
  if (next === 1) {
    panX.value = 0
    panY.value = 0
  }
}

function onPanStart(e: MouseEvent) {
  if (!zoomEnabled.value || zoomScale.value <= 1 || e.button !== 0) return
  e.preventDefault()
  panning = true
  panStartX = e.clientX
  panStartY = e.clientY
  originPanX = panX.value
  originPanY = panY.value
  window.addEventListener('mousemove', onPanMove)
  window.addEventListener('mouseup', onPanEnd)
}

function onPanMove(e: MouseEvent) {
  if (!panning) return
  const rect = containerRef.value?.getBoundingClientRect()
  const maxX = rect ? ((zoomScale.value - 1) * rect.width) / 2 : 240
  const maxY = rect ? ((zoomScale.value - 1) * rect.height) / 2 : 160
  panX.value = Math.max(-maxX, Math.min(maxX, originPanX + (e.clientX - panStartX)))
  panY.value = Math.max(-maxY, Math.min(maxY, originPanY + (e.clientY - panStartY)))
}

function onPanEnd() {
  panning = false
  window.removeEventListener('mousemove', onPanMove)
  window.removeEventListener('mouseup', onPanEnd)
}

function onContainerDblClick() {
  if (zoomEnabled.value && zoomScale.value > 1.01) {
    resetZoom()
    return
  }
  emit('dblclick-pane')
}

// ---------- 拖拽上墙 / 交换窗格 ----------
function onDragStart(e: DragEvent) {
  if (!props.draggablePane || props.paneIndex === undefined) return
  e.dataTransfer?.setData('application/gb-pane-index', String(props.paneIndex))
}

function onDragOver(e: DragEvent) {
  if (!e.dataTransfer) return
  const types = Array.from(e.dataTransfer.types || [])
  if (types.includes('application/gb-channel') || types.includes('application/gb-pane-index')) {
    isDragOver.value = true
  }
}

function onDrop(e: DragEvent) {
  isDragOver.value = false
  const channelRaw = e.dataTransfer?.getData('application/gb-channel')
  if (channelRaw) {
    try {
      const payload = JSON.parse(channelRaw)
      if (payload.deviceId && payload.channelId) {
        emit('drop-channel', payload)
      }
    } catch {
      // ignore invalid payload
    }
    return
  }
  const fromPaneRaw = e.dataTransfer?.getData('application/gb-pane-index')
  if (fromPaneRaw !== undefined && fromPaneRaw !== '') {
    const fromIdx = Number(fromPaneRaw)
    if (!Number.isNaN(fromIdx) && fromIdx !== props.paneIndex) {
      emit('swap-pane', fromIdx)
    }
  }
}

// ---------- 本地录像 (MediaRecorder) ----------
function toggleLocalRecord() {
  if (localRecording.value) {
    stopLocalRecord(true)
  } else {
    startLocalRecord()
  }
}

function startLocalRecord() {
  const video = videoRef.value as (HTMLVideoElement & { captureStream?: () => MediaStream }) | null
  if (!video || video.videoWidth === 0) {
    ElMessage.warning('请等待视频出画后再开始本地录像')
    return
  }
  const stream = (video.srcObject as MediaStream | null) || video.captureStream?.()
  if (!stream) {
    ElMessage.warning('当前浏览器不支持 captureStream 本地录制')
    return
  }
  if (typeof MediaRecorder === 'undefined') {
    ElMessage.warning('当前浏览器不支持 MediaRecorder')
    return
  }
  try {
    const mimeCandidates = ['video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus', 'video/webm']
    const mimeType = mimeCandidates.find((m) => MediaRecorder.isTypeSupported(m)) || ''
    recordedChunks = []
    mediaRecorder = mimeType ? new MediaRecorder(stream, { mimeType }) : new MediaRecorder(stream)
    mediaRecorder.ondataavailable = (ev) => {
      if (ev.data && ev.data.size > 0) {
        recordedChunks.push(ev.data)
      }
    }
    mediaRecorder.start(1000)
    localRecording.value = true
    localRecSec.value = 0
    localRecTimer = window.setInterval(() => {
      localRecSec.value += 1
    }, 1000)
    ElMessage.success('已开始本地录制，点击「停录」保存文件')
  } catch (err: unknown) {
    ElMessage.error(err instanceof Error ? `本地录制启动失败：${err.message}` : '本地录制启动失败')
  }
}

function stopLocalRecord(saveFile: boolean) {
  if (localRecTimer !== null) {
    window.clearInterval(localRecTimer)
    localRecTimer = null
  }
  if (!mediaRecorder) {
    localRecording.value = false
    return
  }
  const rec = mediaRecorder
  mediaRecorder = null
  localRecording.value = false

  if (saveFile) {
    rec.onstop = () => {
      if (recordedChunks.length === 0) return
      const blob = new Blob(recordedChunks, { type: 'video/webm' })
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `${props.playInfo?.streamId || 'record'}_${Date.now()}.webm`
      a.click()
      setTimeout(() => URL.revokeObjectURL(url), 5000)
      recordedChunks = []
      ElMessage.success('本地录像已保存下载')
    }
  } else {
    recordedChunks = []
  }
  try {
    if (rec.state !== 'inactive') {
      rec.stop()
    }
  } catch {
    // ignore
  }
}

// ---------- 截图 / 更多 / 复制 ----------
function captureSnapshot() {
  if (jessibucaPlayer && jessibucaActive.value) {
    jessibucaPlayer.screenshot(`${props.playInfo?.streamId || 'snapshot'}_${Date.now()}`, 'png', 0.92, 'download')
    ElMessage.success('已保存本地截图')
    return
  }
  const video = videoRef.value
  if (!video || video.videoWidth === 0) {
    ElMessage.warning('当前画面尚未加载完成')
    return
  }
  const canvas = document.createElement('canvas')
  canvas.width = video.videoWidth
  canvas.height = video.videoHeight
  const ctx = canvas.getContext('2d')
  if (!ctx) return
  ctx.drawImage(video, 0, 0, canvas.width, canvas.height)
  const link = document.createElement('a')
  link.href = canvas.toDataURL('image/png')
  link.download = `${props.playInfo?.streamId || 'snapshot'}_${Date.now()}.png`
  link.click()
  ElMessage.success('已保存本地截图')
}

function onMoreCommand(cmd: string) {
  if (cmd === 'device-snapshot') {
    emit('device-snapshot')
  } else if (cmd === 'copy-urls') {
    urlDialogVisible.value = true
  } else if (cmd === 'fullscreen') {
    toggleFullscreen()
  }
}

async function copyText(text: string) {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.warning('浏览器限制剪贴板写入，请手动选中复制')
  }
}

function toggleFullscreen() {
  if (!containerRef.value) return
  if (document.fullscreenElement) {
    document.exitFullscreen().catch(() => undefined)
  } else {
    containerRef.value.requestFullscreen().catch(() => undefined)
  }
}

// ---------- 监控定时器（统计信息 + FLV 追帧） ----------
function resetStats() {
  stats.resolution = '-'
  stats.fps = 0
  stats.bitrateKbps = 0
  stats.bufferSec = '0.0'
  stats.dropped = 0
  lastBytesReceived = 0
  lastStatsTimestamp = 0
  lastDecodedFrames = 0
}

function startMonitors() {
  stopMonitors()

  statsTimer = window.setInterval(async () => {
    const video = videoRef.value
    if (!video) return
    if (video.videoWidth > 0 && video.videoHeight > 0) {
      stats.resolution = `${video.videoWidth}×${video.videoHeight}`
    }

    // 缓冲时长
    if (video.buffered && video.buffered.length > 0) {
      const end = video.buffered.end(video.buffered.length - 1)
      const diff = Math.max(0, end - video.currentTime)
      stats.bufferSec = diff.toFixed(1)
    } else {
      stats.bufferSec = '0.0'
    }

    if (mode.value === 'webrtc' && pc) {
      try {
        const report = await pc.getStats()
        report.forEach((item) => {
          if (item.type === 'inbound-rtp' && item.kind === 'video') {
            if (typeof item.framesPerSecond === 'number') {
              stats.fps = Math.round(item.framesPerSecond)
            }
            if (typeof item.packetsLost === 'number') {
              stats.dropped = item.packetsLost
            }
            if (typeof item.bytesReceived === 'number' && typeof item.timestamp === 'number') {
              if (lastStatsTimestamp > 0 && item.timestamp > lastStatsTimestamp) {
                const deltaBytes = item.bytesReceived - lastBytesReceived
                const deltaSec = (item.timestamp - lastStatsTimestamp) / 1000
                if (deltaSec > 0 && deltaBytes >= 0) {
                  stats.bitrateKbps = Math.round((deltaBytes * 8) / deltaSec / 1000)
                }
              }
              lastBytesReceived = item.bytesReceived
              lastStatsTimestamp = item.timestamp
            }
          }
        })
      } catch {
        // ignore stats error
      }
    } else if (typeof video.getVideoPlaybackQuality === 'function') {
      const q = video.getVideoPlaybackQuality()
      stats.dropped = q.droppedVideoFrames || 0
      const now = performance.now()
      if (lastStatsTimestamp > 0 && now > lastStatsTimestamp) {
        const df = q.totalVideoFrames - lastDecodedFrames
        const dt = (now - lastStatsTimestamp) / 1000
        if (df >= 0 && dt > 0.2) {
          stats.fps = Math.round(df / dt)
        }
      }
      lastDecodedFrames = q.totalVideoFrames
      lastStatsTimestamp = now
    }
  }, 1200)

  // FLV 直播延迟追帧保护：缓冲超过 2.8s 时自动跳至最新帧附近
  chaseTimer = window.setInterval(() => {
    if (mode.value !== 'ws-flv' && mode.value !== 'http-flv') return
    const video = videoRef.value
    if (!video || !video.buffered || video.buffered.length === 0 || video.paused) return
    const end = video.buffered.end(video.buffered.length - 1)
    if (end - video.currentTime > 2.8) {
      video.currentTime = Math.max(0, end - 0.35)
    }
  }, 3000)
}

function stopMonitors() {
  if (statsTimer !== null) {
    window.clearInterval(statsTimer)
    statsTimer = null
  }
  if (chaseTimer !== null) {
    window.clearInterval(chaseTimer)
    chaseTimer = null
  }
}

function destroyPlayer() {
  stopMonitors()
  if (jessibucaPlayer) {
    try {
      jessibucaPlayer.destroy()
    } catch {
      // ignore
    }
    jessibucaPlayer = null
  }
  jessibucaActive.value = false
  if (pc) {
    pc.onconnectionstatechange = null
    pc.ontrack = null
    pc.close()
    pc = null
  }
  if (flvPlayer) {
    try {
      flvPlayer.pause()
      flvPlayer.unload()
      flvPlayer.detachMediaElement()
      flvPlayer.destroy()
    } catch {
      // ignore
    }
    flvPlayer = null
  }
  if (videoRef.value) {
    videoRef.value.srcObject = null
    videoRef.value.removeAttribute('src')
    videoRef.value.load()
  }
}

onBeforeUnmount(() => {
  isDestroyed = true
  onPanEnd()
  stopLocalRecord(false)
  clearReconnectTimer()
  destroyPlayer()
})
</script>

<style scoped>
.gb-player {
  position: relative;
  width: 100%;
  height: 100%;
  background: #020617;
  border: 1px solid #1e293b;
  border-radius: 4px;
  overflow: hidden;
  user-select: none;
  transition: border-color 0.15s, box-shadow 0.15s;
}

.gb-player.is-active {
  border-color: #38bdf8;
  box-shadow: 0 0 0 1px rgba(56, 189, 248, 0.55);
}

.gb-player.is-drag-over {
  border-color: #22c55e;
  box-shadow: inset 0 0 0 2px rgba(34, 197, 94, 0.65);
}

.gb-player.is-zooming {
  cursor: grab;
}

.gb-video-stage {
  width: 100%;
  height: 100%;
  transition: transform 0.08s linear;
}

.gb-video {
  width: 100%;
  height: 100%;
  background: #000;
  display: block;
}

.gb-jessibuca-host {
  width: 100%;
  height: 100%;
  background: #000;
}

.gb-watermark-layer {
  position: absolute;
  inset: 0;
  pointer-events: none;
  background-repeat: repeat;
  z-index: 2;
}

.gb-empty,
.gb-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: #64748b;
  font-size: 12.5px;
  background: rgba(2, 6, 23, 0.86);
  z-index: 4;
}

.gb-pane-num {
  font-size: 11px;
  color: #475569;
  padding: 1px 7px;
  border-radius: 10px;
  border: 1px solid #1e293b;
}

.gb-error {
  color: #f87171;
  padding: 14px;
  text-align: center;
}

.gb-error-text {
  max-width: 90%;
  word-break: break-word;
}

.gb-error-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: center;
}

.gb-header-bar {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  padding: 4px 8px;
  background: linear-gradient(180deg, rgba(2, 6, 23, 0.88), transparent);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  z-index: 5;
  pointer-events: none;
}

.gb-header-left,
.gb-header-right {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
}

.gb-index-pill {
  background: rgba(15, 23, 42, 0.85);
  color: #94a3b8;
  border: 1px solid #334155;
  border-radius: 3px;
  font-size: 10px;
  padding: 0 4px;
  flex-shrink: 0;
}

.gb-title {
  color: #e2e8f0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.gb-badge {
  background: rgba(56, 189, 248, 0.18);
  color: #38bdf8;
  border: 1px solid rgba(56, 189, 248, 0.4);
  padding: 0 5px;
  border-radius: 3px;
  font-size: 10.5px;
  flex-shrink: 0;
}

.stream-badge {
  background: rgba(16, 185, 129, 0.18);
  color: #34d399;
  border-color: rgba(16, 185, 129, 0.4);
}

.gb-rec-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 0 5px;
  border-radius: 3px;
  font-size: 10.5px;
  background: rgba(239, 68, 68, 0.25);
  color: #fca5a5;
  border: 1px solid rgba(239, 68, 68, 0.5);
  flex-shrink: 0;
}

.gb-rec-pill.local {
  background: rgba(245, 158, 11, 0.25);
  color: #fcd34d;
  border-color: rgba(245, 158, 11, 0.5);
}

.rec-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #ef4444;
  animation: blink 1.1s infinite;
}

@keyframes blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.2; }
}

.gb-zoom-pill {
  background: rgba(99, 102, 241, 0.28);
  color: #c7d2fe;
  border: 1px solid rgba(99, 102, 241, 0.5);
  border-radius: 3px;
  font-size: 10.5px;
  padding: 0 4px;
  flex-shrink: 0;
}

.gb-stats-overlay {
  position: absolute;
  top: 28px;
  left: 8px;
  background: rgba(2, 6, 23, 0.82);
  border: 1px solid rgba(56, 189, 248, 0.35);
  border-radius: 5px;
  padding: 6px 9px;
  font-size: 11px;
  color: #cbd5e1;
  z-index: 6;
  min-width: 155px;
  backdrop-filter: blur(4px);
}

.stats-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  line-height: 1.6;
}

.stats-row span {
  color: #94a3b8;
}

.stats-row b {
  color: #38bdf8;
  font-weight: 500;
}

.gb-control-bar {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 5px 8px;
  background: linear-gradient(0deg, rgba(2, 6, 23, 0.94), rgba(2, 6, 23, 0.45), transparent);
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  opacity: 0;
  transition: opacity 0.2s;
  z-index: 6;
}

.gb-player:hover .gb-control-bar,
.gb-player.is-active .gb-control-bar {
  opacity: 1;
}

.gb-bar-left,
.gb-bar-right {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.bar-btn {
  color: #e2e8f0;
  font-size: 11.5px;
  padding: 2px 3px;
}

.bar-btn:hover {
  color: #38bdf8;
}

.volume-pop {
  padding: 2px 6px;
}

.url-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.url-item-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}

.url-label {
  font-size: 12px;
  color: #94a3b8;
  font-weight: 600;
}
</style>
