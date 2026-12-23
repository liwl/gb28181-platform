<template>
  <div class="gb-page-card">
    <!-- 本平台国标接入参数快捷条 -->
    <div v-if="sipInfo" class="sip-banner">
      <span><strong>本平台国标信息：</strong></span>
      <span>SIP ID: <code>{{ sipInfo.serverId }}</code></span>
      <span>域: <code>{{ sipInfo.domain }}</code></span>
      <span>地址: <code>{{ sipInfo.publicIp }}:{{ sipInfo.port }}</code></span>
      <span>密码: <code>{{ showSipPwd ? (sipInfo.password || '(免密)') : (sipInfo.password ? '••••••' : '(免密)') }}</code>
        <el-button link type="primary" size="small" @click="showSipPwd = !showSipPwd">{{ showSipPwd ? '隐' : '显' }}</el-button>
      </span>
      <span>鉴权状态:
        <el-tag size="small" :type="sipInfo.registerAuthEnabled ? 'success' : 'warning'" effect="plain">
          {{ sipInfo.registerAuthEnabled ? `开启 (${sipInfo.defaultAuthAlgorithm})` : '免鉴权' }}
        </el-tag>
      </span>
    </div>

    <div class="gb-toolbar">
      <div class="gb-toolbar-left">
        <el-input v-model="keyword" placeholder="设备编码 / 名称" clearable style="width: 220px" />
        <el-select v-model="onlineFilter" placeholder="在线状态" clearable style="width: 120px">
          <el-option :value="1" label="在线" />
          <el-option :value="0" label="离线" />
        </el-select>
        <el-button type="primary" @click="loadData">查询</el-button>
      </div>
      <el-button type="success" @click="openConfigDialog()">预配置接入设备</el-button>
    </div>

    <el-table :data="rows" border stripe v-loading="loading">
      <el-table-column prop="deviceId" label="国标设备编码" width="190" />
      <el-table-column prop="deviceName" label="设备名称" min-width="140" />
      <el-table-column label="国标版本" width="95">
        <template #default="{ row }">
          <el-tag :type="row.gbVersion === '2022' ? 'success' : 'primary'" size="small">
            GB{{ row.gbVersion }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="authAlgorithm" label="鉴权" width="75" />
      <el-table-column prop="streamMode" label="推流模式" width="125" />
      <el-table-column label="网络地址" width="160">
        <template #default="{ row }">{{ row.remoteIp ? `${row.remoteIp}:${row.remotePort}` : '-' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
            {{ row.onlineStatus === 1 ? '在线' : '离线' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="keepaliveTime" label="最近心跳" width="165" />
      <el-table-column label="操作" width="270" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="viewChannels(row.deviceId)">通道</el-button>
          <el-button link type="primary" size="small" @click="syncCatalog(row.deviceId)">同步目录</el-button>
          <el-button link type="primary" size="small" @click="openConfigDialog(row)">配置</el-button>
          <el-button link type="warning" size="small" @click="reboot(row.deviceId)">重启</el-button>
          <el-button link type="danger" size="small" @click="removeDevice(row.deviceId)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div style="margin-top: 14px; display: flex; justify-content: flex-end">
      <el-pagination
        v-model:current-page="pageNum"
        v-model:page-size="pageSize"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="loadData"
      />
    </div>

    <!-- 通道列表抽屉 -->
    <el-drawer v-model="channelDrawer" title="设备通道列表" size="680px">
      <el-table :data="channels" border size="small">
        <el-table-column prop="channelId" label="通道编码" width="185" />
        <el-table-column prop="channelName" label="通道名称" min-width="140" />
        <el-table-column prop="ptzType" label="云台类型" width="80" />
        <el-table-column prop="streamNumberList" label="2022多码流" width="100" />
        <el-table-column label="状态" width="75">
          <template #default="{ row }">
            <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
              {{ row.onlineStatus === 1 ? '在线' : '离线' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 设备参数配置弹窗 -->
    <el-dialog v-model="configDialog" title="国标设备协议与推流配置" width="520px">
      <el-form :model="cfgForm" label-width="110px">
        <el-form-item label="国标设备编码">
          <el-input v-model="cfgForm.deviceId" :disabled="editingExisting" placeholder="20位国标编码" />
        </el-form-item>
        <el-form-item label="设备名称">
          <el-input v-model="cfgForm.deviceName" />
        </el-form-item>
        <el-form-item label="国标协议版本">
          <el-radio-group v-model="cfgForm.gbVersion" @change="onGbVersionChange">
            <el-radio value="2011">GB/T 28181-2011</el-radio>
            <el-radio value="2016">GB/T 28181-2016</el-radio>
            <el-radio value="2022">GB/T 28181-2022</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="注册摘要算法">
          <el-radio-group v-model="cfgForm.authAlgorithm">
            <el-radio value="MD5">MD5 (2016)</el-radio>
            <el-radio value="SM3">国密 SM3 (2022)</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="RTP 推流模式">
          <el-select v-model="cfgForm.streamMode" style="width: 100%">
            <el-option value="TCP_PASSIVE" label="TCP 被动（推荐）" />
            <el-option value="UDP" label="UDP" />
            <el-option value="TCP_ACTIVE" label="TCP 主动" />
          </el-select>
        </el-form-item>
        <el-form-item label="XML 字符集">
          <el-select v-model="cfgForm.charset" style="width: 100%">
            <el-option value="GB2312" label="GB2312 / GBK (2016 常见)" />
            <el-option value="UTF-8" label="UTF-8 (2022 推荐)" />
          </el-select>
        </el-form-item>
        <el-form-item label="独立注册密码">
          <el-input v-model="cfgForm.registerPassword" placeholder="留空则使用平台全局密码" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="configDialog = false">取消</el-button>
        <el-button type="primary" @click="saveConfig">保存配置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dashboardApi, deviceApi, type GbChannel, type GbDevice, type SipServerConfig } from '@/api/gb'

const sipInfo = ref<SipServerConfig | null>(null)
const showSipPwd = ref(false)
const loading = ref(false)
const rows = ref<GbDevice[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const keyword = ref('')
const onlineFilter = ref<number | undefined>(undefined)

const channelDrawer = ref(false)
const channels = ref<GbChannel[]>([])

const configDialog = ref(false)
const editingExisting = ref(false)
const cfgForm = reactive({
  deviceId: '',
  deviceName: '',
  gbVersion: '2016',
  authAlgorithm: 'MD5',
  streamMode: 'TCP_PASSIVE',
  charset: 'GB2312',
  registerPassword: ''
})

async function loadData() {
  loading.value = true
  try {
    const res = await deviceApi.page({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      onlineStatus: onlineFilter.value,
      keyword: keyword.value || undefined
    })
    rows.value = res.records
    total.value = res.total
  } finally {
    loading.value = false
  }
}

async function viewChannels(deviceId: string) {
  channels.value = await deviceApi.listChannels(deviceId)
  channelDrawer.value = true
}

async function syncCatalog(deviceId: string) {
  await deviceApi.syncCatalog(deviceId)
  ElMessage.success('已下发目录同步指令，请稍后刷新通道列表')
}

async function reboot(deviceId: string) {
  await ElMessageBox.confirm(`确认向设备 ${deviceId} 下发远程重启 (TeleBoot) 指令？`, '警告', { type: 'warning' })
  await deviceApi.reboot(deviceId)
  ElMessage.success('重启指令已下发')
}

async function removeDevice(deviceId: string) {
  await ElMessageBox.confirm(`确认删除设备 ${deviceId} 及其所有通道记录？`, '提示', { type: 'warning' })
  await deviceApi.delete(deviceId)
  ElMessage.success('删除成功')
  loadData()
}

function onGbVersionChange(ver: string | number | boolean | undefined) {
  if (ver === '2011') {
    cfgForm.streamMode = 'UDP'
    cfgForm.authAlgorithm = 'MD5'
    cfgForm.charset = 'GB2312'
  } else if (ver === '2022') {
    cfgForm.charset = 'UTF-8'
  }
}

function openConfigDialog(row?: GbDevice) {
  editingExisting.value = !!row
  cfgForm.deviceId = row?.deviceId || ''
  cfgForm.deviceName = row?.deviceName || ''
  cfgForm.gbVersion = row?.gbVersion || '2016'
  cfgForm.authAlgorithm = row?.authAlgorithm || 'MD5'
  cfgForm.streamMode = row?.streamMode || 'TCP_PASSIVE'
  cfgForm.charset = row?.charset || 'GB2312'
  cfgForm.registerPassword = ''
  configDialog.value = true
}

async function saveConfig() {
  if (!cfgForm.deviceId) {
    ElMessage.warning('请输入 20 位国标设备编码')
    return
  }
  await deviceApi.updateConfig(cfgForm.deviceId, { ...cfgForm })
  ElMessage.success('设备配置已保存')
  configDialog.value = false
  loadData()
}

onMounted(async () => {
  loadData()
  sipInfo.value = await dashboardApi.getSipConfig().catch(() => null)
})
</script>

<style scoped>
.sip-banner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  padding: 10px 14px;
  margin-bottom: 14px;
  background: #0f172a;
  border: 1px solid #1e3a5f;
  border-radius: 6px;
  font-size: 13px;
  color: #cbd5e1;
}

.sip-banner code {
  color: #38bdf8;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}
</style>
