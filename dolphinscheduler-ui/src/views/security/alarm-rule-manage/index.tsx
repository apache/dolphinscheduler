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

import {
  defineComponent,
  ref,
  reactive,
  computed,
  onMounted,
  onBeforeUnmount,
  watch
} from 'vue'
import {
  NAlert,
  NButton,
  NDataTable,
  NSpace,
  NSelect,
  NInput,
  NTag,
  NSwitch,
  NPagination,
  NPopconfirm,
  NTooltip,
  NIcon,
  NEllipsis
} from 'naive-ui'
import { useI18n } from 'vue-i18n'
import Card from '@/components/card'
import {
  InfoCircleOutlined,
  PlusOutlined,
  ExperimentOutlined
} from '@vicons/antd'
import styles from './index.module.scss'
import Editor from './editor'
import DryRun from './dry-run'
import {
  queryAlertRules,
  deleteAlertRule,
  toggleAlertRule
} from '@/service/modules/alert-rule'
import {
  parseAlertRule,
  canMutateRule
} from '@/service/modules/alert-rule/helpers'
import type {
  AlertRuleDocument,
  RuleFilter
} from '@/service/modules/alert-rule/types'
import { listAlertTemplates } from '@/service/modules/alert-template'
import type { AlertTemplate } from '@/service/modules/alert-template/types'
import { queryProjectListPaging } from '@/service/modules/projects'
import type { ProjectList } from '@/service/modules/projects/types'
import { listAlertGroupById } from '@/service/modules/alert-group'
import type { AlarmGroupItem } from '@/service/modules/alert-group/types'
import { queryProjectAlertGroups } from '@/service/modules/projects/authorization'
import { useUserStore } from '@/store/user/user'
import type { UserInfoRes } from '@/service/modules/users/types'

