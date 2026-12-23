<template>
  <div class="ptz-panel">
    <div class="panel-header">
      <span>云台 PTZ 控制</span>
      <el-tag v-if="!canPtz" size="small" type="info" effect="plain">无云台权限</el-tag>
    </div>

    <div class="ptz-target">
      <div class="target-title" :title="channelTitle || channelId">
        {{ channelTitle || channelId || '未选中播放窗格' }}
      </div>
      <div v-if="channelId" class="ptz-sub-meta">类型：{{ ptzTypeLabel }}</div>
    </div>

    <div class="ptz-scroll">
      <!-- 8 方向云台控制盘 -->
      <div class="ptz-pad">
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('UP_LEFT')">↖</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('UP')">上</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('UP_RIGHT')">↗</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('LEFT')">左</el-button>
        <el-button size="small" :disabled="!canPtz" type="danger" plain @click="forceStop">停</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('RIGHT')">右</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('DOWN_LEFT')">↙</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('DOWN')">下</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('DOWN_RIGHT')">↘</el-button>
      </div>

      <!-- 镜头控制：变倍 / 聚焦 / 光圈 -->
      <div class="lens-grid">
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('ZOOM_IN')">变倍 +</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('ZOOM_OUT')">变倍 -</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('FOCUS_NEAR')">聚焦 +</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('FOCUS_FAR')">聚焦 -</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('IRIS_IN')">光圈 +</el-button>
        <el-button size="small" :disabled="!canPtz" v-bind="holdHandlers('IRIS_OUT')">光圈 -</el-button>
      </div>

      <!-- 云台速度 -->
      <div class="ptz-speed">
        <span>步进速度：{{ ptzSpeed }}</span>
        <el-slider v-model="ptzSpeed" :min="16" :max="255" :disabled="!canPtz" size="small" />
      </div>

      <!-- 辅助开关（雨刷 / 灯光 / 巡航） -->
      <div class="aux-row">
        <el-button size="small" plain :disabled="!canPtz" @click="toggleAux('wiper')">
          {{ wiperOn ? '关雨刷' : '开雨刷' }}
        </el-button>
        <el-button size="small" plain :disabled="!canPtz" @click="toggleAux('light')">
          {{ lightOn ? '关灯光' : '开灯光' }}
        </el-button>
        <el-button size="small" plain :disabled="!canPtz" @click="startCruise">巡航</el-button>
      </div>

      <el-divider class="thin-divider" />

      <!-- 预置位命名管理 -->
      <div class="section-title">预置位管理</div>
      <div class="preset-form">
        <div class="preset-inputs">
          <el-input-number
            v-model="presetIndex"
            :min="1"
            :max="255"
            size="small"
            controls-position="right"
            style="width: 78px"
            :disabled="!canPtz"
          />
          <el-input
            v-model="presetName"
            size="small"
            placeholder="备注名(如大门)"
            clearable
            :disabled="!canPtz"
          />
        </div>
        <div class="preset-btns">
          <el-button size="small" type="primary" :disabled="!canPtz" @click="sendPreset('CALL')">调用</el-button>
          <el-button size="small" :disabled="!canPtz" @click="sendPreset('SET')">保存</el-button>
          <el-button size="small" type="danger" plain :disabled="!canPtz" @click="sendPreset('DEL')">删除</el-button>
        </div>
      </div>

      <div v-if="savedPresets.length > 0" class="preset-list">
        <div
          v-for="item in savedPresets"
          :key="item.index"
          class="preset-chip"
          @click="callSavedPreset(item)"
        >
          <span class="preset-num">#{{ item.index }}</span>
          <span class="preset-label" :title="item.name">{{ item.name }}</span>
          <el-button
            link
            size="small"
            type="danger"
            @click.stop="deleteSavedPreset(item.index)"
          >×</el-button>
        </div>
      </div>

      <el-divider class="thin-divider" />

      <!-- 语音广播 / 双向对讲 -->
      <div class="section-title">语音广播 / 喊话对讲</div>
      <VoiceTalkPanel :device-id="deviceId" :channel-id="channelId" :disabled="!canPtz" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { controlApi } from '@/api/gb'
import { useAuthStore } from '@/stores/auth'
import {
  fetchChannelPresets,
  removeChannelPreset,
  upsertChannelPreset,
  type NamedPtzPreset
} from '@/utils/previewStorage'
import VoiceTalkPanel from '@/components/VoiceTalkPanel.vue'

const props = defineProps<{
  deviceId: string
  channelId: string
  channelTitle?: string
  ptzType?: number
  canPtz: boolean
}>()

const authStore = useAuthStore()
const ptzSpeed = ref(128)
const presetIndex = ref(1)
const presetName = ref('')
const savedPresets = ref<NamedPtzPreset[]>([])
const wiperOn = ref(false)
const lightOn = ref(false)
let ptzMoving = false

const userKey = computed(() => authStore.user?.username || 'default')

const ptzTypeLabel = computed(() => {
  switch (props.ptzType) {
    case 1: return '球机 (支持 PTZ)'
    case 2: return '半球 (支持 PTZ)'
    case 3: return '固定枪机'
    case 4: return '遥控枪机 (支持 PTZ)'
    default: return '未上报类型'
  }
})

watch(
  () => `${props.deviceId}:${props.channelId}`,
  async () => {
    wiperOn.value = false
    lightOn.value = false
    if (props.deviceId && props.channelId) {
      savedPresets.value = await fetchChannelPresets(props.deviceId, props.channelId, userKey.value)
    } else {
      savedPresets.value = []
    }
  },
  { immediate: true }
)

