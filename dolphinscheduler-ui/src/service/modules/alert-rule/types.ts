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

import { TASK_TYPES_MAP } from '@/store/project/task-type'
import type { AlertType } from '../alert-template/types'
export type AlertScope = 'GLOBAL' | 'PROJECT' | 'WORKFLOW'
export type AlertSeverity = 'INFO' | 'WARNING' | 'CRITICAL'
export interface AlertConditions {
  retryTimes?: number
  minRetryTimes?: number
  durationSeconds?: number
  minDurationSeconds?: number
  taskTypes?: string[]
  taskCodes?: number[]
  workflowStates?: string[]
}
export interface AlertRuleWrite {
  ruleName: string
  scopeType: AlertScope
  projectCode: number | null
  workflowCodes: number[] | null
  eventTypes: AlertType[]
  conditionConfig: AlertConditions
  severity: AlertSeverity
  alertGroupId: number | null
  templateId: number | null
  channelTemplateOverrides: Record<string, number> | null
  enabled: boolean
  description: string | null
}
export interface AlertRuleRow
  extends Omit<
    AlertRuleWrite,
    | 'workflowCodes'
    | 'eventTypes'
    | 'conditionConfig'
    | 'channelTemplateOverrides'
  > {
  id: number
  createUserId: number
  workflowCodes: string | null
  eventTypes: string
  conditionConfig: string | null
  channelTemplateOverrides: string | null
}
export interface AlertRuleDocument extends AlertRuleWrite {
  id?: number
}
export interface RuleFilter {
  pageNo?: number
  pageSize?: number
  projectCode?: number
  scopeType?: AlertScope
  enabled?: boolean
  searchVal?: string
}

export const alertTaskTypeOptions = Object.keys(TASK_TYPES_MAP).map(
  (value) => ({
    label: value,
    value
  })
)
export const alertWorkflowStateOptions = [
  'SUBMITTED_SUCCESS',
  'RUNNING_EXECUTION',
  'READY_PAUSE',
  'PAUSE',
  'READY_STOP',
  'STOP',
  'FAILURE',
  'SUCCESS',
  'SERIAL_WAIT',
  'FAILOVER'
].map((value) => ({ label: value, value }))