export default defineComponent({
  props: { projectCode: { type: Number, default: undefined } },
  setup(props) {
    const { t } = useI18n()
    const user = useUserStore()
    const admin = computed(
      () => (user.getUserInfo as UserInfoRes).userType === 'ADMIN_USER'
    )
    const projects = ref<ProjectList[]>([])
    const groups = ref<AlarmGroupItem[]>([])
    const templates = ref<AlertTemplate[]>([])
    const rows = ref<AlertRuleDocument[]>([])
    const total = ref(0)
    const error = ref('')
    const groupError = ref('')
    const busy = ref(false)
    const filter = reactive<RuleFilter>({
      pageNo: 1,
      pageSize: 10,
      projectCode: props.projectCode
    })
    const show = ref(false)
    const current = ref<AlertRuleDocument>()
    const dry = ref(false)
    const permissions = (code: number | null) =>
      projects.value.find((p) => p.code === code)?.permissions ?? []
    const mutable = (row: AlertRuleDocument) =>
      canMutateRule(admin.value, row.scopeType, permissions(row.projectCode))
    const open = (row?: AlertRuleDocument) => {
      current.value = row
      show.value = true
    }
    let loadSequence = 0
    let groupSequence = 0
    let disposed = false
    const load = async () => {
      if (disposed) return
      const current = ++loadSequence
      const params = { ...filter }
      busy.value = true
      try {
        const data = await queryAlertRules(params)
        if (current !== loadSequence) return
        rows.value = data.totalList.map(parseAlertRule)
        total.value = data.total
        error.value = ''
      } catch (e) {
        if (current === loadSequence) {
          error.value = String(e)
          rows.value = []
          total.value = 0
        }
      } finally {
        if (current === loadSequence) busy.value = false
      }
    }
    const loadGroups = async (projectCode?: number) => {
      if (disposed) return
      const current = ++groupSequence
      groups.value = []
      groupError.value = ''
      try {
        const list = admin.value
          ? await listAlertGroupById()
          : projectCode
          ? await queryProjectAlertGroups(projectCode)
          : []
        if (current === groupSequence) groups.value = list
      } catch (e) {
        if (current === groupSequence) groupError.value = String(e)
      }
    }
    onBeforeUnmount(() => {
      disposed = true
      loadSequence++
      groupSequence++
    })
    const toggle = async (row: AlertRuleDocument, enabled: boolean) => {
      try {
        await toggleAlertRule(row.id!, enabled)
        await load()
      } catch (e) {
        error.value = String(e)
      }
    }
    const remove = async (row: AlertRuleDocument) => {
      try {
        await deleteAlertRule(row.id!)
        await load()
      } catch (e) {
        error.value = String(e)
      }
    }
    watch(
      () => props.projectCode,
      (code) => {
        filter.projectCode = code
        filter.pageNo = 1
        loadGroups(code)
        load()
      }
    )
    onMounted(async () => {
      try {
        const [page, list] = await Promise.all([
          queryProjectListPaging({ pageNo: 1, pageSize: 2147483647 }),
          listAlertTemplates()
        ])
        if (disposed) return
        projects.value = page.totalList
        templates.value = list
        await Promise.all([loadGroups(props.projectCode), load()])
      } catch (e) {
        if (!disposed) error.value = String(e)
      }
    })
    const columns = computed(() => [
      {
        title: t('alerts.name'),
        key: 'ruleName',
        width: 220,
        render: (row: AlertRuleDocument) => (
          <div class={styles.ruleName}>
            <NEllipsis>{row.ruleName}</NEllipsis>
            {row.description && (
              <NEllipsis class={styles.description}>
                {row.description}
              </NEllipsis>
            )}
          </div>
        )
      },
      {
        title: t('alerts.scope'),
        key: 'scopeType',
        width: 170,
        render: (row: AlertRuleDocument) => (
          <div class={styles.chips}>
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
            {!props.projectCode && row.projectCode && (
              <span class={styles.projectName}>
                {projects.value.find(
                  (project) => project.code === row.projectCode
                )?.name ?? `#${row.projectCode}`}
              </span>
            )}
          </div>
        )
      },
      {
        title: t('alerts.events_label'),
        key: 'eventTypes',
        width: 250,
        render: (row: AlertRuleDocument) => (
          <div class={styles.chips}>
            {row.eventTypes.map((type) => (
              <NTag key={type} size='small' bordered={false}>
                {t(`alerts.events.${type}`)}
              </NTag>
            ))}
          </div>
        )
      },
      {
        title: t('alerts.severity'),
        key: 'severity',
        width: 110,
        render: (row: AlertRuleDocument) => (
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
      },
      {
        title: t('alerts.group'),
        key: 'alertGroupId',
        width: 140,
        render: (row: AlertRuleDocument) =>
          groups.value.find((item) => item.id === row.alertGroupId)
            ?.groupName ?? `#${row.alertGroupId}`
      },
      {
        title: t('alerts.template'),
        key: 'templateId',
        width: 200,
        render: (row: AlertRuleDocument) => (
          <div class={styles.chips}>
            <span class={!row.templateId ? styles.inherited : undefined}>
              {templates.value.find((item) => item.id === row.templateId)
                ?.templateName ??
                (row.templateId
                  ? `#${row.templateId}`
                  : t('alerts.inherit_template'))}
            </span>
            {Object.keys(row.channelTemplateOverrides ?? {}).length > 0 && (
              <NTag size='small' bordered={false}>
                +{Object.keys(row.channelTemplateOverrides ?? {}).length}
              </NTag>
            )}
          </div>
        )
      },
      {
        title: t('alerts.enabled'),
        key: 'enabled',
        width: 80,
        render: (row: AlertRuleDocument) => (
          <NSwitch
            size='small'
            value={row.enabled}
            disabled={!mutable(row)}
            onUpdateValue={(v) => toggle(row, v)}
          />
        )
      },
      {
        title: t('alerts.actions'),
        key: 'actions',
        width: 150,
        render: (row: AlertRuleDocument) => (
          <NSpace>
            <NButton size='small' onClick={() => open(row)}>
              {t(mutable(row) ? 'alerts.edit' : 'alerts.view')}
            </NButton>
            {mutable(row) && (
              <NPopconfirm onPositiveClick={() => remove(row)}>
                {{
                  trigger: () => (
                    <NButton size='small' type='error'>
                      {t('alerts.delete')}
                    </NButton>
                  ),
                  default: () => t('alerts.confirm_delete')
                }}
              </NPopconfirm>
            )}
          </NSpace>
        )
      }
    ])
    const search = () => {
      filter.pageNo = 1
      load()
    }
    return () => (
      <Card>
        {{
          header: () => (
            <div class={styles.pageTitle}>
              <span>
                {t(props.projectCode ? 'alerts.project_rules' : 'alerts.rules')}
              </span>
              <NTooltip>
                {{
                  trigger: () => (
                    <button
                      type='button'
                      class={styles.infoButton}
                      aria-label={t('alerts.propagation')}
                    >
                      <NIcon>
                        <InfoCircleOutlined />
                      </NIcon>
                    </button>
                  ),
                  default: () => t('alerts.propagation')
                }}
              </NTooltip>
            </div>
          ),
          default: () => (
            <>
              <NSpace vertical size='large'>
                {error.value && <NAlert type='error'>{error.value}</NAlert>}
                {groupError.value && (
                  <NAlert type='error'>{groupError.value}</NAlert>
                )}
                <div class={styles.toolbar}>
                  <NSpace class={styles.toolbarActions}>
                    <NButton
                      type='primary'
                      disabled={
                        !admin.value &&
                        (props.projectCode
                          ? !permissions(props.projectCode).includes('DEVELOP')
                          : !projects.value.some((p) =>
                              p.permissions?.includes('DEVELOP')
                            ))
                      }
                      onClick={() => open()}
                    >
                      <NIcon class={styles.buttonIcon}>
                        <PlusOutlined />
                      </NIcon>
                      {t('alerts.new_rule')}
                    </NButton>
                    <NButton onClick={() => (dry.value = true)}>
                      <NIcon class={styles.buttonIcon}>
                        <ExperimentOutlined />
                      </NIcon>
                      {t('alerts.dry_run')}
                    </NButton>
                  </NSpace>
                  <div class={styles.filters}>
                    <NInput
                      class={styles.searchInput}
                      onKeyup={(event: KeyboardEvent) =>
                        event.key === 'Enter' && search()
                      }
                      value={filter.searchVal}
                      placeholder={t('alerts.search')}
                      clearable
                      onUpdateValue={(v) => (filter.searchVal = v)}
                    />
                    {!props.projectCode && (
                      <NSelect
                        class={styles.projectFilter}
                        clearable
                        filterable
                        value={filter.projectCode}
                        options={projects.value.map((p) => ({
                          label: p.name,
                          value: p.code
                        }))}
                        placeholder={t('alerts.project')}
                        onUpdateValue={(v) =>
                          (filter.projectCode = v ?? undefined)
                        }
                      />
                    )}
                    <NSelect
                      class={styles.scopeFilter}
                      clearable
                      value={filter.scopeType}
                      options={(props.projectCode
                        ? ['PROJECT', 'WORKFLOW']
                        : ['GLOBAL', 'PROJECT', 'WORKFLOW']
                      ).map((value) => ({
                        label: t(`alerts.scopes.${value}`),
                        value
                      }))}
                      placeholder={t('alerts.scope')}
                      onUpdateValue={(v) => (filter.scopeType = v ?? undefined)}
                    />
                    <NSelect
                      class={styles.statusFilter}
                      clearable
                      value={
                        filter.enabled === undefined
                          ? null
                          : filter.enabled
                          ? 1
                          : 0
                      }
                      options={[
                        { label: t('alerts.enabled'), value: 1 },
                        { label: t('alerts.disabled'), value: 0 }
                      ]}
                      placeholder={t('alerts.status')}
                      onUpdateValue={(v) =>
                        (filter.enabled = v === null ? undefined : v === 1)
                      }
                    />
                    <NButton onClick={search}>{t('alerts.search')}</NButton>
                  </div>
                </div>
                <NDataTable
                  columns={columns.value}
                  data={rows.value}
                  loading={busy.value}
                  scrollX={1320}
                />
                <div class={styles.pagination}>
                  <NPagination
                    showSizePicker
                    pageSizes={[10, 20, 50]}
                    onUpdatePageSize={(size) => {
                      filter.pageSize = size
                      search()
                    }}
                    page={filter.pageNo}
                    pageSize={filter.pageSize}
                    itemCount={total.value}
                    onUpdatePage={(v) => {
                      filter.pageNo = v
                      load()
                    }}
                  />
                </div>
              </NSpace>
              <Editor
                show={show.value}
                rule={current.value}
                projectCode={props.projectCode}
                projects={projects.value}
                readOnly={!!current.value && !mutable(current.value)}
                onClose={() => (show.value = false)}
                onSaved={load}
              />
              <DryRun
                projects={projects.value}
                show={dry.value}
                projectCode={props.projectCode}
                onClose={() => (dry.value = false)}
              />
            </>
          )
        }}
      </Card>
    )
  }
})
