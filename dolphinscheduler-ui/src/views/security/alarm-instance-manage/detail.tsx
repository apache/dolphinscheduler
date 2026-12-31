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
  toRefs,
  watch,
  onMounted,
  ref,
  getCurrentInstance
} from 'vue'
import { NSelect, NInput, NButton } from 'naive-ui'
import { isFunction } from 'lodash'
import { useI18n } from 'vue-i18n'
import { useForm } from './use-form'
import { useDetail } from './use-detail'
import Modal from '@/components/modal'
import { listAlertTemplates } from '@/service/modules/alert-template'
import type { AlertTemplate } from '@/service/modules/alert-template/types'
import Form from '@/components/form'
import getElementByJson from '@/components/form/get-elements-by-json'
import type { IRecord, IFormRules, IFormItem } from './types'
import type { PropType, Ref } from 'vue'

interface IElements extends Omit<Ref, 'value'> {
  value: IFormItem[]
}

const props = {
  show: {
    type: Boolean as PropType<boolean>,
    default: false
  },
  currentRecord: {
    type: Object as PropType<IRecord>,
    default: {}
  }
}
const DetailModal = defineComponent({
  name: 'DetailModal',
  props,
  emits: ['cancel', 'update'],
  setup(props, ctx) {
    const { t, locale } = useI18n()

    const templates = ref<AlertTemplate[]>([])
    const defaultTemplate = ref<number | null>(null)
    const testTemplate = ref<number | null>(null)
    const rules = ref<IFormRules>({})
    const elements = ref<IFormItem[]>([]) as IElements

    const {
      meta,
      state,
      setDetail,
      initForm,
      resetForm,
      getFormValues,
      changePlugin
    } = useForm()

    const { status, createOrUpdate, testSend } = useDetail(getFormValues)

    const onCancel = () => {
      resetForm()
      rules.value = {}
      elements.value = []
      ctx.emit('cancel')
    }

    const onSubmit = async () => {
      await state.detailFormRef.validate()
      const res = await createOrUpdate(
        props.currentRecord,
        state.json,
        defaultTemplate.value ===
          (props.currentRecord.defaultTemplateId ?? null)
          ? undefined
          : defaultTemplate.value
      )
      if (res) {
        onCancel()
        ctx.emit('update')
      }
    }
    const onTest = async () => {
      if (!testTemplate.value) await state.detailFormRef.validate()
      await testSend(
        state.json,
        testTemplate.value ?? undefined,
        props.currentRecord.id
      )
    }

    const onChangePlugin = changePlugin

    const trim = getCurrentInstance()?.appContext.config.globalProperties.trim

    function isJSON(str: string): boolean {
      try {
        const parsed = JSON.parse(str)
        return typeof parsed === 'object' && parsed !== null
      } catch (e) {
        return false
      }
    }

    function updatePlaceholder(mergedItem: any) {
      const { props } = mergedItem
      if (!props || !props.placeholder) return

      const placeholder = props.placeholder
      if (!isJSON(placeholder)) return

      const msgMap = JSON.parse(placeholder)
      if (locale.value === 'zh_CN') {
        props.placeholder = msgMap.zhMsg
      } else if (locale.value === 'en_US') {
        props.placeholder = msgMap.enMsg
      }
    }

    watch(
      () => props.show,
      async () => {
        if (props.show) {
          if (props.currentRecord) setDetail(props.currentRecord)
          defaultTemplate.value = props.currentRecord.defaultTemplateId ?? null
          testTemplate.value = null
          templates.value = await listAlertTemplates()
        }
      }
    )
    watch(
      () => state.json,
      () => {
        if (!state.json?.length) return
        state.json.forEach((item) => {
          const mergedItem = isFunction(item) ? item() : item
          mergedItem.name = t(
            'security.alarm_instance' + '.' + mergedItem.field
          )
          updatePlaceholder(mergedItem)
        })
        const { rules: fieldsRules, elements: fieldsElements } =
          getElementByJson(state.json, state.detailForm)
        rules.value = fieldsRules
        elements.value = fieldsElements
      }
    )

    onMounted(() => {
      initForm()
    })

    return {
      t,
      templates,
      defaultTemplate,
      testTemplate,
      ...toRefs(state),
      ...toRefs(status),
      meta,
      rules,
      elements,
      onChangePlugin,
      onSubmit,
      onTest,
      onCancel,
      trim
    }
  },
  render(props: { currentRecord: IRecord }) {
    const {
      show,
      t,
      meta,
      rules,
      elements,
      detailForm,
      uiPlugins,
      pluginsLoading,
      loading,
      saving,
      onChangePlugin,
      onCancel,
      onSubmit,
      onTest,
      testing
    } = this
    const { currentRecord } = props
    return (
      <Modal
        show={show}
        title={t(
          currentRecord?.id
            ? 'security.alarm_instance.edit_alarm_instance'
            : 'security.alarm_instance.create_alarm_instance'
        )}
        onConfirm={onSubmit}
        confirmLoading={saving || loading}
        onCancel={onCancel}
      >
        {{
          default: () => (
            <Form
              ref='detailFormRef'
              loading={loading || pluginsLoading}
              meta={{
                ...meta,
                rules: {
                  ...meta.rules,
                  ...rules
                },
                elements: [
                  {
                    path: 'instanceName',
                    label: t('security.alarm_instance.alarm_instance_name'),
                    widget: (
                      <NInput
                        allowInput={this.trim}
                        v-model={[detailForm.instanceName, 'value']}
                        placeholder={t(
                          'security.alarm_instance.alarm_instance_name_tips'
                        )}
                      />
                    )
                  },
                  {
                    path: 'pluginDefineId',
                    label: t('security.alarm_instance.select_plugin'),
                    widget: (
                      <NSelect
                        v-model={[detailForm.pluginDefineId, 'value']}
                        options={uiPlugins}
                        disabled={!!currentRecord?.id}
                        placeholder={t(
                          'security.alarm_instance.select_plugin_tips'
                        )}
                        on-update:value={onChangePlugin}
                        filterable
                      />
                    )
                  },
                  {
                    path: 'defaultTemplate',
                    label: t('alerts.default_template'),
                    widget: (
                      <NSelect
                        clearable
                        filterable
                        value={this.defaultTemplate}
                        options={this.templates.map((item) => ({
                          label: `${item.templateName} (${item.formatType})`,
                          value: item.id
                        }))}
                        placeholder={t('alerts.built_in_default')}
                        onUpdateValue={(v) => (this.defaultTemplate = v)}
                      />
                    )
                  },
                  ...(currentRecord?.id
                    ? [
                        {
                          path: 'testTemplate',
                          label: t('alerts.test_template'),
                          widget: (
                            <NSelect
                              clearable
                              filterable
                              value={this.testTemplate}
                              options={this.templates.map((item) => ({
                                label: `${item.templateName} (${item.formatType})`,
                                value: item.id
                              }))}
                              placeholder={t('alerts.legacy_send')}
                              onUpdateValue={(v) => (this.testTemplate = v)}
                            />
                          )
                        }
                      ]
                    : []),
                  ...(this.testTemplate
                    ? [
                        {
                          path: 'testHint',
                          label: '',
                          widget: (
                            <span>{t('alerts.stored_instance_hint')}</span>
                          )
                        }
                      ]
                    : []),
                  ...elements
                ]
              }}
              layout={{
                cols: 24
              }}
            />
          ),

          'btn-middle': () => (
            <NButton
              class='btn-test-send'
              type='primary'
              size='small'
              onClick={onTest}
              loading={testing || loading}
            >
              {t('security.alarm_instance.test_send')}
            </NButton>
          )
        }}
      </Modal>
    )
  }
})

export default DetailModal
