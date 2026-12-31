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

import { computed, h, inject, unref, Ref } from 'vue'
import { NSwitch } from 'naive-ui'
import { useRoute } from 'vue-router'
import AlertRulesIndicator from '@/components/alert-rules-indicator'
import { timeoutStrategy } from '@/service/modules/alert-rule/helpers'
import { useI18n } from 'vue-i18n'
import type { IJsonItem, EditWorkflowDefinition } from '../types'

export function useTimeoutAlarm(model: { [field: string]: any }): IJsonItem[] {
  const { t } = useI18n()
  const span = computed(() => (model.timeoutFlag ? 12 : 0))

  const route = useRoute()
  const context = inject<
    | Ref<{ definition?: EditWorkflowDefinition | Ref<EditWorkflowDefinition> }>
    | undefined
  >('data', undefined)
  return [
    {
      type: 'switch',
      field: 'timeoutFlag',
      name: t('alerts.timeout_enabled'),
      props: {
        'on-update:value': (value: boolean) => {
          if (value) {
            if (!model.timeoutNotifyStrategy.length)
              model.timeoutNotifyStrategy = ['WARN']
            if (!model.timeout) model.timeout = 30
          }
        }
      }
    },
    () => ({
      type: 'custom',
      field: 'timeoutNotifyStrategy',
      name: t('alerts.fail_on_timeout'),
      span: span.value,
      widget: h(NSwitch, {
        value:
          model.timeoutNotifyStrategy?.includes('FAILED') ||
          model.timeoutNotifyStrategy?.includes('WARNFAILED'),
        onUpdateValue: (value: boolean) => {
          model.timeoutNotifyStrategy = [timeoutStrategy(value)]
        }
      })
    }),
    () => {
      const code =
        unref(unref(context)?.definition)?.workflowDefinition?.code ??
        model.workflowDefinitionCode ??
        model.workflowName ??
        model.workflowDefinitionName ??
        ([
          'workflow-definition-detail',
          'workflow-definition-version-detail'
        ].includes(String(route.name))
          ? route.params.code
          : undefined)
      const workflowCode = Number(code)
      return {
        type: 'custom',
        field: 'alertRules',
        widget: h(AlertRulesIndicator, {
          projectCode: Number(route.params.projectCode),
          ...(Number.isSafeInteger(workflowCode) && workflowCode > 0
            ? { workflowCode }
            : {})
        })
      }
    },
    {
      type: 'input-number',
      field: 'timeout',
      name: t('project.node.timeout_period'),
      span,
      props: {
        max: Math.pow(10, 10) - 1
      },
      slots: {
        suffix: () => t('project.node.minute')
      },
      validate: {
        trigger: ['input'],
        validator(validate: any, value: number) {
          if (model.timeoutFlag && !/^[1-9]\d*$/.test(String(value))) {
            return new Error(t('project.node.timeout_period_tips'))
          }
        }
      }
    }
  ]
}
