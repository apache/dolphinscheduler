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

const basenameOf = (path: string): string =>
  path.slice(path.lastIndexOf('/') + 1)

const findDuplicateBasename = (
  value: string[],
  otherList: string[] = []
): string[] | false => {
  const allPaths = [...value, ...otherList.filter(Boolean)]
  const seenBasename = new Map<string, string>()
  for (const path of allPaths) {
    const basename = basenameOf(path)
    if (basename && seenBasename.has(basename)) {
      return [seenBasename.get(basename) as string, path]
    }
    seenBasename.set(basename, path)
  }
  return false
}

// a name with glob syntax characters would be resolved as a pattern by Hadoop's glob, not as a literal file
const findGlobNames = (value: string[]): string[] =>
  value.filter((name) => /[*?[\]{}\\]/.test(name))

// the flags emitted by the dedicated fields: a repeated flag in Option Parameters loses to the field appended after it
const DEDICATED_FLAGS = ['--py-files', '--archives', '--principal', '--keytab']

const findOtherFlags = (others: string): string[] => {
  if (!others || !others.trim()) return []
  const tokens = shellSplit(others)
  return DEDICATED_FLAGS.filter((flag) =>
    tokens.some((token) => token === flag || token.startsWith(`${flag}=`))
  )
}

// whether the dedicated field backing the flag carries a value
const fieldSetByFlag = (
  model: { [field: string]: any },
  flag: string
): boolean => {
  switch (flag) {
    case '--py-files':
      return model.pyFiles && model.pyFiles.length > 0
    case '--archives':
      return model.archives && model.archives.length > 0
    case '--principal':
      return !!(model.principal && model.principal.trim())
    case '--keytab':
      return !!model.keytab
  }
  return false
}

// splits the value the way the shell would: quotes group a word and are dropped, a backslash outside single quotes escapes the next character
const shellSplit = (command?: string): string[] => {
  if (!command) return []
  const tokens: string[] = []
  let token = ''
  let inSingleQuotes = false
  let inDoubleQuotes = false
  let tokenStarted = false
  for (let index = 0; index < command.length; index++) {
    const character = command[index]
    if (!inSingleQuotes && !inDoubleQuotes && /\s/.test(character)) {
      if (tokenStarted) {
        tokens.push(token)
        token = ''
        tokenStarted = false
      }
    } else if (!inSingleQuotes && character === '\\') {
      if (index + 1 < command.length) {
        token += command[++index]
        tokenStarted = true
      }
    } else if (!inSingleQuotes && character === '"') {
      inDoubleQuotes = !inDoubleQuotes
      tokenStarted = true
    } else if (!inDoubleQuotes && /'/.test(character)) {
      inSingleQuotes = !inSingleQuotes
      tokenStarted = true
    } else {
      token += character
      tokenStarted = true
    }
  }
  if (tokenStarted) {
    tokens.push(token)
  }
  return tokens
}

// --files entries of Option Parameters: they are staged like the resource fields
const findFilesEntries = (others?: string): string[] => {
  const tokens = shellSplit(others)
  const entries: string[] = []
  for (let index = 0; index < tokens.length; index++) {
    const token = tokens[index]
    let value: string | undefined
    if (token === '--files') {
      value = tokens[index + 1]
    } else if (token.startsWith('--files=')) {
      value = token.slice('--files='.length)
    }
    if (!value) continue
    entries.push(...value.split(',').filter(Boolean))
  }
  return entries
}

// a '#link' entry stages under its link name, otherwise under its file name
const filesStagingNameOf = (entry: string): string =>
  entry.includes('#') ? entry.slice(entry.indexOf('#') + 1) : basenameOf(entry)

