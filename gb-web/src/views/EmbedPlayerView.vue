<template>
  <div class="embed-root">
    <div v-if="initError" class="embed-error">
      <el-icon :size="30" color="#f87171"><WarningFilled /></el-icon>
      <div>{{ initError }}</div>
      <el-button v-if="canRetry" size="small" type="primary" plain @click="loadStream">重新加载</el-button>
    </div>
    <GbVideoPlayer
      v-else
      :play-info="playInfo"
      :loading="loading"
      :title="displayTitle"
      :default-mode="defaultMode"
      :hide-controls="hideControls"
      :watermark-text="watermark"
      @retry="loadStream"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import axios from 'axios'
import GbVideoPlayer, { type PlayerProtocol } from '@/components/GbVideoPlayer.vue'
import type { PlayUrlResult } from '@/api/gb'

const route = useRoute()
const loading = ref(false)
const initError = ref('')
const playInfo = ref<PlayUrlResult | null>(null)

const deviceId = String(route.query.deviceId || '')
const channelId = String(route.query.channelId || '')
const appKey = String(route.query.appKey || '')
const ts = String(route.query.ts || '')
const sign = String(route.query.sign || '')
const displayTitle = String(route.query.title || channelId)
const hideControls = route.query.controls === '0' || route.query.controls === 'false'
const watermark = String(route.query.watermark || '')

const defaultMode = computed<PlayerProtocol>(() => {
  const m = String(route.query.mode || 'webrtc').toLowerCase()
  if (m === 'ws-flv' || m === 'http-flv' || m === 'hls' || m === 'jessibuca') return m
  return 'webrtc'
})

const canRetry = computed(() => Boolean(deviceId && channelId && appKey && sign))

async function loadStream() {
  initError.value = ''
  if (!canRetry.value) {
    initError.value = '缺少必要嵌入参数（deviceId / channelId / appKey / sign）'
    return
  }
  loading.value = true
  try {
    const resp = await axios.post(`/openapi/v1/play/${deviceId}/${channelId}`, null, {
      params: { appKey, ts, sign }
    })
    if (resp.data?.code === 0 && resp.data?.data) {
      playInfo.value = resp.data.data
    } else {
      initError.value = resp.data?.message || '拉流鉴权失败或通道不在线'
    }
  } catch (err: unknown) {
    initError.value = err instanceof Error ? `请求拉流失败：${err.message}` : '请求拉流失败'
  } finally {
    loading.value = false
  }
}

onMounted(loadStream)
</script>

<style scoped>
.embed-root {
  width: 100vw;
  height: 100vh;
  background: #000;
  position: relative;
}

.embed-error {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #f87171;
  font-size: 13px;
  background: #020617;
  padding: 20px;
  text-align: center;
}
</style>
