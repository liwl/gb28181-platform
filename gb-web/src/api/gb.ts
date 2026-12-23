import http from './http'

export interface PageResult<T> {
  records: T[]
  total: number
  size: number
  current: number
}

export interface UserInfo {
  userId: string | number
  tenantId?: string | number
  username: string
  nickname: string
  roleCode: string
  dataScope?: string
  permissions?: string[]
  allowedGroupIds?: string[]
}

export interface GbDevice {
  id: string | number
  deviceId: string
  deviceName: string
  deviceType?: string
  subscribeCycle?: number
  manufacturer?: string
  model?: string
  firmware?: string
  gbVersion: string
  authAlgorithm: string
  sipTransport: string
  streamMode: string
  charset: string
  remoteIp?: string
  remotePort?: number
  expires?: number
  onlineStatus: number
  mediaServerId?: string
  keepaliveTime?: string
}

export interface GbChannel {
  id: number
  deviceId: string
  channelId: string
  channelName: string
  manufacturer?: string
  ptzType?: number
  onlineStatus: number
  streamNumberList?: string
}

export interface DeviceTreeNode {
  deviceId: string
  deviceName: string
  gbVersion: string
  onlineStatus: number
  streamMode: string
  channels: GbChannel[]
}

export interface PlayUrlResult {
  app: string
  streamId: string
  mediaServerId: string
  ssrc: string
  webrtcUrl: string
  wsFlvUrl: string
  httpFlvUrl: string
  hlsUrl: string
  rtspUrl: string
}

export interface GbStreamSession {
  app: string
  streamId: string
  deviceId: string
  channelId: string
  mediaServerId: string
  ssrc: string
  rtpPort: number
  callId: string
  sessionType: string
  streamMode: string
  createTimestamp: number
}

export interface GbRecordItem {
  deviceId: string
  channelId: string
  name: string
  filePath?: string
  startTime: string
  endTime: string
  startEpochSec?: number
  endEpochSec?: number
  recordType?: string
  fileSize?: number
  source?: 'DEVICE' | 'CLOUD'
  playUrl?: string
}

export interface GbMediaServer {
  id?: string | number
  serverId: string
  apiIp: string
  sdpIp: string
  streamIp: string
  httpPort: number
  httpsPort?: number
  rtmpPort?: number
  rtspPort?: number
  rtpMultiPort: number
  rtpSinglePort: number
  rtpPortRange: string
  apiSecret: string
  weight: number
  onlineStatus?: number
  lastKeepaliveTime?: string
}

export interface GbAlarmRecord {
  id: string | number
  deviceId: string
  channelId?: string
  alarmPriority: number
  alarmMethod: number
  alarmDesc?: string
  alarmTime: string
  snapUrl?: string
  handleStatus?: number
  handlerName?: string
  handleTime?: string
  handleRemark?: string
  linkedRecordUrl?: string
}

export interface GbAlarmRule {
  id?: string
  ruleName: string
  deviceId?: string
  channelId?: string
  minPriority: number
  alarmMethod?: number | null
  autoCloudRecord: number
  autoSnapshot: number
  autoPtzPreset?: number | null
  autoTvwallCode?: string
  webhookUrl?: string
  enabled: number
  updateTime?: string
}

export interface AlarmSummary {
  todayTotal: number
  pending: number
  highPriorityPending: number
  confirmed: number
  falseAlarm: number
}

export interface GbParentPlatform {
  id?: string | number
  platformName: string
  serverGbId: string
  serverGbDomain: string
  serverIp: string
  serverPort: number
  deviceGbId: string
  registerPassword: string
  gbVersion: string
  authAlgorithm: string
  sipTransport: string
  charset: string
  expires: number
  keepaliveInterval: number
  enabled: number
  onlineStatus?: number
  lastRegisterTime?: string
}

export interface SysAuditLog {
  id: number
  username: string
  actionName: string
  requestMethod: string
  requestUri: string
  clientIp?: string
  detail?: string
  resultStatus: number
  integrityHash: string
  createTime: string
}

