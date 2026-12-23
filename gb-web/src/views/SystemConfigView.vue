<template>
  <div class="gb-page-card">
    <div class="gb-toolbar">
      <div class="gb-toolbar-left">
        <span style="font-weight: 600; font-size: 15px">五域持久化系统配置中心</span>
        <el-tag type="info" size="small">数据库落库持久化 · 支持热生效与三员分立</el-tag>
      </div>
      <el-button size="small" :loading="loading" @click="loadConfigs">刷新配置</el-button>
    </div>

    <el-tabs v-model="activeGroup" type="border-card" class="config-tabs">
      <el-tab-pane
        v-for="group in groups"
        :key="group.groupCode"
        :name="group.groupCode"
        :label="group.groupName"
      >
        <div class="domain-banner">
          <div>
            <div class="domain-title">
              {{ group.groupName }}
              <el-tag
                size="small"
                :type="group.requiredRole === 'SEC_ADMIN' ? 'warning' : 'primary'"
                style="margin-left: 8px"
              >
                责任角色: {{ group.requiredRole === 'SEC_ADMIN' ? '安全保密员 (SEC_ADMIN)' : '系统管理员 (SYS_ADMIN)' }}
              </el-tag>
            </div>
            <div class="domain-desc">{{ group.description }}</div>
          </div>
          <div style="display: flex; gap: 8px">
            <el-button size="small" @click="resetGroupDraft(group.groupCode)">还原</el-button>
            <el-button
              type="primary"
              size="small"
              :loading="savingGroup === group.groupCode"
              @click="saveGroup(group.groupCode)"
            >
              保存并生效
            </el-button>
          </div>
        </div>

        <el-form label-width="210px" class="config-form">
          <el-form-item
            v-for="item in group.items"
            :key="item.configKey"
            :label="item.label"
          >
            <div class="config-control-row">
              <!-- BOOLEAN -->
              <el-switch
                v-if="item.valueType === 'BOOLEAN'"
                :model-value="drafts[group.groupCode]?.[item.configKey] === 'true'"
                active-text="开启"
                inactive-text="关闭"
                @update:model-value="(val: boolean) => setDraft(group.groupCode, item.configKey, String(val))"
              />

              <!-- INT -->
              <el-input-number
                v-else-if="item.valueType === 'INT'"
                :model-value="Number(drafts[group.groupCode]?.[item.configKey] ?? 0)"
                :min="0"
                :max="9999999"
                style="width: 240px"
                @update:model-value="(val: number | undefined) => setDraft(group.groupCode, item.configKey, String(val ?? 0))"
              />

              <!-- SECRET -->
              <el-input
                v-else-if="item.valueType === 'SECRET'"
                :model-value="drafts[group.groupCode]?.[item.configKey] ?? ''"
                type="password"
                show-password
                placeholder="保留 ****** 表示不修改原密钥"
                style="width: 360px"
                @update:model-value="(val: string) => setDraft(group.groupCode, item.configKey, val)"
              />

              <!-- Enum dropdown for defaultAuthAlgorithm -->
              <el-select
                v-else-if="item.configKey === 'defaultAuthAlgorithm'"
                :model-value="drafts[group.groupCode]?.[item.configKey] ?? 'MD5'"
                style="width: 240px"
                @update:model-value="(val: string) => setDraft(group.groupCode, item.configKey, val)"
              >
                <el-option label="MD5 (GB/T 28181-2011 / 2016)" value="MD5" />
                <el-option label="SM3 国密摘要 (GB/T 28181-2022)" value="SM3" />
              </el-select>

              <!-- STRING -->
              <el-input
                v-else
                :model-value="drafts[group.groupCode]?.[item.configKey] ?? ''"
                style="width: 360px"
                @update:model-value="(val: string) => setDraft(group.groupCode, item.configKey, val)"
              />

              <el-tag
                size="small"
                :type="item.restartReq === 1 ? 'warning' : 'success'"
                effect="plain"
              >
                {{ item.restartReq === 1 ? '需重启生效' : '保存即热生效' }}
              </el-tag>
              <code class="config-key-tag">{{ item.configKey }}</code>
            </div>

            <div class="config-help">
              <span>{{ item.description }}</span>
              <span v-if="item.updatedBy" class="config-meta">
                · 最后修改: {{ item.updatedBy }} ({{ item.updateTime?.replace('T', ' ').slice(0, 19) }})
              </span>
            </div>
          </el-form-item>
        </el-form>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { configApi, type ConfigGroupView } from '@/api/gb'

const loading = ref(false)
const savingGroup = ref('')
const groups = ref<ConfigGroupView[]>([])
const activeGroup = ref('SIP_SIGNALING')
const drafts = reactive<Record<string, Record<string, string>>>({})

function hydrateDrafts(list: ConfigGroupView[]) {
  for (const g of list) {
    const map: Record<string, string> = {}
    for (const item of g.items) {
      map[item.configKey] = item.configValue ?? ''
    }
    drafts[g.groupCode] = map
  }
}

function setDraft(groupCode: string, key: string, value: string) {
  if (!drafts[groupCode]) {
    drafts[groupCode] = {}
  }
  drafts[groupCode][key] = value
}

function resetGroupDraft(groupCode: string) {
  const g = groups.value.find((item) => item.groupCode === groupCode)
  if (!g) return
  const map: Record<string, string> = {}
  for (const item of g.items) {
    map[item.configKey] = item.configValue ?? ''
  }
  drafts[groupCode] = map
  ElMessage.info('已还原为当前已保存的配置')
}

async function loadConfigs() {
  loading.value = true
  try {
    const list = await configApi.listAll()
    groups.value = list
    hydrateDrafts(list)
    if (list.length > 0 && !list.some((g) => g.groupCode === activeGroup.value)) {
      activeGroup.value = list[0].groupCode
    }
  } finally {
    loading.value = false
  }
}

async function saveGroup(groupCode: string) {
  savingGroup.value = groupCode
  try {
    const res = await configApi.updateGroup(groupCode, drafts[groupCode] || {})
    const g = groups.value.find((item) => item.groupCode === groupCode)
    if (g) {
      g.items = res.items
      hydrateDrafts([g])
    }
    if (res.updatedCount === 0) {
      ElMessage.info('未检测到配置项变更')
    } else if (res.restartRequired) {
      ElMessage.warning(`已保存 ${res.updatedCount} 项配置，包含需重启参数，请重启后端服务生效`)
    } else {
      ElMessage.success(`已持久化保存 ${res.updatedCount} 项配置并立即热生效`)
    }
  } finally {
    savingGroup.value = ''
  }
}

onMounted(loadConfigs)
</script>

<style scoped>
.config-tabs {
  margin-top: 8px;
}

.domain-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  margin-bottom: 18px;
  border-radius: 8px;
  background: rgba(15, 23, 42, 0.55);
  border: 1px solid #1e293b;
}

.domain-title {
  font-size: 14px;
  font-weight: 600;
  color: #f1f5f9;
  display: flex;
  align-items: center;
}

.domain-desc {
  font-size: 12px;
  color: #94a3b8;
  margin-top: 4px;
}

.config-form {
  max-width: 960px;
}

.config-control-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.config-key-tag {
  font-size: 11px;
  color: #64748b;
  background: rgba(30, 41, 59, 0.7);
  padding: 1px 6px;
  border-radius: 4px;
}

.config-help {
  width: 100%;
  font-size: 12px;
  color: #64748b;
  margin-top: 4px;
  line-height: 1.4;
}

.config-meta {
  color: #475569;
}
</style>
