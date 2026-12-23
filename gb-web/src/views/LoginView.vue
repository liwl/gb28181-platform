<template>
  <div class="login-page">
    <div class="login-card">
      <div class="login-header">
        <el-icon :size="32" color="#38bdf8"><Monitor /></el-icon>
        <h2>国标视频联网平台</h2>
        <p>信创自研 · 兼容 GB/T 28181-2016 / 2022</p>
      </div>
      <el-form :model="form" @submit.prevent="onSubmit">
        <el-form-item>
          <el-input v-model="form.username" placeholder="管理员账号" prefix-icon="User" size="large" />
        </el-form-item>
        <el-form-item>
          <el-input
            v-model="form.password"
            type="password"
            placeholder="登录密码"
            prefix-icon="Lock"
            show-password
            size="large"
          />
        </el-form-item>
        <el-button type="primary" size="large" :loading="loading" class="submit-btn" @click="onSubmit">
          安全登录
        </el-button>
      </el-form>
      <div class="login-tip">默认初始账号：admin / admin123（采用国密 SM3 加盐校验）</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const authStore = useAuthStore()
const loading = ref(false)
const form = reactive({ username: 'admin', password: '' })

async function onSubmit() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入账号和密码')
    return
  }
  loading.value = true
  try {
    await authStore.login(form.username, form.password)
    ElMessage.success('登录成功')
    router.push('/dashboard')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(circle at top, #172554 0%, #0b1120 65%);
}

.login-card {
  width: 390px;
  padding: 34px 32px;
  background: rgba(15, 23, 42, 0.92);
  border: 1px solid #1e3a5f;
  border-radius: 12px;
  box-shadow: 0 20px 50px rgba(0, 0, 0, 0.5);
}

.login-header {
  text-align: center;
  margin-bottom: 24px;
}

.login-header h2 {
  margin: 10px 0 4px;
  color: #f8fafc;
}

.login-header p {
  margin: 0;
  font-size: 12px;
  color: #94a3b8;
}

.submit-btn {
  width: 100%;
  margin-top: 6px;
}

.login-tip {
  margin-top: 16px;
  font-size: 12px;
  color: #64748b;
  text-align: center;
}
</style>
