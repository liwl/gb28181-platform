<template>
  <div class="timeline-wrapper">
    <div class="timeline-header">
      <div class="tl-left">
        <span>融合录像时间轴（点击有录像区域定位回放）</span>
        <span class="legend"><i class="lg-dot dev" />设备端录像</span>
        <span class="legend"><i class="lg-dot cloud" />云端 MP4</span>
        <span class="legend"><i class="lg-dot alarm" />告警录像</span>
      </div>
      <span class="hover-time">{{ hoverLabel || '00:00:00' }}</span>
    </div>
    <canvas
      ref="canvasRef"
      class="timeline-canvas"
      @mousemove="onMouseMove"
      @mouseleave="hoverLabel = ''"
      @click="onClick"
    />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import type { GbRecordItem } from '@/api/gb'

const props = defineProps<{
  dateStr: string
  records: GbRecordItem[]
  currentSec?: number
}>()

const emit = defineEmits<{
  (e: 'seek', payload: { startEpochSec: number; endEpochSec: number; matchedItem?: GbRecordItem }): void
}>()

const canvasRef = ref<HTMLCanvasElement | null>(null)
const hoverLabel = ref('')

const DAY_SECONDS = 86400

function getDayStartEpoch(): number {
  return Math.floor(new Date(`${props.dateStr}T00:00:00`).getTime() / 1000)
}

function draw() {
  const canvas = canvasRef.value
  if (!canvas) return
  const width = canvas.clientWidth || 800
  const height = 68
  canvas.width = width
  canvas.height = height
  const ctx = canvas.getContext('2d')
  if (!ctx) return

  ctx.fillStyle = '#0f172a'
  ctx.fillRect(0, 0, width, height)

  const dayStart = getDayStartEpoch()
  // 双轨道绘制：上轨(y=8..22)设备端录像，下轨(y=25..39)云端 MP4 录像，清晰不重叠
  for (const r of props.records) {
    if (!r.startEpochSec || !r.endEpochSec) continue
    const s = Math.max(0, r.startEpochSec - dayStart)
    const e = Math.min(DAY_SECONDS, r.endEpochSec - dayStart)
    if (e <= s) continue
    const x1 = (s / DAY_SECONDS) * width
    const x2 = Math.max(x1 + 2, (e / DAY_SECONDS) * width)
    const isCloud = r.source === 'CLOUD'
    const isAlarm = (r.recordType || '').toLowerCase().includes('alarm')
    ctx.fillStyle = isAlarm ? '#f97316' : isCloud ? '#10b981' : '#0ea5e9'
    ctx.fillRect(x1, isCloud ? 24 : 9, x2 - x1, 13)
  }

  // 绘制 24 小时刻度
  ctx.strokeStyle = '#334155'
  ctx.fillStyle = '#94a3b8'
  ctx.font = '11px monospace'
  for (let h = 0; h <= 24; h++) {
    const x = (h / 24) * width
    ctx.beginPath()
    ctx.moveTo(x, 42)
    ctx.lineTo(x, h % 2 === 0 ? 52 : 47)
    ctx.stroke()
    if (h % 2 === 0 && h < 24) {
      ctx.fillText(`${String(h).padStart(2, '0')}:00`, x + 2, 64)
    }
  }

  // 当前播放指针
  if (props.currentSec !== undefined && props.currentSec >= 0) {
    const px = (Math.min(DAY_SECONDS, props.currentSec) / DAY_SECONDS) * width
    ctx.strokeStyle = '#ef4444'
    ctx.lineWidth = 2
    ctx.beginPath()
    ctx.moveTo(px, 0)
    ctx.lineTo(px, height)
    ctx.stroke()
  }
}

function getSecFromEvent(e: MouseEvent): number {
  const canvas = canvasRef.value
  if (!canvas) return 0
  const rect = canvas.getBoundingClientRect()
  const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width))
  return Math.floor(ratio * DAY_SECONDS)
}

function formatSec(sec: number): string {
  const h = Math.floor(sec / 3600)
  const m = Math.floor((sec % 3600) / 60)
  const s = sec % 60
  return [h, m, s].map((v) => String(v).padStart(2, '0')).join(':')
}

function onMouseMove(e: MouseEvent) {
  hoverLabel.value = `${props.dateStr} ${formatSec(getSecFromEvent(e))}`
}

function onClick(e: MouseEvent) {
  const sec = getSecFromEvent(e)
  const dayStart = getDayStartEpoch()
  const clickedEpoch = dayStart + sec
  const matched = props.records.find(
    (r) => r.startEpochSec && r.endEpochSec && clickedEpoch >= r.startEpochSec && clickedEpoch <= r.endEpochSec
  )
  const endEpoch = matched?.endEpochSec || dayStart + DAY_SECONDS - 1
  emit('seek', { startEpochSec: clickedEpoch, endEpochSec: endEpoch, matchedItem: matched })
}

watch(() => [props.dateStr, props.records, props.currentSec], draw, { deep: true })
onMounted(draw)
</script>

<style scoped>
.timeline-wrapper {
  background: #0f172a;
  border: 1px solid #1e293b;
  border-radius: 6px;
  padding: 8px 10px;
}

.timeline-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
  color: #94a3b8;
  margin-bottom: 6px;
}

.tl-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.legend {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
}

.lg-dot {
  width: 10px;
  height: 6px;
  border-radius: 2px;
  display: inline-block;
}

.lg-dot.dev { background: #0ea5e9; }
.lg-dot.cloud { background: #10b981; }
.lg-dot.alarm { background: #f97316; }

.hover-time {
  color: #38bdf8;
  font-family: monospace;
}

.timeline-canvas {
  width: 100%;
  height: 68px;
  cursor: pointer;
  display: block;
}
</style>
