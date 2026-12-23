<template>
  <div class="gb-page-card">
    <el-tabs v-model="activeTab">
      <!-- 1. 用户管理（完整关联租户） -->
      <el-tab-pane label="用户账号管理" name="users">
        <div class="gb-toolbar">
          <div class="gb-toolbar-left">
            <el-select
              v-model="filterTenantId"
              placeholder="按所属租户筛选"
              clearable
              style="width: 210px"
              @change="loadUsersAndRoles"
            >
              <el-option
                v-for="t in tenants"
                :key="t.id"
                :label="`${t.tenantName} (${t.tenantCode})`"
                :value="t.id!"
              />
            </el-select>
            <el-button size="small" @click="loadAll">刷新</el-button>
            <span class="hint-text">内置三员账号：admin / secadmin / auditor（初始密码 admin123）</span>
          </div>
          <el-button size="small" type="primary" @click="openUserDialog()">+ 新增用户</el-button>
        </div>
        <el-table :data="users" border size="small">
          <el-table-column prop="username" label="登录账号" width="135" />
          <el-table-column prop="nickname" label="姓名/昵称" width="140" />
          <el-table-column label="所属租户" min-width="160">
            <template #default="{ row }">
              <el-tag size="small" type="primary" effect="plain">
                {{ tenantNameOf(row.tenantId) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="分配角色" width="150">
            <template #default="{ row }">
              <el-tag size="small" effect="plain">{{ roleNameOf(row.roleCode) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">
                {{ row.enabled === 1 ? '启用' : '禁用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="lastLoginTime" label="最近登录" width="170" />
          <el-table-column label="操作" width="140" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openUserDialog(row)">编辑</el-button>
              <el-button v-if="row.username !== 'admin'" link type="danger" size="small" @click="deleteUser(row.id!)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 2. 三员分立角色与通道组数据权限 -->
      <el-tab-pane label="三员分立角色 & 通道数据权限" name="roles">
        <div class="gb-toolbar">
          <div class="gb-toolbar-left">
            <el-select
              v-model="filterTenantId"
              placeholder="按所属租户筛选"
              clearable
              style="width: 210px"
              @change="loadUsersAndRoles"
            >
              <el-option v-for="t in tenants" :key="t.id" :label="`${t.tenantName} (${t.tenantCode})`" :value="t.id!" />
            </el-select>
            <span class="hint-text">内置等保三级三员角色及细粒度视频操控与目录数据隔离</span>
          </div>
          <el-button size="small" type="primary" @click="openRoleDialog()">+ 新增角色</el-button>
        </div>
        <el-table :data="roles" border size="small">
          <el-table-column label="所属租户" width="150">
            <template #default="{ row }">
              <el-tag size="small" type="primary" effect="plain">{{ tenantNameOf(row.tenantId) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="roleCode" label="角色编码" width="125" />
          <el-table-column prop="roleName" label="角色名称" width="155" />
          <el-table-column prop="dataScope" label="目录数据范围" width="130" />
          <el-table-column label="预览" width="56"><template #default="{ row }">{{ row.canLive ? '✓' : '-' }}</template></el-table-column>
          <el-table-column label="回放" width="56"><template #default="{ row }">{{ row.canPlayback ? '✓' : '-' }}</template></el-table-column>
          <el-table-column label="云台" width="56"><template #default="{ row }">{{ row.canPtz ? '✓' : '-' }}</template></el-table-column>
          <el-table-column label="下载" width="56"><template #default="{ row }">{{ row.canDownload ? '✓' : '-' }}</template></el-table-column>
          <el-table-column label="审计" width="56"><template #default="{ row }">{{ row.canViewAudit ? '✓' : '-' }}</template></el-table-column>
          <el-table-column prop="remark" label="职责说明" min-width="180" />
          <el-table-column label="操作" width="165" fixed="right">
            <template #default="{ row }">
              <el-button link type="success" size="small" @click="openGroupAuth(row)">授权编排目录</el-button>
              <el-button link type="primary" size="small" @click="openRoleDialog(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 3. 企业多租户 -->
      <el-tab-pane label="多租户与资源配额" name="tenants">
        <div class="gb-toolbar">
          <span class="hint-text">支持按集团子公司 / 委办局隔离用户与设备资源并控制最大接入配额</span>
          <el-button size="small" type="primary" @click="openTenantDialog()">+ 新增租户</el-button>
        </div>
        <el-table :data="tenants" border size="small">
          <el-table-column prop="id" label="租户ID" width="110" />
          <el-table-column prop="tenantCode" label="租户编码" width="140" />
          <el-table-column prop="tenantName" label="租户名称" min-width="160" />
          <el-table-column prop="contactName" label="联系人" width="110" />
          <el-table-column prop="maxDevices" label="设备配额" width="95" />
          <el-table-column prop="maxStreams" label="并发流配额" width="100" />
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">{{ row.enabled === 1 ? '启用' : '停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="90">
            <template #default="{ row }"><el-button link type="primary" size="small" @click="openTenantDialog(row)">编辑</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 角色目录权限抽屉 -->
    <el-drawer v-model="groupDrawer" :title="`角色「${editingRole?.roleName || ''}」可见编排目录授权`" size="480px">
      <el-tree ref="roleTreeRef" :data="catalogTree" node-key="id" show-checkbox default-expand-all :props="{ label: 'groupName', children: 'children' }" />
      <template #footer>
        <el-button @click="groupDrawer = false">取消</el-button>
        <el-button type="primary" @click="saveRoleGroups">保存目录权限</el-button>
      </template>
    </el-drawer>

    <!-- 新增/编辑用户（关联所属租户） -->
    <el-dialog v-model="userDialog" title="用户账号配置" width="480px">
      <el-form :model="userForm" label-width="95px">
        <el-form-item label="所属租户">
          <el-select v-model="userForm.tenantId" style="width: 100%" placeholder="选择所属租户">
            <el-option v-for="t in tenants" :key="t.id" :label="`${t.tenantName} (${t.tenantCode})`" :value="t.id!" />
          </el-select>
        </el-form-item>
        <el-form-item label="登录账号"><el-input v-model="userForm.username" :disabled="!!userForm.id" /></el-form-item>
        <el-form-item label="显示姓名"><el-input v-model="userForm.nickname" /></el-form-item>
        <el-form-item label="分配角色">
          <el-select v-model="userForm.roleCode" style="width: 100%">
            <el-option v-for="r in allRoles" :key="r.id || r.roleCode" :label="`${r.roleName} (${r.roleCode})`" :value="r.roleCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="账号状态">
          <el-switch v-model="userForm.enabled" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="禁用" />
        </el-form-item>
        <el-form-item label="登录密码">
          <el-input v-model="userForm.password" type="password" show-password placeholder="新增留空默认admin123，编辑留空不改" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="userDialog = false">取消</el-button>
        <el-button type="primary" @click="saveUser">保存</el-button>
      </template>
    </el-dialog>

    <!-- 新增/编辑租户 -->
    <el-dialog v-model="tenantDialog" title="租户配置" width="480px">
      <el-form :model="tenantForm" label-width="100px">
        <el-form-item label="租户编码"><el-input v-model="tenantForm.tenantCode" placeholder="如：branch_east" /></el-form-item>
        <el-form-item label="租户名称"><el-input v-model="tenantForm.tenantName" placeholder="如：华东分公司" /></el-form-item>
        <el-form-item label="联系人"><el-input v-model="tenantForm.contactName" /></el-form-item>
        <el-form-item label="设备配额"><el-input-number v-model="tenantForm.maxDevices" :min="1" :max="100000" /></el-form-item>
        <el-form-item label="并发流配额"><el-input-number v-model="tenantForm.maxStreams" :min="1" :max="10000" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="tenantDialog = false">取消</el-button>
        <el-button type="primary" @click="saveTenant">保存</el-button>
      </template>
    </el-dialog>

    <!-- 新增/编辑角色（关联所属租户） -->
    <el-dialog v-model="roleDialog" title="角色权限配置" width="520px">
      <el-form :model="roleForm" label-width="110px">
        <el-form-item label="所属租户">
          <el-select v-model="roleForm.tenantId" style="width: 100%">
            <el-option v-for="t in tenants" :key="t.id" :label="`${t.tenantName} (${t.tenantCode})`" :value="t.id!" />
          </el-select>
        </el-form-item>
        <el-form-item label="角色编码"><el-input v-model="roleForm.roleCode" :disabled="!!roleForm.id" /></el-form-item>
        <el-form-item label="角色名称"><el-input v-model="roleForm.roleName" /></el-form-item>
        <el-form-item label="目录数据范围">
          <el-radio-group v-model="roleForm.dataScope">
            <el-radio value="ALL">全部目录</el-radio>
            <el-radio value="CUSTOM_GROUPS">仅授权编排目录</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="精细操作权">
          <el-checkbox v-model="roleForm.canLive" :true-value="1" :false-value="0">实时预览</el-checkbox>
          <el-checkbox v-model="roleForm.canPlayback" :true-value="1" :false-value="0">录像回放</el-checkbox>
          <el-checkbox v-model="roleForm.canPtz" :true-value="1" :false-value="0">云台控制</el-checkbox>
          <el-checkbox v-model="roleForm.canDownload" :true-value="1" :false-value="0">录像下载</el-checkbox>
          <el-checkbox v-model="roleForm.canViewAudit" :true-value="1" :false-value="0">审计查看</el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleDialog = false">取消</el-button>
        <el-button type="primary" @click="saveRole">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, type ElTree } from 'element-plus'
import { catalogApi, rbacApi, type CatalogTreeNode, type SysRole, type SysTenant, type SysUserRow } from '@/api/gb'

const activeTab = ref('users')
const filterTenantId = ref<string>('')
const tenants = ref<SysTenant[]>([])
const roles = ref<SysRole[]>([])
const allRoles = ref<SysRole[]>([])
const users = ref<SysUserRow[]>([])
const catalogTree = ref<CatalogTreeNode[]>([])

const groupDrawer = ref(false)
const editingRole = ref<SysRole | null>(null)
const roleTreeRef = ref<InstanceType<typeof ElTree> | null>(null)

const userDialog = ref(false)
const userForm = reactive<SysUserRow>({ tenantId: '1', username: '', nickname: '', roleCode: 'OPERATOR', enabled: 1, password: '' })
const tenantDialog = ref(false)
const tenantForm = reactive<SysTenant>({ tenantCode: '', tenantName: '', contactName: '', maxDevices: 500, maxStreams: 100, enabled: 1 })
const roleDialog = ref(false)
const roleForm = reactive<SysRole>({ tenantId: '1', roleCode: '', roleName: '', dataScope: 'CUSTOM_GROUPS', canLive: 1, canPlayback: 1, canPtz: 1, canDownload: 0, canManageDevice: 0, canViewAudit: 0 })

function tenantNameOf(tenantId?: string | number) {
  const idStr = String(tenantId ?? '1')
  const found = tenants.value.find((t) => String(t.id) === idStr)
  return found ? found.tenantName : `租户 #${idStr}`
}

function roleNameOf(roleCode?: string) {
  const found = allRoles.value.find((r) => r.roleCode === roleCode)
  return found ? `${found.roleName} (${found.roleCode})` : (roleCode || '-')
}

async function loadUsersAndRoles() {
  const tid = filterTenantId.value || undefined
  const [r, u] = await Promise.all([rbacApi.listRoles(tid), rbacApi.listUsers(tid)])
  roles.value = r
  users.value = u
}

async function loadAll() {
  const [t, rAll] = await Promise.all([rbacApi.listTenants(), rbacApi.listRoles()])
  tenants.value = t
  allRoles.value = rAll
  await loadUsersAndRoles()
}

async function openGroupAuth(role: SysRole) {
  editingRole.value = role
  const [tree, keys] = await Promise.all([catalogApi.tree(), rbacApi.listRoleGroups(role.id!)])
  catalogTree.value = tree
  groupDrawer.value = true
  await nextTick()
  roleTreeRef.value?.setCheckedKeys(keys)
}

async function saveRoleGroups() {
  if (!editingRole.value?.id || !roleTreeRef.value) return
  const checked = roleTreeRef.value.getCheckedKeys(false) as string[]
  await rbacApi.updateRoleGroups(editingRole.value.id, checked)
  ElMessage.success('角色目录数据权限已更新')
  groupDrawer.value = false
}

function openUserDialog(row?: SysUserRow) {
  const defaultTid = filterTenantId.value || tenants.value[0]?.id || '1'
  Object.assign(
    userForm,
    row
      ? { ...row, tenantId: String(row.tenantId ?? defaultTid), password: '' }
      : { id: undefined, tenantId: String(defaultTid), username: '', nickname: '', roleCode: 'OPERATOR', enabled: 1, password: '' }
  )
  userDialog.value = true
}

async function saveUser() {
  await rbacApi.saveUser({ ...userForm })
  ElMessage.success('用户已保存')
  userDialog.value = false
  loadUsersAndRoles()
}

async function deleteUser(id: string) {
  await rbacApi.deleteUser(id)
  ElMessage.success('已删除')
  loadUsersAndRoles()
}

function openTenantDialog(row?: SysTenant) {
  Object.assign(tenantForm, row || { id: undefined, tenantCode: '', tenantName: '', contactName: '', maxDevices: 500, maxStreams: 100, enabled: 1 })
  tenantDialog.value = true
}

async function saveTenant() {
  await rbacApi.saveTenant({ ...tenantForm })
  ElMessage.success('租户已保存')
  tenantDialog.value = false
  loadAll()
}

function openRoleDialog(row?: SysRole) {
  const defaultTid = filterTenantId.value || tenants.value[0]?.id || '1'
  Object.assign(
    roleForm,
    row
      ? { ...row, tenantId: String(row.tenantId ?? defaultTid) }
      : { id: undefined, tenantId: String(defaultTid), roleCode: '', roleName: '', dataScope: 'CUSTOM_GROUPS', canLive: 1, canPlayback: 1, canPtz: 1, canDownload: 0, canManageDevice: 0, canViewAudit: 0 }
  )
  roleDialog.value = true
}

async function saveRole() {
  await rbacApi.saveRole({ ...roleForm })
  ElMessage.success('角色已保存')
  roleDialog.value = false
  loadAll()
}

onMounted(loadAll)
</script>

<style scoped>
.hint-text {
  font-size: 12px;
  color: #94a3b8;
}
</style>
