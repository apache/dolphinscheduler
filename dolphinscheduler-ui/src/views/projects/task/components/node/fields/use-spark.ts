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
import { computed, ref, watch, Ref } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  useCustomParams,
  useDeployMode,
  useDriverCores,
  useDriverMemory,
  useExecutorNumber,
  useExecutorMemory,
  useExecutorCores,
  useMainJar,
  useNamespace,
  useResources,
  useYarnQueue
} from '.'
import {
  getResourceDirAfter,
  spliceUselessResources,
  validateResourceExist
} from './use-resources'
import type { ResourceOption } from './use-resources'
import type { IJsonItem, IJsonItemParams } from '../types'

const findDuplicateBasename = (
  value: string[],
  otherList: string[] = []
): string[] | false => {
  const allPaths = [...value, ...otherList.filter(Boolean)]
  const seenBasename = new Map<string, string>()
  for (const path of allPaths) {
    const basename = path.slice(path.lastIndexOf('/') + 1)
    if (basename && seenBasename.has(basename)) {
      return [seenBasename.get(basename) as string, path]
    }
    seenBasename.set(basename, path)
  }
  return false
}

export function useSpark(
  model: { [field: string]: any },
  projectCode: number
): IJsonItem[] {
  const { t } = useI18n()
  const mainClassSpan = computed(() =>
    model.programType === 'PYTHON' || model.programType === 'SQL' ? 0 : 24
  )

  const mainArgsSpan = computed(() => (model.programType === 'SQL' ? 0 : 24))

  const rawScriptSpan = computed(() =>
    model.programType === 'SQL' && model.sqlExecutionType === 'SCRIPT' ? 24 : 0
  )

  const showCluster = computed(() => model.programType !== 'SQL')

  const resourcesRequired = ref(
    model.programType === 'SQL' && model.sqlExecutionType === 'FILE'
  )

  const pyFilesSpan = computed(() => (model.programType === 'PYTHON' ? 24 : 0))

  const resourcesLimit = computed(() =>
    model.programType === 'SQL' && model.sqlExecutionType === 'FILE' ? 1 : -1
  )

  const resourcesField = useResources(
    24,
    resourcesRequired,
    resourcesLimit
  ) as IJsonItemParams

  const resourcesOptions = resourcesField.options as Ref<ResourceOption[]>
  const resourcesLoading = resourcesField.props.loading as Ref<boolean>
  const resourcesLoadError = resourcesField.props.loadError as Ref<boolean>

  const sqlExecutionTypeSpan = computed(() =>
    model.programType === 'SQL' ? 12 : 0
  )

  const SQL_EXECUTION_TYPES = [
    {
      label: t('project.node.sql_execution_type_from_script'),
      value: 'SCRIPT'
    },
    {
      label: t('project.node.sql_execution_type_from_file'),
      value: 'FILE'
    }
  ]

  watch(
    () => [model.sqlExecutionType, model.programType],
    () => {
      resourcesRequired.value =
        model.programType === 'SQL' && model.sqlExecutionType === 'FILE'
    }
  )

  return [
    {
      type: 'select',
      field: 'programType',
      span: 12,
      name: t('project.node.program_type'),
      options: PROGRAM_TYPES,
      props: {
        'on-update:value': () => {
          model.mainJar = null
          model.mainClass = ''
          model.pyFiles = []
        }
      }
    },
    {
      type: 'select',
      field: 'sqlExecutionType',
      span: sqlExecutionTypeSpan,
      name: t('project.node.sql_execution_type'),
      options: SQL_EXECUTION_TYPES,
      validate: {
        trigger: ['input', 'blur'],
        required: true
      }
    },
    {
      type: 'input',
      field: 'mainClass',
      span: mainClassSpan,
      name: t('project.node.main_class'),
      props: {
        placeholder: t('project.node.main_class_tips')
      },
      validate: {
        trigger: ['input', 'blur'],
        required: model.programType !== 'PYTHON' && model.programType !== 'SQL',
        validator(validate: any, value: string) {
          if (
            model.programType !== 'PYTHON' &&
            !value &&
            model.programType !== 'SQL'
          ) {
            return new Error(t('project.node.main_class_tips'))
          }
        }
      }
    },
    useMainJar(model),
    {
      type: 'editor',
      field: 'rawScript',
      span: rawScriptSpan,
      name: t('project.node.script'),
      props: {
        language: 'sql'
      },
      validate: {
        trigger: ['input', 'trigger'],
        required: true,
        message: t('project.node.script_tips')
      }
    },
    {
      type: 'input',
      field: 'master',
      span: 24,
      name: t('project.node.master'),
      props: {
        placeholder: t('project.node.master_tips')
      },
      validate: {
        trigger: ['input', 'blur'],
        required: false
      }
    },
    useDeployMode(24, ref(true), showCluster),
    useNamespace(projectCode),
    {
      type: 'input',
      field: 'appName',
      name: t('project.node.app_name'),
      props: {
        placeholder: t('project.node.app_name_tips')
      }
    },
    useDriverCores(),
    useDriverMemory(),
    useExecutorNumber(),
    useExecutorMemory(),
    useExecutorCores(),
    useYarnQueue(),
    {
      type: 'input',
      field: 'mainArgs',
      span: mainArgsSpan,
      name: t('project.node.main_arguments'),
      props: {
        type: 'textarea',
        placeholder: t('project.node.main_arguments_tips')
      }
    },
    {
      type: 'input',
      field: 'others',
      name: t('project.node.option_parameters'),
      props: {
        type: 'textarea',
        placeholder: t('project.node.option_parameters_tips')
      }
    },
    {
      type: 'tree-select',
      field: 'pyFiles',
      span: pyFilesSpan,
      name: t('project.node.py_files'),
      options: resourcesField.options,
      props: {
        multiple: true,
        checkable: true,
        cascade: true,
        showPath: true,
        filterable: true,
        clearFilterAfterSelect: false,
        checkStrategy: 'child',
        placeholder: t('project.node.py_files_tips'),
        keyField: 'fullName',
        labelField: 'name'
      },
      validate: {
        trigger: ['blur'],
        validator(validate: any, value: string[]) {
          if (value && value.length > 0) {
            const commaNames = value.filter((name) => name.includes(','))
            if (commaNames.length > 0) {
              return new Error(
                t('project.node.comma_in_resource_tips') +
                  ': ' +
                  commaNames
                    .map((name) => getResourceDirAfter(name, []))
                    .join(';') +
                  ';'
              )
            }
            const duplicateBasename = findDuplicateBasename(
              value,
              model.archives
            )
            if (duplicateBasename) {
              return new Error(
                t('project.node.duplicate_resource_basename_tips') +
                  ': ' +
                  duplicateBasename.join(';') +
                  ';'
              )
            }
            if (resourcesLoading.value) {
              return new Error(t('project.node.resources_loading_tips'))
            }
            if (resourcesLoadError.value) {
              return new Error(t('project.node.resources_load_failed_tips'))
            }
            const errorName = spliceUselessResources(
              value,
              resourcesOptions.value
            )
            if (errorName) {
              return new Error(
                t('project.node.useless_resources_tips') + errorName
              )
            }
          }
        }
      }
    },
    {
      type: 'tree-select',
      field: 'archives',
      span: 24,
      name: t('project.node.archives'),
      options: resourcesField.options,
      props: {
        multiple: true,
        checkable: true,
        cascade: true,
        showPath: true,
        filterable: true,
        clearFilterAfterSelect: false,
        checkStrategy: 'child',
        placeholder: t('project.node.archives_tips'),
        keyField: 'fullName',
        labelField: 'name'
      },
      validate: {
        trigger: ['blur'],
        validator(validate: any, value: string[]) {
          if (value && value.length > 0) {
            const commaNames = value.filter((name) => name.includes(','))
            if (commaNames.length > 0) {
              return new Error(
                t('project.node.comma_in_resource_tips') +
                  ': ' +
                  commaNames
                    .map((name) => getResourceDirAfter(name, []))
                    .join(';') +
                  ';'
              )
            }
            const duplicateBasename = findDuplicateBasename(
              value,
              model.pyFiles
            )
            if (duplicateBasename) {
              return new Error(
                t('project.node.duplicate_resource_basename_tips') +
                  ': ' +
                  duplicateBasename.join(';') +
                  ';'
              )
            }
            if (resourcesLoading.value) {
              return new Error(t('project.node.resources_loading_tips'))
            }
            if (resourcesLoadError.value) {
              return new Error(t('project.node.resources_load_failed_tips'))
            }
            const errorName = spliceUselessResources(
              value,
              resourcesOptions.value
            )
            if (errorName) {
              return new Error(
                t('project.node.useless_resources_tips') + errorName
              )
            }
          }
        }
      }
    },
    {
      type: 'input',
      field: 'principal',
      span: 24,
      name: t('project.node.principal'),
      props: {
        placeholder: t('project.node.principal_tips')
      },
      validate: {
        trigger: ['input', 'blur'],
        validator(validate: any, value: string) {
          // a spaces-only principal is treated as absent, consistent with backend validation and command generation
          if (value && value.trim() && !model.keytab) {
            return new Error(t('project.node.principal_keytab_pair_tips'))
          }
        }
      }
    },
    {
      type: 'tree-select',
      field: 'keytab',
      span: 24,
      name: t('project.node.keytab'),
      options: resourcesField.options,
      props: {
        checkable: true,
        cascade: true,
        showPath: true,
        filterable: true,
        checkStrategy: 'child',
        placeholder: t('project.node.keytab_tips'),
        keyField: 'fullName',
        labelField: 'name'
      },
      validate: {
        trigger: ['blur'],
        validator(validate: any, value: string) {
          if (value) {
            // a '#' in the name passes the Kerberos login but breaks YARN staging, which resolves the value as a URI
            if (value.includes('#')) {
              return new Error(t('project.node.hash_in_keytab_tips'))
            }
            // keytab existence can only be judged after a successful lookup; keep the saved value while the tree is loading or failed to load
            if (resourcesLoading.value) {
              return new Error(t('project.node.resources_loading_tips'))
            }
            if (resourcesLoadError.value) {
              return new Error(t('project.node.resources_load_failed_tips'))
            }
            if (!validateResourceExist(value, [], resourcesOptions.value)) {
              model.keytab = null
              return new Error(
                t('project.node.useless_resources_tips') +
                  ': ' +
                  getResourceDirAfter(value, []) +
                  ';'
              )
            }
            if (!model.principal || !model.principal.trim()) {
              return new Error(t('project.node.principal_keytab_pair_tips'))
            }
          }
        }
      }
    },
    resourcesField,
    ...useCustomParams({
      model,
      field: 'localParams',
      isSimple: model.readonly
    })
  ]
}

export const PROGRAM_TYPES = [
  {
    label: 'JAVA',
    value: 'JAVA'
  },
  {
    label: 'SCALA',
    value: 'SCALA'
  },
  {
    label: 'PYTHON',
    value: 'PYTHON'
  },
  {
    label: 'SQL',
    value: 'SQL'
  }
]
