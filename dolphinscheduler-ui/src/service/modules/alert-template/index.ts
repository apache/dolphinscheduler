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

import { axios } from '@/service/service'
import type {
  AlertTemplate,
  AlertTemplateWrite,
  AlertVariable,
  TemplateFilter,
  Page,
  PreviewRequest,
  TemplatePreview
} from './types'
const json = { headers: { 'Content-Type': 'application/json' } }
export const queryAlertTemplates = (params: TemplateFilter) =>
  axios.get<Page<AlertTemplate>, Page<AlertTemplate>>('/alert-templates', {
    params
  })
export const listAlertTemplates = (params: TemplateFilter = {}) =>
  axios.get<AlertTemplate[], AlertTemplate[]>('/alert-templates/list', {
    params
  })
export const getAlertTemplate = (id: number) =>
  axios.get<AlertTemplate, AlertTemplate>(`/alert-templates/${id}`)
export const listAlertVariables = (alertType?: string) =>
  axios.get<AlertVariable[], AlertVariable[]>('/alert-templates/variables', {
    params: { alertType }
  })
export const createAlertTemplate = (data: AlertTemplateWrite) =>
  axios.post<AlertTemplate, AlertTemplate>(
    '/alert-templates',
    JSON.stringify(data),
    json
  )
export const updateAlertTemplate = (
  id: number,
  data: Partial<AlertTemplateWrite>
) =>
  axios.put<AlertTemplate, AlertTemplate>(
    `/alert-templates/${id}`,
    JSON.stringify(data),
    json
  )
export const deleteAlertTemplate = (id: number) =>
  axios.delete(`/alert-templates/${id}`)
export const cloneAlertTemplate = (id: number, templateName: string) =>
  axios.post<AlertTemplate, AlertTemplate>(
    `/alert-templates/${id}/clone`,
    JSON.stringify({ templateName }),
    json
  )
export const previewAlertTemplate = (data: PreviewRequest) =>
  axios.post<TemplatePreview, TemplatePreview>(
    '/alert-templates/preview',
    JSON.stringify(data),
    json
  )
export const testSendAlertTemplate = (data: PreviewRequest) =>
  axios.post<TemplatePreview, TemplatePreview>(
    '/alert-templates/test-send',
    JSON.stringify(data),
    json
  )
