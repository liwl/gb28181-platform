<template>
  <div class="playback-page">
    <div class="gb-page-card">
      <div class="gb-toolbar">
        <div class="gb-toolbar-left">
          <el-radio-group v-model="syncSplit" size="small" @change="onSplitChange">
            <el-radio-button :value="1">单路融合回放</el-radio-button>
            <el-radio-button :value="4">4 路同步联动回放</el-radio-button>
          </el-radio-group>

          <el-select v-model="selectedDeviceId" placeholder="选择设备" size="small" style="width: 195px" @change="onDeviceChange">
            <el-option
              v-for="d in tree"
              :key="d.deviceId"
              :label="`${d.deviceName || d.deviceId} (${d.gbVersion})`"
              :value="d.deviceId"
            />
          </el-select>
          <el-select v-model="selectedChannelId" placeholder="选择通道" size="small" style="width: 195px">
            <el-option
              v-for="c in currentChannels"
              :key="c.channelId"
              :label="c.channelName || c.channelId"
              :value="c.channelId"
            />
          </el-select>
          <el-date-picker
            v-model="dateStr"
            type="date"
            size="small"
            value-format="YYYY-MM-DD"
            placeholder="录像日期"
            style="width: 138px"
          />
          <el-select v-model="sourceFilter" size="small" style="width: 112px">
            <el-option value="ALL" label="设备+云端" />
            <el-option value="DEVICE" label="仅设备端" />
            <el-option value="CLOUD" label="仅云端MP4" />
          </el-select>
          <el-button type="primary" size="small" :loading="querying" @click="queryForActiveSlot">
            检索{{ syncSplit === 4 ? `窗格#${activeSlotIdx + 1}` : '' }}录像
          </el-button>
        </div>

        <div class="pb-controls">
          <el-button size="small" @click="sendSyncControl('PAUSE')">暂停</el-button>
          <el-button size="small" @click="sendSyncControl('PLAY', 1)">1x 恢复</el-button>
          <el-button size="small" @click="sendSyncControl('PLAY', 2)">2x</el-button>
          <el-button size="small" @click="sendSyncControl('PLAY', 4)">4x</el-button>
          <el-button size="small" type="danger" plain @click="stopAllSlots">停止全部</el-button>
        </div>
      </div>

      <div class="playback-main">
        <!-- 左侧 1 路 / 4 路同步回放区 -->
        <div class="player-grid" :class="{ quad: syncSplit === 4 }">
          <div
            v-for="(slot, idx) in visibleSlots"
            :key="idx"
            class="slot-box"
            :class="{ active: activeSlotIdx === idx }"
            @click="selectSlot(idx)"
          >
            <!-- 云端 MP4 直播播放器 -->
            <div v-if="slot.cloudPlayUrl" class="cloud-mp4-box">
              <div class="cloud-head">
                <span>[云端MP4] {{ slot.title || `窗格 #${idx + 1}` }}</span>
                <div style="display: flex; gap: 6px">
                  <a :href="slot.cloudPlayUrl" download class="dl-link">下载MP4</a>
                  <el-button link type="danger" size="small" @click.stop="stopSlot(idx)">关闭</el-button>
                </div>
              </div>
              <video
                :ref="(el) => setCloudVideoRef(idx, el as HTMLVideoElement | null)"
                :src="slot.cloudPlayUrl"
                class="cloud-video"
                controls
                autoplay
              />
            </div>

            <!-- 国标设备端回放流播放器 -->
            <GbVideoPlayer
              v-else
              :play-info="slot.playInfo"
              :loading="slot.starting"
              :active="activeSlotIdx === idx"
              :pane-index="idx"
              :title="slot.title ? `回放 - ${slot.title}` : `回放窗格 #${idx + 1}`"
              @select="selectSlot(idx)"
              @close="stopSlot(idx)"
            />
          </div>
        </div>

        <!-- 右侧当前选中窗格的融合录像片段清单 -->
        <div class="record-list-box">
          <div class="list-title">
            <span>窗格 #{{ activeSlotIdx + 1 }} 融合片段（共 {{ activeSlot.records.length }} 段）</span>
          </div>
          <el-table :data="activeSlot.records" size="small" height="400">
            <el-table-column label="来源" width="66">
              <template #default="{ row }">
                <el-tag :type="row.source === 'CLOUD' ? 'success' : 'primary'" size="small" effect="plain">
                  {{ row.source === 'CLOUD' ? '云端' : '设备' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="时段" min-width="145">
              <template #default="{ row }">
                <div style="font-size: 11.5px; line-height: 1.4">
                  <div>{{ (row.startTime || '').replace('T', ' ').slice(11, 19) }} ~ {{ (row.endTime || '').replace('T', ' ').slice(11, 19) }}</div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="110" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="playRecordItem(activeSlotIdx, row)">回放</el-button>
                <el-button link type="warning" size="small" @click="downloadRecordItem(row)">下载</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </div>

      <!-- 融合双轨时间轴：4 路模式下点击时间轴同步跳转所有已绑定通道 -->
      <div style="margin-top: 12px">
        <RecordTimeline
          :date-str="dateStr"
          :records="activeSlot.records"
          :current-sec="timelineCurrentSec"
          @seek="onTimelineSeek"
        />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import GbVideoPlayer from '@/components/GbVideoPlayer.vue'
import RecordTimeline from '@/components/RecordTimeline.vue'
import { deviceApi, streamApi, type DeviceTreeNode, type GbRecordItem, type PlayUrlResult } from '@/api/gb'

interface PlaybackSlot {
  deviceId: string
  channelId: string
  title: string
  starting: boolean
  playInfo: PlayUrlResult | null
  cloudPlayUrl: string
  records: GbRecordItem[]
}

const route = useRoute()
const tree = ref<DeviceTreeNode[]>([])
const syncSplit = ref<1 | 4>(1)
const activeSlotIdx = ref(0)
const selectedDeviceId = ref('')
const selectedChannelId = ref('')
const dateStr = ref(new Date().toISOString().slice(0, 10))
const sourceFilter = ref<'ALL' | 'DEVICE' | 'CLOUD'>('ALL')
const querying = ref(false)
const timelineCurrentSec = ref<number | undefined>(undefined)

const cloudVideoRefs: Record<number, HTMLVideoElement | null> = {}

const slots = reactive<PlaybackSlot[]>(
  Array.from({ length: 4 }, () => ({
    deviceId: '',
    channelId: '',
    title: '',
    starting: false,
    playInfo: null,
    cloudPlayUrl: '',
    records: []
  }))
)

const visibleSlots = computed(() => slots.slice(0, syncSplit.value))
const activeSlot = computed(() => slots[activeSlotIdx.value])

const currentChannels = computed(
  () => tree.value.find((d) => d.deviceId === selectedDeviceId.value)?.channels || []
)

function setCloudVideoRef(idx: number, el: HTMLVideoElement | null) {
  cloudVideoRefs[idx] = el
}

function selectSlot(idx: number) {
  activeSlotIdx.value = idx
  const s = slots[idx]
  if (s.deviceId) {
    selectedDeviceId.value = s.deviceId
    selectedChannelId.value = s.channelId
  }
}

function onSplitChange() {
  if (activeSlotIdx.value >= syncSplit.value) {
    activeSlotIdx.value = 0
  }
  if (syncSplit.value === 1) {
    for (let i = 1; i < 4; i++) {
      stopSlot(i)
    }
  }
}

function onDeviceChange() {
  selectedChannelId.value = currentChannels.value[0]?.channelId || ''
}

async function queryForActiveSlot() {
  if (!selectedDeviceId.value || !selectedChannelId.value) {
    ElMessage.warning('请先选择设备和通道')
    return
  }
  const slot = activeSlot.value
  const chObj = currentChannels.value.find((c) => c.channelId === selectedChannelId.value)
  slot.deviceId = selectedDeviceId.value
  slot.channelId = selectedChannelId.value
  slot.title = chObj?.channelName || selectedChannelId.value

  querying.value = true
  try {
    slot.records = await streamApi.queryUnifiedRecords(
      slot.deviceId,
      slot.channelId,
      `${dateStr.value}T00:00:00`,
      `${dateStr.value}T23:59:59`,
      sourceFilter.value
    )
    if (slot.records.length === 0) {
      ElMessage.info('该日期未检索到设备端或云端录像片段')
    }
  } finally {
    querying.value = false
  }
}

async function playRecordItem(slotIdx: number, item: GbRecordItem) {
  const slot = slots[slotIdx]
  if (!slot) return
  await stopSlot(slotIdx)

  if (item.source === 'CLOUD' && item.playUrl) {
    slot.cloudPlayUrl = item.playUrl
    return
  }
  if (!item.startEpochSec || !item.endEpochSec) {
    ElMessage.warning('录像起止时间无效')
    return
  }
  await playDeviceRange(slotIdx, item.startEpochSec, item.endEpochSec)
}

async function playDeviceRange(slotIdx: number, startEpochSec: number, endEpochSec: number) {
  const slot = slots[slotIdx]
  if (!slot?.deviceId || !slot?.channelId) return
  await stopSlot(slotIdx)
  slot.starting = true
  try {
    slot.playInfo = await streamApi.startPlayback(slot.deviceId, slot.channelId, startEpochSec, endEpochSec)
  } finally {
    slot.starting = false
  }
}

async function onTimelineSeek(payload: { startEpochSec: number; endEpochSec: number; matchedItem?: GbRecordItem }) {
  const dayStart = Math.floor(new Date(`${dateStr.value}T00:00:00`).getTime() / 1000)
  timelineCurrentSec.value = Math.max(0, payload.startEpochSec - dayStart)

  if (syncSplit.value === 1) {
    if (payload.matchedItem && payload.matchedItem.source === 'CLOUD' && payload.matchedItem.playUrl) {
      await playRecordItem(0, payload.matchedItem)
    } else {
      await playDeviceRange(0, payload.startEpochSec, payload.endEpochSec)
    }
    return
  }

  // 4 路同步联动回放：同时将所有已检索通道定位至同一时刻播放
  await Promise.all(
    visibleSlots.value.map((slot, idx) => {
      if (!slot.deviceId || !slot.channelId) return Promise.resolve()
      const matched = slot.records.find(
        (r) => r.startEpochSec && r.endEpochSec && payload.startEpochSec >= r.startEpochSec && payload.startEpochSec <= r.endEpochSec
      )
      if (matched && matched.source === 'CLOUD' && matched.playUrl) {
        return playRecordItem(idx, matched)
      }
      return playDeviceRange(idx, payload.startEpochSec, matched?.endEpochSec || payload.endEpochSec)
    })
  )
}

async function sendSyncControl(action: string, scale?: number) {
  const tasks: Promise<unknown>[] = []
  visibleSlots.value.forEach((slot, idx) => {
    if (slot.cloudPlayUrl && cloudVideoRefs[idx]) {
      const v = cloudVideoRefs[idx]!
      if (action === 'PAUSE') v.pause()
      else {
        v.playbackRate = scale || 1
        v.play().catch(() => undefined)
      }
    } else if (slot.playInfo) {
      tasks.push(streamApi.controlPlayback(slot.playInfo.streamId, action, scale).catch(() => undefined))
    }
  })
  await Promise.all(tasks)
  ElMessage.success(`已同步下发 ${action}${scale ? ` (${scale}x)` : ''} 回放控制指令`)
}

async function downloadRecordItem(item: GbRecordItem) {
  if (item.source === 'CLOUD' && item.playUrl) {
    const a = document.createElement('a')
    a.href = item.playUrl
    a.download = item.name || `cloud_record_${Date.now()}.mp4`
    a.click()
    ElMessage.success('已开始下载云端 MP4 录像文件')
    return
  }
  if (!item.startEpochSec || !item.endEpochSec) {
    ElMessage.warning('该录像片段缺少起止时间戳')
    return
  }
  const res = await streamApi.startDownload(
    item.deviceId || activeSlot.value.deviceId,
    item.channelId || activeSlot.value.channelId,
    item.startEpochSec,
    item.endEpochSec,
    4
  )
  ElMessage.success(`已发起 GB/T 28181 4倍速设备录像下载（流 ${res.streamId}），完成后将自动归档至「云端录像计划」文件库`)
}

async function stopSlot(idx: number) {
  const slot = slots[idx]
  if (!slot) return
  slot.cloudPlayUrl = ''
  if (slot.playInfo) {
    await streamApi.stop(slot.playInfo.streamId).catch(() => undefined)
    slot.playInfo = null
  }
}

async function stopAllSlots() {
  await Promise.all(slots.map((_, idx) => stopSlot(idx)))
}

onMounted(async () => {
  tree.value = await deviceApi.tree()
  const qDev = String(route.query.deviceId || '')
  const qCh = String(route.query.channelId || '')
  if (qDev && tree.value.some((d) => d.deviceId === qDev)) {
    selectedDeviceId.value = qDev
    selectedChannelId.value = qCh || currentChannels.value[0]?.channelId || ''
    if (selectedChannelId.value) {
      await queryForActiveSlot()
    }
  } else if (tree.value.length > 0) {
    selectedDeviceId.value = tree.value[0].deviceId
    onDeviceChange()
  }
})

onBeforeUnmount(() => {
  stopAllSlots()
})
</script>

<style scoped>
.playback-main {
  display: grid;
  grid-template-columns: 1fr 370px;
  gap: 14px;
}

.player-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 8px;
  height: 440px;
}

.player-grid.quad {
  grid-template-columns: repeat(2, 1fr);
  grid-template-rows: repeat(2, 1fr);
}

.slot-box {
  min-width: 0;
  min-height: 0;
  border: 1px solid #1e293b;
  border-radius: 5px;
  overflow: hidden;
  background: #020617;
}

.slot-box.active {
  border-color: #38bdf8;
}

.cloud-mp4-box {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.cloud-head {
  padding: 4px 8px;
  background: #0f172a;
  font-size: 12px;
  color: #34d399;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.dl-link {
  color: #38bdf8;
  font-size: 11.5px;
  text-decoration: none;
}

.cloud-video {
  flex: 1;
  width: 100%;
  min-height: 0;
  background: #000;
}

.record-list-box {
  background: #0f172a;
  border: 1px solid #1e293b;
  border-radius: 6px;
  padding: 10px;
}

.list-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
}

.pb-controls {
  display: flex;
  gap: 6px;
}
</style>
