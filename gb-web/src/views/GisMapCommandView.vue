<template>
  <div class="map-page">
    <!-- 顶部指挥工具栏 -->
    <div class="map-toolbar">
      <div class="tb-group">
        <el-select v-model="selectedLayerId" size="small" style="width: 210px" @change="onLayerChange">
          <el-option
            v-for="l in layers"
            :key="l.id"
            :label="`${l.layerName} (${l.layerType === 'FLOOR_PLAN' ? '平面图' : '离线GIS'})`"
            :value="l.id!"
          />
        </el-select>
        <el-button size="small" type="primary" plain @click="openLayerDialog()">+ 新增图层/楼层</el-button>
        <el-button v-if="currentLayer" size="small" plain @click="openLayerDialog(currentLayer)">图层配置</el-button>

        <el-divider direction="vertical" />

        <el-radio-group v-model="interactMode" size="small">
          <el-radio-button value="browse">漫游/点播</el-radio-button>
          <el-radio-button value="pick">点击标点</el-radio-button>
          <el-radio-button value="box">拉框批量上墙</el-radio-button>
        </el-radio-group>

        <el-checkbox v-model="showFov" size="small">显示可视域扇形</el-checkbox>
      </div>

      <div class="tb-group">
        <el-select
          v-model="trackDeviceId"
          size="small"
          placeholder="单兵/车载 GPS 轨迹"
          clearable
          style="width: 190px"
        >
          <el-option
            v-for="d in deviceTree"
            :key="d.deviceId"
            :label="d.deviceName || d.deviceId"
            :value="d.deviceId"
          />
        </el-select>
        <el-button size="small" plain :disabled="!trackDeviceId" @click="subscribePosition">订阅位置</el-button>
        <el-button size="small" type="success" plain :disabled="!trackDeviceId" @click="loadTracks">加载轨迹</el-button>
        <el-button size="small" plain :disabled="!trackDeviceId" @click="simulateTrackPoint" title="模拟写入一个移动轨迹点用于现场演示">
          模拟轨迹点
        </el-button>
      </div>
    </div>

    <div class="map-body">
      <!-- 左侧已标注/待标注点位栏 -->
      <div class="map-side">
        <div class="side-head">
          <span>当前图层点位 ({{ markers.length }})</span>
          <el-button link type="primary" size="small" @click="loadMarkers">刷新</el-button>
        </div>
        <div class="marker-list">
          <div
            v-for="m in markers"
            :key="m.id"
            class="marker-row"
            :class="{ active: activeMarker?.id === m.id }"
            @click="focusAndPreviewMarker(m)"
          >
            <span class="dot" :class="m.onlineStatus === 1 ? 'on' : 'off'" />
            <div class="mk-meta">
              <div class="mk-name">{{ m.markerName }}</div>
              <div class="mk-sub">
                {{ currentLayer?.layerType === 'FLOOR_PLAN'
                  ? `坐标 ${m.posX ?? 50}%, ${m.posY ?? 50}%`
                  : `${Number(m.lng || 0).toFixed(4)}, ${Number(m.lat || 0).toFixed(4)}` }}
              </div>
            </div>
            <el-button link type="danger" size="small" @click.stop="deleteMarker(m)">删</el-button>
          </div>
          <el-empty v-if="markers.length === 0" description="切换「点击标点」后点击右侧地图添加点位" :image-size="52" />
        </div>
      </div>

      <!-- 中间离线 GIS / 室内平面图画布 -->
      <div
        ref="stageRef"
        class="map-stage"
        :class="`mode-${interactMode}`"
        @mousedown="onStageMouseDown"
        @mousemove="onStageMouseMove"
        @mouseup="onStageMouseUp"
        @click="onStageClick"
      >
        <!-- 底图层：平面图图片 或 离线瓦片/深色指挥网格 -->
        <img
          v-if="currentLayer?.layerType === 'FLOOR_PLAN' && currentLayer.imageUrl"
          :src="currentLayer.imageUrl"
          class="floor-bg"
          alt="室内楼层平面图"
        />
        <div v-else class="gis-grid-bg">
          <!-- 若配置了离线 XYZ 瓦片模板则渲染 3x3 瓦片背景 -->
          <div v-if="offlineTileUrls.length > 0" class="tile-mosaic">
            <img
              v-for="(tUrl, i) in offlineTileUrls"
              :key="i"
              :src="tUrl"
              class="tile-img"
              alt=""
              @error="($event.target as HTMLImageElement).style.opacity = '0'"
            />
          </div>
          <div class="coord-hud">
            <span>{{ currentLayer?.layerType === 'FLOOR_PLAN' ? '室内平面图坐标模式 (0~100%)' : '离线 GIS 经纬指挥网' }}</span>
            <span>中心：{{ Number(currentLayer?.centerLng || 116.3974).toFixed(5) }}, {{ Number(currentLayer?.centerLat || 39.9092).toFixed(5) }} · Z{{ currentLayer?.zoomLevel || 15 }}</span>
          </div>
        </div>

        <!-- SVG 覆盖层：可视域扇形 + GPS 移动轨迹折线 -->
        <svg class="map-svg-layer" viewBox="0 0 1000 600" preserveAspectRatio="none">
          <!-- GPS 移动轨迹折线 -->
          <polyline
            v-if="trackSvgPoints"
            :points="trackSvgPoints"
            fill="none"
            stroke="#f59e0b"
            stroke-width="3"
            stroke-dasharray="6,4"
          />
          <circle
            v-for="(pt, idx) in trackPlotCoords"
            :key="idx"
            :cx="pt.x * 10"
            :cy="pt.y * 6"
            :r="idx === trackPlotCoords.length - 1 ? 6 : 3"
            :fill="idx === trackPlotCoords.length - 1 ? '#ef4444' : '#f59e0b'"
          />

          <!-- 摄像头可视域扇形 -->
          <g v-if="showFov">
            <path
              v-for="m in plottedMarkers"
              :key="`fov-${m.id}`"
              :d="buildFovPath(m.px * 10, m.py * 6, m.azimuth || 0, m.fov || 60)"
              :fill="m.onlineStatus === 1 ? 'rgba(56, 189, 248, 0.2)' : 'rgba(100, 116, 139, 0.14)'"
              :stroke="m.onlineStatus === 1 ? 'rgba(56, 189, 248, 0.55)' : 'rgba(100, 116, 139, 0.3)'"
              stroke-width="1"
            />
          </g>
        </svg>

        <!-- 摄像头点位图标 -->
        <div
          v-for="m in plottedMarkers"
          :key="m.id"
          class="map-pin"
          :class="{
            online: m.onlineStatus === 1,
            selected: activeMarker?.id === m.id
          }"
          :style="{ left: `${m.px}%`, top: `${m.py}%` }"
          @click.stop="focusAndPreviewMarker(m)"
        >
          <div class="pin-circle">
            <el-icon :size="14"><VideoCamera /></el-icon>
          </div>
          <div class="pin-label">{{ m.markerName }}</div>
        </div>

        <!-- 拉框选择矩形 -->
        <div
          v-if="selectionBox.active"
          class="box-selector"
          :style="{
            left: `${selectionBox.left}px`,
            top: `${selectionBox.top}px`,
            width: `${selectionBox.width}px`,
            height: `${selectionBox.height}px`
          }"
        />
      </div>
    </div>

    <!-- 点击点位实时预览弹窗 -->
    <el-dialog
      v-model="previewVisible"
      :title="`地图点位联动预览 - ${activeMarker?.markerName || ''}`"
      width="780px"
      @close="stopMapPreview"
    >
      <div style="height: 420px">
        <GbVideoPlayer
          :play-info="previewPlayInfo"
          :loading="previewLoading"
          :title="activeMarker?.markerName || activeMarker?.channelId"
          :show-extra-actions="true"
          @open-playback="goPlayback"
          @close="stopMapPreview"
        />
      </div>
    </el-dialog>

    <!-- 地图拉框批量预览上墙弹窗 -->
    <el-dialog
      v-model="batchDialogVisible"
      :title="`拉框区域批量上墙预览（共命中 ${batchPanes.length} 路）`"
      width="980px"
      @close="stopBatchPreview"
    >
      <div class="batch-grid" :style="batchGridStyle">
        <div v-for="(bp, idx) in batchPanes" :key="idx" style="height: 240px">
          <GbVideoPlayer :play-info="bp.playInfo" :loading="bp.loading" :title="bp.title" />
        </div>
      </div>
    </el-dialog>

    <!-- 新增/编辑图层弹窗 -->
    <el-dialog v-model="layerDialogVisible" :title="layerForm.id ? '编辑图层' : '新增地图/平面图图层'" width="520px">
      <el-form :model="layerForm" label-width="115px" size="small">
        <el-form-item label="图层名称"><el-input v-model="layerForm.layerName" placeholder="如：园区总平面图 / 1号楼3F" /></el-form-item>
        <el-form-item label="图层类型">
          <el-radio-group v-model="layerForm.layerType">
            <el-radio value="GIS_OFFLINE">离线 GIS 瓦片地图</el-radio>
            <el-radio value="FLOOR_PLAN">室内楼层平面图</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="layerForm.layerType === 'GIS_OFFLINE'" label="离线瓦片模板">
          <el-input v-model="layerForm.tileUrl" placeholder="可选：如 /tiles/{z}/{x}/{y}.png（留空用深色指挥网格）" />
        </el-form-item>
        <el-form-item v-if="layerForm.layerType === 'FLOOR_PLAN'" label="平面图底图 URL">
          <el-input v-model="layerForm.imageUrl" placeholder="输入局域网/本地平面图 PNG/SVG 地址" />
        </el-form-item>
        <el-form-item v-if="layerForm.layerType === 'GIS_OFFLINE'" label="中心经度">
          <el-input-number v-model="layerForm.centerLng" :precision="6" :step="0.01" style="width: 100%" />
        </el-form-item>
        <el-form-item v-if="layerForm.layerType === 'GIS_OFFLINE'" label="中心纬度">
          <el-input-number v-model="layerForm.centerLat" :precision="6" :step="0.01" style="width: 100%" />
        </el-form-item>
        <el-form-item v-if="layerForm.layerType === 'GIS_OFFLINE'" label="默认缩放等级">
          <el-input-number v-model="layerForm.zoomLevel" :min="3" :max="19" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="layerForm.id" type="danger" plain @click="deleteCurrentLayer">删除图层</el-button>
        <el-button @click="layerDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveLayer">保存</el-button>
      </template>
    </el-dialog>

    <!-- 标点绑定通道弹窗 -->
    <el-dialog v-model="markerDialogVisible" title="标注摄像头点位" width="460px">
      <el-form :model="markerForm" label-width="95px" size="small">
        <el-form-item label="绑定通道">
          <el-select v-model="selectedChannelKey" filterable style="width: 100%" @change="onPickChannelForMarker">
            <el-option
              v-for="ch in flatChannels"
              :key="ch.key"
              :label="`${ch.channelName} (${ch.channelId})`"
              :value="ch.key"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="点位名称"><el-input v-model="markerForm.markerName" /></el-form-item>
        <el-form-item label="朝向角度">
          <el-slider v-model="markerForm.azimuth" :min="0" :max="359" show-input />
        </el-form-item>
        <el-form-item label="可视张角">
          <el-slider v-model="markerForm.fov" :min="20" :max="160" show-input />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="markerDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveMarker">保存点位</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import GbVideoPlayer from '@/components/GbVideoPlayer.vue'
