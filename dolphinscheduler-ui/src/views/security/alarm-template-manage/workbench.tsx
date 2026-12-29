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
  PropType,
  reactive,
  ref,
  watch,
  onBeforeUnmount,
  computed,
  nextTick
} from 'vue'
import {
  NDrawer,
  NDrawerContent,
  NForm,
  NFormItem,
  NInput,
  NSelect,
  NInputNumber,
  NButton,
  NSpace,
  NAlert,
  NModal,
  NDivider,
  NTag,
  NIcon,
  NTooltip,
  NEmpty
} from 'naive-ui'
import type { InputInst } from 'naive-ui'
import {
  CheckOutlined,
  CodeOutlined,
  CopyOutlined,
  EyeOutlined,
  ReloadOutlined,
  SearchOutlined,
  SendOutlined
} from '@vicons/antd'
import { useI18n } from 'vue-i18n'
import * as monaco from 'monaco-editor'
import MonacoEditor from '@/components/monaco-editor'
import AlertPreview from '@/components/alert-preview'
import {
  listAlertVariables,
  previewAlertTemplate,
  testSendAlertTemplate,
  createAlertTemplate,
  updateAlertTemplate
} from '@/service/modules/alert-template'
import {
  alertTypes,
  alertFormats
} from '@/service/modules/alert-template/types'
import type {
  AlertTemplate,
  AlertTemplateWrite,
  AlertVariable,
  TemplatePreview,
  PreviewRequest
} from '@/service/modules/alert-template/types'
import {
  editorLanguage,
  insertVariable,
  variableToken,
  filterVariables,
  mustacheCompletion
} from '@/service/modules/alert-template/helpers'
import { queryAlertPluginInstanceList } from '@/service/modules/alert-plugin'
import type { AlertPluginItem } from '@/service/modules/alert-plugin/types'
import { queryAllProjectList } from '@/service/modules/projects'
import { queryWorkflowInstanceListPaging } from '@/service/modules/workflow-instances'
import { useUserStore } from '@/store/user/user'
import type { UserInfoRes } from '@/service/modules/users/types'
import styles from './workbench.module.scss'

async function writeClipboard(text: string): Promise<boolean> {
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text)
      return true
    } catch {
      // Fallback below for non-secure origins or denied clipboard permissions.
    }
  }
  if (typeof document === 'undefined') return false
  const textarea = document.createElement('textarea')
  textarea.value = text
  textarea.setAttribute('readonly', '')
  textarea.style.position = 'fixed'
  textarea.style.top = '-9999px'
  textarea.style.opacity = '0'
  document.body.appendChild(textarea)
  textarea.select()
  let ok = false
  try {
    ok = document.execCommand('copy')
  } catch {
    ok = false
  } finally {
    document.body.removeChild(textarea)
  }
  return ok
}

