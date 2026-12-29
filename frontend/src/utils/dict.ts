import type {
  DataScopeKey,
} from '@/types-ui'
import type { PlatformType, ProductStatus, ShopStatus, TaskStatus, TaskType } from '@/api/types'

export type TagTone = 'primary' | 'success' | 'info' | 'warning' | 'danger'

export const platformLabels: Record<PlatformType, string> = {
  DOUYIN: '抖音小店',
  WECHAT: '微信小店',
  KUAISHOU: '快手小店',
}

export const platformTones: Record<PlatformType, TagTone> = {
  DOUYIN: 'danger',
  WECHAT: 'success',
  KUAISHOU: 'warning',
}

export const productStatusLabels: Record<ProductStatus, string> = {
  DRAFT: '草稿',
  READY: '可发布',
  ARCHIVED: '已归档',
}

export const productStatusTones: Record<ProductStatus, TagTone> = {
  DRAFT: 'info',
  READY: 'success',
  ARCHIVED: 'warning',
}

export const shopStatusLabels: Record<ShopStatus, string> = {
  ACTIVE: '启用',
  DISABLED: '停用',
}

export const shopStatusTones: Record<ShopStatus, TagTone> = {
  ACTIVE: 'success',
  DISABLED: 'info',
}

export const taskStatusLabels: Record<TaskStatus, string> = {
  PENDING: '排队中',
  RUNNING: '执行中',
  SUCCESS: '成功',
  FAILED: '失败',
}

export const taskStatusTones: Record<TaskStatus, TagTone> = {
  PENDING: 'info',
  RUNNING: 'warning',
  SUCCESS: 'success',
  FAILED: 'danger',
}

export const taskTypeLabels: Record<TaskType, string> = {
  PUBLISH: '发布',
  DELIST: '下架',
}

export const taskTypeTones: Record<TaskType, TagTone> = {
  PUBLISH: 'primary',
  DELIST: 'warning',
}

export const roleLabels: Record<string, string> = {
  ADMIN: '管理员',
  SUPERVISOR: '主管',
  TEAM_LEAD: '组长',
  MEMBER: '组员',
}

export const roleTones: Record<string, TagTone> = {
  ADMIN: 'danger',
  SUPERVISOR: 'primary',
  TEAM_LEAD: 'warning',
  MEMBER: 'info',
}

export const scopeLabels: Record<DataScopeKey, string> = {
  ALL: '全部数据',
  TEAM_SUBTREE: '本人及下辖汇报链',
  ORG_SUBTREE: '本组织及下级组织',
  ORG_ONLY: '仅本组织',
  SELF: '仅本人数据',
}

export function roleText(roles: string[] | undefined): string {
  if (!roles || roles.length === 0) return '—'
  return roles.map((role) => roleLabels[role] ?? role).join(' / ')
}

export function roleLabel(role: string): string {
  return roleLabels[role] ?? role
}

export function roleTone(role: string): TagTone {
  return roleTones[role] ?? 'info'
}

export function scopeLabel(scope: string): string {
  return scopeLabels[scope as DataScopeKey] ?? scope
}

export function platformLabel(platform: string): string {
  return platformLabels[platform as PlatformType] ?? platform
}

export function platformTone(platform: string): TagTone {
  return platformTones[platform as PlatformType] ?? 'info'
}

export function productStatusLabel(status: string): string {
  return productStatusLabels[status as ProductStatus] ?? status
}

export function productStatusTone(status: string): TagTone {
  return productStatusTones[status as ProductStatus] ?? 'info'
}

export function shopStatusLabel(status: string): string {
  return shopStatusLabels[status as ShopStatus] ?? status
}

export function shopStatusTone(status: string): TagTone {
  return shopStatusTones[status as ShopStatus] ?? 'info'
}

export function taskStatusLabel(status: string): string {
  return taskStatusLabels[status as TaskStatus] ?? status
}

export function taskStatusTone(status: string): TagTone {
  return taskStatusTones[status as TaskStatus] ?? 'info'
}

export function taskTypeLabel(type: string): string {
  return taskTypeLabels[type as TaskType] ?? type
}

export function taskTypeTone(type: string): TagTone {
  return taskTypeTones[type as TaskType] ?? 'info'
}

export function formatDateTime(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return String(value)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

export function formatPrice(value?: number | null): string {
  if (value === null || value === undefined) return '—'
  return `¥${Number(value).toFixed(2)}`
}
