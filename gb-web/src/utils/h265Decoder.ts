/**
 * H.265 (HEVC) 浏览器解码能力探测与 Jessibuca 离线 WASM 引擎动态加载器
 */

export interface JessibucaInstance {
  play: (url: string) => Promise<void> | void
  destroy: () => Promise<void> | void
  mute: () => void
  cancelMute: () => void
  setVolume: (vol: number) => void
  screenshot: (filename?: string, format?: string, quality?: number, type?: string) => string | void
  on: (event: string, cb: (...args: unknown[]) => void) => void
}

export interface JessibucaConstructor {
  new (options: Record<string, unknown>): JessibucaInstance
}

export interface HevcCapability {
  mseHevc: boolean
  webCodecsHevc: boolean
  jessibucaReady: boolean
}

declare global {
  interface Window {
    Jessibuca?: JessibucaConstructor
  }
}

let jessibucaLoadPromise: Promise<JessibucaConstructor | null> | null = null

/**
 * 探测浏览器对 H.265 (HEVC) 的原生解码能力
 */
export async function detectHevcCapability(): Promise<HevcCapability> {
  const mseHevc =
    typeof MediaSource !== 'undefined' &&
    typeof MediaSource.isTypeSupported === 'function' &&
    (MediaSource.isTypeSupported('video/mp4; codecs="hev1.1.6.L93.B0"') ||
      MediaSource.isTypeSupported('video/mp4; codecs="hvc1.1.6.L93.B0"'))

  let webCodecsHevc = false
  const win = window as unknown as {
    VideoDecoder?: {
      isConfigSupported?: (cfg: { codec: string }) => Promise<{ supported?: boolean }>
    }
  }
  if (win.VideoDecoder && typeof win.VideoDecoder.isConfigSupported === 'function') {
    try {
      const res = await win.VideoDecoder.isConfigSupported({ codec: 'hev1.1.6.L93.B0' })
      webCodecsHevc = Boolean(res?.supported)
    } catch {
      webCodecsHevc = false
    }
  }

  return {
    mseHevc,
    webCodecsHevc,
    jessibucaReady: Boolean(window.Jessibuca)
  }
}

/**
 * 动态加载部署在 /jessibuca/jessibuca.js 的离线 WASM 解码引擎
 */
export function loadJessibucaRuntime(scriptUrl = '/jessibuca/jessibuca.js'): Promise<JessibucaConstructor | null> {
  if (window.Jessibuca) {
    return Promise.resolve(window.Jessibuca)
  }
  if (jessibucaLoadPromise) {
    return jessibucaLoadPromise
  }
  jessibucaLoadPromise = new Promise((resolve) => {
    const script = document.createElement('script')
    script.src = scriptUrl
    script.async = true
    script.onload = () => {
      resolve(window.Jessibuca || null)
    }
    script.onerror = () => {
      jessibucaLoadPromise = null
      resolve(null)
    }
    document.head.appendChild(script)
  })
  return jessibucaLoadPromise
}