import {
  deviceApi,
  mapApi,
  streamApi,
  type DeviceTreeNode,
  type GbMapLayer,
  type GbMapMarker,
  type GbMobilePosition,
  type PlayUrlResult
} from '@/api/gb'

const router = useRouter()
const stageRef = ref<HTMLElement | null>(null)
const layers = ref<GbMapLayer[]>([])
const selectedLayerId = ref('')
const markers = ref<GbMapMarker[]>([])
const deviceTree = ref<DeviceTreeNode[]>([])
const interactMode = ref<'browse' | 'pick' | 'box'>('browse')
const showFov = ref(true)

const activeMarker = ref<GbMapMarker | null>(null)
const previewVisible = ref(false)
const previewLoading = ref(false)
const previewPlayInfo = ref<PlayUrlResult | null>(null)

const batchDialogVisible = ref(false)
const batchPanes = ref<Array<{ title: string; loading: boolean; playInfo: PlayUrlResult | null }>>([])

const trackDeviceId = ref('')
const tracks = ref<GbMobilePosition[]>([])

const layerDialogVisible = ref(false)
const layerForm = reactive<GbMapLayer>({
  layerName: '',
  layerType: 'GIS_OFFLINE',
  tileUrl: '',
  imageUrl: '',
  centerLng: 116.397428,
  centerLat: 39.90923,
  zoomLevel: 15
})

