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

import { ref, onMounted, Ref, isRef, h } from 'vue'
import { useI18n } from 'vue-i18n'
import { queryResourceList } from '@/service/modules/resources'
import { useResourceProject } from './use-resource-project'
import utils from '@/utils'
import type { IJsonItem, IResource } from '../types'
import { NButton, NIcon, NTag } from 'naive-ui'
import { CopyOutlined } from '@vicons/antd'
import { useClipboard } from '@vueuse/core'

export function useResources(
  span: number | Ref<number> = 24,
  required: boolean | Ref<boolean> = false,
  limit: number | Ref<number> = -1
): IJsonItem {
  const { t } = useI18n()

  interface ResourceOption {
    name: string
    fullName: string
    dirctory: boolean
    disable: boolean
    tenantCode?: string
    children?: ResourceOption[]
  }

  const resourcesOptions = ref<ResourceOption[] | IResource[]>([])
  const resourcesLoading = ref(false)

  const projectCode = useResourceProject()

  const source = ref('Hello')
  const { copy, isSupported } = useClipboard({ source })

  const setTenantCode = (option: ResourceOption, tenantCode: string) => {
    option.tenantCode = tenantCode
    option.children?.forEach((child) => setTenantCode(child, tenantCode))
  }

  const getResources = async () => {
    if (resourcesLoading.value) return
    resourcesLoading.value = true
    const res = await queryResourceList({
      projectCode,
      type: 'FILE',
      fullName: ''
    })
    utils.removeUselessChildren(res)
    res.forEach((root: ResourceOption) => setTenantCode(root, root.name))
    resourcesOptions.value = res || []
    resourcesLoading.value = false
  }

  const validateResourceExist = (
    fullName: string,
    parentDir: string[],
    resources: ResourceOption[]
  ): boolean => {
    const isDirectory = (res: ResourceOption): boolean => {
      return (
        res.dirctory &&
        (fullName === res.fullName || fullName.startsWith(`${res.fullName}/`))
      )
    }

    const processDirectory = (res: ResourceOption): boolean => {
      if (!res.children) {
        res.children = []
      }
      parentDir.push(res.name)
      return validateResourceExist(
        fullName,
        parentDir,
        res.children as ResourceOption[]
      )
    }

    if (resources.length > 0) {
      for (const res of resources) {
        if (isDirectory(res)) {
          return processDirectory(res)
        }

        if (res.fullName === fullName) {
          return true
        }
      }
    }
    addResourceNode(fullName, parentDir, resources)
    return false
  }

  const addResourceNode = (
    fullName: string,
    parentDir: string[],
    resources: ResourceOption[]
  ) => {
    const resourceNode = {
      fullName: fullName,
      name: getResourceDirAfter(fullName, parentDir),
      dirctory: false,
      disable: true
    }
    resources.push(resourceNode)
  }

  const getResourceDirAfter = (fullName: string, parentDir: string[]) => {
    const dirctory = '/resources/' + parentDir.join('')
    const delimiterIndex = fullName.indexOf(dirctory)
    if (delimiterIndex !== -1) {
      return fullName.substring(delimiterIndex + dirctory.length)
    } else {
      return fullName
    }
  }

  const copyResourceName = async (name: string) => {
    if (isSupported.value) {
      event?.stopPropagation()
      await copy(name)
      window.$message.success(t('project.node.copy_success'))
    } else {
      window.$message.error(t('project.node.copy_failed'))
    }
  }

  onMounted(() => {
    getResources()
  })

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
      disabledField: 'disable',
      loading: resourcesLoading,
      'render-tag': ({
        option,
        handleClose
      }: {
        option: any
        handleClose: any
      }) => {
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
                  onClick: () => copyResourceName(option.currentDir)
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
      validator(validate: any, value: string[]) {
        if (value) {
          const errorNames: string[] = []
          value.forEach((item) => {
            if (
              !validateResourceExist(
                item,
                [],
                resourcesOptions.value as ResourceOption[]
              )
            ) {
              errorNames.push(item)
            }
          })
          if (errorNames.length > 0) {
            let errorName = ': '
            errorNames.forEach((name) => {
              value.splice(value.indexOf(name), 1)
              errorName += getResourceDirAfter(name, []) + ';'
            })
            return new Error(
              t('project.node.useless_resources_tips') + errorName
            )
          }
        }

        if (isRef(required) ? required.value : required) {
          if (!value || value.length == 0) {
            return new Error(t('project.node.resources_tips'))
          }
          const limit_ = isRef(limit) ? limit.value : limit
          if (limit_ > 0 && value.length > limit_) {
            return new Error(t('project.node.resources_limit_tips') + limit)
          }
        }
      }
    }
  }
}