export interface DashboardStats {
  totalDevices: number
  onlineDevices: number
  gb2011Count?: number
  gb2016Count: number
  gb2022Count: number
  totalChannels: number
  onlineChannels: number
  activeStreams: number
  todayAlarms: number
  totalMediaNodes: number
  onlineMediaNodes: number
  cascadeOnline: number
}

export interface SipServerConfig {
  serverId: string
  domain: string
  listenIp: string
  publicIp: string
  port: number
  registerAuthEnabled: boolean
  password: string
  defaultAuthAlgorithm: string
  keepaliveTimeoutSeconds: number
  nonceExpireSeconds: number
}

export const authApi = {
  login: (username: string, password: string) =>
    http.post<unknown, { token: string; user: UserInfo }>('/auth/login', { username, password }),
  logout: () => http.post('/auth/logout'),
  me: () => http.get<unknown, UserInfo>('/auth/me'),
  changePassword: (oldPassword: string, newPassword: string) =>
    http.post('/auth/password', { oldPassword, newPassword })
}

export const dashboardApi = {
  stats: () => http.get<unknown, DashboardStats>('/dashboard/stats'),
  getSipConfig: () => http.get<unknown, SipServerConfig>('/dashboard/sip-config'),
  updateSipConfig: (body: Partial<SipServerConfig>) =>
    http.put<unknown, SipServerConfig>('/dashboard/sip-config', body)
}

export interface CatalogChannelMount {
  relId: string
  groupId: string
  deviceId: string
  channelId: string
  originalName: string
  customName?: string
  displayName: string
  customGbCode?: string
  onlineStatus: number
  ptzType?: number
}

export interface CatalogTreeNode {
  id: string
  groupCode: string
  groupName: string
  parentId: string
  parentCode?: string
  businessGroupId?: string
  sortOrder: number
  remark?: string
  channels: CatalogChannelMount[]
  children: CatalogTreeNode[]
}

export interface FlatChannelItem {
  deviceId: string
  deviceName: string
  deviceType?: string
  channelId: string
  channelName: string
  onlineStatus: number
  ptzType?: number
}

export interface PlatformChannelRel {
  id: string
  platformId: string
  groupId?: string
  deviceId: string
  channelId: string
  customName?: string
}

export const deviceApi = {
  page: (params: { pageNum?: number; pageSize?: number; onlineStatus?: number; deviceType?: string; keyword?: string }) =>
    http.get<unknown, PageResult<GbDevice>>('/devices', { params }),
  tree: () => http.get<unknown, DeviceTreeNode[]>('/devices/tree'),
  allChannels: (keyword?: string) =>
    http.get<unknown, FlatChannelItem[]>('/devices/all-channels', { params: keyword ? { keyword } : {} }),
  updateConfig: (deviceId: string, body: Record<string, unknown>) =>
    http.put<unknown, GbDevice>(`/devices/${deviceId}/config`, body),
  syncCatalog: (deviceId: string) => http.post(`/devices/${deviceId}/sync-catalog`),
  subscribeCatalog: (deviceId: string, expires = 3600) =>
    http.post(`/devices/${deviceId}/subscribe-catalog`, null, { params: { expires } }),
  reboot: (deviceId: string) => http.post(`/devices/${deviceId}/reboot`),
  listChannels: (deviceId: string) => http.get<unknown, GbChannel[]>(`/devices/${deviceId}/channels`),
  delete: (deviceId: string) => http.delete(`/devices/${deviceId}`)
}

export const catalogApi = {
  tree: () => http.get<unknown, CatalogTreeNode[]>('/catalog/tree'),
  saveGroup: (body: { id?: string; groupCode?: string; groupName: string; parentId?: string; sortOrder?: number; remark?: string }) =>
    http.post('/catalog/groups', body),
  deleteGroup: (id: string) => http.delete(`/catalog/groups/${id}`),
  bindChannels: (groupId: string, items: { deviceId: string; channelId: string; customName?: string }[]) =>
    http.post<unknown, number>(`/catalog/groups/${groupId}/channels`, items),
  updateRelation: (relId: string, body: { customName?: string; customGbCode?: string }) =>
    http.put(`/catalog/relations/${relId}`, body),
  unbindChannel: (relId: string) => http.delete(`/catalog/relations/${relId}`)
}

