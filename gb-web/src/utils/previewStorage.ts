/**
 * 实时预览持久化管理：优先读写后端 /api/v1/preview-presets 数据库接口（支持租户公共共享/个人私有），
 * 后端不可用或离线时无缝回退至 localStorage 缓存。
 */
import { previewPresetApi } from '@/api/gb'

export interface PreviewChannelRef {
  deviceId: string
  channelId: string
  title: string
  ptzType?: number
  streamNumber?: number
}

export interface ViewLayoutPreset {
  id: string
  name: string
  splitCount: 1 | 2 | 4 | 6 | 8 | 9 | 16
  panes: Array<PreviewChannelRef | null>
  isShared?: number
  ownerUser?: string
  updatedAt: string
}

export interface PatrolPlan {
  id: string
  name: string
  intervalSec: number
  splitCount: 1 | 2 | 4 | 6 | 8 | 9 | 16
  channels: PreviewChannelRef[]
  isShared?: number
  ownerUser?: string
  updatedAt: string
}

export interface NamedPtzPreset {
  id?: string
  index: number
  name: string
}

function scopeKey(base: string, userKey = 'default'): string {
  const tenant = localStorage.getItem('gb_active_tenant_id') || 'default'
  return `gb28181:${tenant}:${userKey}:${base}`
}

function readJson<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key)
    return raw ? (JSON.parse(raw) as T) : fallback
  } catch {
    return fallback
  }
}

function writeJson<T>(key: string, data: T): void {
  try {
    localStorage.setItem(key, JSON.stringify(data))
  } catch {
    // ignore quota error
  }
}

export async function fetchViewPresets(userKey?: string): Promise<ViewLayoutPreset[]> {
  try {
    const rows = await previewPresetApi.list({ presetType: 'VIEW_LAYOUT' })
    const parsed: ViewLayoutPreset[] = rows.map((r) => {
      const payload = r.payloadJson ? JSON.parse(r.payloadJson) : {}
      return {
        id: String(r.id),
        name: r.presetName,
        splitCount: payload.splitCount || 4,
        panes: Array.isArray(payload.panes) ? payload.panes : [],
        isShared: r.isShared ?? 1,
        ownerUser: r.ownerUser,
        updatedAt: (r.updateTime || '').replace('T', ' ').slice(0, 16)
      }
    })
    writeJson(scopeKey('view_presets', userKey), parsed)
    return parsed
  } catch {
    return readJson<ViewLayoutPreset[]>(scopeKey('view_presets', userKey), [])
  }
}

export async function createViewPreset(item: ViewLayoutPreset, userKey?: string): Promise<ViewLayoutPreset> {
  try {
    const saved = await previewPresetApi.save({
      presetType: 'VIEW_LAYOUT',
      presetName: item.name,
      isShared: item.isShared ?? 1,
      payloadJson: JSON.stringify({ splitCount: item.splitCount, panes: item.panes })
    })
    return {
      ...item,
      id: String(saved.id),
      ownerUser: saved.ownerUser,
      updatedAt: (saved.updateTime || item.updatedAt).replace('T', ' ').slice(0, 16)
    }
  } catch {
    const local = readJson<ViewLayoutPreset[]>(scopeKey('view_presets', userKey), [])
    writeJson(scopeKey('view_presets', userKey), [item, ...local])
    return item
  }
}

export async function removeViewPreset(id: string, userKey?: string): Promise<void> {
  try {
    if (!id.startsWith('vp_')) {
      await previewPresetApi.delete(id)
    }
  } finally {
    const local = readJson<ViewLayoutPreset[]>(scopeKey('view_presets', userKey), [])
    writeJson(scopeKey('view_presets', userKey), local.filter((i) => i.id !== id))
  }
}

