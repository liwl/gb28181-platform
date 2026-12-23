<template>
  <div style="display: flex; flex-direction: column; gap: 16px">
    <div class="gb-page-card">
      <div class="gb-toolbar">
        <span style="font-weight: 600">当前活跃视频流 ({{ activeStreams.length }})</span>
        <el-button size="small" type="primary" @click="loadAll">刷新</el-button>
      </div>
      <el-table :data="activeStreams" border size="small">
        <el-table-column prop="streamId" label="流标识" min-width="220" />
        <el-table-column prop="sessionType" label="类型" width="100" />
        <el-table-column prop="deviceId" label="设备编码" width="185" />
        <el-table-column prop="channelId" label="通道编码" width="185" />
        <el-table-column prop="ssrc" label="SSRC" width="110" />
        <el-table-column prop="rtpPort" label="RTP端口" width="90" />
        <el-table-column prop="mediaServerId" label="流媒体节点" width="120" />
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="danger" size="small" @click="forceStop(row.streamId)">强制断流</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="gb-page-card">
      <div class="gb-toolbar">
        <span style="font-weight: 600">流媒体节点集群 (ZLMediaKit)</span>
        <el-button size="small" type="success" @click="openNodeDialog()">新增节点</el-button>
      </div>
      <el-table :data="nodes" border size="small">
        <el-table-column prop="serverId" label="节点ID" width="140" />
        <el-table-column prop="apiIp" label="内网API IP" width="130" />
        <el-table-column prop="sdpIp" label="SDP收流IP" width="130" />
        <el-table-column prop="streamIp" label="客户端拉流IP" width="140" />
        <el-table-column prop="httpPort" label="HTTP端口" width="90" />
        <el-table-column prop="rtpPortRange" label="RTP端口池" width="120" />
        <el-table-column prop="weight" label="权重" width="70" />
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
              {{ row.onlineStatus === 1 ? '在线' : '离线' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openNodeDialog(row)">编辑</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="nodeDialog" title="流媒体节点配置" width="520px">
      <el-form :model="nodeForm" label-width="115px">
        <el-form-item label="节点ID"><el-input v-model="nodeForm.serverId" /></el-form-item>
        <el-form-item label="API 内网 IP"><el-input v-model="nodeForm.apiIp" /></el-form-item>
        <el-form-item label="SDP 推流 IP"><el-input v-model="nodeForm.sdpIp" /></el-form-item>
        <el-form-item label="前端拉流 IP"><el-input v-model="nodeForm.streamIp" /></el-form-item>
        <el-form-item label="HTTP 端口"><el-input-number v-model="nodeForm.httpPort" :min="1" :max="65535" /></el-form-item>
        <el-form-item label="RTP 端口池"><el-input v-model="nodeForm.rtpPortRange" /></el-form-item>
        <el-form-item label="API Secret"><el-input v-model="nodeForm.apiSecret" /></el-form-item>
        <el-form-item label="负载权重"><el-input-number v-model="nodeForm.weight" :min="1" :max="1000" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="nodeDialog = false">取消</el-button>
        <el-button type="primary" @click="saveNode">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { mediaApi, streamApi, type GbMediaServer, type GbStreamSession } from '@/api/gb'

const activeStreams = ref<GbStreamSession[]>([])
const nodes = ref<GbMediaServer[]>([])
const nodeDialog = ref(false)
const nodeForm = reactive<GbMediaServer>({
  serverId: '',
  apiIp: '127.0.0.1',
  sdpIp: '127.0.0.1',
  streamIp: '127.0.0.1',
  httpPort: 8080,
  rtpMultiPort: 1,
  rtpSinglePort: 10000,
  rtpPortRange: '30000-30500',
  apiSecret: '',
  weight: 100
})

async function loadAll() {
  const [s, n] = await Promise.all([streamApi.listActive(), mediaApi.list()])
  activeStreams.value = s
  nodes.value = n
}

async function forceStop(streamId: string) {
  await streamApi.stop(streamId)
  ElMessage.success('已强制断开流并回收资源')
  loadAll()
}

function openNodeDialog(row?: GbMediaServer) {
  Object.assign(nodeForm, row || {
    id: undefined,
    serverId: '',
    apiIp: '127.0.0.1',
    sdpIp: '127.0.0.1',
    streamIp: '127.0.0.1',
    httpPort: 8080,
    rtpMultiPort: 1,
    rtpSinglePort: 10000,
    rtpPortRange: '30000-30500',
    apiSecret: 'gb28181_zlm_secret_2026_xinchuang',
    weight: 100
  })
  nodeDialog.value = true
}

async function saveNode() {
  await mediaApi.save({ ...nodeForm })
  ElMessage.success('节点配置已保存')
  nodeDialog.value = false
  loadAll()
}

onMounted(loadAll)
</script>