const markerDialogVisible = ref(false)
const selectedChannelKey = ref('')
const markerForm = reactive<GbMapMarker>({
  layerId: '',
  deviceId: '',
  channelId: '',
  markerName: '',
  lng: 116.397428,
  lat: 39.90923,
  posX: 50,
  posY: 50,
  azimuth: 45,
  fov: 65
})

const selectionBox = reactive({
  active: false,
  startX: 0,
  startY: 0,
  left: 0,
  top: 0,
  width: 0,
  height: 0
})

const currentLayer = computed(() => layers.value.find((l) => l.id === selectedLayerId.value) || null)

const flatChannels = computed(() => {
  const out: Array<{ key: string; deviceId: string; channelId: string; channelName: string }> = []
  for (const d of deviceTree.value) {
    for (const c of d.channels) {
      out.push({
        key: `${d.deviceId}::${c.channelId}`,
        deviceId: d.deviceId,
        channelId: c.channelId,
        channelName: c.channelName || c.channelId
      })
    }
  }
  return out
})

// 经纬度 <-> 画布百分比映射（支持离线无网环境下精确稳定投影）
const geoSpanLng = computed(() => 0.08 / Math.pow(2, Math.max(0, (currentLayer.value?.zoomLevel || 15) - 13)))
const geoSpanLat = computed(() => 0.05 / Math.pow(2, Math.max(0, (currentLayer.value?.zoomLevel || 15) - 13)))

