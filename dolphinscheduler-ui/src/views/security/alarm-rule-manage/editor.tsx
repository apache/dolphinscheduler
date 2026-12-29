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

import { defineComponent, PropType, reactive, ref, watch, computed } from 'vue'
import {
  NDrawer,
  NDrawerContent,
  NForm,
  NFormItem,
  NInput,
  NSelect,
  NInputNumber,
  NButton,
  NAlert,
  NSpace,
  NSwitch,
  NTag,
  NCollapse,
  NCollapseItem
} from 'naive-ui'
import { useI18n } from 'vue-i18n'
import { createAlertRule, updateAlertRule } from '@/service/modules/alert-rule'
import { serializeAlertRule } from '@/service/modules/alert-rule/helpers'
import type {
  AlertRuleDocument,
  AlertScope
} from '@/service/modules/alert-rule/types'
import { alertTypes } from '@/service/modules/alert-template/types'
import type { AlertTemplate } from '@/service/modules/alert-template/types'
import { listAlertTemplates } from '@/service/modules/alert-template'
import { queryProjectAlertGroups } from '@/service/modules/projects/authorization'
import type { ProjectList } from '@/service/modules/projects/types'
import type { AlarmGroupItem } from '@/service/modules/alert-group/types'
import { listAlertGroupById } from '@/service/modules/alert-group'
import { queryWorkflowDefinitionList } from '@/service/modules/workflow-definition'
import { queryAlertPluginInstanceList } from '@/service/modules/alert-plugin'
import { queryUiPluginsByType } from '@/service/modules/ui-plugins'
import type { AlertPluginItem } from '@/service/modules/alert-plugin/types'
import {
  alertTaskTypeOptions,
  alertWorkflowStateOptions
} from '@/service/modules/alert-rule/types'
import { useUserStore } from '@/store/user/user'
import type { UserInfoRes } from '@/service/modules/users/types'

import styles from './editor.module.scss'