function holdHandlers(action: string) {
  return {
    onMousedown: () => startPtz(action),
    onMouseup: stopPtzIfMoving,
    onMouseleave: stopPtzIfMoving,
    onTouchstart: (e: Event) => {
      e.preventDefault()
      startPtz(action)
    },
    onTouchend: (e: Event) => {
      e.preventDefault()
      stopPtzIfMoving()
    }
  }
}

function ensureTarget(): boolean {
  if (!props.deviceId || !props.channelId) {
    ElMessage.warning('请先选中正在播放的通道窗格')
    return false
  }
  return true
}

async function startPtz(action: string) {
  if (!props.canPtz || !ensureTarget()) return
  ptzMoving = true
  try {
    await controlApi.ptz(props.deviceId, props.channelId, action, ptzSpeed.value)
  } catch {
    ptzMoving = false
  }
}

async function stopPtzIfMoving() {
  if (!ptzMoving) return
  ptzMoving = false
  if (!props.deviceId || !props.channelId) return
  await controlApi.ptz(props.deviceId, props.channelId, 'STOP', ptzSpeed.value).catch(() => undefined)
}

async function forceStop() {
  ptzMoving = false
  if (!ensureTarget()) return
  await controlApi.ptz(props.deviceId, props.channelId, 'STOP', ptzSpeed.value)
}

async function toggleAux(kind: 'wiper' | 'light') {
  if (!ensureTarget()) return
  if (kind === 'wiper') {
    const next = !wiperOn.value
    await controlApi.ptz(props.deviceId, props.channelId, next ? 'WIPER_ON' : 'WIPER_OFF', ptzSpeed.value)
    wiperOn.value = next
    ElMessage.success(next ? '已下发开启雨刷指令' : '已下发关闭雨刷指令')
  } else {
    const next = !lightOn.value
    await controlApi.ptz(props.deviceId, props.channelId, next ? 'LIGHT_ON' : 'LIGHT_OFF', ptzSpeed.value)
    lightOn.value = next
    ElMessage.success(next ? '已下发开启灯光指令' : '已下发关闭灯光指令')
  }
}

async function startCruise() {
  if (!ensureTarget()) return
  await controlApi.ptz(props.deviceId, props.channelId, 'CRUISE_START', 1)
  ElMessage.success('已下发 1 号巡航组启动指令（点击“停”可终止）')
}

async function sendPreset(action: 'CALL' | 'SET' | 'DEL') {
  if (!ensureTarget()) return
  await controlApi.preset(props.deviceId, props.channelId, action, presetIndex.value)
  if (action === 'SET') {
    const label = presetName.value.trim() || `预置位 ${presetIndex.value}`
    const next = savedPresets.value.filter((i) => i.index !== presetIndex.value)
    next.push({ index: presetIndex.value, name: label })
    savedPresets.value = next.sort((a, b) => a.index - b.index)
    await upsertChannelPreset(props.deviceId, props.channelId, { index: presetIndex.value, name: label }, userKey.value)
    presetName.value = ''
    ElMessage.success(`已设置并同步保存预置位 #${presetIndex.value} (${label})`)
  } else if (action === 'DEL') {
    savedPresets.value = savedPresets.value.filter((i) => i.index !== presetIndex.value)
    await removeChannelPreset(props.deviceId, props.channelId, presetIndex.value, userKey.value)
    ElMessage.success(`已删除预置位 #${presetIndex.value}`)
  } else {
    ElMessage.success(`已调用预置位 #${presetIndex.value}`)
  }
}

async function callSavedPreset(item: NamedPtzPreset) {
  presetIndex.value = item.index
  await sendPreset('CALL')
}

async function deleteSavedPreset(index: number) {
  presetIndex.value = index
  await sendPreset('DEL')
}

function handleGlobalMouseUp() {
  stopPtzIfMoving()
}

onMounted(() => {
  window.addEventListener('mouseup', handleGlobalMouseUp)
})

onBeforeUnmount(() => {
  window.removeEventListener('mouseup', handleGlobalMouseUp)
  stopPtzIfMoving()
})
</script>

<style scoped>
.ptz-panel {
  background: #111827;
  border: 1px solid #1f2e47;
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  height: 100%;
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13.5px;
  font-weight: 600;
  margin-bottom: 8px;
}

.ptz-target {
  font-size: 12px;
  color: #cbd5e1;
  margin-bottom: 10px;
  line-height: 1.4;
}

.target-title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ptz-sub-meta {
  font-size: 11px;
  color: #64748b;
}

.ptz-scroll {
  flex: 1;
  overflow-y: auto;
  padding-right: 2px;
}

.ptz-pad {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 5px;
  margin-bottom: 8px;
}

.lens-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 5px;
  margin-bottom: 10px;
}

.aux-row {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 5px;
  margin-top: 6px;
}

.ptz-pad .el-button,
.lens-grid .el-button,
.aux-row .el-button {
  margin-left: 0;
  padding-left: 6px;
  padding-right: 6px;
}

.ptz-speed {
  font-size: 11.5px;
  color: #94a3b8;
}

.thin-divider {
  margin: 12px 0;
}

.section-title {
  font-size: 12.5px;
  font-weight: 600;
  margin-bottom: 8px;
  color: #e2e8f0;
}

.preset-form {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.preset-inputs {
  display: flex;
  gap: 5px;
}

.preset-btns {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 5px;
}

.preset-btns .el-button {
  margin-left: 0;
}

.preset-list {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 120px;
  overflow-y: auto;
}

.preset-chip {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11.5px;
  padding: 3px 7px;
  border-radius: 4px;
  background: #0f172a;
  border: 1px solid #1e293b;
  cursor: pointer;
}

.preset-chip:hover {
  border-color: #38bdf8;
}

.preset-num {
  color: #38bdf8;
  font-weight: 600;
  flex-shrink: 0;
}

.preset-label {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #cbd5e1;
}
</style>