function geoToPercent(lng: number, lat: number): { px: number; py: number } {
  const cLng = Number(currentLayer.value?.centerLng || 116.397428)
  const cLat = Number(currentLayer.value?.centerLat || 39.90923)
  const px = 50 + ((lng - cLng) / geoSpanLng.value) * 50
  const py = 50 - ((lat - cLat) / geoSpanLat.value) * 50
  return {
    px: Math.max(2, Math.min(98, px)),
    py: Math.max(4, Math.min(96, py))
  }
}

function percentToGeo(px: number, py: number): { lng: number; lat: number } {
  const cLng = Number(currentLayer.value?.centerLng || 116.397428)
  const cLat = Number(currentLayer.value?.centerLat || 39.90923)
  return {
    lng: Number((cLng + ((px - 50) / 50) * geoSpanLng.value).toFixed(6)),
    lat: Number((cLat - ((py - 50) / 50) * geoSpanLat.value).toFixed(6))
  }
}

const offlineTileUrls = computed(() => {
  const tpl = currentLayer.value?.tileUrl?.trim()
  if (!tpl || currentLayer.value?.layerType !== 'GIS_OFFLINE') return []
  const z = currentLayer.value.zoomLevel || 15
  const lng = Number(currentLayer.value.centerLng || 116.397428)
  const lat = Number(currentLayer.value.centerLat || 39.90923)
  const n = Math.pow(2, z)
  const cx = Math.floor(((lng + 180) / 360) * n)
  const latRad = (lat * Math.PI) / 180
  const cy = Math.floor(((1 - Math.log(Math.tan(latRad) + 1 / Math.cos(latRad)) / Math.PI) / 2) * n)
  const urls: string[] = []
  for (let dy = -1; dy <= 1; dy++) {
    for (let dx = -1; dx <= 1; dx++) {
      urls.push(
        tpl.replace('{z}', String(z)).replace('{x}', String(cx + dx)).replace('{y}', String(cy + dy))
      )
    }
  }
  return urls
})

const plottedMarkers = computed(() =>
  markers.value.map((m) => {
    if (currentLayer.value?.layerType === 'FLOOR_PLAN') {
      return { ...m, px: Number(m.posX ?? 50), py: Number(m.posY ?? 50) }
    }
    const { px, py } = geoToPercent(Number(m.lng ?? 116.397428), Number(m.lat ?? 39.90923))
    return { ...m, px, py }
  })
)

const trackPlotCoords = computed(() =>
  tracks.value.map((t) => {
    const p = geoToPercent(Number(t.longitude), Number(t.latitude))
    return { x: p.px, y: p.py }
  })
)

