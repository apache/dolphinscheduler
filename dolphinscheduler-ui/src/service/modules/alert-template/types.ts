/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

export const alertTypes = [
  'WORKFLOW_INSTANCE_FAILURE',
  'WORKFLOW_INSTANCE_SUCCESS',
  'WORKFLOW_INSTANCE_BLOCKED',
  'WORKFLOW_INSTANCE_TIMEOUT',
  'TASK_FAILURE',
  'TASK_SUCCESS',
  'TASK_TIMEOUT',
  'TASK_RESULT',
  'TASK_RETRY'
] as const
export type AlertType = (typeof alertTypes)[number] | 'FAULT_TOLERANCE_WARNING'
export const alertFormats = ['HTML', 'MARKDOWN', 'TEXT', 'JSON'] as const
export type AlertFormat = (typeof alertFormats)[number]
export interface Page<T> {
  totalList: T[]
  total: number
}
export interface AlertTemplateWrite {
  templateName: string
  alertType: AlertType
  formatType: AlertFormat
  titleTemplate: string
  contentTemplate: string
  description?: string | null
}
export interface AlertTemplate extends AlertTemplateWrite {
  id: number
  isBuiltIn: boolean
  createUserId: number | null
}
export interface TemplateFilter {
  pageNo?: number
  pageSize?: number
  searchVal?: string
  alertType?: AlertType
  formatType?: AlertFormat
  isBuiltIn?: boolean
}
export interface AlertVariable {
  key: string
  label: string
  category: string
  type: string
  description: string
  sampleValue: unknown
}
export interface PreviewRequest {
  templateId?: number
  alertType?: AlertType
  formatType?: AlertFormat
  titleTemplate?: string
  contentTemplate?: string
  workflowInstanceId?: number
  taskInstanceId?: number
  sampleContext?: Record<string, unknown>
  pluginInstanceId?: number
}
export interface TemplatePreview {
  renderedTitle: string
  renderedContent: string
  formatType: AlertFormat
  truncated: boolean
  fallbackUsed: boolean
  renderingError: string | null
}
