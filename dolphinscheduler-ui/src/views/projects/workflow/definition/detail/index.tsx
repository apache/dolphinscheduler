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

import { computed, defineComponent, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useThemeStore } from '@/store/theme/theme'
import { NButton, NResult, useMessage } from 'naive-ui'
import { useI18n } from 'vue-i18n'
import Dag from '../../components/dag'
import {
  queryWorkflowDefinitionByCode,
  queryWorkflowDefinitionByVersion,
  updateWorkflowDefinition
} from '@/service/modules/workflow-definition'
import {
  WorkflowDefinition,
  SaveForm,
  TaskDefinition,
  Connect,
  Location
} from '../../components/dag/types'
import Styles from './index.module.scss'
import { useGraphAutoLayout } from '../../components/dag/use-graph-auto-layout'

interface SaveData {
  saveForm: SaveForm
  taskDefinitions: TaskDefinition[]
  connects: Connect[]
  locations: Location[]
}

export default defineComponent({
  name: 'WorkflowDefinitionDetails',
  setup() {
    const theme = useThemeStore()
    const route = useRoute()
    const router = useRouter()
    const message = useMessage()
    const { t } = useI18n()
    const projectCode = computed(() => Number(route.params.projectCode))
    const code = computed(() => Number(route.params.code))
    const preview = computed(
      () => route.name === 'workflow-definition-version-detail'
    )

    const definition = ref<WorkflowDefinition>()
    const readonly = ref(false)
    const isLoading = ref(true)
    const loadError = ref<Error>()
    const dagRef = ref()

    const refresh = () => {
      isLoading.value = true
      loadError.value = undefined
      const request = preview.value
        ? queryWorkflowDefinitionByVersion(
            code.value,
            projectCode.value,
            Number(route.params.version)
          )
        : queryWorkflowDefinitionByCode(code.value, projectCode.value)
      request
        .then((res: any) => {
          readonly.value =
            preview.value || res.workflowDefinition.releaseState === 'ONLINE'
          definition.value = res
          if (!res.workflowDefinition.locations) {
            setTimeout(() => {
              const graph = dagRef.value
              const { submit } = useGraphAutoLayout({ graph })
              submit()
            }, 1000)
          }
        })
        .catch((error: Error) => {
          definition.value = undefined
          loadError.value = error
        })
        .finally(() => {
          isLoading.value = false
        })
    }

    const save = ({
      taskDefinitions,
      saveForm,
      connects,
      locations
    }: SaveData) => {
      if (preview.value) return
      const globalParams = saveForm.globalParams.map((p) => {
        return {
          prop: p.key,
          value: p.value,
          direct: p.direct,
          type: p.type,
          sensitive: p.sensitive || false
        }
      })

      updateWorkflowDefinition(
        {
          taskDefinitionJson: JSON.stringify(taskDefinitions),
          taskRelationJson: JSON.stringify(connects),
          locations: JSON.stringify(locations),
          name: saveForm.name,
          executionType: saveForm.executionType,
          description: saveForm.description,
          globalParams: JSON.stringify(globalParams),
          timeout: saveForm.timeoutFlag ? saveForm.timeout : 0,
          releaseState: saveForm.release ? 'ONLINE' : 'OFFLINE'
        },
        code.value,
        projectCode.value
      ).then((ignored: any) => {
        message.success(t('project.dag.success'))
        router.push({
          path: `/projects/${projectCode.value}/workflow-definition`
        })
      })
    }

    watch(
      () => route.fullPath,
      () => {
        if (!code.value || !projectCode.value) return
        refresh()
      },
      { immediate: true }
    )

    return () => (
      <div
        class={[
          Styles.container,
          theme.darkTheme ? Styles['dark'] : Styles['light']
        ]}
      >
        {!isLoading.value && loadError.value && (
          <NResult
            status='error'
            title={t('project.workflow.load_details_failed')}
            description={loadError.value?.message}
          >
            {{
              footer: () => (
                <NButton
                  onClick={() =>
                    router.push({
                      path: `/projects/${projectCode.value}/workflow-definition`
                    })
                  }
                >
                  {t('project.workflow.back_to_workflow_list')}
                </NButton>
              )
            }}
          </NResult>
        )}
        {!isLoading.value && definition.value && !loadError.value && (
          <Dag
            ref={dagRef}
            definition={definition.value}
            onRefresh={refresh}
            projectCode={projectCode.value}
            preview={preview.value}
            onSave={save}
            readonly={readonly.value}
          />
        )}
      </div>
    )
  }
})
