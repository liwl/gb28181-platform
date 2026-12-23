<template>
  <div style="display: flex; flex-direction: column; gap: 14px">
    <div class="gb-page-card">
      <div class="gb-toolbar">
        <span style="font-weight: 600">云端录像计划（定时录制 + 超期循环自动清理）</span>
        <el-button type="primary" size="small" @click="openPlanDialog()">+ 新增录像计划</el-button>
      </div>
      <el-table :data="plans" border size="small">
        <el-table-column prop="planName" label="计划名称" min-width="140" />
        <el-table-column prop="deviceId" label="设备编码" width="185" />
        <el-table-column prop="channelId" label="通道编码" width="185" />
        <el-table-column prop="planType" label="策略类型" width="100" />
        <el-table-column label="保留天数" width="90"><template #default="{ row }">{{ row.retentionDays }} 天</template></el-table-column>
        <el-table-column label="切片时长" width="90"><template #default="{ row }">{{ row.sliceSeconds }} 秒</template></el-table-column>
        <el-table-column label="状态" width="75">
          <template #default="{ row }">
            <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">{{ row.enabled === 1 ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="success" size="small" @click="triggerStart(row)">立即录制</el-button>
            <el-button link type="warning" size="small" @click="triggerStop(row)">停止录制</el-button>
            <el-button link type="danger" size="small" @click="deletePlan(row.id!)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="gb-page-card">
      <div class="gb-toolbar">
        <div class="gb-toolbar-left">
          <span style="font-weight: 600">云端 MP4 录像文件索引</span>
          <el-input v-model="filterDeviceId" placeholder="按设备编码过滤" clearable size="small" style="width: 210px" />
          <el-button size="small" type="primary" @click="loadFiles">刷新</el-button>
        </div>
      </div>
      <el-table :data="files" border size="small">
        <el-table-column prop="startTime" label="开始时间" width="170" />
        <el-table-column prop="deviceId" label="设备编码" width="185" />
        <el-table-column prop="channelId" label="通道编码" width="185" />
        <el-table-column prop="fileName" label="MP4 文件名" min-width="180" show-overflow-tooltip />
        <el-table-column label="时长 / 大小" width="140">
          <template #default="{ row }">
            {{ Math.round((row.durationMs || 0) / 1000) }}s / {{ ((row.fileSize || 0) / 1048576).toFixed(2) }} MB
          </template>
        </el-table-column>
        <el-table-column prop="sm3Hash" label="SM3 存证摘要" min-width="150" show-overflow-tooltip />
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.playUrl" link type="primary" size="small" @click="playMp4(row)">播放</el-button>
            <a v-if="row.playUrl" :href="row.playUrl" target="_blank" style="color: #4ade80; font-size: 12px; margin: 0 8px">下载</a>
            <el-button link type="danger" size="small" @click="deleteFile(row.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="planDialog" title="配置云端录像计划" width="520px">
      <el-form :model="planForm" label-width="110px">
        <el-form-item label="计划名称"><el-input v-model="planForm.planName" placeholder="如：大门7x24云端存储" /></el-form-item>
        <el-form-item label="选择通道">
          <el-select v-model="pickedKey" filterable style="width: 100%" placeholder="选择接入通道" @change="onPickChannel">
            <el-option v-for="c in allChannels" :key="`${c.deviceId}::${c.channelId}`" :label="`${c.deviceName} / ${c.channelName || c.channelId}`" :value="`${c.deviceId}::${c.channelId}`" />
          </el-select>
        </el-form-item>
        <el-form-item label="录制策略">
          <el-radio-group v-model="planForm.planType">
            <el-radio value="ALL_DAY">全天 7×24</el-radio>
            <el-radio value="WORKDAY">工作日</el-radio>
            <el-radio value="ALARM">告警联动</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="保留天数"><el-input-number v-model="planForm.retentionDays" :min="1" :max="365" /></el-form-item>
        <el-form-item label="切片时长(秒)"><el-input-number v-model="planForm.sliceSeconds" :min="30" :max="3600" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="planDialog = false">取消</el-button>
        <el-button type="primary" @click="savePlan">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="mp4Dialog" title="云端录像 MP4 点播" width="760px">
      <video v-if="playingUrl" :src="playingUrl" controls autoplay style="width: 100%; max-height: 440px; background: #000" />
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { cloudRecordApi, deviceApi, type FlatChannelItem, type GbCloudRecord, type GbRecordPlan } from '@/api/gb'

const plans = ref<GbRecordPlan[]>([])
const files = ref<GbCloudRecord[]>([])
const allChannels = ref<FlatChannelItem[]>([])
const filterDeviceId = ref('')
const planDialog = ref(false)
const pickedKey = ref('')
const mp4Dialog = ref(false)
const playingUrl = ref('')

const planForm = reactive<GbRecordPlan>({
  planName: '',
  deviceId: '',
  channelId: '',
  planType: 'ALL_DAY',
  retentionDays: 30,
  sliceSeconds: 300,
  enabled: 1
})

async function loadPlans() { plans.value = await cloudRecordApi.listPlans() }
async function loadFiles() {
  const res = await cloudRecordApi.pageFiles({ pageNum: 1, pageSize: 30, deviceId: filterDeviceId.value || undefined })
  files.value = res.records
}

async function openPlanDialog() {
  allChannels.value = await deviceApi.allChannels()
  pickedKey.value = ''
  Object.assign(planForm, { id: undefined, planName: '', deviceId: '', channelId: '', planType: 'ALL_DAY', retentionDays: 30, sliceSeconds: 300, enabled: 1 })
  planDialog.value = true
}

function onPickChannel(val: string) {
  const [dev, ch] = val.split('::')
  planForm.deviceId = dev
  planForm.channelId = ch
}

async function savePlan() {
  if (!planForm.planName || !planForm.deviceId) {
    ElMessage.warning('请填写计划名称并选择通道')
    return
  }
  await cloudRecordApi.savePlan({ ...planForm })
  ElMessage.success('云端录像计划已保存')
  planDialog.value = false
  loadPlans()
}

async function triggerStart(row: GbRecordPlan) {
  await cloudRecordApi.start(row.deviceId, row.channelId, row.sliceSeconds)
  ElMessage.success('已开启 ZLM 云端 MP4 录制，切片完成后自动入库')
}

async function triggerStop(row: GbRecordPlan) {
  await cloudRecordApi.stop(row.deviceId, row.channelId)
  ElMessage.success('已停止云端录制')
}

async function deletePlan(id: string) {
  await cloudRecordApi.deletePlan(id)
  ElMessage.success('计划已删除')
  loadPlans()
}

function playMp4(row: GbCloudRecord) {
  playingUrl.value = row.playUrl || ''
  mp4Dialog.value = true
}

async function deleteFile(id: string) {
  await cloudRecordApi.deleteFile(id)
  ElMessage.success('录像索引已删除')
  loadFiles()
}

onMounted(() => { loadPlans(); loadFiles() })
</script>
