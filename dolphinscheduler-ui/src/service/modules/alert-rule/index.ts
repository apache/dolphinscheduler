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
import type { Page } from '../alert-template/types'
import type { AlertRuleRow, AlertRuleWrite, RuleFilter } from './types'
import { effectiveRuleQuery } from './helpers'
const json = { headers: { 'Content-Type': 'application/json' } }
export const queryAlertRules = (params: RuleFilter) =>
  axios.get<Page<AlertRuleRow>, Page<AlertRuleRow>>('/alert-rules', { params })
export const getAlertRule = (id: number) =>
  axios.get<AlertRuleRow, AlertRuleRow>(`/alert-rules/${id}`)
export const effectiveAlertRules = (
  projectCode: number,
  workflowCode?: number
) =>
  axios.get<AlertRuleRow[], AlertRuleRow[]>('/alert-rules/effective', {
    params: effectiveRuleQuery(projectCode, workflowCode)
  })
export const createAlertRule = (data: AlertRuleWrite) =>
  axios.post<AlertRuleRow, AlertRuleRow>(
    '/alert-rules',
    JSON.stringify(data),
    json
  )
export const updateAlertRule = (id: number, data: Partial<AlertRuleWrite>) =>
  axios.put<AlertRuleRow, AlertRuleRow>(
    `/alert-rules/${id}`,
    JSON.stringify(data),
    json
  )
export const deleteAlertRule = (id: number) =>
  axios.delete(`/alert-rules/${id}`)
export const toggleAlertRule = (id: number, enabled: boolean) =>
  axios.patch<AlertRuleRow, AlertRuleRow>(
    `/alert-rules/${id}/toggle`,
    JSON.stringify({ enabled }),
    json
  )
export const dryRunAlertRules = (context: Record<string, unknown>) =>
  axios.post<AlertRuleRow[], AlertRuleRow[]>(
    '/alert-rules/dry-run',
    JSON.stringify(context),
    json
  )
