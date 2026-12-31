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

import { defineComponent, ref, reactive, onMounted, computed } from 'vue'
import {
  NButton,
  NDataTable,
  NInput,
  NSelect,
  NSpace,
  NTag,
  NPagination,
  NPopconfirm,
  NModal,
  NAlert
} from 'naive-ui'
import { useI18n } from 'vue-i18n'
import Card from '@/components/card'
import Workbench from './workbench'
import {
  queryAlertTemplates,
  cloneAlertTemplate,
  deleteAlertTemplate
} from '@/service/modules/alert-template'
import {
  alertTypes,
  alertFormats
} from '@/service/modules/alert-template/types'
import type {
  AlertTemplate,
  TemplateFilter
} from '@/service/modules/alert-template/types'
import { useUserStore } from '@/store/user/user'
import type { UserInfoRes } from '@/service/modules/users/types'

export default defineComponent({
  setup() {
    const { t } = useI18n()
    const user = useUserStore()
    const rows = ref<AlertTemplate[]>([])
    const total = ref(0)
    const loading = ref(false)
    const error = ref('')
    const filter = reactive<TemplateFilter>({ pageNo: 1, pageSize: 10 })
    const show = ref(false)
    const current = ref<AlertTemplate>()
    const readonly = ref(false)
    const clone = ref<AlertTemplate>()
    const name = ref('')
    const mutable = (row: AlertTemplate) =>
      !row.isBuiltIn &&
      ((user.getUserInfo as UserInfoRes).userType === 'ADMIN_USER' ||
        row.createUserId === (user.getUserInfo as UserInfoRes).id)
    const load = async () => {
      loading.value = true
      try {
        const page = await queryAlertTemplates(filter)
        rows.value = page.totalList
        total.value = page.total
        error.value = ''
      } catch (e) {
        error.value = String(e)
      } finally {
        loading.value = false
      }
    }
    const open = (row?: AlertTemplate) => {
      current.value = row
      readonly.value = !!row && !mutable(row)
      show.value = true
    }
    const remove = async (row: AlertTemplate) => {
      try {
        await deleteAlertTemplate(row.id)
        await load()
      } catch (e) {
        error.value = String(e)
      }
    }
    const doClone = async () => {
      if (!clone.value) return
      try {
        await cloneAlertTemplate(clone.value.id, name.value)
        clone.value = undefined
        await load()
      } catch (e) {
        error.value = String(e)
      }
    }
    const columns = computed(() => [
      { title: t('alerts.name'), key: 'templateName' },
      {
        title: t('alerts.event'),
        key: 'alertType',
        render: (row: AlertTemplate) => t(`alerts.events.${row.alertType}`)
      },
      {
        title: t('alerts.format'),
        key: 'formatType',
        render: (row: AlertTemplate) => <NTag>{row.formatType}</NTag>
      },
      {
        title: t('alerts.source'),
        key: 'isBuiltIn',
        render: (row: AlertTemplate) => (
          <NTag type={row.isBuiltIn ? 'info' : 'default'}>
            {t(row.isBuiltIn ? 'alerts.built_in' : 'alerts.custom')}
          </NTag>
        )
      },
      {
        title: t('alerts.actions'),
        key: 'actions',
        render: (row: AlertTemplate) => (
          <NSpace>
            <NButton size='small' onClick={() => open(row)}>
              {t(mutable(row) ? 'alerts.edit' : 'alerts.view')}
            </NButton>
            <NButton
              size='small'
              onClick={() => {
                clone.value = row
                name.value = `${row.templateName} (${t('alerts.copy')})`
              }}
            >
              {t('alerts.clone')}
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
    onMounted(load)
    return () => (
      <Card title={t('alerts.templates')}>
        <NSpace vertical size='large'>
          {error.value && <NAlert type='error'>{error.value}</NAlert>}
          <NSpace>
            <NButton type='primary' onClick={() => open()}>
              {t('alerts.new_template')}
            </NButton>
            <NInput
              value={filter.searchVal}
              clearable
              placeholder={t('alerts.search')}
              onUpdateValue={(v) => (filter.searchVal = v)}
            />
            <NSelect
              style={{ width: '220px' }}
              clearable
              value={filter.alertType}
              placeholder={t('alerts.event')}
              options={alertTypes.map((value) => ({
                label: t(`alerts.events.${value}`),
                value
              }))}
              onUpdateValue={(v) => (filter.alertType = v ?? undefined)}
            />
            <NSelect
              style={{ width: '140px' }}
              clearable
              value={filter.formatType}
              options={alertFormats.map((value) => ({ label: value, value }))}
              placeholder={t('alerts.format')}
              onUpdateValue={(v) => (filter.formatType = v ?? undefined)}
            />
            <NSelect
              style={{ width: '160px' }}
              clearable
              value={
                filter.isBuiltIn === undefined ? null : filter.isBuiltIn ? 1 : 0
              }
              options={[
                { label: t('alerts.built_in'), value: 1 },
                { label: t('alerts.custom'), value: 0 }
              ]}
              placeholder={t('alerts.source')}
              onUpdateValue={(v) =>
                (filter.isBuiltIn = v === null ? undefined : v === 1)
              }
            />
            <NButton
              onClick={() => {
                filter.pageNo = 1
                load()
              }}
            >
              {t('alerts.search')}
            </NButton>
          </NSpace>
          <NDataTable
            columns={columns.value}
            data={rows.value}
            loading={loading.value}
            scrollX={1100}
          />
          <NPagination
            page={filter.pageNo}
            pageSize={filter.pageSize}
            itemCount={total.value}
            onUpdatePage={(v) => {
              filter.pageNo = v
              load()
            }}
          />
        </NSpace>
        <Workbench
          show={show.value}
          template={current.value}
          readOnly={readonly.value}
          onClose={() => (show.value = false)}
          onSaved={load}
        />
        <NModal
          closeOnEsc={true}
          show={!!clone.value}
          preset='card'
          title={t('alerts.clone')}
          style={{ width: '480px' }}
          onUpdateShow={(v) => !v && (clone.value = undefined)}
        >
          <NInput
            value={name.value}
            maxlength={255}
            onUpdateValue={(v) => (name.value = v)}
          />
          <NButton
            style={{ marginTop: '16px' }}
            type='primary'
            disabled={!name.value.trim()}
            onClick={doClone}
          >
            {t('alerts.clone')}
          </NButton>
        </NModal>
      </Card>
    )
  }
})
