<template>
  <div style="display: flex; flex-direction: column; gap: 16px">
    <!-- 1. 国密 SM2 商业 License 授权状态（仅支持离线签发 .lic 导入） -->
    <div class="gb-page-card">
      <div class="gb-toolbar">
        <div class="gb-toolbar-left">
          <span style="font-weight: 600">国密 SM2 商业 License 授权中心（独立离线签发 · 硬件指纹强绑定）</span>
          <el-tag :type="statusTagType" size="small">
            {{ license.status || 'UNKNOWN' }}
          </el-tag>
          <el-tag :type="license.vendorKeyConfigured ? 'success' : 'danger'" size="small" effect="plain">
            {{ license.vendorKeyConfigured ? '厂商固化公钥已就绪' : '未配置厂商公钥 (gb.license.public-key)' }}
          </el-tag>
          <el-tag :type="license.enforceEnabled ? 'primary' : 'info'" size="small" effect="plain">
            {{ license.enforceEnabled ? '配额强制拦截: 开启' : '配额强制拦截: 观察模式' }}
          </el-tag>
        </div>
        <div class="gb-toolbar-left">
          <el-button size="small" @click="cliDialog = true">离线签发 CLI 指引</el-button>
          <el-button type="primary" size="small" @click="openImportDialog">导入 .lic 授权文件</el-button>
        </div>
      </div>

      <el-alert
        v-if="!license.vendorKeyConfigured"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        title="服务端尚未配置厂商固化 SM2 验签公钥 (gb.license.public-key)。请由厂商使用独立工具 gb-license-tool keygen 生成密钥对，并将公钥烧录至部署环境变量 GB_LICENSE_PUBLIC_KEY 后重启服务。"
      />

      <el-descriptions :column="2" border>
        <el-descriptions-item label="授权状态">{{ license.statusText || '-' }}</el-descriptions-item>
        <el-descriptions-item label="本机硬件指纹（提供给厂商签发）">
          <div style="display: flex; align-items: center; gap: 8px">
            <code style="color: #38bdf8">{{ license.localMachineFingerprint || '-' }}</code>
            <el-button link type="primary" size="small" @click="copyFingerprint">复制指纹</el-button>
          </div>
        </el-descriptions-item>
        <el-descriptions-item label="授权客户名称">{{ license.customerName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="授权绑定指纹">
          <code>{{ license.boundFingerprint || '-' }}</code>
        </el-descriptions-item>
        <el-descriptions-item label="通道容量 (已用 / 授权上限)">
          <div style="display: flex; align-items: center; gap: 12px">
            <span>{{ license.currentChannels ?? 0 }} / {{ license.maxChannels ?? 0 }} 路</span>
            <el-progress
              :percentage="channelUsagePercent"
              :status="channelUsagePercent >= 90 ? 'exception' : undefined"
              style="width: 140px"
            />
          </div>
        </el-descriptions-item>
        <el-descriptions-item label="并发拉流上限">
          {{ license.maxStreams ?? 0 }} 路并发流
        </el-descriptions-item>
        <el-descriptions-item label="已授权功能模块">{{ license.enabledModules || '-' }}</el-descriptions-item>
        <el-descriptions-item label="授权到期时间">{{ license.expireTime || '永久 / 评估模式' }}</el-descriptions-item>
      </el-descriptions>
    </div>

    <!-- 2. 第三方开放平台 OpenAPI & 嵌入式播放器 -->
    <div class="gb-page-card">
      <div class="gb-toolbar">
        <span style="font-weight: 600">开放平台 OpenAPI（SM3 签名鉴权）& 一行代码嵌入式 iframe 播放器</span>
        <div class="gb-toolbar-left">
          <el-button size="small" type="success" @click="createApp">创建第三方 AppKey</el-button>
          <el-button size="small" type="primary" @click="openEmbedGenerator">生成嵌入式 iframe 链接</el-button>
        </div>
      </div>

      <el-table :data="openApps" border size="small">
        <el-table-column prop="appName" label="接入应用名称" min-width="150" />
        <el-table-column prop="appKey" label="AppKey" width="180" />
        <el-table-column prop="appSecret" label="AppSecret (SM3签名密钥)" min-width="240" />
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="danger" size="small" @click="deleteApp(row.id!)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 导入离线 .lic 授权对话框（Web 端仅支持导入与验签，严禁在线签发） -->
    <el-dialog v-model="importDialog" title="导入厂商离线签发的 .lic 授权文件" width="600px">
      <el-tabs v-model="importTab">
        <el-tab-pane label="上传 .lic 文件" name="file">
          <el-upload
            drag
            :auto-upload="false"
            :limit="1"
            accept=".lic,.txt"
            :on-change="onFileChange"
            :on-remove="() => (selectedFile = null)"
          >
            <div style="padding: 16px 0">
              <div style="font-size: 14px; color: #e2e8f0">将厂商交付的 <code>.lic</code> 授权文件拖拽至此，或点击选择文件</div>
              <div style="font-size: 12px; color: #64748b; margin-top: 6px">
                服务端将强制使用内置固化 SM2 公钥完成防篡改验签与本机硬件指纹比对
              </div>
            </div>
          </el-upload>
        </el-tab-pane>

        <el-tab-pane label="粘贴授权密文" name="text">
          <el-input
            v-model="licenseText"
            type="textarea"
            :rows="8"
            placeholder="-----BEGIN GB28181 LICENSE-----&#10;...&#10;-----END GB28181 LICENSE-----"
          />
        </el-tab-pane>
      </el-tabs>

      <template #footer>
        <el-button @click="importDialog = false">取消</el-button>
        <el-button type="primary" :loading="importing" @click="doImportLicense">校验 SM2 签名并导入生效</el-button>
      </template>
    </el-dialog>

    <!-- 独立离线签发工具 CLI 使用指引 -->
    <el-dialog v-model="cliDialog" title="厂商独立离线授权签发工具 (gb-license-tool) 指引" width="680px">
      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 12px"
        title="出于商业防盗版安全设计，SM2 签发私钥严禁进入服务端或 Web 端。请由厂商在离线受控主机使用 gb-license-tool 签发 .lic 文件。"
      />
      <pre class="cli-box">{{ cliCommands }}</pre>
      <template #footer>
        <el-button @click="copyCli">复制全部命令</el-button>
        <el-button type="primary" @click="cliDialog = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 生成第三方系统嵌入式 iframe -->
    <el-dialog v-model="embedDialog" title="生成第三方系统免登录嵌入式播放器" width="600px">
      <el-form label-width="100px">
        <el-form-item label="选择 AppKey">
          <el-select v-model="embedAppKey" style="width: 100%">
            <el-option v-for="a in openApps" :key="a.appKey" :label="`${a.appName} (${a.appKey})`" :value="a.appKey!" />
          </el-select>
        </el-form-item>
        <el-form-item label="选择视频通道">
          <el-select v-model="embedChannelKey" filterable style="width: 100%">
            <el-option v-for="c in allChannels" :key="`${c.deviceId}::${c.channelId}`" :label="`${c.deviceName} / ${c.channelName || c.channelId}`" :value="`${c.deviceId}::${c.channelId}`" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="doGenEmbed">生成签名嵌入代码</el-button>
        </el-form-item>
        <el-form-item v-if="embedHtml" label="iframe 代码">
          <el-input v-model="embedHtml" type="textarea" :rows="3" readonly />
        </el-form-item>
      </el-form>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus'
import { deviceApi, licenseApi, type FlatChannelItem, type SysOpenApp } from '@/api/gb'

const license = ref<Record<string, unknown>>({})
const openApps = ref<SysOpenApp[]>([])

const importDialog = ref(false)
const importTab = ref<'file' | 'text'>('file')
const selectedFile = ref<File | null>(null)
const licenseText = ref('')
const importing = ref(false)
const cliDialog = ref(false)

const embedDialog = ref(false)
const allChannels = ref<FlatChannelItem[]>([])
const embedAppKey = ref('')
const embedChannelKey = ref('')
const embedHtml = ref('')

const statusTagType = computed(() => {
  const s = String(license.value.status || '')
  if (s === 'VALID') return 'success'
  if (s === 'TRIAL') return 'warning'
  return 'danger'
})

const channelUsagePercent = computed(() => {
  const cur = Number(license.value.currentChannels || 0)
  const max = Number(license.value.maxChannels || 0)
  if (max <= 0) return 0
  return Math.min(100, Math.round((cur / max) * 100))
})

const cliCommands = computed(() => {
  const fp = String(license.value.localMachineFingerprint || '<客户机硬件指纹>')
  return `# 1. 厂商一次性生成 SM2 密钥对（私钥离线妥善保管，公钥配置到服务端 GB_LICENSE_PUBLIC_KEY）
java -jar gb-license-tool/target/gb-license-tool-1.0.0.jar keygen --out ./vendor-keys

# 2. 按本机硬件指纹离线签发正式商业 .lic 授权文件
java -jar gb-license-tool/target/gb-license-tool-1.0.0.jar issue \\
  --private-key ./vendor-keys/vendor-sm2.key \\
  --customer "某某省智慧政务视频联网中心" \\
  --fingerprint "${fp}" \\
  --max-channels 2000 \\
  --max-streams 500 \\
  --days 365 \\
  --modules GB2011,GB2016,GB2022,SDK,CASCADE,CLOUD_RECORD,VQD,OPENAPI \\
  --out ./customer.lic

# 3. 交付前离线验签自检
java -jar gb-license-tool/target/gb-license-tool-1.0.0.jar verify \\
  --public-key ./vendor-keys/vendor-sm2.pub \\
  --license ./customer.lic`
})

async function loadAll() {
  const [lic, apps] = await Promise.all([licenseApi.status(), licenseApi.listOpenApps()])
  license.value = lic
  openApps.value = apps
}

function openImportDialog() {
  selectedFile.value = null
  licenseText.value = ''
  importTab.value = 'file'
  importDialog.value = true
}

function onFileChange(file: UploadFile) {
  selectedFile.value = file.raw || null
}

async function doImportLicense() {
  importing.value = true
  try {
    if (importTab.value === 'file') {
      if (!selectedFile.value) {
        ElMessage.warning('请先选择 .lic 授权文件')
        return
      }
      license.value = await licenseApi.importFile(selectedFile.value)
    } else {
      if (!licenseText.value.trim()) {
        ElMessage.warning('请先粘贴 .lic 授权内容')
        return
      }
      license.value = await licenseApi.importText(licenseText.value.trim())
    }
    ElMessage.success('国密 SM2 授权验签通过并已生效')
    importDialog.value = false
  } finally {
    importing.value = false
  }
}

async function copyFingerprint() {
  const fp = String(license.value.localMachineFingerprint || '')
  if (!fp) return
  await navigator.clipboard.writeText(fp)
  ElMessage.success('已复制本机硬件指纹')
}

async function copyCli() {
  await navigator.clipboard.writeText(cliCommands.value)
  ElMessage.success('已复制签发命令')
}

async function createApp() {
  const { value } = await ElMessageBox.prompt('输入第三方业务系统名称（如：智慧园区综合平台）', '创建 OpenAPI 应用')
  await licenseApi.saveOpenApp({ appName: value })
  ElMessage.success('AppKey 与 SM3 AppSecret 已生成')
  loadAll()
}

async function deleteApp(id: string) {
  await licenseApi.deleteOpenApp(id)
  ElMessage.success('已删除')
  loadAll()
}

async function openEmbedGenerator() {
  allChannels.value = await deviceApi.allChannels()
  embedAppKey.value = openApps.value[0]?.appKey || ''
  embedHtml.value = ''
  embedDialog.value = true
}

async function doGenEmbed() {
  if (!embedAppKey.value || !embedChannelKey.value) {
    ElMessage.warning('请先创建 AppKey 并选择通道')
    return
  }
  const [dev, ch] = embedChannelKey.value.split('::')
  const res = await licenseApi.generateEmbedUrl(embedAppKey.value, dev, ch)
  embedHtml.value = res.iframeHtml.replace('src="/embed', `src="${window.location.origin}/embed`)
}

onMounted(loadAll)
</script>

<style scoped>
.cli-box {
  background: #0b1324;
  border: 1px solid #1e293b;
  border-radius: 6px;
  padding: 12px 14px;
  color: #7dd3fc;
  font-size: 12px;
  line-height: 1.6;
  overflow-x: auto;
  margin: 0;
}
</style>
