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

import { defineComponent, reactive, ref, watch, computed, PropType } from 'vue'
import {
  NModal,
  NForm,
  NFormItem,
  NSelect,
  NInputNumber,
  NTag,
  NButton,
  NAlert,
  NDataTable
} from 'naive-ui'
import { useI18n } from 'vue-i18n'
import { dryRunAlertRules } from '@/service/modules/alert-rule'
import { buildDryRunContext } from '@/service/modules/alert-rule/helpers'
import type { AlertRuleRow } from '@/service/modules/alert-rule/types'
import { alertTypes } from '@/service/modules/alert-template/types'
import {
  alertTaskTypeOptions,
  alertWorkflowStateOptions
} from '@/service/modules/alert-rule/types'
import type { ProjectList } from '@/service/modules/projects/types'
import {
  queryWorkflowDefinitionList,
  queryWorkflowDefinitionByCode
} from '@/service/modules/workflow-definition'
import styles from './dry-run.module.scss'
export default defineComponent({
  props: {
    show: Boolean,
    projectCode: { type: Number, default: undefined },
    projects: { type: Array as PropType<ProjectList[]>, default: () => [] }
  },
  emits: ['close'],
  setup(props, { emit }) {
    const { t } = useI18n()
    const form = reactive({
      alertType: 'TASK_FAILURE',
      projectCode: props.projectCode ?? null,
      workflowCode: null as number | null,
      taskCode: null as number | null,
      taskType: 'SHELL',
      retryTimes: 0,
      duration: 60,
      workflowState: 'RUNNING_EXECUTION'
    })
    const result = ref<AlertRuleRow[]>([])
    const busy = ref(false)
    const error = ref('')
    const workflows = ref<{ label: string; value: number }[]>([])
    const tasks = ref<{ name: string; code: number; taskType?: string }[]>([])
    const workflowsLoading = ref(false)
    const tasksLoading = ref(false)
    const taskOptions = computed(() =>
      tasks.value.map((task) => ({
        label: `${task.name} (#${task.code})`,
        value: task.code
      }))
    )
    watch(
      () => [props.show, props.projectCode] as const,
      ([show, projectCode]) => {
        if (!show) return
        form.projectCode = projectCode ?? null
        form.workflowCode = null
        form.taskCode = null
        result.value = []
        error.value = ''
      }
    )
    watch(
      () => [props.show, form.projectCode] as const,
      async ([show, projectCode], ignored, onCleanup) => {
        workflows.value = []
        workflowsLoading.value = false
        form.workflowCode = null
        form.taskCode = null
        if (!show || projectCode === null) return
        let active = true
        onCleanup(() => {
          active = false
        })
        workflowsLoading.value = true
        error.value = ''
        try {
          const list: { name: string; code: number }[] =
            await queryWorkflowDefinitionList(projectCode)
          if (active)
            workflows.value = list.map((workflow) => ({
              label: `${workflow.name} (#${workflow.code})`,
              value: workflow.code
            }))
        } catch (e) {
          if (active) error.value = String(e)
        } finally {
          if (active) workflowsLoading.value = false
        }
      }
    )
    watch(
      () => [props.show, form.projectCode, form.workflowCode] as const,
      async ([show, projectCode, workflowCode], ignored, onCleanup) => {
        tasks.value = []
        tasksLoading.value = false
        form.taskCode = null
        if (!show || projectCode === null || workflowCode === null) return
        let active = true
        onCleanup(() => {
          active = false
        })
        tasksLoading.value = true
        error.value = ''
        try {
          const detail = await queryWorkflowDefinitionByCode(
            workflowCode,
            projectCode
          )
          if (active) tasks.value = detail.taskDefinitionList
        } catch (e) {
          if (active) error.value = String(e)
        } finally {
          if (active) tasksLoading.value = false
        }
      }
    )
    const run = async () => {
      busy.value = true
      error.value = ''
      try {
        result.value = await dryRunAlertRules(buildDryRunContext(form))
      } catch (e) {
        error.value = String(e)
      } finally {
        busy.value = false
      }
    }
    return () => (
      <NModal
        closeOnEsc={true}
        show={props.show}
        preset='card'
        title={t('alerts.dry_run')}
        style={{ width: '720px', maxWidth: '95vw' }}
        onUpdateShow={(v) => !v && emit('close')}
      >
        <NAlert type='info'>{t('alerts.dry_run_hint')}</NAlert>
        {error.value && <NAlert type='error'>{error.value}</NAlert>}
        <NForm labelPlacement='top' showFeedback={false} class={styles.form}>
          <NFormItem class={styles.fullWidth} label={t('alerts.event')}>
            <NSelect
              filterable
              value={form.alertType}
              options={alertTypes.map((value) => ({
                label: t(`alerts.events.${value}`),
                value
              }))}
              onUpdateValue={(v) => (form.alertType = v)}
            />
          </NFormItem>
          <NFormItem class={styles.fullWidth} label={t('alerts.projectCode')}>
            <NSelect
              filterable
              clearable
              value={form.projectCode}
              disabled={props.projectCode !== undefined}
              options={props.projects.map((project) => ({
                label: `${project.name} (#${project.code})`,
                value: project.code
              }))}
              onUpdateValue={(value) => {
                form.projectCode = value
                form.workflowCode = null
                form.taskCode = null
              }}
            />
          </NFormItem>
          <NFormItem class={styles.fullWidth} label={t('alerts.workflowCode')}>
            <NSelect
              filterable
              clearable
              value={form.workflowCode}
              options={workflows.value}
              loading={workflowsLoading.value}
              disabled={form.projectCode === null || workflowsLoading.value}
              placeholder={t(
                form.projectCode === null
                  ? 'alerts.select_project_first'
                  : 'alerts.select_workflow'
              )}
              onUpdateValue={(value) => {
                form.workflowCode = value
                form.taskCode = null
              }}
            />
          </NFormItem>
          <NFormItem class={styles.fullWidth} label={t('alerts.taskCode')}>
            <NSelect
              filterable
              clearable
              value={form.taskCode}
              options={taskOptions.value}
              loading={tasksLoading.value}
              disabled={form.workflowCode === null || tasksLoading.value}
              placeholder={t(
                form.workflowCode === null
                  ? 'alerts.select_workflow_first'
                  : 'alerts.select_task'
              )}
              onUpdateValue={(value) => {
                form.taskCode = value
                const task = tasks.value.find((item) => item.code === value)
                if (task?.taskType) form.taskType = task.taskType
              }}
            />
          </NFormItem>
          <NFormItem label={t('alerts.retryTimes')}>
            <NInputNumber
              value={form.retryTimes}
              min={0}
              precision={0}
              onUpdateValue={(value) => (form.retryTimes = value ?? 0)}
            />
          </NFormItem>
          <NFormItem label={t('alerts.duration')}>
            <NInputNumber
              value={form.duration}
              min={0}
              precision={0}
              onUpdateValue={(value) => (form.duration = value ?? 0)}
            />
          </NFormItem>
          <NFormItem label={t('alerts.task_types')}>
            <NSelect
              filterable
              clearable
              value={form.taskType || null}
              options={alertTaskTypeOptions}
              onUpdateValue={(value) => (form.taskType = value ?? '')}
            />
          </NFormItem>
          <NFormItem label={t('alerts.workflow_states')}>
            <NSelect
              filterable
              clearable
              value={form.workflowState || null}
              options={alertWorkflowStateOptions}
              onUpdateValue={(value) => (form.workflowState = value ?? '')}
            />
          </NFormItem>
        </NForm>
        <NButton
          class={styles.evaluate}
          type='primary'
          loading={busy.value}
          onClick={run}
        >
          {t('alerts.evaluate')}
        </NButton>
        <NDataTable
          style={{ marginTop: '16px' }}
          data={result.value}
          columns={[
            { title: t('alerts.name'), key: 'ruleName' },
            {
              title: t('alerts.scope'),
              key: 'scopeType',
              render: (row: AlertRuleRow) => (
                <NTag
                  size='small'
                  bordered={false}
                  type={
                    row.scopeType === 'GLOBAL'
                      ? 'info'
                      : row.scopeType === 'PROJECT'
                      ? 'success'
                      : 'warning'
                  }
                >
                  {t(`alerts.scopes.${row.scopeType}`)}
                </NTag>
              )
            },
            {
              title: t('alerts.severity'),
              key: 'severity',
              render: (row: AlertRuleRow) => (
                <NTag
                  size='small'
                  bordered={false}
                  type={
                    row.severity === 'CRITICAL'
                      ? 'error'
                      : row.severity === 'WARNING'
                      ? 'warning'
                      : 'info'
                  }
                >
                  {row.severity}
                </NTag>
              )
            }
          ]}
        />
      </NModal>
    )
  }
})
