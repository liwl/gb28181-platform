<template>
  <div style="display: flex; flex-direction: column; gap: 14px">
    <!-- 动态发现的厂商驱动卡片栏 -->
    <div class="gb-page-card">
      <div class="gb-toolbar" style="margin-bottom: 10px">
        <span style="font-weight: 600">已加载厂商接入驱动（插件化 SPI 架构 · 新增厂商零改动自动识别）</span>
        <el-tag size="small" type="success" effect="plain">已注册 {{ drivers.length }} 个驱动</el-tag>
      </div>
      <div class="driver-grid">
        <div v-for="d in drivers" :key="d.vendorCode" class="driver-card">
          <div class="driver-title">
            <span>{{ d.vendorName }}</span>
            <el-tag size="small" effect="plain">{{ d.vendorCode }}</el-tag>
          </div>
          <div class="driver-desc">{{ d.description }}</div>
          <div class="driver-caps">
            <el-tag v-for="cap in d.capabilities" :key="cap" size="small" type="info" effect="plain">{{ cap }}</el-tag>
          </div>
        </div>
      </div>
    </div>

    <!-- SDK 设备管理表格 -->
    <div class="gb-page-card">
      <div class="gb-toolbar">
        <div class="gb-toolbar-left">
          <el-select v-model="vendorFilter" placeholder="按厂商筛选" clearable style="width: 170px">
            <el-option v-for="d in drivers" :key="d.vendorCode" :label="d.vendorName" :value="d.vendorCode" />
          </el-select>
          <el-input v-model="keyword" placeholder="设备名称 / IP" clearable style="width: 210px" />
          <el-button type="primary" @click="loadDevices">查询</el-button>
        </div>
        <el-button type="success" @click="openDialog()">+ 新增 SDK/私有协议设备</el-button>
      </div>

      <el-table :data="rows" border stripe v-loading="loading">
        <el-table-column prop="deviceName" label="设备名称" min-width="140" />
        <el-table-column label="厂商驱动" width="125">
          <template #default="{ row }">
            <el-tag size="small" :type="row.vendorCode === 'HIKVISION' ? 'primary' : row.vendorCode === 'DAHUA' ? 'success' : 'info'">
              {{ row.vendorCode }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="设备地址" width="175">
          <template #default="{ row }">{{ row.hostIp }}:{{ row.managePort }} (RTSP:{{ row.rtspPort }})</template>
        </el-table-column>
        <el-table-column prop="channelCount" label="通道数" width="75" />
        <el-table-column prop="gbVirtualDeviceId" label="虚拟国标ID (转国标编排)" width="190" />
        <el-table-column label="状态" width="85">
          <template #default="{ row }">
            <el-tooltip :disabled="!row.lastError" :content="row.lastError || ''">
              <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
                {{ row.onlineStatus === 1 ? '在线' : '离线' }}
              </el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="lastCheckTime" label="最近探测" width="160" />
        <el-table-column label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <el-button link type="success" size="small" @click="probe(row)">探测并同步通道</el-button>
            <el-button link type="primary" size="small" @click="openPreview(row)">预览/云台</el-button>
            <el-button link type="primary" size="small" @click="openDialog(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 新增/编辑 SDK 设备弹窗 -->
    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑 SDK 设备' : '新增多厂商 SDK 设备'" width="560px">
      <el-form :model="form" label-width="125px">
        <el-form-item label="设备名称"><el-input v-model="form.deviceName" placeholder="如：大门海康球机 / 库房大华NVR" /></el-form-item>
        <el-form-item label="选择厂商驱动">
          <el-select v-model="form.vendorCode" style="width: 100%" @change="onVendorChange">
            <el-option v-for="d in drivers" :key="d.vendorCode" :label="d.vendorName" :value="d.vendorCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="接入模式">
          <el-radio-group v-model="form.accessMode">
            <el-radio value="PROTOCOL_HTTP_RTSP">轻量协议直连 (ISAPI/CGI+RTSP，信创推荐)</el-radio>
            <el-radio value="NATIVE_JNA_SDK">Native JNA SDK (.so/.dll)</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="设备 IP"><el-input v-model="form.hostIp" placeholder="如 192.168.110.64" /></el-form-item>
        <el-form-item label="HTTP/SDK 端口"><el-input-number v-model="form.managePort" :min="1" :max="65535" /></el-form-item>
        <el-form-item label="RTSP 取流端口"><el-input-number v-model="form.rtspPort" :min="1" :max="65535" /></el-form-item>
        <el-form-item label="设备账号"><el-input v-model="form.username" placeholder="通常为 admin" /></el-form-item>
        <el-form-item label="设备密码"><el-input v-model="form.password" type="password" show-password placeholder="编辑时留空表示不修改密码" /></el-form-item>
        <el-form-item label="通道数量"><el-input-number v-model="form.channelCount" :min="1" :max="128" /></el-form-item>
        <el-form-item v-if="form.vendorCode === 'RTSP_GENERIC'" label="自定义 RTSP 配置">
          <el-input v-model="form.extConfig" placeholder='{"rtspUrl":"rtsp://user:pass@ip:554/stream"}' />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- SDK 实时预览与云台弹窗 -->
    <el-dialog
      v-model="previewDialog"
      :title="`SDK 实时预览 - ${previewDevice?.deviceName || ''} (${previewDevice?.vendorCode || ''})`"
      width="920px"
      @close="closePreview"
    >
      <div style="display: flex; gap: 10px; margin-bottom: 12px; align-items: center">
        <span>通道号:</span>
        <el-input-number v-model="previewChannelNo" :min="1" :max="previewDevice?.channelCount || 64" size="small" />
        <el-select v-model="previewStreamType" size="small" style="width: 110px">
          <el-option :value="0" label="主码流" />
          <el-option :value="1" label="子码流" />
        </el-select>
        <el-button type="primary" size="small" :loading="previewLoading" @click="startSdkPlay">开始拉流预览</el-button>
      </div>

      <div class="sdk-preview-grid">
        <div style="height: 430px">
          <GbVideoPlayer :play-info="previewPlayInfo" :loading="previewLoading" :title="`${previewDevice?.deviceName}-通道${previewChannelNo}`" @close="stopSdkPlay" />
        </div>
        <div class="sdk-ptz-box">
          <div style="font-weight: 600; margin-bottom: 10px; font-size: 13px">厂商 SDK 云台控制</div>
          <div class="ptz-pad">
            <div />
            <el-button size="small" @mousedown="sendSdkPtz('UP')" @mouseup="sendSdkPtz('STOP')">上</el-button>
            <div />
            <el-button size="small" @mousedown="sendSdkPtz('LEFT')" @mouseup="sendSdkPtz('STOP')">左</el-button>
            <el-button size="small" type="danger" plain @click="sendSdkPtz('STOP')">停</el-button>
            <el-button size="small" @mousedown="sendSdkPtz('RIGHT')" @mouseup="sendSdkPtz('STOP')">右</el-button>
            <div />
            <el-button size="small" @mousedown="sendSdkPtz('DOWN')" @mouseup="sendSdkPtz('STOP')">下</el-button>
            <div />
          </div>
          <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 6px; margin-top: 8px">
            <el-button size="small" @mousedown="sendSdkPtz('ZOOM_IN')" @mouseup="sendSdkPtz('STOP')">变倍 +</el-button>
            <el-button size="small" @mousedown="sendSdkPtz('ZOOM_OUT')" @mouseup="sendSdkPtz('STOP')">变倍 -</el-button>
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import GbVideoPlayer from '@/components/GbVideoPlayer.vue'
import { sdkApi, type GbSdkDevice, type PlayUrlResult, type VendorDriverDescriptor } from '@/api/gb'

const drivers = ref<VendorDriverDescriptor[]>([])
const rows = ref<GbSdkDevice[]>([])
const loading = ref(false)
const vendorFilter = ref('')
const keyword = ref('')

const dialogVisible = ref(false)
const form = reactive<GbSdkDevice>({
  deviceName: '',
  vendorCode: 'HIKVISION',
  accessMode: 'PROTOCOL_HTTP_RTSP',
  hostIp: '',
  managePort: 80,
  rtspPort: 554,
  username: 'admin',
  password: '',
  channelCount: 1,
  extConfig: ''
})

const previewDialog = ref(false)
const previewDevice = ref<GbSdkDevice | null>(null)
const previewChannelNo = ref(1)
const previewStreamType = ref(0)
const previewLoading = ref(false)
const previewPlayInfo = ref<PlayUrlResult | null>(null)

async function loadDevices() {
  loading.value = true
  try {
    rows.value = await sdkApi.listDevices({
      vendorCode: vendorFilter.value || undefined,
      keyword: keyword.value || undefined
    })
  } finally {
    loading.value = false
  }
}

function onVendorChange(code: string) {
  const found = drivers.value.find((d) => d.vendorCode === code)
  if (found) {
    form.managePort = found.defaultManagePort
    form.rtspPort = found.defaultRtspPort
  }
}

function openDialog(row?: GbSdkDevice) {
  Object.assign(form, row ? { ...row, password: '' } : {
    id: undefined,
    deviceName: '',
    vendorCode: 'HIKVISION',
    accessMode: 'PROTOCOL_HTTP_RTSP',
    hostIp: '',
    managePort: 80,
    rtspPort: 554,
    username: 'admin',
    password: '',
    channelCount: 1,
    extConfig: ''
  })
  dialogVisible.value = true
}

async function save() {
  if (!form.deviceName || !form.hostIp) {
    ElMessage.warning('请填写设备名称和 IP 地址')
    return
  }
  await sdkApi.save({ ...form })
  ElMessage.success('SDK 设备已保存')
  dialogVisible.value = false
  loadDevices()
}

async function probe(row: GbSdkDevice) {
  const res = await sdkApi.probe(row.id!)
  if (res.online) {
    ElMessage.success(`${res.message}（发现 ${res.channels.length} 路通道，已同步至编排目录通道库）`)
  } else {
    ElMessage.warning(res.message)
  }
  loadDevices()
}

async function remove(row: GbSdkDevice) {
  await ElMessageBox.confirm(`确认删除 SDK 设备「${row.deviceName}」及其映射通道？`, '提示', { type: 'warning' })
  await sdkApi.delete(row.id!)
  ElMessage.success('删除成功')
  loadDevices()
}

function openPreview(row: GbSdkDevice) {
  previewDevice.value = row
  previewChannelNo.value = 1
  previewStreamType.value = 0
  previewPlayInfo.value = null
  previewDialog.value = true
  startSdkPlay()
}

async function startSdkPlay() {
  if (!previewDevice.value?.id) return
  await stopSdkPlay()
  previewLoading.value = true
  try {
    previewPlayInfo.value = await sdkApi.play(previewDevice.value.id, previewChannelNo.value, previewStreamType.value)
  } finally {
    previewLoading.value = false
  }
}

async function stopSdkPlay() {
  if (previewPlayInfo.value) {
    await sdkApi.stop(previewPlayInfo.value.streamId).catch(() => undefined)
    previewPlayInfo.value = null
  }
}

function closePreview() {
  stopSdkPlay()
}

async function sendSdkPtz(action: string) {
  if (!previewDevice.value?.id) return
  await sdkApi.ptz(previewDevice.value.id, previewChannelNo.value, action, 128)
}

onMounted(async () => {
  drivers.value = await sdkApi.listDrivers()
  loadDevices()
})
</script>

<style scoped>
.driver-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(290px, 1fr));
  gap: 12px;
}

.driver-card {
  background: #0f172a;
  border: 1px solid #1e3a5f;
  border-radius: 6px;
  padding: 12px;
}

.driver-title {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-weight: 600;
  margin-bottom: 6px;
}

.driver-desc {
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.5;
  margin-bottom: 8px;
}

.driver-caps {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.sdk-preview-grid {
  display: grid;
  grid-template-columns: 1fr 200px;
  gap: 12px;
}

.sdk-ptz-box {
  background: #0f172a;
  border: 1px solid #1e293b;
  border-radius: 6px;
  padding: 12px;
}

.ptz-pad {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 6px;
}

.ptz-pad .el-button {
  margin-left: 0;
}
</style>
