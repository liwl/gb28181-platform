<template>
  <div class="gb-page-card">
    <div v-if="sipInfo" class="sip-banner">
      <span><strong>下级平台注册至本平台参数：</strong></span>
      <span>上级ID: <code>{{ sipInfo.serverId }}</code></span>
      <span>上级域: <code>{{ sipInfo.domain }}</code></span>
      <span>地址: <code>{{ sipInfo.publicIp }}:{{ sipInfo.port }}</code></span>
      <span>鉴权: <el-tag size="small" :type="sipInfo.registerAuthEnabled ? 'success' : 'warning'" effect="plain">
        {{ sipInfo.registerAuthEnabled ? `开启 (${sipInfo.defaultAuthAlgorithm})` : '免鉴权' }}
      </el-tag></span>
    </div>

    <div class="gb-toolbar">
      <div class="gb-toolbar-left">
        <el-input v-model="keyword" placeholder="搜索下级平台编码 / 名称" clearable style="width: 240px" />
        <el-button type="primary" @click="loadData">查询</el-button>
      </div>
      <el-button type="success" @click="openDialog()">预配置下级平台</el-button>
    </div>

    <el-table :data="rows" border stripe v-loading="loading">
      <el-table-column prop="deviceId" label="下级平台国标编码" width="195" />
      <el-table-column prop="deviceName" label="下级平台名称" min-width="150" />
      <el-table-column label="国标版本" width="95">
        <template #default="{ row }">
          <el-tag :type="row.gbVersion === '2022' ? 'success' : 'primary'" size="small">GB{{ row.gbVersion }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="authAlgorithm" label="鉴权" width="75" />
      <el-table-column label="网络地址" width="160">
        <template #default="{ row }">{{ row.remoteIp ? `${row.remoteIp}:${row.remotePort}` : '-' }}</template>
      </el-table-column>
      <el-table-column label="目录订阅" width="100">
        <template #default="{ row }">
          <el-tag :type="(row.subscribeCycle || 0) > 0 ? 'success' : 'info'" size="small">
            {{ (row.subscribeCycle || 0) > 0 ? `${row.subscribeCycle}s` : '未订阅' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
            {{ row.onlineStatus === 1 ? '在线' : '离线' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="keepaliveTime" label="最近心跳" width="165" />
      <el-table-column label="操作" width="310" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="viewChannels(row.deviceId)">下级通道</el-button>
          <el-button link type="primary" size="small" @click="syncCatalog(row.deviceId)">同步目录</el-button>
          <el-button link type="success" size="small" @click="subscribe(row.deviceId)">订阅变更</el-button>
          <el-button link type="primary" size="small" @click="openDialog(row)">配置</el-button>
          <el-button link type="danger" size="small" @click="remove(row.deviceId)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div style="margin-top: 12px; font-size: 12px; color: #94a3b8">
      说明：下级国标平台（20位编码第11-13位为 <code>200</code>）注册到本平台时会自动识别归入本页，并默认开启 Catalog 增量订阅；也可手动预配置任意编码为下级平台。
    </div>

    <el-drawer v-model="channelDrawer" title="下级平台共享通道列表" size="700px">
      <el-table :data="channels" border size="small">
        <el-table-column prop="channelId" label="通道编码" width="190" />
        <el-table-column prop="channelName" label="通道名称" min-width="150" />
        <el-table-column prop="ptzType" label="云台" width="65" />
        <el-table-column label="状态" width="75">
          <template #default="{ row }">
            <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
              {{ row.onlineStatus === 1 ? '在线' : '离线' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <el-dialog v-model="dialogVisible" title="下级国标平台接入配置" width="520px">
      <el-form :model="form" label-width="120px">
        <el-form-item label="下级平台编码">
          <el-input v-model="form.deviceId" :disabled="editing" placeholder="20位国标中心编码 (如 xxx200xxxx)" />
        </el-form-item>
        <el-form-item label="下级平台名称">
          <el-input v-model="form.deviceName" placeholder="如：分公司视频平台" />
        </el-form-item>
        <el-form-item label="国标协议版本">
          <el-radio-group v-model="form.gbVersion">
            <el-radio value="2011">GB2011</el-radio>
            <el-radio value="2016">GB2016</el-radio>
            <el-radio value="2022">GB2022</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="注册鉴权算法">
          <el-radio-group v-model="form.authAlgorithm">
            <el-radio value="MD5">MD5</el-radio>
            <el-radio value="SM3">国密 SM3</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="目录订阅周期(秒)">
          <el-input-number v-model="form.subscribeCycle" :min="0" :max="86400" />
        </el-form-item>
        <el-form-item label="推流模式">
          <el-select v-model="form.streamMode" style="width: 100%">
            <el-option value="TCP_PASSIVE" label="TCP 被动（推荐）" />
            <el-option value="UDP" label="UDP" />
          </el-select>
        </el-form-item>
        <el-form-item label="独立接入密码">
          <el-input v-model="form.registerPassword" placeholder="留空使用平台全局密码" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dashboardApi, deviceApi, type GbChannel, type GbDevice, type SipServerConfig } from '@/api/gb'

const sipInfo = ref<SipServerConfig | null>(null)
const loading = ref(false)
const rows = ref<GbDevice[]>([])
const keyword = ref('')
const channelDrawer = ref(false)
const channels = ref<GbChannel[]>([])
const dialogVisible = ref(false)
const editing = ref(false)

const form = reactive({
  deviceId: '',
  deviceName: '',
  deviceType: 'SUB_PLATFORM',
  gbVersion: '2016',
  authAlgorithm: 'MD5',
  streamMode: 'TCP_PASSIVE',
  charset: 'GB2312',
  subscribeCycle: 3600,
  registerPassword: ''
})

async function loadData() {
  loading.value = true
  try {
    const res = await deviceApi.page({
      pageNum: 1,
      pageSize: 100,
      deviceType: 'SUB_PLATFORM',
      keyword: keyword.value || undefined
    })
    rows.value = res.records
  } finally {
    loading.value = false
  }
}

function openDialog(row?: GbDevice) {
  editing.value = !!row
  form.deviceId = row?.deviceId || ''
  form.deviceName = row?.deviceName || ''
  form.deviceType = 'SUB_PLATFORM'
  form.gbVersion = row?.gbVersion || '2016'
  form.authAlgorithm = row?.authAlgorithm || 'MD5'
  form.streamMode = row?.streamMode || 'TCP_PASSIVE'
  form.charset = row?.charset || 'GB2312'
  form.subscribeCycle = row?.subscribeCycle ?? 3600
  form.registerPassword = ''
  dialogVisible.value = true
}

async function save() {
  if (!form.deviceId) {
    ElMessage.warning('请输入 20 位下级平台国标编码')
    return
  }
  await deviceApi.updateConfig(form.deviceId, { ...form })
  ElMessage.success('下级平台接入配置已保存')
  dialogVisible.value = false
  loadData()
}

async function viewChannels(deviceId: string) {
  channels.value = await deviceApi.listChannels(deviceId)
  channelDrawer.value = true
}

async function syncCatalog(deviceId: string) {
  await deviceApi.syncCatalog(deviceId)
  ElMessage.success('已向下级平台下发全量 Catalog 目录同步指令')
}

async function subscribe(deviceId: string) {
  await deviceApi.subscribeCatalog(deviceId, 3600)
  ElMessage.success('已向下级平台下发 Catalog 实时变更订阅 (3600s)')
  loadData()
}

async function remove(deviceId: string) {
  await ElMessageBox.confirm(`确认删除下级平台 ${deviceId} 及其通道？`, '提示', { type: 'warning' })
  await deviceApi.delete(deviceId)
  ElMessage.success('已删除')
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
}

.sip-banner code {
  color: #38bdf8;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}
</style>
