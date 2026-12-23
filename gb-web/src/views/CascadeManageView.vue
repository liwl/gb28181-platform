<template>
  <div class="gb-page-card">
    <div class="gb-toolbar">
      <span style="font-weight: 600">上级国标级联平台管理（授权编排目录 · 一键推送目录 · 自动响应上级取流）</span>
      <el-button type="primary" size="small" @click="openDialog()">新增上级平台</el-button>
    </div>

    <el-table :data="platforms" border size="small">
      <el-table-column prop="platformName" label="上级平台名称" min-width="140" />
      <el-table-column prop="serverGbId" label="上级国标ID" width="185" />
      <el-table-column label="上级地址" width="160">
        <template #default="{ row }">{{ row.serverIp }}:{{ row.serverPort }}</template>
      </el-table-column>
      <el-table-column prop="gbVersion" label="版本" width="70" />
      <el-table-column prop="authAlgorithm" label="鉴权" width="70" />
      <el-table-column label="注册状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
            {{ row.onlineStatus === 1 ? '已注册' : '离线' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="370" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="toggle(row)">
            {{ row.enabled === 1 ? '停用注销' : '启用注册' }}
          </el-button>
          <el-button link type="success" size="small" @click="openAuthDrawer(row)">授权编排目录</el-button>
          <el-button link type="warning" size="small" @click="pushCatalog(row)">推送目录</el-button>
          <el-button link type="primary" size="small" @click="openDialog(row)">编辑</el-button>
          <el-button link type="danger" size="small" @click="remove(row.id!)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 上级平台新增/编辑弹窗 -->
    <el-dialog v-model="dialogVisible" title="上级级联平台配置" width="540px">
      <el-form :model="form" label-width="120px">
        <el-form-item label="平台名称"><el-input v-model="form.platformName" /></el-form-item>
        <el-form-item label="上级国标ID"><el-input v-model="form.serverGbId" /></el-form-item>
        <el-form-item label="上级国标域"><el-input v-model="form.serverGbDomain" /></el-form-item>
        <el-form-item label="上级 SIP IP"><el-input v-model="form.serverIp" /></el-form-item>
        <el-form-item label="上级 SIP 端口"><el-input-number v-model="form.serverPort" :min="1" :max="65535" /></el-form-item>
        <el-form-item label="本级注册编码"><el-input v-model="form.deviceGbId" /></el-form-item>
        <el-form-item label="级联注册密码"><el-input v-model="form.registerPassword" show-password /></el-form-item>
        <el-form-item label="国标版本">
          <el-radio-group v-model="form.gbVersion">
            <el-radio value="2011">GB2011</el-radio>
            <el-radio value="2016">GB2016</el-radio>
            <el-radio value="2022">GB2022</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="鉴权算法">
          <el-radio-group v-model="form.authAlgorithm">
            <el-radio value="MD5">MD5</el-radio>
            <el-radio value="SM3">国密 SM3</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 授权编排目录树抽屉 -->
    <el-drawer
      v-model="authDrawer"
      :title="`授权编排目录至上级平台「${activePlatform?.platformName || ''}」`"
      size="540px"
    >
      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 14px"
        title="勾选下方编排目录后保存，系统会自动将该目录（及子目录）下的所有通道及虚拟树层级授权给该上级平台；点击「保存并推送目录」可立即推送给上级。"
      />

      <el-tree
        ref="groupTreeRef"
        :data="catalogTree"
        node-key="id"
        show-checkbox
        default-expand-all
        :props="{ label: 'groupName', children: 'children' }"
      >
        <template #default="{ data }">
          <span>{{ data.groupName }}</span>
          <span style="margin-left: 8px; color: #38bdf8; font-size: 12px">
            ({{ data.channels.length }} 路通道 · {{ data.groupCode }})
          </span>
        </template>
      </el-tree>

      <el-divider />
      <div style="font-size: 13px; margin-bottom: 8px; color: #94a3b8">
        当前已授权推送通道数：<strong>{{ boundChannels.length }}</strong> 路
      </div>

      <template #footer>
        <el-button @click="authDrawer = false">取消</el-button>
        <el-button type="primary" @click="saveGroupAuth(false)">仅保存授权</el-button>
        <el-button type="success" @click="saveGroupAuth(true)">保存并推送目录</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type ElTree } from 'element-plus'
import {
  cascadeApi,
  catalogApi,
  type CatalogTreeNode,
  type GbParentPlatform,
  type PlatformChannelRel
} from '@/api/gb'

const platforms = ref<GbParentPlatform[]>([])
const dialogVisible = ref(false)
const authDrawer = ref(false)
const activePlatform = ref<GbParentPlatform | null>(null)
const catalogTree = ref<CatalogTreeNode[]>([])
const boundChannels = ref<PlatformChannelRel[]>([])
const groupTreeRef = ref<InstanceType<typeof ElTree> | null>(null)

const form = reactive<GbParentPlatform>({
  platformName: '',
  serverGbId: '',
  serverGbDomain: '',
  serverIp: '',
  serverPort: 5060,
  deviceGbId: '34020000002000000001',
  registerPassword: '',
  gbVersion: '2016',
  authAlgorithm: 'MD5',
  sipTransport: 'UDP',
  charset: 'GB2312',
  expires: 3600,
  keepaliveInterval: 60,
  enabled: 0
})

async function loadData() {
  platforms.value = await cascadeApi.list()
}

function openDialog(row?: GbParentPlatform) {
  Object.assign(form, row || {
    id: undefined,
    platformName: '',
    serverGbId: '',
    serverGbDomain: '',
    serverIp: '',
    serverPort: 5060,
    deviceGbId: '34020000002000000001',
    registerPassword: '',
    gbVersion: '2016',
    authAlgorithm: 'MD5',
    sipTransport: 'UDP',
    charset: 'GB2312',
    expires: 3600,
    keepaliveInterval: 60,
    enabled: 0
  })
  dialogVisible.value = true
}

async function save() {
  await cascadeApi.save({ ...form })
  ElMessage.success('级联平台保存成功')
  dialogVisible.value = false
  loadData()
}

async function toggle(row: GbParentPlatform) {
  const next = row.enabled !== 1
  await cascadeApi.toggle(row.id!, next)
  ElMessage.success(next ? '已触发向上级平台注册' : '已向上级平台发起注销')
  loadData()
}

async function openAuthDrawer(row: GbParentPlatform) {
  activePlatform.value = row
  const [tree, bound] = await Promise.all([
    catalogApi.tree(),
    cascadeApi.listBoundChannels(row.id!)
  ])
  catalogTree.value = tree
  boundChannels.value = bound
  authDrawer.value = true

  await nextTick()
  const checkedGroupIds = Array.from(new Set(bound.map((b) => b.groupId).filter(Boolean) as string[]))
  groupTreeRef.value?.setCheckedKeys(checkedGroupIds)
}

async function saveGroupAuth(andPush: boolean) {
  if (!activePlatform.value?.id || !groupTreeRef.value) return
  const checkedKeys = groupTreeRef.value.getCheckedKeys(false) as string[]
  const res = await cascadeApi.bindByGroups(activePlatform.value.id, checkedKeys)
  ElMessage.success(`授权已保存：覆盖 ${res.groupCount} 个目录节点，共 ${res.channelCount} 路通道`)
  boundChannels.value = await cascadeApi.listBoundChannels(activePlatform.value.id)
  if (andPush) {
    await pushCatalog(activePlatform.value)
  }
  authDrawer.value = false
}

async function pushCatalog(row: GbParentPlatform) {
  const res = await cascadeApi.pushCatalog(row.id!)
  ElMessage.success(`已向上级平台「${res.platformName}」推送 ${res.pushedItems} 条编排目录/通道`)
}

async function remove(id: string | number) {
  await ElMessageBox.confirm('确认删除该上级级联平台配置？', '提示', { type: 'warning' })
  await cascadeApi.delete(id)
  ElMessage.success('删除成功')
  loadData()
}

onMounted(loadData)
</script>
