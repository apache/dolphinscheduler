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

import { defineComponent, ref, watch } from 'vue'
import { NAlert, NSpace, NTag } from 'naive-ui'
import { useI18n } from 'vue-i18n'
import { effectiveAlertRules } from '@/service/modules/alert-rule'
import { ruleSummary } from '@/service/modules/alert-rule/helpers'
import type { AlertRuleRow } from '@/service/modules/alert-rule/types'

export default defineComponent({
  name: 'AlertRulesIndicator',
  props: {
    projectCode: { type: Number, required: true },
    workflowCode: { type: Number, default: undefined }
  },
  setup(props) {
    const { t } = useI18n()
    const rules = ref<AlertRuleRow[]>([])
    const error = ref('')
    let request = 0
    watch(
      () => [props.projectCode, props.workflowCode],
      async () => {
        const current = ++request
        error.value = ''
        try {
          const result = await effectiveAlertRules(
            props.projectCode,
            props.workflowCode
          )
          if (current === request) rules.value = result
        } catch (e) {
          if (current === request) error.value = String(e)
        }
      },
      { immediate: true }
    )
    return () => (
      <NAlert
        type={error.value ? 'error' : rules.value.length ? 'info' : 'default'}
        showIcon={!!error.value || rules.value.length > 0}
        title={
          rules.value.length || error.value ? t('alerts.rules') : undefined
        }
      >
        {error.value || (
          <NSpace align='center'>
            <NTag size='small' bordered={false}>
              {t('alerts.active_count', { count: rules.value.length })}
            </NTag>
            <span style={{ overflowWrap: 'anywhere' }}>
              {ruleSummary(rules.value) || t('alerts.no_effective')}
            </span>
          </NSpace>
        )}
      </NAlert>
    )
  }
})