export const streamApi = {
  startPlay: (deviceId: string, channelId: string, streamNumber?: number) =>
    http.post<unknown, PlayUrlResult>(`/stream/play/${deviceId}/${channelId}`, null, {
      params: streamNumber !== undefined ? { streamNumber } : {}
    }),
  startPlayback: (deviceId: string, channelId: string, startEpochSec: number, endEpochSec: number) =>
    http.post<unknown, PlayUrlResult>(`/stream/playback/${deviceId}/${channelId}`, null, {
      params: { startEpochSec, endEpochSec }
    }),
  controlPlayback: (streamId: string, action: string, scale?: number, seekSeconds?: number) =>
    http.post(`/stream/playback/control/${streamId}`, null, {
      params: { action, scale, seekSeconds }
    }),
  queryRecords: (deviceId: string, channelId: string, startTime: string, endTime: string, recordType = 'all') =>
    http.get<unknown, GbRecordItem[]>(`/stream/records/${deviceId}/${channelId}`, {
      params: { startTime, endTime, recordType }
    }),
  queryUnifiedRecords: (
    deviceId: string,
    channelId: string,
    startTime: string,
    endTime: string,
    sourceFilter: 'ALL' | 'DEVICE' | 'CLOUD' = 'ALL',
    recordType = 'all'
  ) =>
    http.get<unknown, GbRecordItem[]>(`/stream/unified-records/${deviceId}/${channelId}`, {
      params: { startTime, endTime, sourceFilter, recordType }
    }),
  startDownload: (deviceId: string, channelId: string, startEpochSec: number, endEpochSec: number, speed = 4) =>
    http.post<unknown, PlayUrlResult>(`/stream/download/${deviceId}/${channelId}`, null, {
      params: { startEpochSec, endEpochSec, speed }
    }),
  stop: (streamId: string) => http.post(`/stream/stop/${streamId}`),
  listActive: () => http.get<unknown, GbStreamSession[]>('/stream/active')
}

export interface BroadcastTalkSession {
  app: string
  streamId: string
  mediaServerId: string
  webrtcPushUrl: string
}

export const controlApi = {
  ptz: (deviceId: string, channelId: string, action: string, speed = 128) =>
    http.post<unknown, string>(`/control/ptz/${deviceId}/${channelId}`, null, {
      params: { action, speed }
    }),
  preset: (deviceId: string, channelId: string, action: string, presetIndex: number) =>
    http.post<unknown, string>(`/control/preset/${deviceId}/${channelId}`, null, {
      params: { action, presetIndex }
    }),
  snapshot: (deviceId: string, channelId: string, uploadUrl: string) =>
    http.post<unknown, string>(`/control/snapshot/${deviceId}/${channelId}`, null, {
      params: { uploadUrl }
    }),
  broadcast: (deviceId: string, channelId: string) =>
    http.post(`/control/broadcast/${deviceId}/${channelId}`),
  startBroadcastTalk: (deviceId: string, channelId: string) =>
    http.post<unknown, BroadcastTalkSession>(`/control/broadcast/start/${deviceId}/${channelId}`),
  stopBroadcastTalk: (deviceId: string, channelId: string) =>
    http.post(`/control/broadcast/stop/${deviceId}/${channelId}`)
}

