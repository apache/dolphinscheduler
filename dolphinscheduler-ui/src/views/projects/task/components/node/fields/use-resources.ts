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

import { computed, ref, onMounted, Ref, unref, h } from 'vue'
import { useI18n } from 'vue-i18n'
import { queryResourceList } from '@/service/modules/resources'
import { useResourceProject } from './use-resource-project'
import utils from '@/utils'
import type { IJsonItem } from '../types'
import { NButton, NIcon, NTag } from 'naive-ui'
import { CopyOutlined } from '@vicons/antd'
import { useClipboard } from '@vueuse/core'

interface ResourceOption {
  name: string
  fullName: string
  dirctory: boolean
  disabled?: boolean
  tenantCode?: string
  children?: ResourceOption[]
}

export function useResourceTree() {
  const projectCode = useResourceProject()
  const options = ref<ResourceOption[]>([])
  const loading = ref(false)
  let request: Promise<Set<string> | undefined> | undefined

  const load = async () => {
    loading.value = true
    try {
      const roots = await queryResourceList({
        projectCode,
        type: 'FILE',
        fullName: ''
      })
      utils.removeUselessChildren(roots)
      const files = new Set<string>()
      const visit = (option: ResourceOption, tenantCode: string) => {
        option.tenantCode = tenantCode
        if (!option.dirctory && !option.disabled) files.add(option.fullName)
        option.children?.forEach((child) => visit(child, tenantCode))
      }
      roots.forEach((root: ResourceOption) => visit(root, root.name))
      options.value = roots
      return files
    } catch {
      request = undefined
    } finally {
      loading.value = false
    }
  }

  const getFiles = () => (request ??= load())
  onMounted(getFiles)

  return {
    options,
    getFiles,
    props: {
      loading,
      onUpdateShow: (show: boolean) => {
        if (show) getFiles()
      }
    }
  }
}

export function useResources(
  span: number | Ref<number> = 24,
  required: boolean | Ref<boolean> = false,
  limit: number | Ref<number> = -1,
  tree = useResourceTree()
): IJsonItem {
  const { t } = useI18n()
  const unavailable = ref<ResourceOption[]>([])
  const resourcesOptions = computed(() =>
    unavailable.value.length
      ? tree.options.value.concat(unavailable.value)
      : tree.options.value
  )
  const { copy, isSupported } = useClipboard()

  const copyResourceName = async (event: MouseEvent, name: string) => {
    event.stopPropagation()
    if (isSupported.value) {
      await copy(name)
      window.$message.success(t('project.node.copy_success'))
    } else {
      window.$message.error(t('project.node.copy_failed'))
    }
  }

  return {
    type: 'tree-select',
    field: 'resourceList',
    class: 'resource-select',
    name: t('project.node.resources'),
    span: span,
    options: resourcesOptions,
    props: {
      multiple: true,
      checkable: true,
      cascade: true,
      showPath: true,
      filterable: true,
      clearFilterAfterSelect: false,
      checkStrategy: 'child',
      placeholder: t('project.node.resources_tips'),
      keyField: 'fullName',
      labelField: 'name',
      ...tree.props,
      'render-tag': ({
        option,
        handleClose
      }: {
        option: any
        handleClose: any
      }) => {
        if (option.disabled) {
          return h(
            NTag,
            { type: 'error', closable: true, onClose: handleClose },
            () => option.name
          )
        }
        return h(
          NTag,
          {
            type: 'success',
            closable: true,
            onClose: () => {
              handleClose()
            }
          },
          {
            default: () => `[${option.tenantCode}] ${option.currentDir}`,
            avatar: () =>
              h(
                NButton,
                {
                  tag: 'div',
                  type: 'info',
                  size: 'tiny',
                  onClick: (event: MouseEvent) =>
                    copyResourceName(event, option.currentDir)
                },
                {
                  icon: () =>
                    h(NIcon, null, {
                      default: () => h(CopyOutlined)
                    })
                }
              )
          }
        )
      }
    },
    validate: {
      trigger: ['blur'],
      required: required,
      async validator(_: any, value: string[]) {
        if (!unref(span)) return
        if (unref(required)) {
          if (!value?.length) throw new Error(t('project.node.resources_tips'))
          const max = unref(limit)
          if (max > 0 && value.length > max) {
            throw new Error(t('project.node.resources_limit_tips') + max)
          }
        }
        if (!value?.length) {
          unavailable.value = []
          return
        }

        const files = await tree.getFiles()
        if (!files) throw new Error(t('project.workflow.request_failed'))
        const missing = value.filter((name) => !files.has(name))
        unavailable.value = missing.map((fullName) => ({
          fullName,
          name: fullName,
          dirctory: false,
          disabled: true
        }))
        if (missing.length) {
          throw new Error(
            t('project.node.useless_resources_tips') + ': ' + missing.join('; ')
          )
        }
      }
    }
  }
}