// a --files entry collides with a resource field when its staging name equals a basename
const findFilesCollision = (
  filesEntries: string[],
  resourcePaths: string[]
): string[] | false => {
  const basenames = new Map<string, string>()
  for (const path of resourcePaths.filter(Boolean)) {
    basenames.set(basenameOf(path), path)
  }
  for (const entry of filesEntries) {
    const stagingName = filesStagingNameOf(entry)
    if (basenames.has(stagingName)) {
      return [basenames.get(stagingName) as string, entry]
    }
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

  // resource paths whose basenames take part in the YARN staging collision check
  const resourcePathsForCollision = (): string[] => [
    ...(model.pyFiles || []),
    ...(model.archives || []),
    ...(model.programType === 'PYTHON' && model.mainJar ? [model.mainJar] : [])
  ]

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
      },
      validate: {
        trigger: ['input', 'blur'],
        validator(validate: any, value: string) {
          // a flag in Option Parameters loses to the dedicated field appended after it, so the overlap is rejected
          const conflictingFlags = findOtherFlags(value).filter((flag) =>
            fieldSetByFlag(model, flag)
          )
          if (conflictingFlags.length > 0) {
            return new Error(
              t('project.node.flag_in_others_tips') +
                ': ' +
                conflictingFlags.join(';') +
                ';'
            )
          }
          // --files entries collide with the resource fields under their staging name
          const filesCollision = findFilesCollision(
            findFilesEntries(value),
            resourcePathsForCollision()
          )
          if (filesCollision) {
            return new Error(
              t('project.node.duplicate_resource_basename_tips') +
                ': ' +
                filesCollision.join(';') +
                ';'
            )
          }
        }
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
            const globNames = findGlobNames(value)
            if (globNames.length > 0) {
              return new Error(
                t('project.node.glob_in_resource_tips') +
                  ': ' +
                  globNames
                    .map((name) => getResourceDirAfter(name, []))
                    .join(';') +
                  ';'
              )
            }
            const otherList =
              model.programType === 'PYTHON' && model.mainJar
                ? [...(model.archives || []), model.mainJar]
                : model.archives || []
            const duplicateBasename = findDuplicateBasename(value, otherList)
            if (duplicateBasename) {
              return new Error(
                t('project.node.duplicate_resource_basename_tips') +
                  ': ' +
                  duplicateBasename.join(';') +
                  ';'
              )
            }
            // --files entries in Option Parameters join the YARN staging collision check
            const filesCollision = findFilesCollision(
              findFilesEntries(model.others),
              resourcePathsForCollision()
            )
            if (filesCollision) {
              return new Error(
                t('project.node.duplicate_resource_basename_tips') +
                  ': ' +
                  filesCollision.join(';') +
                  ';'
              )
            }
            const conflictingFlags = findOtherFlags(model.others).filter(
              (flag) => flag === '--py-files'
            )
            if (conflictingFlags.length > 0) {
              return new Error(
                t('project.node.flag_in_others_tips') +
                  ': ' +
                  conflictingFlags.join(';') +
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
            const globNames = findGlobNames(value)
            if (globNames.length > 0) {
              return new Error(
                t('project.node.glob_in_resource_tips') +
                  ': ' +
                  globNames
                    .map((name) => getResourceDirAfter(name, []))
                    .join(';') +
                  ';'
              )
            }
            const otherList =
              model.programType === 'PYTHON' && model.mainJar
                ? [...(model.pyFiles || []), model.mainJar]
                : model.pyFiles || []
            const duplicateBasename = findDuplicateBasename(value, otherList)
            if (duplicateBasename) {
              return new Error(
                t('project.node.duplicate_resource_basename_tips') +
                  ': ' +
                  duplicateBasename.join(';') +
                  ';'
              )
            }
            // --files entries in Option Parameters join the YARN staging collision check
            const filesCollision = findFilesCollision(
              findFilesEntries(model.others),
              resourcePathsForCollision()
            )
            if (filesCollision) {
              return new Error(
                t('project.node.duplicate_resource_basename_tips') +
                  ': ' +
                  filesCollision.join(';') +
                  ';'
              )
            }
            const conflictingFlags = findOtherFlags(model.others).filter(
              (flag) => flag === '--archives'
            )
            if (conflictingFlags.length > 0) {
              return new Error(
                t('project.node.flag_in_others_tips') +
                  ': ' +
                  conflictingFlags.join(';') +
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
          if (
            value &&
            value.trim() &&
            findOtherFlags(model.others).some((flag) => flag === '--principal')
          ) {
            return new Error(
              t('project.node.flag_in_others_tips') + ': --principal;'
            )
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
            if (
              findOtherFlags(model.others).some((flag) => flag === '--keytab')
            ) {
              return new Error(
                t('project.node.flag_in_others_tips') + ': --keytab;'
              )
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
