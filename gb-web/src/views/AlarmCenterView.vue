<template>
  <div class="alarm-page">
    <!-- 顶部告警处置概览卡片 -->
    <div class="summary-grid">
      <div class="stat-card">
        <div class="stat-label">今日告警总数</div>
        <div class="stat-val">{{ summary.todayTotal }}</div>
      </div>
      <div class="stat-card warn">
        <div class="stat-label">待处置警情</div>
        <div class="stat-val">{{ summary.pending }}</div>
      </div>
      <div class="stat-card danger">
        <div class="stat-label">高危待处置 (1~2级)</div>
        <div class="stat-val">{{ summary.highPriorityPending }}</div>
      </div>
      <div class="stat-card ok">
        <div class="stat-label">已确认警情</div>
        <div class="stat-val">{{ summary.confirmed }}</div>
      </div>
      <div class="stat-card muted">
        <div class="stat-label">已标记误报</div>
        <div class="stat-val">{{ summary.falseAlarm }}</div>
      </div>
    </div>

    <div class="gb-page-card">
      <el-tabs v-model="activeTab">
        <!-- Tab 1: 告警处置中心 -->
        <el-tab-pane label="告警工单处置中心" name="records">
          <div class="gb-toolbar">
            <div class="gb-toolbar-left">
              <el-input v-model="deviceId" placeholder="按设备编码过滤" size="small" clearable style="width: 210px" />
              <el-select v-model="handleStatusFilter" placeholder="处置状态" size="small" clearable style="width: 120px">
                <el-option :value="0" label="待处理" />
                <el-option :value="1" label="已确认" />
                <el-option :value="2" label="误报" />
                <el-option :value="3" label="已归档" />
              </el-select>
              <el-select v-model="maxPriorityFilter" placeholder="最高级别" size="small" clearable style="width: 130px">
                <el-option :value="1" label="仅 1 级警情" />
                <el-option :value="2" label="1~2 级高危" />
                <el-option :value="3" label="1~3 级以上" />
              </el-select>
              <el-button type="primary" size="small" @click="loadData">查询</el-button>
            </div>
            <div>
              <el-button size="small" type="success" plain @click="batchConfirmAll">一键确认全部待处理</el-button>
            </div>
          </div>

          <el-table :data="rows" border size="small">
            <el-table-column prop="alarmTime" label="告警时间" width="165" />
            <el-table-column prop="deviceId" label="设备编码" width="185" />
            <el-table-column prop="channelId" label="通道编码" width="185" />
            <el-table-column label="级别" width="76">
              <template #default="{ row }">
                <el-tag :type="row.alarmPriority <= 2 ? 'danger' : 'warning'" size="small">
                  {{ row.alarmPriority }} 级
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="alarmDesc" label="告警描述" min-width="170" />
            <el-table-column label="处置状态" width="90">
              <template #default="{ row }">
                <el-tag :type="statusTagType(row.handleStatus)" size="small" effect="plain">
                  {{ statusLabel(row.handleStatus) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="处置人 / 备注" min-width="150">
              <template #default="{ row }">
                <span v-if="row.handlerName" style="font-size: 12px; color: #94a3b8">
                  {{ row.handlerName }}：{{ row.handleRemark || '-' }}
                </span>
                <span v-else style="color: #475569">-</span>
              </template>
            </el-table-column>
            <el-table-column label="处置与联动" width="210" fixed="right">
              <template #default="{ row }">
                <el-button link type="success" size="small" @click="openHandleDialog(row)">处置</el-button>
                <el-button
                  v-if="row.deviceId && row.channelId"
                  link
                  type="primary"
                  size="small"
                  @click="linkPreview(row)"
                >
                  联动预览
                </el-button>
                <el-button
                  v-if="row.deviceId && row.channelId"
                  link
                  type="warning"
                  size="small"
                  @click="linkPlayback(row)"
                >
                  查回放
                </el-button>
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
        </el-tab-pane>

        <!-- Tab 2: 告警联动规则引擎 -->
        <el-tab-pane label="告警联动规则引擎" name="rules">
          <div class="gb-toolbar">
            <span style="font-size: 13px; color: #94a3b8">
              命中规则后自动联动：云端 MP4 留证、调用球机预置位、推送电视墙大屏弹屏、发送钉钉/企微 Webhook
            </span>
            <el-button type="primary" size="small" @click="openRuleDialog()">+ 新增联动规则</el-button>
          </div>

          <el-table :data="rules" border size="small">
            <el-table-column prop="ruleName" label="规则名称" min-width="150" />
            <el-table-column label="触发范围" min-width="180">
              <template #default="{ row }">
                {{ row.deviceId || '全部设备' }} / {{ row.channelId || '全部通道' }}
              </template>
            </el-table-column>
            <el-table-column label="级别阈值" width="95">
              <template #default="{ row }">≤ {{ row.minPriority }} 级触发</template>
            </el-table-column>
            <el-table-column label="联动动作" min-width="260">
              <template #default="{ row }">
                <div style="display: flex; gap: 4px; flex-wrap: wrap">
                  <el-tag v-if="row.autoCloudRecord === 1" size="small" type="success">自动云录像</el-tag>
                  <el-tag v-if="row.autoPtzPreset" size="small" type="primary">预置位 #{{ row.autoPtzPreset }}</el-tag>
                  <el-tag v-if="row.autoTvwallCode" size="small" type="warning">电视墙 {{ row.autoTvwallCode }}</el-tag>
                  <el-tag v-if="row.webhookUrl" size="small" type="info">Webhook 推送</el-tag>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">
                  {{ row.enabled === 1 ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openRuleDialog(row)">编辑</el-button>
                <el-button link type="danger" size="small" @click="deleteRule(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- Tab 3: 国标设备告警布防 / 撤防 -->
        <el-tab-pane label="设备布防 / 撤防" name="guard">
          <el-table :data="deviceList" border size="small">
            <el-table-column prop="deviceName" label="设备名称" min-width="160" />
            <el-table-column prop="deviceId" label="国标设备ID" width="195" />
            <el-table-column prop="gbVersion" label="协议版本" width="90" />
            <el-table-column label="在线状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
                  {{ row.onlineStatus === 1 ? '在线' : '离线' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="布防控制 (GB28181 GuardCmd)" width="220">
              <template #default="{ row }">
                <el-button
                  size="small"
                  type="warning"
                  plain
                  :disabled="row.onlineStatus !== 1"
                  @click="sendGuard(row.deviceId, true)"
                >
                  下发布防 (SetGuard)
                </el-button>
                <el-button
                  size="small"
                  plain
                  :disabled="row.onlineStatus !== 1"
                  @click="sendGuard(row.deviceId, false)"
                >
                  撤防
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 单条告警处置弹窗 -->
    <el-dialog v-model="handleDialogVisible" title="警情处置闭环" width="440px">
      <el-form :model="handleForm" label-width="85px" size="small">
        <el-form-item label="处置结果">
          <el-radio-group v-model="handleForm.handleStatus">
            <el-radio :value="1">确认真实告警</el-radio>
            <el-radio :value="2">标记误报</el-radio>
            <el-radio :value="3">归档关闭</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="处置备注">
          <el-input v-model="handleForm.handleRemark" type="textarea" :rows="3" placeholder="填写现场核查与处理说明" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="handleDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitHandle">提交处置</el-button>
      </template>
    </el-dialog>

    <!-- 联动规则编辑弹窗 -->
    <el-dialog v-model="ruleDialogVisible" :title="ruleForm.id ? '编辑告警联动规则' : '新增告警联动规则'" width="540px">
      <el-form :model="ruleForm" label-width="125px" size="small">
        <el-form-item label="规则名称"><el-input v-model="ruleForm.ruleName" placeholder="如：周界高危告警自动录像+大屏弹屏" /></el-form-item>
        <el-form-item label="限定设备ID"><el-input v-model="ruleForm.deviceId" placeholder="留空表示匹配全部设备" clearable /></el-form-item>
        <el-form-item label="限定通道ID"><el-input v-model="ruleForm.channelId" placeholder="留空表示匹配全部通道" clearable /></el-form-item>
        <el-form-item label="告警级别阈值">
          <el-select v-model="ruleForm.minPriority" style="width: 100%">
            <el-option :value="1" label="1级（仅最高危触发）" />
            <el-option :value="2" label="≤ 2级（一二级高危触发）" />
            <el-option :value="3" label="≤ 3级（中高级触发）" />
            <el-option :value="4" label="≤ 4级（全部告警触发）" />
          </el-select>
        </el-form-item>
        <el-form-item label="联动云端录像">
          <el-switch v-model="ruleForm.autoCloudRecord" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="联动球机预置位">
          <el-input-number v-model="ruleForm.autoPtzPreset" :min="0" :max="255" placeholder="0表示不调用" />
        </el-form-item>
        <el-form-item label="联动电视墙弹屏">
          <el-select v-model="ruleForm.autoTvwallCode" clearable placeholder="选择目标电视墙(可选)" style="width: 100%">
            <el-option v-for="w in wallList" :key="w.wallCode" :label="`${w.wallName} (${w.wallCode})`" :value="w.wallCode!" />
          </el-select>
        </el-form-item>
        <el-form-item label="外部 Webhook">
          <el-input v-model="ruleForm.webhookUrl" placeholder="钉钉/企业微信/第三方告警回调 HTTP URL" clearable />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-switch v-model="ruleForm.enabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ruleDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveRule">保存规则</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  alarmApi,
  deviceApi,
  tvWallApi,
  type AlarmSummary,
  type DeviceTreeNode,
  type GbAlarmRecord,
  type GbAlarmRule,
  type GbTvWall
} from '@/api/gb'

const router = useRouter()
const activeTab = ref('records')
const rows = ref<GbAlarmRecord[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const deviceId = ref('')
const handleStatusFilter = ref<number | undefined>(undefined)
const maxPriorityFilter = ref<number | undefined>(undefined)

const summary = reactive<AlarmSummary>({
  todayTotal: 0,
  pending: 0,
  highPriorityPending: 0,
  confirmed: 0,
  falseAlarm: 0
})

const rules = ref<GbAlarmRule[]>([])
const wallList = ref<GbTvWall[]>([])
const deviceList = ref<DeviceTreeNode[]>([])

const handleDialogVisible = ref(false)
const handlingAlarmId = ref<string | number>('')
const handleForm = reactive({ handleStatus: 1, handleRemark: '' })

const ruleDialogVisible = ref(false)
const ruleForm = reactive<GbAlarmRule>({
  ruleName: '',
  deviceId: '',
  channelId: '',
  minPriority: 2,
  autoCloudRecord: 1,
  autoSnapshot: 0,
  autoPtzPreset: 0,
  autoTvwallCode: '',
  webhookUrl: '',
  enabled: 1
})

function statusLabel(s?: number) {
  if (s === 1) return '已确认'
  if (s === 2) return '误报'
  if (s === 3) return '已归档'
  return '待处理'
}

function statusTagType(s?: number) {
  if (s === 1) return 'success'
  if (s === 2) return 'info'
  if (s === 3) return 'primary'
  return 'danger'
}

async function loadSummary() {
  const res = await alarmApi.summary()
  Object.assign(summary, res)
}

async function loadData() {
  const res = await alarmApi.page({
    pageNum: pageNum.value,
    pageSize: pageSize.value,
    deviceId: deviceId.value || undefined,
    handleStatus: handleStatusFilter.value,
    maxPriority: maxPriorityFilter.value
  })
  rows.value = res.records
  total.value = res.total
}

async function loadRules() {
  rules.value = await alarmApi.listRules()
}

function openHandleDialog(row: GbAlarmRecord) {
  handlingAlarmId.value = row.id
  handleForm.handleStatus = row.handleStatus && row.handleStatus > 0 ? row.handleStatus : 1
  handleForm.handleRemark = row.handleRemark || ''
  handleDialogVisible.value = true
}

async function submitHandle() {
  await alarmApi.handle(handlingAlarmId.value, { ...handleForm })
  handleDialogVisible.value = false
  ElMessage.success('告警处置状态已更新')
  await Promise.all([loadData(), loadSummary()])
}

async function batchConfirmAll() {
  const count = await alarmApi.batchConfirm('值班员一键批量确认')
  ElMessage.success(`已批量确认 ${count} 条待处理警情`)
  await Promise.all([loadData(), loadSummary()])
}

function openRuleDialog(row?: GbAlarmRule) {
  Object.assign(ruleForm, row ? { ...row } : {
    id: undefined,
    ruleName: '',
    deviceId: '',
    channelId: '',
    minPriority: 2,
    autoCloudRecord: 1,
    autoSnapshot: 0,
    autoPtzPreset: 0,
    autoTvwallCode: '',
    webhookUrl: '',
    enabled: 1
  })
  ruleDialogVisible.value = true
}

async function saveRule() {
  if (!ruleForm.ruleName.trim()) {
    ElMessage.warning('请填写规则名称')
    return
  }
  await alarmApi.saveRule({
    ...ruleForm,
    autoPtzPreset: ruleForm.autoPtzPreset && ruleForm.autoPtzPreset > 0 ? ruleForm.autoPtzPreset : null
  })
  ruleDialogVisible.value = false
  ElMessage.success('告警联动规则已保存并实时生效')
  await loadRules()
}

async function deleteRule(row: GbAlarmRule) {
  if (!row.id) return
  await ElMessageBox.confirm(`确认删除联动规则「${row.ruleName}」？`, '提示', { type: 'warning' })
  await alarmApi.deleteRule(row.id)
  await loadRules()
}

async function sendGuard(devId: string, setGuard: boolean) {
  await alarmApi.controlGuard(devId, setGuard)
  ElMessage.success(`已向设备 ${devId} 下发${setGuard ? '布防 (SetGuard)' : '撤防 (ResetGuard)'} 指令`)
}

function linkPreview(row: GbAlarmRecord) {
  if (!row.deviceId || !row.channelId) return
  router.push({
    path: '/preview',
    query: {
      deviceId: row.deviceId,
      channelId: row.channelId,
      title: row.channelId,
      alarm: '1',
      alarmDesc: row.alarmDesc || '历史告警联动',
      ts: String(Date.now())
    }
  })
}

function linkPlayback(row: GbAlarmRecord) {
  if (!row.deviceId || !row.channelId) return
  router.push({
    path: '/playback',
    query: { deviceId: row.deviceId, channelId: row.channelId }
  })
}

onMounted(async () => {
  const [walls, devs] = await Promise.all([
    tvWallApi.listWalls().catch(() => []),
    deviceApi.tree().catch(() => [])
  ])
  wallList.value = walls
  deviceList.value = devs
  await Promise.all([loadSummary(), loadData(), loadRules()])
})
</script>

<style scoped>
.alarm-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
}

.stat-card {
  background: #101a2e;
  border: 1px solid #1f2e47;
  border-radius: 8px;
  padding: 12px 16px;
}

.stat-card.warn { border-color: rgba(245, 158, 11, 0.45); }
.stat-card.danger { border-color: rgba(239, 68, 68, 0.55); }
.stat-card.ok { border-color: rgba(34, 197, 94, 0.45); }

.stat-label {
  font-size: 12px;
  color: #94a3b8;
  margin-bottom: 4px;
}

.stat-val {
  font-size: 24px;
  font-weight: 700;
  color: #f1f5f9;
}

.stat-card.warn .stat-val { color: #fbbf24; }
.stat-card.danger .stat-val { color: #f87171; }
.stat-card.ok .stat-val { color: #4ade80; }
.stat-card.muted .stat-val { color: #94a3b8; }
</style>