export const alarmApi = {
  page: (params: {
    pageNum?: number
    pageSize?: number
    deviceId?: string
    handleStatus?: number
    maxPriority?: number
  }) => http.get<unknown, PageResult<GbAlarmRecord>>('/alarms', { params }),
  summary: () => http.get<unknown, AlarmSummary>('/alarms/summary'),
  handle: (id: string | number, body: { handleStatus: number; handleRemark?: string }) =>
    http.put<unknown, GbAlarmRecord>(`/alarms/${id}/handle`, body),
  batchConfirm: (handleRemark = '批量一键确认') =>
    http.post<unknown, number>('/alarms/batch-confirm', { handleRemark }),
  controlGuard: (deviceId: string, setGuard: boolean, channelId?: string) =>
    http.post(`/alarms/guard/${deviceId}`, null, { params: { setGuard, channelId } }),
  listRules: () => http.get<unknown, GbAlarmRule[]>('/alarm-rules'),
  saveRule: (body: GbAlarmRule) => http.post<unknown, GbAlarmRule>('/alarm-rules', body),
  deleteRule: (id: string) => http.delete(`/alarm-rules/${id}`)
}

export const mediaApi = {
  list: () => http.get<unknown, GbMediaServer[]>('/media-servers'),
  save: (body: GbMediaServer) => http.post<unknown, GbMediaServer>('/media-servers', body)
}

export const cascadeApi = {
  list: () => http.get<unknown, GbParentPlatform[]>('/cascade/platforms'),
  save: (body: GbParentPlatform) => http.post<unknown, GbParentPlatform>('/cascade/platforms', body),
  toggle: (id: string | number, enable: boolean) =>
    http.post<unknown, GbParentPlatform>(`/cascade/platforms/${id}/toggle`, null, { params: { enable } }),
  delete: (id: string | number) => http.delete(`/cascade/platforms/${id}`),
  listBoundChannels: (id: string | number) =>
    http.get<unknown, PlatformChannelRel[]>(`/cascade/platforms/${id}/channels`),
  bindByGroups: (id: string | number, groupIds: string[]) =>
    http.put<unknown, { groupCount: number; channelCount: number }>(`/cascade/platforms/${id}/bind-groups`, { groupIds }),
  pushCatalog: (id: string | number) =>
    http.post<unknown, { platformName: string; pushedItems: number }>(`/cascade/platforms/${id}/push-catalog`)
}

export interface VendorDriverDescriptor {
  vendorCode: string
  vendorName: string
  defaultManagePort: number
  defaultRtspPort: number
  supportedAccessModes: string[]
  capabilities: string[]
  description: string
}

export interface GbSdkDevice {
  id?: string | number
  deviceName: string
  vendorCode: string
  accessMode: string
  hostIp: string
  managePort: number
  rtspPort: number
  username?: string
  password?: string
  channelCount: number
  gbVirtualDeviceId?: string
  mediaServerId?: string
  extConfig?: string
  onlineStatus?: number
  lastError?: string
  lastCheckTime?: string
}

export interface SdkDiscoveryResult {
  online: boolean
  manufacturer?: string
  model?: string
  serialNumber?: string
  firmware?: string
  message: string
  channels: { channelNo: number; channelName: string; online: boolean; ptzSupported: boolean }[]
}

export const sdkApi = {
  listDrivers: () => http.get<unknown, VendorDriverDescriptor[]>('/sdk-devices/drivers'),
  listDevices: (params?: { vendorCode?: string; keyword?: string }) =>
    http.get<unknown, GbSdkDevice[]>('/sdk-devices', { params }),
  save: (body: GbSdkDevice) => http.post<unknown, GbSdkDevice>('/sdk-devices', body),
  delete: (id: string | number) => http.delete(`/sdk-devices/${id}`),
  probe: (id: string | number) => http.post<unknown, SdkDiscoveryResult>(`/sdk-devices/${id}/probe`),
  play: (id: string | number, channelNo = 1, streamType = 0) =>
    http.post<unknown, PlayUrlResult>(`/sdk-devices/${id}/play`, null, { params: { channelNo, streamType } }),
  stop: (streamId: string) => http.post(`/sdk-devices/stop/${streamId}`),
  ptz: (id: string | number, channelNo: number, action: string, speed = 128) =>
    http.post(`/sdk-devices/${id}/ptz`, null, { params: { channelNo, action, speed } }),
  preset: (id: string | number, channelNo: number, action: string, presetIndex: number) =>
    http.post(`/sdk-devices/${id}/preset`, null, { params: { channelNo, action, presetIndex } })
}