export async function fetchPatrolPlans(userKey?: string): Promise<PatrolPlan[]> {
  try {
    const rows = await previewPresetApi.list({ presetType: 'PATROL_PLAN' })
    const parsed: PatrolPlan[] = rows.map((r) => {
      const payload = r.payloadJson ? JSON.parse(r.payloadJson) : {}
      return {
        id: String(r.id),
        name: r.presetName,
        intervalSec: payload.intervalSec || 30,
        splitCount: payload.splitCount || 4,
        channels: Array.isArray(payload.channels) ? payload.channels : [],
        isShared: r.isShared ?? 1,
        ownerUser: r.ownerUser,
        updatedAt: (r.updateTime || '').replace('T', ' ').slice(0, 16)
      }
    })
    writeJson(scopeKey('patrol_plans', userKey), parsed)
    return parsed
  } catch {
    return readJson<PatrolPlan[]>(scopeKey('patrol_plans', userKey), [])
  }
}

export async function createPatrolPlan(plan: PatrolPlan, userKey?: string): Promise<PatrolPlan> {
  try {
    const saved = await previewPresetApi.save({
      presetType: 'PATROL_PLAN',
      presetName: plan.name,
      isShared: plan.isShared ?? 1,
      payloadJson: JSON.stringify({
        intervalSec: plan.intervalSec,
        splitCount: plan.splitCount,
        channels: plan.channels
      })
    })
    return {
      ...plan,
      id: String(saved.id),
      ownerUser: saved.ownerUser,
      updatedAt: (saved.updateTime || plan.updatedAt).replace('T', ' ').slice(0, 16)
    }
  } catch {
    const local = readJson<PatrolPlan[]>(scopeKey('patrol_plans', userKey), [])
    writeJson(scopeKey('patrol_plans', userKey), [plan, ...local])
    return plan
  }
}

export async function removePatrolPlan(id: string, userKey?: string): Promise<void> {
  try {
    if (!id.startsWith('pt_')) {
      await previewPresetApi.delete(id)
    }
  } finally {
    const local = readJson<PatrolPlan[]>(scopeKey('patrol_plans', userKey), [])
    writeJson(scopeKey('patrol_plans', userKey), local.filter((i) => i.id !== id))
  }
}

export async function fetchChannelPresets(
  deviceId: string,
  channelId: string,
  userKey?: string
): Promise<NamedPtzPreset[]> {
  try {
    const rows = await previewPresetApi.list({ presetType: 'PTZ_PRESET', deviceId, channelId })
    const items: NamedPtzPreset[] = rows
      .filter((r) => typeof r.presetIndex === 'number')
      .map((r) => ({ id: String(r.id), index: r.presetIndex!, name: r.presetName }))
      .sort((a, b) => a.index - b.index)
    const key = scopeKey('ptz_presets', userKey)
    const all = readJson<Record<string, NamedPtzPreset[]>>(key, {})
    all[`${deviceId}:${channelId}`] = items
    writeJson(key, all)
    return items
  } catch {
    const all = readJson<Record<string, NamedPtzPreset[]>>(scopeKey('ptz_presets', userKey), {})
    return all[`${deviceId}:${channelId}`] || []
  }
}

export async function upsertChannelPreset(
  deviceId: string,
  channelId: string,
  item: NamedPtzPreset,
  userKey?: string
): Promise<void> {
  try {
    await previewPresetApi.save({
      presetType: 'PTZ_PRESET',
      presetName: item.name,
      deviceId,
      channelId,
      presetIndex: item.index,
      isShared: 1
    })
  } catch {
    // fallback to local cache below
  }
  const key = scopeKey('ptz_presets', userKey)
  const all = readJson<Record<string, NamedPtzPreset[]>>(key, {})
  const list = (all[`${deviceId}:${channelId}`] || []).filter((i) => i.index !== item.index)
  list.push(item)
  all[`${deviceId}:${channelId}`] = list.sort((a, b) => a.index - b.index)
  writeJson(key, all)
}

export async function removeChannelPreset(
  deviceId: string,
  channelId: string,
  presetIndex: number,
  userKey?: string
): Promise<void> {
  try {
    await previewPresetApi.deletePtzItem(deviceId, channelId, presetIndex)
  } catch {
    // ignore
  }
  const key = scopeKey('ptz_presets', userKey)
  const all = readJson<Record<string, NamedPtzPreset[]>>(key, {})
  all[`${deviceId}:${channelId}`] = (all[`${deviceId}:${channelId}`] || []).filter((i) => i.index !== presetIndex)
  writeJson(key, all)
}
