<template>
  <div class="catalog-layout">
    <!-- 左侧：自定义虚拟目录树 -->
    <div class="gb-page-card tree-card">
      <div class="gb-toolbar">
        <span style="font-weight: 600">虚拟目录树 (215/216)</span>
        <el-button size="small" type="primary" @click="openGroupDialog(undefined, '0')">+ 顶级分组</el-button>
      </div>

      <el-tree
        v-if="treeData.length > 0"
        :data="treeData"
        node-key="id"
        default-expand-all
        highlight-current
        :expand-on-click-node="false"
        :props="{ label: 'groupName', children: 'children' }"
        @node-click="onSelectNode"
      >
        <template #default="{ data }">
          <div class="tree-node-row">
            <div class="node-main">
              <span class="node-name">{{ data.groupName }}</span>
              <span class="node-count">({{ data.channels.length }})</span>
            </div>
            <div class="node-actions" @click.stop>
              <el-button link type="primary" size="small" @click="openGroupDialog(undefined, data.id)">+子级</el-button>
              <el-button link type="primary" size="small" @click="openGroupDialog(data)">改</el-button>
              <el-button link type="danger" size="small" @click="deleteGroup(data)">删</el-button>
            </div>
          </div>
        </template>
      </el-tree>
      <el-empty v-else description="暂无编排目录，点击右上角创建" :image-size="64" />
    </div>

    <!-- 右侧：当前目录下挂载的通道编排列表 -->
    <div class="gb-page-card right-card">
      <div class="gb-toolbar">
        <div>
          <span style="font-weight: 600">
            {{ selectedNode ? `目录「${selectedNode.groupName}」已编排通道` : '请在左侧选择一个编排目录' }}
          </span>
          <span v-if="selectedNode" class="group-code-tag">国标码: {{ selectedNode.groupCode }}</span>
        </div>
        <div class="gb-toolbar-left">
          <el-button
            size="small"
            type="success"
            :disabled="!selectedNode"
            @click="openMountDialog"
          >
            + 批量挂载通道
          </el-button>
          <el-button size="small" @click="loadTree">刷新</el-button>
        </div>
      </div>

      <el-table v-if="selectedNode" :data="selectedNode.channels" border size="small">
        <el-table-column prop="displayName" label="编排展示名（推送上级名称）" min-width="170" />
        <el-table-column prop="originalName" label="原通道名称" min-width="140" />
        <el-table-column prop="deviceId" label="所属设备/下级平台" width="185" />
        <el-table-column prop="channelId" label="通道编码" width="185" />
        <el-table-column label="状态" width="75">
          <template #default="{ row }">
            <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
              {{ row.onlineStatus === 1 ? '在线' : '离线' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="editAlias(row)">改别名</el-button>
            <el-button link type="danger" size="small" @click="unbindChannel(row.relId)">移出</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-else description="点击左侧虚拟目录节点查看或编排通道" />
    </div>

    <!-- 新增/编辑目录节点弹窗 -->
    <el-dialog v-model="groupDialog" :title="groupForm.id ? '编辑编排目录' : '新增编排目录'" width="480px">
      <el-form :model="groupForm" label-width="115px">
        <el-form-item label="目录名称">
          <el-input v-model="groupForm.groupName" placeholder="如：总部门区 / 一楼大厅" />
        </el-form-item>
        <el-form-item label="20位国标编码">
          <el-input v-model="groupForm.groupCode" placeholder="留空自动按 215/216 规范生成" />
        </el-form-item>
        <el-form-item label="同级排序号">
          <el-input-number v-model="groupForm.sortOrder" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="groupForm.remark" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="groupDialog = false">取消</el-button>
        <el-button type="primary" @click="saveGroup">保存</el-button>
      </template>
    </el-dialog>

    <!-- 批量挂载物理通道/下级通道弹窗 -->
    <el-dialog v-model="mountDialog" title="选择物理设备或下级平台通道挂载到当前目录" width="760px">
      <div style="display: flex; gap: 10px; margin-bottom: 12px">
        <el-input v-model="channelSearch" placeholder="按设备/通道名称或编码搜索" clearable />
        <el-button type="primary" @click="loadAllChannels">搜索</el-button>
      </div>
      <el-table
        :data="allChannels"
        border
        size="small"
        height="380"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="46" />
        <el-table-column prop="deviceName" label="来源设备/平台" min-width="140" />
        <el-table-column prop="channelName" label="通道名称" min-width="150" />
        <el-table-column prop="channelId" label="通道编码" width="185" />
        <el-table-column label="状态" width="70">
          <template #default="{ row }">
            <el-tag :type="row.onlineStatus === 1 ? 'success' : 'info'" size="small">
              {{ row.onlineStatus === 1 ? '在线' : '离线' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="mountDialog = false">取消</el-button>
        <el-button type="primary" @click="confirmMount">确认挂载 ({{ pickedChannels.length }})</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  catalogApi,
  deviceApi,
  type CatalogChannelMount,
  type CatalogTreeNode,
  type FlatChannelItem
} from '@/api/gb'

const treeData = ref<CatalogTreeNode[]>([])
const selectedNode = ref<CatalogTreeNode | null>(null)

const groupDialog = ref(false)
const groupForm = reactive({
  id: '' as string | undefined,
  parentId: '0',
  groupName: '',
  groupCode: '',
  sortOrder: 0,
  remark: ''
})

const mountDialog = ref(false)
const channelSearch = ref('')
const allChannels = ref<FlatChannelItem[]>([])
const pickedChannels = ref<FlatChannelItem[]>([])

function findNodeById(nodes: CatalogTreeNode[], id: string): CatalogTreeNode | null {
  for (const n of nodes) {
    if (n.id === id) return n
    const child = findNodeById(n.children || [], id)
    if (child) return child
  }
  return null
}

async function loadTree() {
  const prevId = selectedNode.value?.id
  treeData.value = await catalogApi.tree()
  if (prevId) {
    selectedNode.value = findNodeById(treeData.value, prevId)
  } else if (treeData.value.length > 0) {
    selectedNode.value = treeData.value[0]
  } else {
    selectedNode.value = null
  }
}

function onSelectNode(node: CatalogTreeNode) {
  selectedNode.value = node
}

function openGroupDialog(row?: CatalogTreeNode, parentId = '0') {
  groupForm.id = row?.id
  groupForm.parentId = row ? row.parentId : parentId
  groupForm.groupName = row?.groupName || ''
  groupForm.groupCode = row?.groupCode || ''
  groupForm.sortOrder = row?.sortOrder ?? 0
  groupForm.remark = row?.remark || ''
  groupDialog.value = true
}

async function saveGroup() {
  if (!groupForm.groupName.trim()) {
    ElMessage.warning('请输入目录名称')
    return
  }
  await catalogApi.saveGroup({
    id: groupForm.id || undefined,
    parentId: groupForm.parentId,
    groupName: groupForm.groupName.trim(),
    groupCode: groupForm.groupCode.trim() || undefined,
    sortOrder: groupForm.sortOrder,
    remark: groupForm.remark
  })
  ElMessage.success('编排目录已保存')
  groupDialog.value = false
  loadTree()
}

async function deleteGroup(node: CatalogTreeNode) {
  await ElMessageBox.confirm(`确认删除目录「${node.groupName}」及其子目录和挂载关系？`, '提示', { type: 'warning' })
  await catalogApi.deleteGroup(node.id)
  ElMessage.success('已删除')
  if (selectedNode.value?.id === node.id) {
    selectedNode.value = null
  }
  loadTree()
}

async function openMountDialog() {
  mountDialog.value = true
  pickedChannels.value = []
  await loadAllChannels()
}

async function loadAllChannels() {
  allChannels.value = await deviceApi.allChannels(channelSearch.value.trim() || undefined)
}

function onSelectionChange(rows: FlatChannelItem[]) {
  pickedChannels.value = rows
}

async function confirmMount() {
  if (!selectedNode.value || pickedChannels.value.length === 0) {
    ElMessage.warning('请至少勾选一个通道')
    return
  }
  const added = await catalogApi.bindChannels(
    selectedNode.value.id,
    pickedChannels.value.map((c) => ({
      deviceId: c.deviceId,
      channelId: c.channelId,
      customName: c.channelName
    }))
  )
  ElMessage.success(`成功挂载 ${added} 路通道到「${selectedNode.value.groupName}」`)
  mountDialog.value = false
  loadTree()
}

async function editAlias(row: CatalogChannelMount) {
  const { value } = await ElMessageBox.prompt('输入推送给上级及预览展示的通道别名', '修改编排别名', {
    inputValue: row.displayName
  })
  await catalogApi.updateRelation(row.relId, { customName: value })
  ElMessage.success('别名已更新')
  loadTree()
}

async function unbindChannel(relId: string) {
  await catalogApi.unbindChannel(relId)
  ElMessage.success('已从当前目录移出')
  loadTree()
}

onMounted(loadTree)
</script>

<style scoped>
.catalog-layout {
  display: grid;
  grid-template-columns: 360px 1fr;
  gap: 14px;
  height: calc(100vh - 90px);
}

.tree-card,
.right-card {
  display: flex;
  flex-direction: column;
  overflow: auto;
}

.tree-node-row {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-right: 6px;
  font-size: 13px;
}

.node-main {
  display: flex;
  align-items: center;
  gap: 6px;
}

.node-count {
  color: #38bdf8;
  font-size: 12px;
}

.group-code-tag {
  margin-left: 10px;
  font-size: 12px;
  color: #38bdf8;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}
</style>