const trackSvgPoints = computed(() =>
  trackPlotCoords.value.map((p) => `${(p.x * 10).toFixed(1)},${(p.y * 6).toFixed(1)}`).join(' ')
)

const batchGridStyle = computed(() => {
  const cols = batchPanes.value.length <= 1 ? 1 : batchPanes.value.length <= 4 ? 2 : 3
  return { gridTemplateColumns: `repeat(${cols}, 1fr)` }
})

function buildFovPath(cx: number, cy: number, azimuthDeg: number, fovDeg: number) {
  const r = 75
  const startRad = ((azimuthDeg - fovDeg / 2 - 90) * Math.PI) / 180
  const endRad = ((azimuthDeg + fovDeg / 2 - 90) * Math.PI) / 180
  const x1 = cx + r * Math.cos(startRad)
  const y1 = cy + r * Math.sin(startRad)
  const x2 = cx + r * Math.cos(endRad)
  const y2 = cy + r * Math.sin(endRad)
  const largeArc = fovDeg > 180 ? 1 : 0
  return `M ${cx} ${cy} L ${x1.toFixed(1)} ${y1.toFixed(1)} A ${r} ${r} 0 ${largeArc} 1 ${x2.toFixed(1)} ${y2.toFixed(1)} Z`
}

async function loadLayers() {
  layers.value = await mapApi.listLayers()
  if (layers.value.length > 0 && !layers.value.some((l) => l.id === selectedLayerId.value)) {
    selectedLayerId.value = layers.value[0].id!
  }
  await loadMarkers()
}

async function loadMarkers() {
  if (!selectedLayerId.value) return
  markers.value = await mapApi.listMarkers(selectedLayerId.value)
}

function onLayerChange() {
  tracks.value = []
  loadMarkers()
}

function onStageClick(e: MouseEvent) {
  if (interactMode.value !== 'pick' || !stageRef.value || !currentLayer.value?.id) return
  const rect = stageRef.value.getBoundingClientRect()
  const px = Number((((e.clientX - rect.left) / rect.width) * 100).toFixed(2))
  const py = Number((((e.clientY - rect.top) / rect.height) * 100).toFixed(2))
  const geo = percentToGeo(px, py)
  markerForm.id = undefined
  markerForm.layerId = currentLayer.value.id
  markerForm.posX = px
  markerForm.posY = py
  markerForm.lng = geo.lng
  markerForm.lat = geo.lat
  markerForm.azimuth = 45
  markerForm.fov = 65
  selectedChannelKey.value = ''
  markerForm.markerName = ''
  markerDialogVisible.value = true
}

function onStageMouseDown(e: MouseEvent) {
  if (interactMode.value !== 'box' || !stageRef.value) return
  const rect = stageRef.value.getBoundingClientRect()
  selectionBox.active = true
  selectionBox.startX = e.clientX - rect.left
  selectionBox.startY = e.clientY - rect.top
  selectionBox.left = selectionBox.startX
  selectionBox.top = selectionBox.startY
  selectionBox.width = 0
  selectionBox.height = 0
}

function onStageMouseMove(e: MouseEvent) {
  if (!selectionBox.active || !stageRef.value) return
  const rect = stageRef.value.getBoundingClientRect()
  const currX = e.clientX - rect.left
  const currY = e.clientY - rect.top
  selectionBox.left = Math.min(selectionBox.startX, currX)
  selectionBox.top = Math.min(selectionBox.startY, currY)
  selectionBox.width = Math.abs(currX - selectionBox.startX)
  selectionBox.height = Math.abs(currY - selectionBox.startY)
}

async function onStageMouseUp() {
  if (!selectionBox.active || !stageRef.value) return
  selectionBox.active = false
  if (selectionBox.width < 16 || selectionBox.height < 16) return
  const rect = stageRef.value.getBoundingClientRect()
  const minPx = (selectionBox.left / rect.width) * 100
  const maxPx = ((selectionBox.left + selectionBox.width) / rect.width) * 100
  const minPy = (selectionBox.top / rect.height) * 100
  const maxPy = ((selectionBox.top + selectionBox.height) / rect.height) * 100

  const hits = plottedMarkers.value.filter(
    (m) => m.px >= minPx && m.px <= maxPx && m.py >= minPy && m.py <= maxPy
  )
  if (hits.length === 0) {
    ElMessage.info('框选区域内未命中摄像头点位')
    return
  }
  await openBatchPreview(hits.slice(0, 9))
}

