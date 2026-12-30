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
  NCheckbox,
  NCheckboxGroup,
  NSelect,
  NSpace,
  NText
} from 'naive-ui'
import Modal from '@/components/modal'
import {
  projectPermissions,
  queryMemberCandidates,
  queryMemberPermissions,
  replaceMemberPermissions
} from '@/service/modules/projects/authorization'
import type { ProjectPermission } from '@/service/modules/projects/authorization'

export default defineComponent({
  name: 'MemberAuthorizationModal',
  props: {
    showModalRef: Boolean,
    projectCode: { type: Number, required: true }
  },
  emits: ['cancelModal', 'updated'],
  setup(props, { emit }) {
    const { t } = useI18n()
    const users = ref<{ label: string; value: number }[]>([])
    const userId = ref<number | null>(null)
    const permissions = ref<ProjectPermission[]>([])
    const isProjectAdmin = computed(() => permissions.value.includes('ADMIN'))
    const loading = ref(false)
    const saving = ref(false)
    const error = ref('')
    let sessionId = 0
    const active = (session: number, projectCode: number) =>
      session === sessionId &&
      props.showModalRef &&
      projectCode === props.projectCode
    const close = () => {
      sessionId++
      candidatesRequestId++
      permissionsRequestId++
      emit('cancelModal')
    }
    onBeforeUnmount(() => {
      sessionId++
      candidatesRequestId++
      permissionsRequestId++
    })
    let candidatesRequestId = 0
    let permissionsRequestId = 0
    const permissionOptions = computed(() =>
      projectPermissions.map((value) => ({
        value,
        label: t(`project.authorization.permissions.${value}`)
      }))
    )
    watch(
      () => [props.showModalRef, props.projectCode],
      async () => {
        const session = ++sessionId
        const projectCode = props.projectCode
        const currentRequest = ++candidatesRequestId
        permissionsRequestId++
        saving.value = false
        loading.value = false
        error.value = ''
        userId.value = null
        permissions.value = []
        users.value = []
        if (!props.showModalRef) return
        loading.value = true
        try {
          const candidates = await queryMemberCandidates(projectCode)
          if (
            !active(session, projectCode) ||
            currentRequest !== candidatesRequestId
          )
            return
          users.value = candidates.map((user) => ({
            label: user.userName,
            value: user.id
          }))
        } catch (e) {
          if (
            active(session, projectCode) &&
            currentRequest === candidatesRequestId
          )
            error.value = String(e)
        } finally {
          if (
            active(session, projectCode) &&
            currentRequest === candidatesRequestId
          )
            loading.value = false
        }
      },
      { flush: 'sync' }
    )
    watch(userId, async (value) => {
      const session = sessionId
      const projectCode = props.projectCode
      const currentRequest = ++permissionsRequestId
      permissions.value = []
      if (value === null || !props.showModalRef) return
      loading.value = true
      try {
        const assigned = await queryMemberPermissions(projectCode, value)
        if (
          active(session, projectCode) &&
          currentRequest === permissionsRequestId
        )
          permissions.value = assigned
      } catch (e) {
        if (
          active(session, projectCode) &&
          currentRequest === permissionsRequestId
        )
          error.value = String(e)
      } finally {
        if (
          active(session, projectCode) &&
          currentRequest === permissionsRequestId
        )
          loading.value = false
      }
    })
    const save = async (assigned: ProjectPermission[]) => {
      if (
        !props.showModalRef ||
        userId.value === null ||
        loading.value ||
        saving.value
      )
        return
      const session = sessionId
      const projectCode = props.projectCode
      const targetUserId = userId.value
      const selected = [...assigned]
      saving.value = true
      error.value = ''
      try {
        await replaceMemberPermissions(projectCode, targetUserId, selected)
        if (!active(session, projectCode)) return
        permissions.value = selected
        emit('updated')
        if (active(session, projectCode)) close()
      } catch (e) {
        if (active(session, projectCode)) error.value = String(e)
      } finally {
        if (active(session, projectCode)) saving.value = false
      }
    }
    return () => (
      <Modal
        show={props.showModalRef}
        title={t('project.authorization.members')}
        confirmShow={false}
        onCancel={close}
      >
        <NSpace vertical>
          {error.value && <NAlert type='error'>{error.value}</NAlert>}
          <NSelect
            v-model:value={userId.value}
            options={users.value}
            filterable
            placeholder={t('project.authorization.select_member')}
            loading={loading.value}
            disabled={saving.value || loading.value}
          />
          <NCheckboxGroup
            value={
              isProjectAdmin.value ? [...projectPermissions] : permissions.value
            }
            onUpdateValue={(values) => {
              permissions.value = isProjectAdmin.value
                ? permissions.value.filter((value) => value !== 'ADMIN')
                : (values as ProjectPermission[])
            }}
            disabled={userId.value === null || saving.value || loading.value}
          >
            <NSpace vertical>
              {permissionOptions.value.map((option) => (
                <NCheckbox
                  key={option.value}
                  value={option.value}
                  label={option.label}
                  disabled={isProjectAdmin.value && option.value !== 'ADMIN'}
                />
              ))}
            </NSpace>
          </NCheckboxGroup>
          <NText depth={3}>
            {t('project.authorization.explicit_permissions')}
          </NText>
          <NSpace>
            <NButton
              type='primary'
              loading={saving.value}
              disabled={userId.value === null || loading.value || saving.value}
              onClick={() => save([...permissions.value])}
            >
              {t('project.authorization.save_permissions')}
            </NButton>
            <NButton
              disabled={userId.value === null || loading.value || saving.value}
              onClick={() => save([])}
            >
              {t('project.authorization.revoke_member')}
            </NButton>
          </NSpace>
        </NSpace>
      </Modal>
    )
  }
})
