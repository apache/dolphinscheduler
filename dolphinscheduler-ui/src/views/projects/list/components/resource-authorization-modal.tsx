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

import { computed, defineComponent, ref, watch, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  NAlert,
  NButton,
  NDataTable,
  NPopconfirm,
  NSelect,
  NSpace
} from 'naive-ui'
import Modal from '@/components/modal'
import {
  projectResourceTypes,
  queryResourceAuthorizations,
  grantProjectResource,
  revokeProjectResource
} from '@/service/modules/projects/authorization'
import type {
  ProjectResourceType,
  ResourceAuthorization
} from '@/service/modules/projects/authorization'
import { queryDataSourceListPaging } from '@/service/modules/data-source'
import { queryAllWorkerGroups } from '@/service/modules/worker-groups'
import { queryTenantList } from '@/service/modules/tenants'
import { queryAllEnvironmentList } from '@/service/modules/environment'
import { listAlertGroupById } from '@/service/modules/alert-group'
import { queryNamespaceListPaging } from '@/service/modules/k8s-namespace'
import { queryTaskGroupListPaging } from '@/service/modules/task-group'

export default defineComponent({
  name: 'ResourceAuthorizationModal',
  props: {
    showModalRef: Boolean,
    projectCode: { type: Number, required: true }
  },
  emits: ['cancelModal'],
  setup(props, { emit }) {
    const { t } = useI18n()
    const resourceType = ref<ProjectResourceType>('DATASOURCE')
    const resourceKey = ref<string | null>(null)
    const options = ref<{ label: string; value: string }[]>([])
    const grants = ref<ResourceAuthorization[]>([])
    const loading = ref(false)
    const saving = ref(false)
    const error = ref('')
    let sessionId = 0
    const active = (
      session: number,
      projectCode: number,
      type: ProjectResourceType
    ) =>
      session === sessionId &&
      props.showModalRef &&
      projectCode === props.projectCode &&
      type === resourceType.value
    onBeforeUnmount(() => {
      sessionId++
    })
    const typeOptions = computed(() =>
      projectResourceTypes.map((value) => ({
        value,
        label: t(`project.authorization.types.${value}`)
      }))
    )
    const availableOptions = computed(() =>
      options.value.filter(
        (option) =>
          !grants.value.some((grant) => grant.resourceKey === option.value)
      )
    )
    const queryOptions = async (type: ProjectResourceType) => {
      const page = { pageNo: 1, pageSize: 2147483647 }
      switch (type) {
        case 'DATASOURCE':
          return (await queryDataSourceListPaging(page)).totalList.map(
            (item: { id: number; name: string }) => ({
              label: item.name,
              value: String(item.id)
            })
          )
        case 'WORKER_GROUP':
          return [
            ...new Set<string>(['default', ...(await queryAllWorkerGroups())])
          ].map((value) => ({ label: value, value }))
        case 'TENANT':
          return (await queryTenantList()).map(
            (item: { id: number; tenantCode: string }) => ({
              label: item.tenantCode,
              value: String(item.id)
            })
          )
        case 'ENVIRONMENT':
          return (await queryAllEnvironmentList()).map(
            (item: { id: number; name: string }) => ({
              label: item.name,
              value: String(item.id)
            })
          )
        case 'ALERT_GROUP':
          return (await listAlertGroupById()).map(
            (item: { id: number; groupName: string }) => ({
              label: item.groupName,
              value: String(item.id)
            })
          )
        case 'K8S_NAMESPACE':
          return (await queryNamespaceListPaging(page)).totalList.map(
            (item: { id: number; namespace: string; clusterName: string }) => ({
              label: `${item.clusterName} / ${item.namespace}`,
              value: String(item.id)
            })
          )
        case 'TASK_GROUP':
          return (await queryTaskGroupListPaging(page)).totalList.map(
            (item: { id: number; name: string }) => ({
              label: item.name,
              value: String(item.id)
            })
          )
      }
    }
    const load = async () => {
      const session = ++sessionId
      const projectCode = props.projectCode
      const type = resourceType.value
      saving.value = false
      loading.value = false
      error.value = ''
      resourceKey.value = null
      grants.value = []
      options.value = []
      if (!props.showModalRef) return
      loading.value = true
      try {
        const [resources, assigned] = await Promise.all([
          queryOptions(type),
          queryResourceAuthorizations(projectCode, type)
        ])
        if (!active(session, projectCode, type)) return
        options.value = resources
        grants.value = assigned
      } catch (e) {
        if (active(session, projectCode, type)) error.value = String(e)
      } finally {
        if (active(session, projectCode, type)) loading.value = false
      }
    }
    const mutate = async (
      key: string,
      operation: typeof grantProjectResource
    ) => {
      if (!props.showModalRef || loading.value || saving.value) return
      const session = sessionId
      const projectCode = props.projectCode
      const type = resourceType.value
      saving.value = true
      error.value = ''
      try {
        await operation(projectCode, type, key)
        if (!active(session, projectCode, type)) return
        const assigned = await queryResourceAuthorizations(projectCode, type)
        if (!active(session, projectCode, type)) return
        grants.value = assigned
        resourceKey.value = null
      } catch (e) {
        if (active(session, projectCode, type)) error.value = String(e)
      } finally {
        if (active(session, projectCode, type)) saving.value = false
      }
    }
    const grant = () => {
      if (resourceKey.value !== null)
        return mutate(resourceKey.value, grantProjectResource)
    }
    const revoke = (key: string) => mutate(key, revokeProjectResource)
    watch(
      () => [props.showModalRef, props.projectCode, resourceType.value],
      load,
      { flush: 'sync' }
    )
    const columns = computed(() => [
      {
        title: t('project.authorization.resource'),
        key: 'resourceKey',
        render: (row: ResourceAuthorization) =>
          options.value.find((option) => option.value === row.resourceKey)
            ?.label || row.resourceKey
      },
      {
        title: t('project.list.operation'),
        key: 'operation',
        render: (row: ResourceAuthorization) => (
          <NPopconfirm
            onPositiveClick={() => revoke(row.resourceKey)}
            disabled={saving.value}
          >
            {{
              trigger: () => (
                <NButton
                  class='revoke-project-resource'
                  size='small'
                  disabled={saving.value}
                >
                  {t('project.authorization.revoke')}
                </NButton>
              ),
              default: () => t('project.authorization.revoke_confirm')
            }}
          </NPopconfirm>
        )
      }
    ])
    return () => (
      <Modal
        class='project-resource-authorization-modal'
        show={props.showModalRef}
        title={t('project.authorization.resources')}
        confirmShow={false}
        onCancel={() => {
          sessionId++
          emit('cancelModal')
        }}
      >
        <NSpace vertical>
          {error.value && <NAlert type='error'>{error.value}</NAlert>}
          {resourceType.value === 'ALERT_GROUP' && (
            <NAlert type='info'>{t('alerts.group_grant_hint')}</NAlert>
          )}
          <NSelect
            class='select-resource-type'
            value={resourceType.value}
            onUpdateValue={(value) => {
              resourceType.value = value
            }}
            options={typeOptions.value}
            disabled={loading.value || saving.value}
          />
          <NSelect
            class='select-project-resource'
            v-model:value={resourceKey.value}
            options={availableOptions.value}
            filterable
            clearable
            loading={loading.value}
            disabled={loading.value || saving.value}
            placeholder={t('project.authorization.select_resource')}
          />
          <NButton
            class='grant-project-resource'
            type='primary'
            onClick={grant}
            loading={saving.value}
            disabled={
              loading.value || saving.value || resourceKey.value === null
            }
          >
            {t('project.authorization.grant')}
          </NButton>
          <NDataTable
            class='project-resource-grants'
            loading={loading.value}
            columns={columns.value}
            data={grants.value}
            maxHeight={360}
            rowKey={(row) => row.resourceKey}
          />
        </NSpace>
      </Modal>
    )
  }
})
