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

import { computed, ref, shallowRef, onMounted, Ref, unref, h } from 'vue'
import { useI18n } from 'vue-i18n'
import { queryResourceList } from '@/service/modules/resources'
import { useResourceProject } from './use-resource-project'
import utils from '@/utils'
import type { IJsonItem } from '../types'
import { NButton, NEmpty, NIcon, NTag } from 'naive-ui'
import { CopyOutlined } from '@vicons/antd'
import { useClipboard } from '@vueuse/core'

interface ResourceOption {
  name: string
  fullName: string
  dirctory: boolean
  disabled?: boolean
  tenantCode?: string
  currentDir?: string
  children?: ResourceOption[]
}

export function useResourceTree() {
  const { t } = useI18n()
  const projectCode = useResourceProject()
  const options = ref<ResourceOption[]>([])
  const files = shallowRef<Set<string>>()
  const loading = ref(false)
  const failed = ref(false)
  let request: Promise<void> | undefined

  const load = async () => {
    loading.value = true
    try {
      const roots = await queryResourceList({
        projectCode,
        type: 'FILE',
        fullName: ''
      })
      utils.removeUselessChildren(roots)
      const paths = new Set<string>()
      const visit = (option: ResourceOption, tenantCode: string) => {
        option.tenantCode = tenantCode
        if (!option.dirctory && !option.disabled) paths.add(option.fullName)
        option.children?.forEach((child) => visit(child, tenantCode))
      }
      roots.forEach((root: ResourceOption) => {
        // S3 can list nested files directly under the tenant without directory entries.
        root.children?.forEach((child) => {
          if (!child.dirctory && child.currentDir?.includes('/')) {
            child.name = child.currentDir
          }
        })
        visit(root, root.name)
      })
      options.value = roots
      files.value = paths
      failed.value = false
    } catch {
      failed.value = true
      request = undefined
    } finally {
      loading.value = false
    }
  }

  const ensureLoaded = () => (request ??= load())
  onMounted(ensureLoaded)

  const missing = (paths: string[]) => {
    const available = files.value
    return available ? paths.filter((path) => !available.has(path)) : []
  }

  const validate = async (paths: string[]) => {
    await ensureLoaded()
    if (!files.value) throw new Error(t('project.workflow.request_failed'))
    const unavailable = missing(paths)
    if (unavailable.length) {
      throw new Error(
        t('project.node.useless_resources_tips') + ': ' + unavailable.join('; ')
      )
    }
  }

  const picker = (selected: () => string[], placeholder: string) => ({
    options: computed(() => {
      const unavailable = missing(selected())
      if (!unavailable.length) return options.value
      return options.value.concat(
        unavailable.map((fullName) => ({
          fullName,
          name: t('project.node.useless_resources_tips') + ': ' + fullName,
          dirctory: false,
          disabled: true
        }))
      )
    }),
    props: {
      keyField: 'fullName',
      labelField: 'name',
      checkStrategy: 'child',
      showPath: true,
      placeholder: computed(() =>
        failed.value ? t('project.workflow.request_failed') : placeholder
      ),
      loading,
      onUpdateShow: (show: boolean) => {
        if (show) ensureLoaded()
      }
    },
    slots: {
      empty: () => {
        if (loading.value) return t('project.node.loading')
        if (failed.value) return t('project.workflow.request_failed')
        return h(NEmpty)
      }
    }
  })

  return { picker, validate }
}

export function useResourceFile(
  model: { [field: string]: any },
  field: 'mainJar' | 'sqlResource',
  active: Ref<boolean>,
  tree = useResourceTree()
): IJsonItem {
  const { t } = useI18n()
  const isJar = field === 'mainJar'
  const placeholder = t(
    isJar ? 'project.node.main_package_tips' : 'project.node.resources_tips'
  )
  const picker = tree.picker(
    () => (model[field] ? [model[field]] : []),
    placeholder
  )
  return {
    type: 'tree-select',
    field,
    name: t(
      isJar ? 'project.node.main_package' : 'project.node.sql_resource_file'
    ),
    span: computed(() => (active.value ? 24 : 0)),
    ...picker,
    props: {
      ...picker.props,
      checkable: isJar,
      cascade: isJar,
      filterable: !isJar
    },
    validate: {
      trigger: ['input', 'blur'],
      required: active,
      async validator(_: any, value: string) {
        if (!active.value) return
        if (!value) throw new Error(placeholder)
        await tree.validate([value])
      }
    }
  }
}

export function useResources(
  model: { [field: string]: any },
  {
    span = 24,
    required = false,
    limit = -1,
    tree = useResourceTree()
  }: {
    span?: number | Ref<number>
    required?: boolean | Ref<boolean>
    limit?: number | Ref<number>
    tree?: ReturnType<typeof useResourceTree>
  } = {}
): IJsonItem {
  const { t } = useI18n()
  const picker = tree.picker(
    () => model.resourceList || [],
    t('project.node.resources_tips')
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
    span,
    ...picker,
    props: {
      ...picker.props,
      multiple: true,
      checkable: true,
      cascade: true,
      filterable: true,
      clearFilterAfterSelect: false,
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
      required,
      async validator(_: any, value: string[]) {
        if (!unref(span)) return
        if (!value?.length) {
          if (unref(required)) throw new Error(t('project.node.resources_tips'))
          return
        }
        await tree.validate(value)
        const max = unref(limit)
        if (max > 0 && value.length > max) {
          throw new Error(t('project.node.resources_limit_tips') + max)
        }
      }
    }
  }
}
