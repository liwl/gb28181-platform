<template>
  <div class="talk-box">
    <div class="talk-status-row">
      <span class="talk-dot" :class="{ active: talking, muted: micMuted }" />
      <span class="talk-status-text">
        {{ talking ? (micMuted ? '对讲中（已静音）' : '实时喊话/对讲中') : '待机（支持 WebRTC 推流）' }}
      </span>
    </div>

    <!-- 麦克风实时音量电平条 -->
    <div v-if="talking" class="meter-track">
      <div class="meter-fill" :style="{ width: `${micLevel}%` }" />
    </div>

    <div class="talk-actions">
      <el-button
        v-if="!talking"
        size="small"
        type="warning"
        plain
        style="flex: 1"
        :loading="connecting"
        :disabled="disabled"
        @click="startTalk"
      >
        开始语音对讲
      </el-button>
      <template v-else>
        <el-button size="small" :type="micMuted ? 'info' : 'primary'" plain @click="toggleMicMute">
          {{ micMuted ? '取消静音' : '静音麦' }}
        </el-button>
        <el-button size="small" type="danger" @click="stopTalk">结束对讲</el-button>
      </template>
    </div>

    <div v-if="statusNote" class="talk-note">{{ statusNote }}</div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { controlApi } from '@/api/gb'

const props = defineProps<{
  deviceId: string
  channelId: string
  disabled?: boolean
}>()

const connecting = ref(false)
const talking = ref(false)
const micMuted = ref(false)
const micLevel = ref(0)
const statusNote = ref('')

let localStream: MediaStream | null = null
let pushPc: RTCPeerConnection | null = null
let audioCtx: AudioContext | null = null
let meterRaf: number | null = null

watch(
  () => `${props.deviceId}:${props.channelId}`,
  () => {
    if (talking.value) {
      stopTalk()
    }
  }
)

async function startTalk() {
  if (!props.deviceId || !props.channelId) {
    ElMessage.warning('请先选中正在播放的通道窗格')
    return
  }
  connecting.value = true
  statusNote.value = ''

  try {
    // 1. 请求后端下发 GB28181 Broadcast 信令并获取 ZLM WebRTC Push 推流地址
    const session = await controlApi.startBroadcastTalk(props.deviceId, props.channelId)

    // 2. 检查浏览器麦克风 API（非 HTTPS / 本地安全上下文可能不可用）
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      statusNote.value = '已下发国标 Broadcast 通知（当前非 HTTPS 环境，无法采集浏览器麦克风）'
      ElMessage.warning(statusNote.value)
      return
    }

    localStream = await navigator.mediaDevices.getUserMedia({
      audio: {
        echoCancellation: true,
        noiseSuppression: true,
        autoGainControl: true
      },
      video: false
    })

    // 3. 建立 sendonly WebRTC 连接向 ZLM 推送音频流
    pushPc = new RTCPeerConnection()
    localStream.getAudioTracks().forEach((track) => {
      pushPc?.addTrack(track, localStream!)
    })

    const offer = await pushPc.createOffer()
    await pushPc.setLocalDescription(offer)

    const resp = await fetch(session.webrtcPushUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'text/plain;charset=utf-8' },
      body: offer.sdp
    })
    const data = await resp.json()
    if (data.code !== 0 || !data.sdp) {
      throw new Error(data.msg || 'ZLM WebRTC 音频推流 SDP 协商失败')
    }
    await pushPc.setRemoteDescription(new RTCSessionDescription({ type: 'answer', sdp: data.sdp }))

    startMicMeter(localStream)
    talking.value = true
    micMuted.value = false
    statusNote.value = `推流通道：${session.streamId}`
    ElMessage.success('已建立语音对讲通道，可直接对着麦克风喊话')
  } catch (err: unknown) {
    cleanupAudioResources()
    const msg = err instanceof Error ? err.message : '启动语音对讲失败'
    statusNote.value = msg
    ElMessage.error(msg)
  } finally {
    connecting.value = false
  }
}

function toggleMicMute() {
  if (!localStream) return
  micMuted.value = !micMuted.value
  localStream.getAudioTracks().forEach((t) => {
    t.enabled = !micMuted.value
  })
}

async function stopTalk() {
  const wasTalking = talking.value
  cleanupAudioResources()
  talking.value = false
  micMuted.value = false
  micLevel.value = 0
  if (wasTalking && props.deviceId && props.channelId) {
    await controlApi.stopBroadcastTalk(props.deviceId, props.channelId).catch(() => undefined)
    statusNote.value = '语音对讲已结束'
  }
}

function startMicMeter(stream: MediaStream) {
  try {
    const AudioCtxCtor = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext
    audioCtx = new AudioCtxCtor()
    const source = audioCtx.createMediaStreamSource(stream)
    const analyser = audioCtx.createAnalyser()
    analyser.fftSize = 256
    source.connect(analyser)
    const buf = new Uint8Array(analyser.frequencyBinCount)

    const tick = () => {
      analyser.getByteFrequencyData(buf)
      let sum = 0
      for (let i = 0; i < buf.length; i++) sum += buf[i]
      const avg = sum / buf.length
      micLevel.value = micMuted.value ? 0 : Math.min(100, Math.round(avg * 1.8))
      meterRaf = requestAnimationFrame(tick)
    }
    tick()
  } catch {
    // 忽略低版本浏览器 AudioContext 限制
  }
}

function cleanupAudioResources() {
  if (meterRaf !== null) {
    cancelAnimationFrame(meterRaf)
    meterRaf = null
  }
  if (audioCtx) {
    audioCtx.close().catch(() => undefined)
    audioCtx = null
  }
  if (pushPc) {
    pushPc.close()
    pushPc = null
  }
  if (localStream) {
    localStream.getTracks().forEach((t) => t.stop())
    localStream = null
  }
}

onBeforeUnmount(() => {
  stopTalk()
})
</script>

<style scoped>
.talk-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.talk-status-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11.5px;
  color: #94a3b8;
}

.talk-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #475569;
  flex-shrink: 0;
}

.talk-dot.active {
  background: #22c55e;
  box-shadow: 0 0 8px #22c55e;
}

.talk-dot.active.muted {
  background: #f59e0b;
  box-shadow: 0 0 8px #f59e0b;
}

.meter-track {
  height: 6px;
  background: #1e293b;
  border-radius: 3px;
  overflow: hidden;
}

.meter-fill {
  height: 100%;
  background: linear-gradient(90deg, #22c55e, #38bdf8, #f59e0b);
  transition: width 0.08s linear;
}

.talk-actions {
  display: flex;
  gap: 6px;
}

.talk-note {
  font-size: 11px;
  color: #64748b;
  word-break: break-all;
  line-height: 1.4;
}
</style>
