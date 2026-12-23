<template>
  <div style="display: flex; flex-direction: column; gap: 14px">
    <div v-if="lastSummary" class="summary-bar">
      <span>最近巡检总数：<strong>{{ lastSummary.totalChecked }}</strong></span>
      <span style="color: #4ade80">正常：<strong>{{ lastSummary.normalCount }}</strong></span>
      <span style="color: #f87171">异常画面：<strong>{{ lastSummary.abnormalCount }}</strong></span>
      <span style="color: #94a3b8">离线：<strong>{{ lastSummary.offlineCount }}</strong></span>
      <span style="color: #38bdf8">在线率：<strong>{{ lastSummary.onlineRate }}%</strong></span>
    </div>

    <div class="gb-page-card">
      <div class="gb-toolbar">
        <div class="gb-toolbar-left">
          <el-select v-model="statusFilter" placeholder="按诊断结论筛选" clearable style="width: 170px">
            <el-option value="NORMAL" label="正常 (NORMAL)" />
            <el-option value="OFFLINE" label="离线 (OFFLINE)" />
            <el-option value="BLACK_SCREEN" label="黑屏/遮挡" />
            <el-option value="BRIGHT_ABNORMAL" label="过曝白屏" />
            <el-option value="BLUR" label="虚焦模糊" />
            <el-option value="COLOR_CAST" label="偏色异常" />
          </el-select>
          <el-button type="primary" @click="loadLogs">查询</el-button>
        </div>
        <div class="gb-toolbar-left">
          <el-button type="success" :loading="running" @click="runNow">一键全量质量诊断巡检</el-button>
          <el-button type="warning" plain @click="exportCsv">导出 Excel/CSV 运维报表</el-button>
        </div>
      </div>

      <el-table :data="rows" border size="small">
        <el-table-column prop="checkedTime" label="巡检时间" width="170" />
        <el-table-column prop="deviceId" label="设备编码" width="185" />
        <el-table-column prop="channelName" label="通道名称" min-width="140" />
        <el-table-column label="诊断结论" width="130">
          <template #default="{ row }">
            <el-tag :type="row.diagnosisStatus === 'NORMAL' ? 'success' : row.diagnosisStatus === 'OFFLINE' ? 'info' : 'danger'" size="small">
              {{ row.diagnosisStatus }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="imageScore" label="评分" width="70" />
        <el-table-column prop="brightnessAvg" label="亮度均值" width="90" />
        <el-table-column prop="sharpnessScore" label="清晰度" width="85" />
        <el-table-column prop="diagnosisDetail" label="诊断详情" min-width="220" />
      </el-table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { vqdApi, type GbVqdTaskLog } from '@/api/gb'

const rows = ref<GbVqdTaskLog[]>([])
const statusFilter = ref('')
const running = ref(false)
const lastSummary = ref<Record<string, unknown> | null>(null)

async function loadLogs() {
  const res = await vqdApi.pageLogs({ pageNum: 1, pageSize: 50, diagnosisStatus: statusFilter.value || undefined })
  rows.value = res.records
}

async function runNow() {
  running.value = true
  try {
    lastSummary.value = await vqdApi.run(undefined, true)
    ElMessage.success('视频质量诊断巡检完成')
    loadLogs()
  } finally {
    running.value = false
  }
}

function exportCsv() {
  const token = localStorage.getItem('gb_token') || ''
  window.open(`/api/v1/vqd/export-csv?token=${encodeURIComponent(token)}`, '_blank')
}

onMounted(loadLogs)
</script>

<style scoped>
.summary-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 24px;
  padding: 12px 18px;
  background: #111827;
  border: 1px solid #1e3a5f;
  border-radius: 8px;
  font-size: 14px;
}
</style>