async function openBatchPreview(hits: GbMapMarker[]) {
  batchDialogVisible.value = true
  batchPanes.value = hits.map((h) => ({
    title: h.markerName,
    loading: true,
    playInfo: null
  }))
  await Promise.all(
    hits.map(async (h, idx) => {
      try {
        batchPanes.value[idx].playInfo = await streamApi.startPlay(h.deviceId, h.channelId, 1)
      } catch {
        // ignore single failure
      } finally {
        batchPanes.value[idx].loading = false
      }
    })
  )
}

async function stopBatchPreview() {
  await Promise.all(
    batchPanes.value.map((bp) => (bp.playInfo ? streamApi.stop(bp.playInfo.streamId).catch(() => undefined) : Promise.resolve()))
  )
  batchPanes.value = []
}

async function focusAndPreviewMarker(m: GbMapMarker) {
  activeMarker.value = m
  previewVisible.value = true
  previewLoading.value = true
  previewPlayInfo.value = null
  try {
    previewPlayInfo.value = await streamApi.startPlay(m.deviceId, m.channelId, 0)
  } finally {
    previewLoading.value = false
  }
}

async function stopMapPreview() {
  if (previewPlayInfo.value) {
    await streamApi.stop(previewPlayInfo.value.streamId).catch(() => undefined)
    previewPlayInfo.value = null
  }
}

function goPlayback() {
  if (!activeMarker.value) return
  router.push({
    path: '/playback',
    query: { deviceId: activeMarker.value.deviceId, channelId: activeMarker.value.channelId }
  })
}

function onPickChannelForMarker(key: string) {
  const found = flatChannels.value.find((c) => c.key === key)
  if (found) {
    markerForm.deviceId = found.deviceId
    markerForm.channelId = found.channelId
    markerForm.markerName = found.channelName
  }
}

async function saveMarker() {
  if (!markerForm.deviceId || !markerForm.channelId) {
    ElMessage.warning('请选择要绑定的通道')
    return
  }
  await mapApi.saveMarker({ ...markerForm })
  markerDialogVisible.value = false
  ElMessage.success('点位标注已保存')
  await loadMarkers()
}

async function deleteMarker(m: GbMapMarker) {
  if (!m.id) return
  await ElMessageBox.confirm(`确认删除地图点位「${m.markerName}」？`, '提示', { type: 'warning' })
  await mapApi.deleteMarker(m.id)
  await loadMarkers()
}

function openLayerDialog(row?: GbMapLayer) {
  Object.assign(layerForm, row ? { ...row } : {
    id: undefined,
    layerName: '',
    layerType: 'GIS_OFFLINE',
    tileUrl: '',
    imageUrl: '',
    centerLng: 116.397428,
    centerLat: 39.90923,
    zoomLevel: 15
  })
  layerDialogVisible.value = true
}

async function saveLayer() {
  if (!layerForm.layerName.trim()) {
    ElMessage.warning('请填写图层名称')
    return
  }
  const saved = await mapApi.saveLayer({ ...layerForm })
  layerDialogVisible.value = false
  selectedLayerId.value = String(saved.id)
  await loadLayers()
  ElMessage.success('图层配置已保存')
}

async function deleteCurrentLayer() {
  if (!layerForm.id) return
  await ElMessageBox.confirm(`确认删除图层「${layerForm.layerName}」及其全部点位？`, '提示', { type: 'warning' })
  await mapApi.deleteLayer(layerForm.id)
  layerDialogVisible.value = false
  selectedLayerId.value = ''
  await loadLayers()
}

async function subscribePosition() {
  if (!trackDeviceId.value) return
  await mapApi.subscribeMobilePosition(trackDeviceId.value, 3600, 5)
  ElMessage.success('已向设备下发 GB/T 28181 MobilePosition 位置订阅信令')
}

async function loadTracks() {
  if (!trackDeviceId.value) return
  tracks.value = await mapApi.listTracks(trackDeviceId.value, 200)
  if (tracks.value.length === 0) {
    ElMessage.info('该设备暂无 GPS 移动轨迹记录（可点击“模拟轨迹点”演示）')
  }
}

