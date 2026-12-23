<template>
  <div class="dashboard">
    <el-row :gutter="16">
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">接入设备 (在线 / 总数)</div>
          <div class="stat-value accent">{{ stats.onlineDevices }} / {{ stats.totalDevices }}</div>
          <div class="stat-sub">GB2011: {{ stats.gb2011Count || 0 }} · GB2016: {{ stats.gb2016Count }} · GB2022: {{ stats.gb2022Count }}</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">视频通道 (在线 / 总数)</div>
          <div class="stat-value success">{{ stats.onlineChannels }} / {{ stats.totalChannels }}</div>
          <div class="stat-sub">支持主/子码流按需调度</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">当前活跃视频流</div>
          <div class="stat-value warn">{{ stats.activeStreams }}</div>
          <div class="stat-sub">流媒体节点在线: {{ stats.onlineMediaNodes }} / {{ stats.totalMediaNodes }}</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">今日告警事件</div>
          <div class="stat-value danger">{{ stats.todayAlarms }}</div>
          <div class="stat-sub">上级级联在线平台: {{ stats.cascadeOnline }}</div>
        </div>
      </el-col>
    </el-row>

    <!-- 本平台国标 SIP 服务端接入配置 -->
    <div class="gb-page-card" style="margin-top: 16px">
      <div class="gb-toolbar">
        <div class="gb-toolbar-left">
          <span style="font-weight: 600">本平台国标接入参数（SIP 服务端配置）</span>
          <el-tag size="small" type="primary" effect="plain">UDP / TCP {{ sipConfig.port }}</el-tag>
          <el-tag size="small" :type="sipConfig.registerAuthEnabled ? 'success' : 'warning'" effect="plain">
            {{ sipConfig.registerAuthEnabled ? `已开启鉴权 (${sipConfig.defaultAuthAlgorithm})` : '免鉴权模式' }}
          </el-tag>
        </div>
        <div class="gb-toolbar-left">
          <el-switch
            :model-value="sipConfig.registerAuthEnabled"
            active-text="注册鉴权"
            inactive-text="免鉴权"
            inline-prompt
            @change="toggleRegisterAuth"
          />
          <el-button size="small" @click="openEditSip">在线修改运行参数</el-button>
          <el-button size="small" type="primary" @click="loadAll">刷新</el-button>
        </div>
      </div>

      <el-alert
        v-if="sipConfig.publicIp === '127.0.0.1'"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        title="当前 SIP 对外地址为 127.0.0.1，跨机接入真实摄像头时请点击右上角修改为宿主机局域网/公网 IP（或修改 application.yml 中 gb.sip.public-ip）。"
      />

      <el-descriptions :column="2" border>
        <el-descriptions-item label="SIP 服务器 ID">
          <span class="mono">{{ sipConfig.serverId }}</span>
          <el-button link type="primary" size="small" style="margin-left: 8px" @click="copyText(sipConfig.serverId)">复制</el-button>
        </el-descriptions-item>
        <el-descriptions-item label="SIP 服务器域">
          <span class="mono">{{ sipConfig.domain }}</span>
          <el-button link type="primary" size="small" style="margin-left: 8px" @click="copyText(sipConfig.domain)">复制</el-button>
        </el-descriptions-item>
        <el-descriptions-item label="SIP 对外地址 / 端口">
          <span class="mono">{{ sipConfig.publicIp }}:{{ sipConfig.port }}</span>
          <span style="color: #64748b; margin-left: 8px">(监听 {{ sipConfig.listenIp }})</span>
        </el-descriptions-item>
        <el-descriptions-item label="全局默认注册密码">
          <span class="mono">{{ showPwd ? (sipConfig.password || '(免密接入)') : (sipConfig.password ? '••••••••' : '(免密接入)') }}</span>
          <el-button link type="primary" size="small" style="margin-left: 8px" @click="showPwd = !showPwd">
            {{ showPwd ? '隐藏' : '查看' }}
          </el-button>
          <el-button v-if="sipConfig.password" link type="primary" size="small" @click="copyText(sipConfig.password)">复制</el-button>
        </el-descriptions-item>
        <el-descriptions-item label="默认注册摘要算法">
          {{ sipConfig.defaultAuthAlgorithm === 'SM3' ? '国密 SM3 (GB/T 28181-2022)' : 'MD5 (GB/T 28181-2016)' }}
        </el-descriptions-item>
        <el-descriptions-item label="心跳离线超时">
          {{ sipConfig.keepaliveTimeoutSeconds }} 秒
        </el-descriptions-item>
      </el-descriptions>
    </div>

    <div class="gb-page-card" style="margin-top: 16px">
      <div class="gb-toolbar">
        <span style="font-weight: 600">平台架构与合规能力</span>
      </div>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="支持协议标准">GB/T 28181-2011 / 2016 / 2022 + 海康/大华多厂商 SDK</el-descriptions-item>
        <el-descriptions-item label="认证安全能力">Digest MD5 (2016) / 国密 Digest SM3 (2022) / SM3 防篡改审计</el-descriptions-item>
        <el-descriptions-item label="流媒体分发引擎">ZLMediaKit (WebRTC / WS-FLV / HTTP-FLV / HLS / RTSP)</el-descriptions-item>
        <el-descriptions-item label="数据库信创兼容">MySQL 8 / 达梦 DM8 / 人大金仓 KingbaseES / openGauss</el-descriptions-item>
      </el-descriptions>
    </div>

    <!-- 在线修改运行参数弹窗 -->
    <el-dialog v-model="editDialog" title="在线修改国标 SIP 运行参数（即时生效）" width="500px">
      <el-form :model="editForm" label-width="120px">
        <el-form-item label="对外可达 IP">
          <el-input v-model="editForm.publicIp" placeholder="如 192.168.110.199" />
        </el-form-item>
        <el-form-item label="开启注册鉴权">
          <el-switch v-model="editForm.registerAuthEnabled" active-text="开启" inactive-text="免鉴权放行" />
        </el-form-item>
        <el-form-item label="全局注册密码">
          <el-input v-model="editForm.password" placeholder="留空也表示免鉴权接入" clearable />
        </el-form-item>
        <el-form-item label="默认鉴权算法">
          <el-radio-group v-model="editForm.defaultAuthAlgorithm">
            <el-radio value="MD5">MD5 (GB2016)</el-radio>
            <el-radio value="SM3">国密 SM3 (GB2022)</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="心跳超时(秒)">
          <el-input-number v-model="editForm.keepaliveTimeoutSeconds" :min="30" :max="3600" />
        </el-form-item>
      </el-form>
      <div style="font-size: 12px; color: #94a3b8; padding-left: 120px">
        提示：此处修改实时生效于内存；若需重启后持久化，请同步修改 application.yml 或 .env。
      </div>
      <template #footer>
        <el-button @click="editDialog = false">取消</el-button>
        <el-button type="primary" @click="saveSipConfig">保存生效</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { dashboardApi, type DashboardStats, type SipServerConfig } from '@/api/gb'

