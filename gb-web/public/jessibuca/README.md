# Jessibuca H.265 (HEVC) 离线 WASM 解码引擎部署说明

本平台播放器 (`GbVideoPlayer.vue`) 已内置 **Jessibuca WASM/WebCodecs 解码适配层**。

当目标信创终端浏览器（如麒麟/龙芯/统信旧版 Chromium）不支持原生 H.265 MSE 硬解时，只需将开源版 Jessibuca 的以下 3 个离线构建文件放入本目录 (`gb-web/public/jessibuca/`)：

1. `jessibuca.js`
2. `decoder.js`
3. `decoder.wasm`

放入后**无需修改任何代码**，在前端视频预览中选择 **「H.265 软解 (WASM)」** 即可自动激活 WASM 软解与 WebCodecs 硬解。
若未放置上述离线文件，播放器会自动探测当前浏览器的原生 HEVC MSE / WebCodecs 能力并降级至 `WS-FLV (HEVC)` 播放。
