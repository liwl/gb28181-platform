<template>
  <div class="gb-page-card">
    <div class="gb-toolbar">
      <div class="gb-toolbar-left">
        <el-input v-model="username" placeholder="按操作人筛选" clearable style="width: 200px" />
        <el-button type="primary" @click="loadData">查询</el-button>
      </div>
      <el-tag type="success" effect="plain">每条审计记录均附加国密 SM3 完整性防篡改摘要</el-tag>
    </div>

    <el-table :data="rows" border size="small">
      <el-table-column prop="createTime" label="操作时间" width="175" />
      <el-table-column prop="username" label="操作人" width="100" />
      <el-table-column prop="requestMethod" label="方法" width="75" />
      <el-table-column prop="requestUri" label="接口路径" min-width="200" />
      <el-table-column prop="clientIp" label="来源IP" width="130" />
      <el-table-column label="结果" width="75">
        <template #default="{ row }">
          <el-tag :type="row.resultStatus === 1 ? 'success' : 'danger'" size="small">
            {{ row.resultStatus === 1 ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="integrityHash" label="SM3 完整性摘要" min-width="240" show-overflow-tooltip />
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
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { auditApi, type SysAuditLog } from '@/api/gb'

const rows = ref<SysAuditLog[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const username = ref('')

async function loadData() {
  const res = await auditApi.page({
    pageNum: pageNum.value,
    pageSize: pageSize.value,
    username: username.value || undefined
  })
  rows.value = res.records
  total.value = res.total
}

onMounted(loadData)
</script>