const showPwd = ref(false)
const editDialog = ref(false)

const stats = ref<DashboardStats>({
  totalDevices: 0,
  onlineDevices: 0,
  gb2016Count: 0,
  gb2022Count: 0,
  totalChannels: 0,
  onlineChannels: 0,
  activeStreams: 0,
  todayAlarms: 0,
  totalMediaNodes: 0,
  onlineMediaNodes: 0,
  cascadeOnline: 0
})

const sipConfig = ref<SipServerConfig>({
  serverId: '',
  domain: '',
  listenIp: '0.0.0.0',
  publicIp: '',
  port: 5060,
  registerAuthEnabled: true,
  password: '',
  defaultAuthAlgorithm: 'MD5',
  keepaliveTimeoutSeconds: 180,
  nonceExpireSeconds: 60
})

const editForm = reactive({
  publicIp: '',
  registerAuthEnabled: true,
  password: '',
  defaultAuthAlgorithm: 'MD5',
  keepaliveTimeoutSeconds: 180
})

async function loadAll() {
  const [s, cfg] = await Promise.all([dashboardApi.stats(), dashboardApi.getSipConfig()])
  stats.value = s
  sipConfig.value = cfg
}

function openEditSip() {
  editForm.publicIp = sipConfig.value.publicIp
  editForm.registerAuthEnabled = sipConfig.value.registerAuthEnabled
  editForm.password = sipConfig.value.password
  editForm.defaultAuthAlgorithm = sipConfig.value.defaultAuthAlgorithm
  editForm.keepaliveTimeoutSeconds = sipConfig.value.keepaliveTimeoutSeconds
  editDialog.value = true
}

async function toggleRegisterAuth(val: string | number | boolean) {
  const enabled = Boolean(val)
  sipConfig.value = await dashboardApi.updateSipConfig({ registerAuthEnabled: enabled })
  ElMessage.success(enabled ? '已开启设备 SIP 注册鉴权' : '已切换为免鉴权模式（设备注册直接放行）')
}

async function saveSipConfig() {
  sipConfig.value = await dashboardApi.updateSipConfig({ ...editForm })
  ElMessage.success('国标 SIP 运行参数已更新并即时生效')
  editDialog.value = false
}

async function copyText(text: string) {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.info(`请手动复制: ${text}`)
  }
}

onMounted(loadAll)
</script>

<style scoped>
.stat-card {
  position: relative;
  background: linear-gradient(145deg, #111c33 0%, #0c1425 100%);
  border: 1px solid #1e3150;
  border-radius: 10px;
  padding: 20px 22px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.22);
  transition: transform 0.2s ease, border-color 0.2s ease;
  overflow: hidden;
}

.stat-card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 3px;
  background: linear-gradient(90deg, #0ea5e9, #38bdf8);
  opacity: 0.8;
}

.stat-card:hover {
  transform: translateY(-2px);
  border-color: rgba(56, 189, 248, 0.45);
}

.stat-label {
  font-size: 13px;
  color: #94a3b8;
  letter-spacing: 0.3px;
}

.stat-value {
  font-size: 30px;
  font-weight: 700;
  margin: 10px 0 8px;
  font-variant-numeric: tabular-nums;
}

.stat-value.accent { color: #38bdf8; }
.stat-value.success { color: #4ade80; }
.stat-value.warn { color: #fbbf24; }
.stat-value.danger { color: #f87171; }

.stat-sub {
  font-size: 12px;
  color: #64748b;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  color: #38bdf8;
}
</style>