export const auditApi = {
  page: (params: { pageNum?: number; pageSize?: number; username?: string }) =>
    http.get<unknown, PageResult<SysAuditLog>>('/audit-logs', { params })
}

export interface GbRecordPlan {
  id?: string
  planName: string
  deviceId: string
  channelId: string
  planType: string
  retentionDays: number
  sliceSeconds: number
  enabled: number
}

export interface GbCloudRecord {
  id: string
  streamId: string
  deviceId?: string
  channelId?: string
  fileName: string
  playUrl?: string
  fileSize: number
  durationMs: number
  startTime: string
  endTime: string
  recordSource: string
  sm3Hash?: string
}

export interface GbVqdTaskLog {
  id: string
  deviceId: string
  channelId: string
  channelName?: string
  onlineOk: number
  diagnosisStatus: string
  imageScore: number
  brightnessAvg?: number
  sharpnessScore?: number
  diagnosisDetail?: string
  checkedTime: string
}

export interface SysTenant {
  id?: string
  tenantCode: string
  tenantName: string
  contactName?: string
  contactPhone?: string
  maxDevices: number
  maxStreams: number
  enabled: number
}

export interface SysRole {
  id?: string
  tenantId?: string
  roleCode: string
  roleName: string
  dataScope: string
  canLive: number
  canPlayback: number
  canPtz: number
  canDownload: number
  canManageDevice: number
  canViewAudit: number
  remark?: string
}

export interface SysUserRow {
  id?: string
  tenantId?: string
  username: string
  nickname: string
  roleCode: string
  enabled: number
  lastLoginTime?: string
  password?: string
}

export interface SysOpenApp {
  id?: string
  appName: string
  appKey?: string
  appSecret?: string
  allowedIps?: string
  webhookUrl?: string
  enabled?: number
}

export const cloudRecordApi = {
  listPlans: () => http.get<unknown, GbRecordPlan[]>('/cloud-records/plans'),
  savePlan: (body: GbRecordPlan) => http.post<unknown, GbRecordPlan>('/cloud-records/plans', body),
  deletePlan: (id: string) => http.delete(`/cloud-records/plans/${id}`),
  start: (deviceId: string, channelId: string, sliceSeconds = 300) =>
    http.post<unknown, PlayUrlResult>(`/cloud-records/start/${deviceId}/${channelId}`, null, { params: { sliceSeconds } }),
  stop: (deviceId: string, channelId: string) => http.post(`/cloud-records/stop/${deviceId}/${channelId}`),
  pageFiles: (params: { pageNum?: number; pageSize?: number; deviceId?: string }) =>
    http.get<unknown, PageResult<GbCloudRecord>>('/cloud-records/files', { params }),
  deleteFile: (id: string) => http.delete(`/cloud-records/files/${id}`)
}

export const vqdApi = {
  run: (deviceId?: string, snapOnlineStreams = true) =>
    http.post<unknown, Record<string, unknown>>('/vqd/run', null, { params: { deviceId, snapOnlineStreams } }),
  pageLogs: (params: { pageNum?: number; pageSize?: number; diagnosisStatus?: string }) =>
    http.get<unknown, PageResult<GbVqdTaskLog>>('/vqd/logs', { params })
}