export default defineComponent({
  props: {
    show: Boolean,
    rule: { type: Object as PropType<AlertRuleDocument>, default: undefined },
    projectCode: { type: Number, default: undefined },
    projects: { type: Array as PropType<ProjectList[]>, default: () => [] },
    readOnly: Boolean
  },
  emits: ['close', 'saved'],
  setup(props, { emit }) {
    const { t } = useI18n()
    const user = useUserStore()
    const admin = computed(
      () => (user.getUserInfo as UserInfoRes).userType === 'ADMIN_USER'
    )
    const initial = (): AlertRuleDocument => ({
      id: undefined,
      ruleName: '',
      scopeType: props.projectCode
        ? 'PROJECT'
        : admin.value
        ? 'GLOBAL'
        : 'PROJECT',
      projectCode: props.projectCode ?? null,
      workflowCodes: [],
      eventTypes: [],
      conditionConfig: { minRetryTimes: 0, minDurationSeconds: 0 },
      severity: 'WARNING',
      alertGroupId: null,
      templateId: null,
      channelTemplateOverrides: null,
      enabled: true,
      description: ''
    })
    const form = reactive(initial())
    const groups = ref<AlarmGroupItem[]>([])
    const templates = ref<AlertTemplate[]>([])
    const plugins = ref<AlertPluginItem[]>([])
    const workflows = ref<{ label: string; value: number }[]>([])
    const busy = ref(false)
    const scopeLoading = ref(false)
    const error = ref('')
    const taskCodes = ref('')
    const retry = ref(0)
    const duration = ref(0)
    const channelName = ref<string | null>(null)
    const registeredPlugins = ref<{ pluginName: string }[]>([])
    const extraChannels = ref<string[]>([])
    const advancedExpanded = ref<(string | number)[]>([])
    const overridesExpanded = ref<(string | number)[]>([])
    const conditionCount = computed(
      () =>
        [
          retry.value > 0,
          duration.value > 0,
          form.conditionConfig.taskTypes?.length,
          taskCodes.value.trim(),
          form.conditionConfig.workflowStates?.length
        ].filter(Boolean).length
    )
    const overrideCount = computed(
      () =>
        Object.values(form.channelTemplateOverrides ?? {}).filter(
          (value) => value != null
        ).length
    )
    let request = 0
    const templateOptions = computed(() =>
      templates.value.map((item) => ({
        label: `${item.templateName} (${item.formatType})`,
        value: item.id
      }))
    )
    const loadScope = async () => {
      const current = ++request
      groups.value = []
      workflows.value = []
      if (props.readOnly) {
        scopeLoading.value = false
        return
      }
      scopeLoading.value = true
      error.value = ''
      try {
        const data =
          form.scopeType === 'GLOBAL'
            ? await listAlertGroupById()
            : form.projectCode
            ? await queryProjectAlertGroups(form.projectCode)
            : []
        if (current !== request) return
        groups.value = data
        if (form.projectCode && form.scopeType === 'WORKFLOW') {
          const list = await queryWorkflowDefinitionList(form.projectCode)
          if (current === request)
            workflows.value = list.map(
              (item: { name: string; code: number }) => ({
                label: item.name,
                value: item.code
              })
            )
        }
      } catch (e) {
        if (current === request) error.value = String(e)
      } finally {
        if (current === request) scopeLoading.value = false
      }
    }
    watch(() => [form.scopeType, form.projectCode], loadScope)
    watch(
      () => props.show,
      async (show) => {
        if (!show) {
          request++
          return
        }
        Object.assign(
          form,
          initial(),
          props.rule ? JSON.parse(JSON.stringify(props.rule)) : {}
        )
        error.value = ''
        extraChannels.value = []
        channelName.value = null
        registeredPlugins.value = []
        taskCodes.value = form.conditionConfig.taskCodes?.join(', ') ?? ''
        retry.value =
          form.conditionConfig.minRetryTimes ??
          form.conditionConfig.retryTimes ??
          0
        duration.value =
          form.conditionConfig.minDurationSeconds ??
          form.conditionConfig.durationSeconds ??
          0
        advancedExpanded.value = conditionCount.value ? ['conditions'] : []
        overridesExpanded.value = overrideCount.value ? ['overrides'] : []
        try {
          templates.value = await listAlertTemplates()
          registeredPlugins.value = await queryUiPluginsByType({
            pluginType: 'ALERT'
          })
          plugins.value = admin.value
            ? await queryAlertPluginInstanceList()
            : []
          await loadScope()
        } catch (e) {
          error.value = String(e)
        }
      }
    )
    const chosen = computed(() =>
      groups.value.find((group) => group.id === form.alertGroupId)
    )
    const channelKeys = computed(() => [
      ...new Set([
        ...(chosen.value?.alertInstanceIds?.split(',').filter(Boolean) ?? []),
        ...extraChannels.value,
        ...Object.keys(form.channelTemplateOverrides ?? {})
      ])
    ])
    const pluginOptions = computed(() =>
      [...new Set(registeredPlugins.value.map((plugin) => plugin.pluginName))]
        .sort((left, right) => left.localeCompare(right))
        .map((name) => ({
          label: name,
          value: name,
          disabled: channelKeys.value.includes(name)
        }))
    )
    const selectedPlugin = computed(() =>
      pluginOptions.value.find((option) => option.value === channelName.value)
    )
    const channelLabel = (key: string) => {
      const instance = plugins.value.find((item) => String(item.id) === key)
      return instance
        ? `${instance.instanceName} (${instance.alertPluginName})`
        : /^\d+$/.test(key)
        ? t('alerts.instance_id', { id: key })
        : key
    }
    const changeGroup = (id: number | null) => {
      form.alertGroupId = id
      form.channelTemplateOverrides = null
    }
    const override = (key: string, id: number | null) => {
      const values = { ...form.channelTemplateOverrides }
      if (id === null) delete values[key]
      else values[key] = id
      form.channelTemplateOverrides = Object.keys(values).length ? values : null
    }
    const save = async () => {
      busy.value = true
      error.value = ''
      try {
        if (
          !form.ruleName.trim() ||
          !form.eventTypes.length ||
          !form.alertGroupId ||
          (form.scopeType !== 'GLOBAL' && !form.projectCode) ||
          (form.scopeType === 'WORKFLOW' && !form.workflowCodes?.length)
        )
          throw new Error(t('alerts.rule_required'))
        const codes = taskCodes.value.trim()
          ? taskCodes.value.split(',').map((item) => Number(item.trim()))
          : []
        if (codes.some((code) => !Number.isSafeInteger(code) || code <= 0))
          throw new Error(t('alerts.task_codes_invalid'))
        const {
          retryTimes: ignoredRetry,
          minRetryTimes: ignoredMinRetry,
          durationSeconds: ignoredDuration,
          minDurationSeconds: ignoredMinDuration,
          taskCodes: ignoredCodes,
          ...conditions
        } = form.conditionConfig
        form.conditionConfig = {
          ...conditions,
          ...(retry.value > 0
            ? {
                [ignoredRetry !== undefined ? 'retryTimes' : 'minRetryTimes']:
                  retry.value
              }
            : {}),
          ...(duration.value > 0
            ? {
                [ignoredDuration !== undefined
                  ? 'durationSeconds'
                  : 'minDurationSeconds']: duration.value
              }
            : {}),
          ...(codes.length ? { taskCodes: codes } : {})
        }
        const payload = serializeAlertRule(form)
        form.id
          ? await updateAlertRule(form.id, payload)
          : await createAlertRule(payload)
        emit('saved')
        emit('close')
      } catch (e) {
        error.value = String(e)
      } finally {
        busy.value = false
      }
    }
    return () => (
      <NDrawer
        closeOnEsc={true}
        show={props.show}
        width='min(760px, 94vw)'
        onUpdateShow={(v) => !v && emit('close')}
      >
        <NDrawerContent
          title={t(
            props.readOnly ? 'alerts.view_rule' : 'alerts.configure_rule'
          )}
          closable
          bodyContentStyle={{ padding: '16px 18px' }}
        >
          {{
            default: () => (
              <>
                {error.value && (
                  <NAlert class={styles.error} type='error'>
                    {error.value}
                  </NAlert>
                )}
                <NForm
                  class={styles.form}
                  labelPlacement='top'
                  disabled={props.readOnly}
                  showFeedback={false}
                >
                  <section class={styles.card}>
                    <div class={styles.cardHeader}>
                      {t('alerts.basic_information')}
                    </div>
                    <div class={styles.cardBody}>
                      <div class={styles.basicRow}>
                        <NFormItem label={t('alerts.name')} required>
                          <NInput
                            value={form.ruleName}
                            maxlength={255}
                            onUpdateValue={(v) => (form.ruleName = v)}
                          />
                        </NFormItem>
                        <NFormItem label={t('alerts.severity')}>
                          <NSelect
                            value={form.severity}
                            options={['INFO', 'WARNING', 'CRITICAL'].map(
                              (value) => ({
                                label: value,
                                value
                              })
                            )}
                            onUpdateValue={(v) => (form.severity = v)}
                          />
                        </NFormItem>
                        <NFormItem label={t('alerts.enabled')}>
                          <NSwitch
                            value={form.enabled}
                            onUpdateValue={(v) => (form.enabled = v)}
                          />
                        </NFormItem>
                      </div>
                      <NFormItem
                        class={styles.fullWidth}
                        label={t('alerts.description')}
                      >
                        <NInput
                          value={form.description}
                          maxlength={512}
                          onUpdateValue={(v) => (form.description = v)}
                        />
                      </NFormItem>
                    </div>
                  </section>
                  <section class={styles.card}>
                    <div class={styles.cardHeader}>
                      {t('alerts.scope_triggers')}
                    </div>
                    <div class={styles.cardBody}>
                      <div class={styles.fieldGrid}>
                        <NFormItem
                          class={
                            form.scopeType === 'GLOBAL'
                              ? styles.fullWidth
                              : undefined
                          }
                          label={t('alerts.scope')}
                        >
                          <NSelect
                            value={form.scopeType}
                            options={(
                              ['GLOBAL', 'PROJECT', 'WORKFLOW'] as AlertScope[]
                            ).map((value) => ({
                              label: t(`alerts.scopes.${value}`),
                              value,
                              disabled:
                                value === 'GLOBAL' &&
                                (!admin.value || !!props.projectCode)
                            }))}
                            onUpdateValue={(v) => {
                              form.scopeType = v
                              form.alertGroupId = null
                              form.channelTemplateOverrides = null
                            }}
                          />
                        </NFormItem>
                        {form.scopeType !== 'GLOBAL' && (
                          <NFormItem label={t('alerts.project')} required>
                            <NSelect
                              filterable
                              disabled={!!props.projectCode || props.readOnly}
                              value={form.projectCode}
                              options={props.projects.map((p) => ({
                                label: p.name,
                                value: p.code,
                                disabled:
                                  !admin.value &&
                                  !p.permissions?.includes('DEVELOP')
                              }))}
                              onUpdateValue={(v) => {
                                form.projectCode = v
                                form.workflowCodes = []
                                form.alertGroupId = null
                                form.channelTemplateOverrides = null
                              }}
                            />
                          </NFormItem>
                        )}
                        {form.scopeType === 'WORKFLOW' && (
                          <NFormItem
                            class={styles.fullWidth}
                            label={t('alerts.workflows')}
                            required
                          >
                            <NSelect
                              multiple
                              filterable
                              value={form.workflowCodes ?? []}
                              options={workflows.value}
                              onUpdateValue={(v) => (form.workflowCodes = v)}
                            />
                          </NFormItem>
                        )}
                        <NFormItem
                          class={styles.fullWidth}
                          label={t('alerts.events_label')}
                          required
                        >
                          <NSelect
                            multiple
                            value={form.eventTypes}
                            options={alertTypes.map((value) => ({
                              label: t(`alerts.events.${value}`),
                              value
                            }))}
                            onUpdateValue={(v) => (form.eventTypes = v)}
                          />
                        </NFormItem>
                      </div>
                      <NCollapse
                        class={styles.subsection}
                        expandedNames={advancedExpanded.value}
                        onUpdateExpandedNames={(names: (string | number)[]) =>
                          (advancedExpanded.value = names)
                        }
                      >
                        <NCollapseItem name='conditions'>
                          {{
                            header: () => (
                              <span class={styles.collapseTitle}>
                                {t('alerts.advanced_conditions')}
                                {conditionCount.value > 0 && (
                                  <NTag size='small' round bordered={false}>
                                    {conditionCount.value}
                                  </NTag>
                                )}
                              </span>
                            ),
                            default: () => (
                              <div class={styles.fieldGrid}>
                                <NFormItem label={t('alerts.min_retry')}>
                                  <NInputNumber
                                    clearable
                                    value={retry.value}
                                    min={0}
                                    precision={0}
                                    onUpdateValue={(v) =>
                                      (retry.value = v ?? 0)
                                    }
                                  />
                                </NFormItem>
                                <NFormItem label={t('alerts.min_duration')}>
                                  <NInputNumber
                                    clearable
                                    value={duration.value}
                                    min={0}
                                    precision={0}
                                    onUpdateValue={(v) =>
                                      (duration.value = v ?? 0)
                                    }
                                  />
                                </NFormItem>
                                <NFormItem label={t('alerts.task_types')}>
                                  <NSelect
                                    multiple
                                    filterable
                                    clearable
                                    value={form.conditionConfig.taskTypes ?? []}
                                    options={alertTaskTypeOptions}
                                    onUpdateValue={(v: string[]) => {
                                      if (v.length)
                                        form.conditionConfig.taskTypes = v
                                      else delete form.conditionConfig.taskTypes
                                    }}
                                  />
                                </NFormItem>
                                <NFormItem label={t('alerts.workflow_states')}>
                                  <NSelect
                                    multiple
                                    clearable
                                    value={
                                      form.conditionConfig.workflowStates ?? []
                                    }
                                    options={alertWorkflowStateOptions}
                                    onUpdateValue={(v: string[]) => {
                                      if (v.length)
                                        form.conditionConfig.workflowStates = v
                                      else
                                        delete form.conditionConfig
                                          .workflowStates
                                    }}
                                  />
                                </NFormItem>
                                <NFormItem
                                  class={styles.fullWidth}
                                  label={t('alerts.task_codes')}
                                >
                                  <NInput
                                    value={taskCodes.value}
                                    placeholder={t('alerts.comma_codes')}
                                    onUpdateValue={(v) => (taskCodes.value = v)}
                                  />
                                </NFormItem>
                              </div>
                            )
                          }}
                        </NCollapseItem>
                      </NCollapse>
                    </div>
                  </section>
                  <section class={styles.card}>
                    <div class={styles.cardHeader}>
                      {t('alerts.notification_routing')}
                    </div>
                    <div class={styles.cardBody}>
                      <div class={styles.fieldGrid}>
                        <NFormItem label={t('alerts.group')} required>
                          <NSelect
                            loading={scopeLoading.value}
                            value={form.alertGroupId}
                            options={groups.value.map((item) => ({
                              label: item.groupName,
                              value: item.id
                            }))}
                            filterable
                            onUpdateValue={changeGroup}
                          />
                        </NFormItem>
                        <NFormItem label={t('alerts.template')}>
                          <NSelect
                            clearable
                            filterable
                            value={form.templateId}
                            options={templateOptions.value}
                            onUpdateValue={(v) => (form.templateId = v)}
                          />
                        </NFormItem>
                      </div>
                      {form.scopeType !== 'GLOBAL' &&
                        !!form.projectCode &&
                        !groups.value.length &&
                        !scopeLoading.value &&
                        !error.value &&
                        !props.readOnly && (
                          <NAlert class={styles.fullWidth} type='info'>
                            {t('alerts.no_granted_groups')}
                          </NAlert>
                        )}

                      <NCollapse
                        class={styles.subsection}
                        expandedNames={overridesExpanded.value}
                        onUpdateExpandedNames={(names: (string | number)[]) =>
                          (overridesExpanded.value = names)
                        }
                      >
                        <NCollapseItem name='overrides'>
                          {{
                            header: () => (
                              <span class={styles.collapseTitle}>
                                {t('alerts.channel_overrides')}
                                {overrideCount.value > 0 && (
                                  <NTag size='small' round bordered={false}>
                                    {overrideCount.value}
                                  </NTag>
                                )}
                              </span>
                            ),
                            default: () => (
                              <div class={styles.overrideBody}>
                                <p class={styles.sectionHint}>
                                  {t('alerts.channel_overrides_hint')}
                                </p>
                                {!admin.value &&
                                  channelKeys.value.length > 0 && (
                                    <p class={styles.sectionHint}>
                                      {t('alerts.instance_ids_hint')}
                                    </p>
                                  )}
                                <div class={styles.channelRows}>
                                  {channelKeys.value.map((key) => (
                                    <div key={key} class={styles.channelRow}>
                                      <NTag
                                        class={styles.channelLabel}
                                        bordered={false}
                                        size='small'
                                      >
                                        {channelLabel(key)}
                                      </NTag>
                                      <NSelect
                                        class={styles.channelSelect}
                                        aria-label={channelLabel(key)}
                                        clearable
                                        filterable
                                        value={
                                          form.channelTemplateOverrides?.[
                                            key
                                          ] ?? null
                                        }
                                        options={templateOptions.value}
                                        placeholder={t(
                                          'alerts.inherit_template'
                                        )}
                                        onUpdateValue={(v) => override(key, v)}
                                      />
                                      <NButton
                                        quaternary
                                        size='small'
                                        disabled={
                                          props.readOnly ||
                                          (!extraChannels.value.includes(key) &&
                                            form.channelTemplateOverrides?.[
                                              key
                                            ] == null)
                                        }
                                        onClick={() => {
                                          override(key, null)
                                          extraChannels.value =
                                            extraChannels.value.filter(
                                              (item) => item !== key
                                            )
                                        }}
                                      >
                                        {t('alerts.delete')}
                                      </NButton>
                                    </div>
                                  ))}
                                </div>
                                <div class={styles.addChannelRow}>
                                  <NSelect
                                    class={styles.channelName}
                                    filterable
                                    clearable
                                    options={pluginOptions.value}
                                    value={channelName.value}
                                    placeholder={t('alerts.channel_name')}
                                    onUpdateValue={(v) =>
                                      (channelName.value = v)
                                    }
                                  />
                                  <NButton
                                    disabled={
                                      props.readOnly ||
                                      !selectedPlugin.value ||
                                      selectedPlugin.value.disabled
                                    }
                                    onClick={() => {
                                      const option = selectedPlugin.value
                                      if (
                                        props.readOnly ||
                                        !option ||
                                        option.disabled
                                      )
                                        return
                                      extraChannels.value.push(option.value)
                                      channelName.value = null
                                    }}
                                  >
                                    {t('alerts.add_override')}
                                  </NButton>
                                </div>
                              </div>
                            )
                          }}
                        </NCollapseItem>
                      </NCollapse>
                    </div>
                  </section>
                </NForm>
              </>
            ),
            footer: () => (
              <NSpace justify='end'>
                <NButton onClick={() => emit('close')}>
                  {t('alerts.close')}
                </NButton>
                {!props.readOnly && (
                  <NButton type='primary' loading={busy.value} onClick={save}>
                    {t('alerts.save')}
                  </NButton>
                )}
              </NSpace>
            )
          }}
        </NDrawerContent>
      </NDrawer>
    )
  }
})