async function simulateTrackPoint() {
  if (!trackDeviceId.value) return
  const baseLng = Number(currentLayer.value?.centerLng || 116.397428)
  const baseLat = Number(currentLayer.value?.centerLat || 39.90923)
  const step = tracks.value.length
  await mapApi.reportPosition({
    deviceId: trackDeviceId.value,
    longitude: Number((baseLng - 0.008 + step * 0.0022).toFixed(6)),
    latitude: Number((baseLat - 0.004 + Math.sin(step * 0.8) * 0.003).toFixed(6)),
    speed: 28.5
  })
  await loadTracks()
}

onMounted(async () => {
  deviceTree.value = await deviceApi.tree()
  await loadLayers()
})

onBeforeUnmount(() => {
  stopMapPreview()
  stopBatchPreview()
})
</script>

<style scoped>
.map-page {
  height: calc(100vh - 96px);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.map-toolbar {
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

.tb-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.map-body {
  flex: 1;
  display: grid;
  grid-template-columns: 260px 1fr;
  gap: 12px;
  min-height: 0;
}

.map-side {
  background: #111827;
  border: 1px solid #1f2e47;
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.side-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 10px;
}

.marker-list {
  flex: 1;
  overflow-y: auto;
}

.marker-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 8px;
  border-radius: 5px;
  border: 1px solid transparent;
  cursor: pointer;
  margin-bottom: 4px;
}

.marker-row:hover,
.marker-row.active {
  background: #1e293b;
  border-color: rgba(56, 189, 248, 0.4);
}

.mk-meta {
  flex: 1;
  min-width: 0;
}

.mk-name {
  font-size: 12.5px;
  color: #e2e8f0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mk-sub {
  font-size: 11px;
  color: #64748b;
  font-family: monospace;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.dot.on { background: #22c55e; }
.dot.off { background: #64748b; }

.map-stage {
  position: relative;
  background: #060d1c;
  border: 1px solid #1f2e47;
  border-radius: 8px;
  overflow: hidden;
  user-select: none;
}

.map-stage.mode-pick {
  cursor: crosshair;
}

.map-stage.mode-box {
  cursor: cell;
}

.gis-grid-bg {
  position: absolute;
  inset: 0;
  background-color: #071022;
  background-image:
    linear-gradient(rgba(56, 189, 248, 0.08) 1px, transparent 1px),
    linear-gradient(90deg, rgba(56, 189, 248, 0.08) 1px, transparent 1px);
  background-size: 48px 48px;
}

.tile-mosaic {
  position: absolute;
  inset: 0;
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  grid-template-rows: repeat(3, 1fr);
  opacity: 0.85;
}

.tile-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.floor-bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: contain;
  background: #081224;
}

.coord-hud {
  position: absolute;
  left: 12px;
  bottom: 10px;
  display: flex;
  gap: 14px;
  font-size: 11.5px;
  color: #94a3b8;
  background: rgba(2, 6, 23, 0.78);
  border: 1px solid #1e3a5f;
  padding: 4px 10px;
  border-radius: 4px;
  z-index: 4;
}

.map-svg-layer {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
  z-index: 2;
}

.map-pin {
  position: absolute;
  transform: translate(-50%, -50%);
  display: flex;
  flex-direction: column;
  align-items: center;
  cursor: pointer;
  z-index: 5;
}

.pin-circle {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: #334155;
  border: 2px solid #94a3b8;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.5);
  transition: transform 0.15s;
}

.map-pin.online .pin-circle {
  background: linear-gradient(135deg, #0284c7, #38bdf8);
  border-color: #bae6fd;
  box-shadow: 0 0 14px rgba(56, 189, 248, 0.65);
}

.map-pin.selected .pin-circle {
  transform: scale(1.2);
  border-color: #f59e0b;
}

.pin-label {
  margin-top: 3px;
  padding: 1px 6px;
  border-radius: 3px;
  background: rgba(2, 6, 23, 0.85);
  color: #e2e8f0;
  font-size: 11px;
  white-space: nowrap;
  border: 1px solid #1e293b;
}

.box-selector {
  position: absolute;
  border: 2px dashed #38bdf8;
  background: rgba(56, 189, 248, 0.18);
  pointer-events: none;
  z-index: 10;
}

.batch-grid {
  display: grid;
  gap: 8px;
}
</style>