export default defineComponent({
  props: {
    show: Boolean,
    template: { type: Object as PropType<AlertTemplate>, default: undefined },
    readOnly: Boolean
  },
  emits: ['close', 'saved'],
  setup(props, { emit }) {
    const { t } = useI18n()
    const user = useUserStore()
    const editor = ref<{ insertText: (text: string) => void }>()
    const titleInput = ref<InputInst>()
    const insertionTarget = ref<'title' | 'content'>('content')
    const fields = ref<AlertVariable[]>([])
    const copiedKey = ref<string | null>(null)
    const copiedContent = ref(false)
    const initial = (): AlertTemplateWrite => ({
      templateName: '',
      alertType: 'WORKFLOW_INSTANCE_FAILURE',
      formatType: 'MARKDOWN',
      titleTemplate: '[{{severity}}] {{workflowInstanceName}}',
      contentTemplate:
        '{{projectName}}: {{workflowInstanceName}}\n{{workflowInstanceUrl}}',
      description: ''
    })
    const form = reactive(initial())
    const search = ref('')
    const preview = ref<TemplatePreview>()
    const error = ref('')
    const busy = ref(false)
    const previewing = ref(false)
    const real = ref(false)
    const project = ref<number | null>(null)
    const workflow = ref<number | null>(null)
    const task = ref<number | null>(null)
    const projects = ref<{ label: string; value: number }[]>([])
    const instances = ref<{ label: string; value: number }[]>([])
    const plugins = ref<AlertPluginItem[]>([])
    const sendOpen = ref(false)
    const plugin = ref<number | null>(null)
    let timer: ReturnType<typeof setTimeout>
    let copyResetTimer: ReturnType<typeof setTimeout>
    let contentCopyTimer: ReturnType<typeof setTimeout>
    let sequence = 0
    let projectSequence = 0
    let openSequence = 0
    let completion: monaco.IDisposable | undefined
    const admin = computed(
      () => (user.getUserInfo as UserInfoRes).userType === 'ADMIN_USER'
    )
    const request = (): PreviewRequest => ({
      alertType: form.alertType,
      formatType: form.formatType,
      titleTemplate: form.titleTemplate,
      contentTemplate: form.contentTemplate,
      ...(real.value && workflow.value
        ? {
            workflowInstanceId: workflow.value,
            ...(task.value ? { taskInstanceId: task.value } : {})
          }
        : {})
    })
    const refresh = async () => {
      const current = ++sequence
      if (!props.show || (real.value && !workflow.value)) {
        preview.value = undefined
        previewing.value = false
        return
      }
      previewing.value = true
      try {
        const result = await previewAlertTemplate(request())
        if (current === sequence) {
          preview.value = result
          error.value = ''
        }
      } catch (e) {
        if (current === sequence) {
          error.value = String(e)
          preview.value = undefined
        }
      } finally {
        if (current === sequence) previewing.value = false
      }
    }
    watch(
      () => [
        form.titleTemplate,
        form.contentTemplate,
        form.alertType,
        form.formatType,
        real.value,
        workflow.value,
        task.value
      ],
      () => {
        clearTimeout(timer)
        sequence++
        timer = setTimeout(refresh, 400)
      }
    )
    watch(
      () => props.show,
      (show) => {
        openSequence++
        projectSequence++
        if (!show) {
          clearTimeout(timer)
          clearTimeout(copyResetTimer)
          clearTimeout(contentCopyTimer)
          sequence++
          completion?.dispose()
          return
        }
        Object.assign(
          form,
          initial(),
          props.template
            ? {
                templateName: props.template.templateName,
                alertType: props.template.alertType,
                formatType: props.template.formatType,
                titleTemplate: props.template.titleTemplate,
                contentTemplate: props.template.contentTemplate,
                description: props.template.description
              }
            : {}
        )
        insertionTarget.value = 'content'
        copiedKey.value = null
        copiedContent.value = false
        error.value = ''
        preview.value = undefined
        real.value = false
        project.value = null
        instances.value = []
        workflow.value = null
        task.value = null
      }
    )
    watch(
      () => [props.show, form.alertType] as const,
      async ([show, type]) => {
        const current = ++openSequence
        fields.value = []
        if (!show) return
        try {
          const [variables, projectList] = await Promise.all([
            listAlertVariables(type),
            queryAllProjectList()
          ])
          if (current !== openSequence || !props.show) return
          fields.value = variables
          projects.value = projectList.map(
            (p: { code: number; name: string }) => ({
              label: p.name,
              value: p.code
            })
          )
          await refresh()
        } catch (e) {
          if (current === openSequence && props.show) error.value = String(e)
        }
      }
    )
    watch(project, async (code) => {
      const current = ++projectSequence
      workflow.value = null
      task.value = null
      instances.value = []
      if (code && props.show) {
        try {
          const page = await queryWorkflowInstanceListPaging(
            { pageNo: 1, pageSize: 100 },
            code
          )
          if (current !== projectSequence || !props.show) return
          instances.value = page.totalList.map(
            (item: { id: number; name: string }) => ({
              label: `${item.name} (#${item.id})`,
              value: item.id
            })
          )
        } catch (e) {
          if (current === projectSequence && props.show) error.value = String(e)
        }
      }
    })
    const ready = (instance: monaco.editor.IStandaloneCodeEditor) => {
      completion?.dispose()
      completion = monaco.languages.registerCompletionItemProvider(
        editorLanguage(form.formatType),
        {
          triggerCharacters: ['{'],
          provideCompletionItems: (model, position) => {
            if (model !== instance.getModel()) return { suggestions: [] }
            const token = mustacheCompletion(
              model.getLineContent(position.lineNumber),
              position.column
            )
            return {
              suggestions: token
                ? filterVariables(fields.value, token.search).map((field) => ({
                    label: field.key,
                    kind: monaco.languages.CompletionItemKind.Variable,
                    insertText: variableToken(field.key),
                    documentation: field.description,
                    range: new monaco.Range(
                      position.lineNumber,
                      token.startColumn,
                      position.lineNumber,
                      token.endColumn
                    )
                  }))
                : []
            }
          }
        }
      )
    }
    onBeforeUnmount(() => {
      openSequence++
      projectSequence++
      clearTimeout(timer)
      clearTimeout(copyResetTimer)
      clearTimeout(contentCopyTimer)
      sequence++
      completion?.dispose()
    })
    const save = async () => {
      busy.value = true
      error.value = ''
      try {
        if (!form.templateName.trim())
          throw new Error(t('alerts.name_required'))
        props.template
          ? await updateAlertTemplate(props.template.id, { ...form })
          : await createAlertTemplate({ ...form })
        emit('saved')
        emit('close')
      } catch (e) {
        error.value = String(e)
      } finally {
        busy.value = false
      }
    }
    const openSend = async () => {
      try {
        plugins.value = await queryAlertPluginInstanceList()
        plugin.value = null
        sendOpen.value = true
      } catch (e) {
        error.value = String(e)
      }
    }
    const send = async () => {
      if (!plugin.value || (real.value && !workflow.value)) return
      busy.value = true
      try {
        preview.value = await testSendAlertTemplate({
          ...request(),
          pluginInstanceId: plugin.value
        })
        window.$message.success(t('alerts.sent'))
        sendOpen.value = false
      } catch (e) {
        error.value = String(e)
      } finally {
        busy.value = false
      }
    }
    const insert = (key: string) => {
      if (insertionTarget.value === 'content') {
        editor.value?.insertText(variableToken(key))
        return
      }
      const input = titleInput.value?.inputElRef
      const result = insertVariable(
        form.titleTemplate,
        key,
        input?.selectionStart ?? form.titleTemplate.length,
        input?.selectionEnd ?? form.titleTemplate.length
      )
      form.titleTemplate = result.value
      nextTick(() => {
        titleInput.value?.focus()
        titleInput.value?.inputElRef?.setSelectionRange(
          result.cursor,
          result.cursor
        )
      })
    }
    const copyVariable = async (key: string) => {
      const token = variableToken(key)
      const ok = await writeClipboard(token)
      if (ok) {
        copiedKey.value = key
        clearTimeout(copyResetTimer)
        copyResetTimer = setTimeout(() => {
          if (copiedKey.value === key) copiedKey.value = null
        }, 1500)
        window.$message.success(t('alerts.copied', { value: token }))
      } else {
        window.$message.error(t('alerts.copy_failed'))
      }
    }
    const copyContentTemplate = async () => {
      const ok = await writeClipboard(form.contentTemplate)
      if (ok) {
        copiedContent.value = true
        clearTimeout(contentCopyTimer)
        contentCopyTimer = setTimeout(() => {
          copiedContent.value = false
        }, 1500)
        window.$message.success(
          t('alerts.copied', { value: t('alerts.content_template') })
        )
      } else {
        window.$message.error(t('alerts.copy_failed'))
      }
    }
    const handleVariableClick = (key: string) => {
      if (props.readOnly) {
        void copyVariable(key)
      } else {
        insert(key)
      }
    }
    const groups = computed(() => {
      const filtered = filterVariables(fields.value, search.value)
      return ['system', 'workflow', 'task']
        .map((category) => ({
          category,
          fields: filtered.filter(
            (field) =>
              (field.key.toLowerCase().includes('url') ||
              field.category === 'System'
                ? 'system'
                : field.category.toLowerCase()) === category
          )
        }))
        .filter((group) => group.fields.length > 0)
    })
    const totalVisibleVariables = computed(() =>
      groups.value.reduce((sum, group) => sum + group.fields.length, 0)
    )
    return () => (
      <>
        <NDrawer
          closeOnEsc={!sendOpen.value}
          show={props.show}
          width='96vw'
          onUpdateShow={(value) => !value && emit('close')}
        >
          <NDrawerContent
            closable
            class={styles.drawerContent}
            bodyStyle={{ minHeight: 0 }}
          >
            {{
              header: () => (
                <div class={styles.drawerHeader}>
                  <span class={styles.drawerTitle}>
                    {t(
                      props.readOnly
                        ? 'alerts.view_template'
                        : 'alerts.workbench'
                    )}
                  </span>
                  {props.template && (
                    <NTag
                      size='small'
                      type={props.template.isBuiltIn ? 'info' : 'success'}
                      bordered={false}
                    >
                      {t(
                        props.template.isBuiltIn
                          ? 'alerts.built_in'
                          : 'alerts.custom'
                      )}
                    </NTag>
                  )}
                  <NTag size='small' bordered={false}>
                    {form.formatType}
                  </NTag>
                  {props.readOnly && props.template?.isBuiltIn && (
                    <span style={{ fontSize: '12px', opacity: 0.65 }}>
                      {t('alerts.read_only_hint')}
                    </span>
                  )}
                </div>
              ),
              default: () => (
                <>
                  {error.value && (
                    <NAlert type='error' class={styles.errorAlert} showIcon>
                      {error.value}
                    </NAlert>
                  )}
                  <div class={styles.workbench}>
                    <aside class={styles.panel}>
                      <div class={styles.panelHeader}>
                        <span class={styles.panelTitle}>
                          <NIcon>
                            <CodeOutlined />
                          </NIcon>
                          <span>{t('alerts.variables')}</span>
                        </span>
                        <NTag size='small' round bordered={false}>
                          {totalVisibleVariables.value}
                        </NTag>
                      </div>
                      <div class={styles.variablesSearch}>
                        <NInput
                          size='small'
                          value={search.value}
                          onUpdateValue={(v) => (search.value = v)}
                          placeholder={t('alerts.find_variable')}
                          clearable
                        >
                          {{
                            prefix: () => (
                              <NIcon>
                                <SearchOutlined />
                              </NIcon>
                            )
                          }}
                        </NInput>
                        <div class={styles.variablesHint}>
                          {t(
                            props.readOnly
                              ? 'alerts.variable_hint_readonly'
                              : 'alerts.variable_hint_edit'
                          )}
                        </div>
                      </div>
                      <div class={styles.variablesList}>
                        {groups.value.length > 0 ? (
                          groups.value.map((group) => (
                            <section
                              key={group.category}
                              class={styles.variableGroup}
                            >
                              <div class={styles.variableGroupHeader}>
                                <span>{t(`alerts.${group.category}`)}</span>
                                <span class={styles.variableGroupCount}>
                                  {group.fields.length}
                                </span>
                              </div>
                              {group.fields.map((field) => {
                                const isCopied = copiedKey.value === field.key
                                const token = variableToken(field.key)
                                return (
                                  <NTooltip
                                    key={field.key}
                                    placement='right'
                                    trigger='hover'
                                    delay={250}
                                  >
                                    {{
                                      trigger: () => (
                                        <div
                                          role='button'
                                          tabindex={0}
                                          class={[
                                            styles.variableItem,
                                            isCopied &&
                                              styles.variableItemCopied
                                          ]}
                                          onClick={() =>
                                            handleVariableClick(field.key)
                                          }
                                          onKeydown={(e: KeyboardEvent) => {
                                            if (
                                              e.key === 'Enter' ||
                                              e.key === ' '
                                            ) {
                                              e.preventDefault()
                                              handleVariableClick(field.key)
                                            }
                                          }}
                                        >
                                          <div class={styles.variableInfo}>
                                            <span class={styles.variableCode}>
                                              {token}
                                            </span>
                                            {field.label && (
                                              <span class={styles.variableDesc}>
                                                {field.label}
                                              </span>
                                            )}
                                          </div>
                                          <button
                                            type='button'
                                            class={[
                                              styles.copyBtn,
                                              isCopied && styles.copyBtnCopied
                                            ]}
                                            title={t('alerts.copy_variable')}
                                            aria-label={`${t(
                                              'alerts.copy_variable'
                                            )} ${token}`}
                                            onClick={(e: MouseEvent) => {
                                              e.stopPropagation()
                                              void copyVariable(field.key)
                                            }}
                                          >
                                            <NIcon size={14}>
                                              {isCopied ? (
                                                <CheckOutlined />
                                              ) : (
                                                <CopyOutlined />
                                              )}
                                            </NIcon>
                                          </button>
                                        </div>
                                      ),
                                      default: () => (
                                        <div class={styles.tooltipBody}>
                                          <div>
                                            <strong>{token}</strong>
                                          </div>
                                          {field.description && (
                                            <div>{field.description}</div>
                                          )}
                                          {field.sampleValue !== undefined &&
                                            field.sampleValue !== null &&
                                            String(field.sampleValue) !==
                                              '' && (
                                              <div class={styles.tooltipSample}>
                                                {t('alerts.sample_value')}:{' '}
                                                {String(field.sampleValue)}
                                              </div>
                                            )}
                                        </div>
                                      )
                                    }}
                                  </NTooltip>
                                )
                              })}
                            </section>
                          ))
                        ) : (
                          <NEmpty
                            size='small'
                            description={t('alerts.no_variables')}
                            style={{ marginTop: '36px' }}
                          />
                        )}
                      </div>
                    </aside>

                    <section class={styles.panel}>
                      <div class={styles.panelHeader}>
                        <span class={styles.panelTitle}>
                          {t('alerts.workbench')}
                        </span>
                        {!props.readOnly && (
                          <span style={{ fontSize: '12px', opacity: 0.65 }}>
                            {t('alerts.editor_autocomplete_hint')}
                          </span>
                        )}
                      </div>
                      <div class={styles.editorBody}>
                        <NForm
                          class={styles.metaForm}
                          labelPlacement='top'
                          size='small'
                          disabled={props.readOnly}
                          showFeedback={false}
                        >
                          <div class={styles.metaRowTop}>
                            <NFormItem
                              class={styles.compactFormItem}
                              label={t('alerts.name')}
                              required
                            >
                              <NInput
                                value={form.templateName}
                                maxlength={255}
                                onUpdateValue={(v) => (form.templateName = v)}
                              />
                            </NFormItem>
                            <NFormItem
                              class={styles.compactFormItem}
                              label={t('alerts.event')}
                            >
                              <NSelect
                                value={form.alertType}
                                options={alertTypes.map((value) => ({
                                  label: t(`alerts.events.${value}`),
                                  value
                                }))}
                                onUpdateValue={(v) => (form.alertType = v)}
                              />
                            </NFormItem>
                            <NFormItem
                              class={styles.compactFormItem}
                              label={t('alerts.format')}
                            >
                              <NSelect
                                value={form.formatType}
                                options={alertFormats.map((value) => ({
                                  label: value,
                                  value
                                }))}
                                onUpdateValue={(v) => (form.formatType = v)}
                              />
                            </NFormItem>
                          </div>
                          <div class={styles.metaRowSecond}>
                            <NFormItem
                              class={styles.compactFormItem}
                              label={t('alerts.description')}
                            >
                              <NInput
                                value={form.description}
                                maxlength={512}
                                onUpdateValue={(v) => (form.description = v)}
                              />
                            </NFormItem>
                            <NFormItem
                              class={styles.compactFormItem}
                              label={t('alerts.title_template')}
                            >
                              <NInput
                                ref={titleInput}
                                class={styles.monospaceInput}
                                value={form.titleTemplate}
                                onFocus={() =>
                                  (insertionTarget.value = 'title')
                                }
                                maxlength={65536}
                                onUpdateValue={(v) => (form.titleTemplate = v)}
                              />
                            </NFormItem>
                          </div>
                        </NForm>
                        <div class={styles.contentSection}>
                          <div class={styles.contentHeader}>
                            <div class={styles.contentHeaderLeft}>
                              <span>{t('alerts.content_template')}</span>
                              <NTag size='small' bordered={false}>
                                {form.formatType}
                              </NTag>
                            </div>
                            <div class={styles.contentHeaderRight}>
                              <span>
                                {t('alerts.chars_count', {
                                  count: form.contentTemplate.length
                                })}
                              </span>
                              <NButton
                                size='tiny'
                                quaternary
                                onClick={copyContentTemplate}
                              >
                                {{
                                  icon: () => (
                                    <NIcon>
                                      {copiedContent.value ? (
                                        <CheckOutlined />
                                      ) : (
                                        <CopyOutlined />
                                      )}
                                    </NIcon>
                                  ),
                                  default: () => t('alerts.copy_content')
                                }}
                              </NButton>
                            </div>
                          </div>
                          <div class={styles.editorContainer}>
                            <MonacoEditor
                              key={form.formatType}
                              ref={editor}
                              value={form.contentTemplate}
                              onUpdateValue={(v) => (form.contentTemplate = v)}
                              onReady={ready}
                              onFocus={() =>
                                (insertionTarget.value = 'content')
                              }
                              options={{
                                language: editorLanguage(form.formatType),
                                readOnly: props.readOnly,
                                minimap: { enabled: false },
                                wordWrap: 'on',
                                fontSize: 13,
                                lineNumbersMinChars: 3,
                                padding: { top: 10, bottom: 10 }
                              }}
                              height='100%'
                              style={{ minHeight: 0 }}
                            />
                          </div>
                        </div>
                      </div>
                    </section>

                    <section class={styles.panel}>
                      <div class={styles.panelHeader}>
                        <span class={styles.panelTitle}>
                          <NIcon>
                            <EyeOutlined />
                          </NIcon>
                          <span>{t('alerts.preview')}</span>
                        </span>
                        <div class={styles.previewToolbar}>
                          <NSelect
                            size='small'
                            class={styles.previewModeSelect}
                            value={real.value ? 'real' : 'mock'}
                            options={[
                              { label: t('alerts.mock'), value: 'mock' },
                              { label: t('alerts.historical'), value: 'real' }
                            ]}
                            onUpdateValue={(v) => (real.value = v === 'real')}
                          />
                          <NButton
                            size='small'
                            loading={previewing.value}
                            disabled={real.value && !workflow.value}
                            onClick={refresh}
                          >
                            {{
                              icon: () => (
                                <NIcon>
                                  <ReloadOutlined />
                                </NIcon>
                              ),
                              default: () => t('alerts.refresh')
                            }}
                          </NButton>
                          <NButton
                            size='small'
                            type='primary'
                            secondary
                            disabled={
                              !admin.value || (real.value && !workflow.value)
                            }
                            onClick={openSend}
                          >
                            {{
                              icon: () => (
                                <NIcon>
                                  <SendOutlined />
                                </NIcon>
                              ),
                              default: () => t('alerts.test_send')
                            }}
                          </NButton>
                        </div>
                      </div>
                      <div class={styles.previewBody}>
                        {real.value && (
                          <div class={styles.historicalFilters}>
                            <NSelect
                              size='small'
                              value={project.value}
                              options={projects.value}
                              filterable
                              placeholder={t('alerts.project')}
                              onUpdateValue={(v) => (project.value = v)}
                            />
                            <NSelect
                              size='small'
                              value={workflow.value}
                              options={instances.value}
                              filterable
                              placeholder={t('alerts.workflow_instance')}
                              onUpdateValue={(v) => (workflow.value = v)}
                            />
                            <NInputNumber
                              size='small'
                              value={workflow.value}
                              min={1}
                              placeholder={t('alerts.workflow_instance_id')}
                              onUpdateValue={(v) => (workflow.value = v)}
                            />
                            <NInputNumber
                              size='small'
                              value={task.value}
                              min={1}
                              placeholder={t('alerts.task_instance_optional')}
                              onUpdateValue={(v) => (task.value = v)}
                            />
                          </div>
                        )}
                        {!admin.value && (
                          <p class={styles.adminHint}>
                            {t('alerts.admin_send')}
                          </p>
                        )}
                        <AlertPreview
                          preview={preview.value}
                          loading={previewing.value}
                        />
                      </div>
                    </section>
                  </div>
                </>
              ),
              footer: () => (
                <NSpace>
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
        <NModal
          closeOnEsc={true}
          show={sendOpen.value}
          preset='card'
          title={t('alerts.test_send')}
          style={{ width: '520px' }}
          onUpdateShow={(v) => (sendOpen.value = v)}
        >
          <NSelect
            value={plugin.value}
            options={plugins.value.map((item) => ({
              label: `${item.instanceName} (${item.alertPluginName})`,
              value: item.id
            }))}
            filterable
            placeholder={t('alerts.instance')}
            onUpdateValue={(v) => (plugin.value = v)}
          />
          <NDivider />
          <NButton
            type='primary'
            disabled={!plugin.value}
            loading={busy.value}
            onClick={send}
          >
            {t('alerts.send')}
          </NButton>
        </NModal>
      </>
    )
  }
})