export const rbacApi = {
  listTenants: () => http.get<unknown, SysTenant[]>('/rbac/tenants'),
  saveTenant: (body: SysTenant) => http.post<unknown, SysTenant>('/rbac/tenants', body),
  listRoles: (tenantId?: string) =>
    http.get<unknown, SysRole[]>('/rbac/roles', { params: tenantId ? { tenantId } : {} }),
  saveRole: (body: SysRole) => http.post<unknown, SysRole>('/rbac/roles', body),
  listRoleGroups: (roleId: string) => http.get<unknown, string[]>(`/rbac/roles/${roleId}/groups`),
  updateRoleGroups: (roleId: string, groupIds: string[]) => http.put(`/rbac/roles/${roleId}/groups`, groupIds),
  listUsers: (tenantId?: string) =>
    http.get<unknown, SysUserRow[]>('/rbac/users', { params: tenantId ? { tenantId } : {} }),
  saveUser: (body: SysUserRow) => http.post<unknown, SysUserRow>('/rbac/users', body),
  deleteUser: (id: string) => http.delete(`/rbac/users/${id}`)
}

export interface SysConfigItem {
  id?: string
  configGroup: string
  configKey: string
  configValue: string
  valueType: 'STRING' | 'INT' | 'BOOLEAN' | 'SECRET'
  label: string
  description?: string
  restartReq: number
  sortOrder: number
  updatedBy?: string
  updateTime?: string
}

export interface ConfigGroupView {
  groupCode: string
  groupName: string
  description: string
  requiredRole: string
  items: SysConfigItem[]
}

export interface UpdateGroupResult {
  groupCode: string
  updatedCount: number
  restartRequired: boolean
  items: SysConfigItem[]
}

export const configApi = {
  listAll: () => http.get<unknown, ConfigGroupView[]>('/configs'),
  updateGroup: (group: string, values: Record<string, string>) =>
    http.put<unknown, UpdateGroupResult>(`/configs/${group}`, values)
}

