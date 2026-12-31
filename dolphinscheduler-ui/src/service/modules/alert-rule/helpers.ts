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

import type { AlertRuleRow, AlertRuleDocument, AlertRuleWrite } from './types'

// The API returns encoded JSON but accepts native JSON structures. Invalid stored data must remain visible.
export function parseAlertRule(row: AlertRuleRow): AlertRuleDocument {
  const workflowCodes =
    row.workflowCodes === null ? null : JSON.parse(row.workflowCodes)
  const eventTypes = JSON.parse(row.eventTypes)
  const conditionConfig =
    row.conditionConfig === null ? {} : JSON.parse(row.conditionConfig)
  const channelTemplateOverrides =
    row.channelTemplateOverrides === null
      ? null
      : JSON.parse(row.channelTemplateOverrides)
  if (
    (workflowCodes !== null && !Array.isArray(workflowCodes)) ||
    !Array.isArray(eventTypes) ||
    !conditionConfig ||
    Array.isArray(conditionConfig) ||
    typeof conditionConfig !== 'object' ||
    (channelTemplateOverrides !== null &&
      (Array.isArray(channelTemplateOverrides) ||
        typeof channelTemplateOverrides !== 'object'))
  )
    throw new Error('Invalid alert rule JSON fields')
  return {
    ...row,
    workflowCodes,
    eventTypes,
    conditionConfig,
    channelTemplateOverrides
  }
}
export function serializeAlertRule(rule: AlertRuleDocument): AlertRuleWrite {
  const {
    ruleName,
    scopeType,
    projectCode,
    workflowCodes,
    eventTypes,
    conditionConfig,
    severity,
    alertGroupId,
    templateId,
    channelTemplateOverrides,
    enabled,
    description
  } = rule
  const { minRetryTimes, minDurationSeconds, ...conditions } = conditionConfig
  return {
    ruleName,
    scopeType,
    projectCode: scopeType === 'GLOBAL' ? null : projectCode,
    workflowCodes: scopeType === 'WORKFLOW' ? workflowCodes : null,
    eventTypes,
    // Zero means no threshold; sending it would require a numeric event field.
    conditionConfig: {
      ...conditions,
      ...(minRetryTimes != null && minRetryTimes > 0 ? { minRetryTimes } : {}),
      ...(minDurationSeconds != null && minDurationSeconds > 0
        ? { minDurationSeconds }
        : {})
    },
    severity,
    alertGroupId,
    templateId,
    channelTemplateOverrides,
    enabled,
    description
  }
}
export function effectiveRuleQuery(projectCode: number, workflowCode?: number) {
  return workflowCode === undefined
    ? { projectCode }
    : { projectCode, workflowCode }
}
export function ruleSummary(rules: { ruleName: string }[]): string {
  return rules.map((rule) => rule.ruleName).join(', ')
}
export function canMutateRule(
  isAdmin: boolean,
  scope: string,
  permissions: string[]
): boolean {
  return isAdmin || (scope !== 'GLOBAL' && permissions.includes('DEVELOP'))
}
export function withoutLegacyAlerts<T extends Record<string, unknown>>(
  data: T
): Omit<T, 'warningType' | 'warningGroupId' | 'alertGroups'> {
  const {
    warningType: ignoredWarningType,
    warningGroupId: ignoredWarningGroupId,
    alertGroups: ignoredAlertGroups,
    ...rest
  } = data
  return rest
}
export function timeoutStrategy(fail: boolean): 'FAILED' | 'WARN' {
  return fail ? 'FAILED' : 'WARN'
}

export function buildDryRunContext(
  input: {
    alertType: string
    projectCode: number | null
    workflowCode: number | null
    taskCode: number | null
    taskType: string
    retryTimes: number
    duration: number
    workflowState: string
  },
  now = Date.now()
): Record<string, unknown> {
  return {
    alertType: input.alertType,
    projectCode: input.projectCode,
    workflowDefinitionCode: input.workflowCode,
    taskCode: input.taskCode,
    taskType: input.taskType,
    retryTimes: input.retryTimes,
    workflowExecutionStatus: input.workflowState,
    alertTime: now,
    workflowStartTime: now - input.duration * 1000,
    workflowEndTime: now,
    ...(input.alertType.startsWith('TASK_')
      ? {
          taskInstanceId: 1,
          taskStartTime: now - input.duration * 1000,
          taskEndTime: now
        }
      : {})
  }
}

// The legacy start endpoint still requires this neutral form field; notification routing stays in rules.
export function workflowStartPayload<T extends Record<string, unknown>>(
  data: T
) {
  return { ...withoutLegacyAlerts(data), warningType: 'NONE' as const }
}