export const licenseApi = {
  status: () => http.get<unknown, Record<string, unknown>>('/license/status'),
  importText: (licenseContent: string) =>
    http.post<unknown, Record<string, unknown>>('/license/import-text', { licenseContent }),
  importFile: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return http.post<unknown, Record<string, unknown>>('/license/import-file', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  listOpenApps: () => http.get<unknown, SysOpenApp[]>('/open-apps'),
  saveOpenApp: (body: SysOpenApp) => http.post<unknown, SysOpenApp>('/open-apps', body),
  deleteOpenApp: (id: string) => http.delete(`/open-apps/${id}`),
  generateEmbedUrl: (appKey: string, deviceId: string, channelId: string) =>
    http.post<unknown, { embedPath: string; iframeHtml: string }>('/open-apps/embed-url', null, {
      params: { appKey, deviceId, channelId }
    })
}

export interface GbPreviewPresetItem {
  id?: string
  presetType: 'VIEW_LAYOUT' | 'PATROL_PLAN' | 'PTZ_PRESET'
  presetName: string
  deviceId?: string
  channelId?: string
  presetIndex?: number
  ownerUser?: string
  isShared?: number
  payloadJson?: string
  updateTime?: string
}

export const previewPresetApi = {
  list: (params: { presetType: string; deviceId?: string; channelId?: string }) =>
    http.get<unknown, GbPreviewPresetItem[]>('/preview-presets', { params }),
  save: (body: GbPreviewPresetItem) => http.post<unknown, GbPreviewPresetItem>('/preview-presets', body),
  delete: (id: string) => http.delete(`/preview-presets/${id}`),
  deletePtzItem: (deviceId: string, channelId: string, presetIndex: number) =>
    http.delete('/preview-presets/ptz-item', { params: { deviceId, channelId, presetIndex } })
}

export interface GbTvWall {
  id?: string
  wallName: string
  wallCode?: string
  wallType: 'WEB_WALL' | 'HARDWARE_DECODER'
  rowsCount: number
  colsCount: number
  screenToken?: string
  layoutJson?: string
  activeSceneId?: string | null
  remark?: string
  onlineScreens?: number
  updateTime?: string
}

export interface GbTvWallScene {
  id?: string
  wallId?: string
  sceneName: string
  layoutJson?: string
  patrolInterval?: number
  isDefault?: number
  updateTime?: string
}

export interface DecoderDriverDescriptor {
  vendorCode: string
  vendorName: string
  description: string
  defaultPort: number
}

export interface GbDecoderDevice {
  id?: string
  decoderName: string
  vendorCode: string
  hostIp: string
  managePort: number
  username?: string
  password?: string
  outputChannels: number
  gbDeviceId?: string
  onlineStatus?: number
  extConfig?: string
  lastError?: string
}

export const tvWallApi = {
  listWalls: () => http.get<unknown, GbTvWall[]>('/tvwall/walls'),
  saveWall: (body: GbTvWall) => http.post<unknown, GbTvWall>('/tvwall/walls', body),
  deleteWall: (id: string) => http.delete(`/tvwall/walls/${id}`),
  dispatch: (id: string, body: Record<string, unknown>) =>
    http.post<unknown, { onlineScreens: number; decoderMessage: string }>(`/tvwall/walls/${id}/dispatch`, body),
  listScenes: (wallId: string) => http.get<unknown, GbTvWallScene[]>(`/tvwall/walls/${wallId}/scenes`),
  saveScene: (wallId: string, body: GbTvWallScene) =>
    http.post<unknown, GbTvWallScene>(`/tvwall/walls/${wallId}/scenes`, body),
  applyScene: (wallId: string, sceneId: string) =>
    http.post(`/tvwall/walls/${wallId}/scenes/${sceneId}/apply`),
  deleteScene: (sceneId: string) => http.delete(`/tvwall/scenes/${sceneId}`),
  listDecoderDrivers: () => http.get<unknown, DecoderDriverDescriptor[]>('/tvwall/decoders/drivers'),
  listDecoders: () => http.get<unknown, GbDecoderDevice[]>('/tvwall/decoders'),
  saveDecoder: (body: GbDecoderDevice) => http.post<unknown, GbDecoderDevice>('/tvwall/decoders', body),
  probeDecoder: (id: string) => http.post<unknown, { online: boolean; message: string }>(`/tvwall/decoders/${id}/probe`),
  deleteDecoder: (id: string) => http.delete(`/tvwall/decoders/${id}`)
}

export interface GbMapLayer {
  id?: string
  layerName: string
  layerType: 'GIS_OFFLINE' | 'FLOOR_PLAN'
  tileUrl?: string
  imageUrl?: string
  centerLng?: number
  centerLat?: number
  zoomLevel?: number
  sortOrder?: number
}

export interface GbMapMarker {
  id?: string
  layerId: string
  deviceId: string
  channelId: string
  markerName: string
  lng?: number
  lat?: number
  posX?: number
  posY?: number
  azimuth?: number
  fov?: number
  onlineStatus?: number
  ptzType?: number
}

export interface GbMobilePosition {
  id?: string
  deviceId: string
  channelId?: string
  longitude: number
  latitude: number
  speed?: number
  direction?: number
  altitude?: number
  reportTime?: string
}

export const mapApi = {
  listLayers: () => http.get<unknown, GbMapLayer[]>('/map/layers'),
  saveLayer: (body: GbMapLayer) => http.post<unknown, GbMapLayer>('/map/layers', body),
  deleteLayer: (id: string) => http.delete(`/map/layers/${id}`),
  listMarkers: (layerId: string) => http.get<unknown, GbMapMarker[]>('/map/markers', { params: { layerId } }),
  saveMarker: (body: GbMapMarker) => http.post<unknown, GbMapMarker>('/map/markers', body),
  deleteMarker: (id: string) => http.delete(`/map/markers/${id}`),
  subscribeMobilePosition: (deviceId: string, expires = 3600, interval = 5) =>
    http.post(`/map/mobile-position/subscribe/${deviceId}`, null, { params: { expires, interval } }),
  listTracks: (deviceId: string, limit = 200) =>
    http.get<unknown, GbMobilePosition[]>(`/map/mobile-position/tracks/${deviceId}`, { params: { limit } }),
  reportPosition: (body: GbMobilePosition) =>
    http.post<unknown, GbMobilePosition>('/map/mobile-position/report', body)
}
