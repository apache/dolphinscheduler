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

import AlertRulesIndicator from '@/components/alert-rules-indicator'
import { NSpace } from 'naive-ui'
import { defineComponent, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import Card from '@/components/card'
import PreferenceForm from '@/views/projects/preference/detail'

export default defineComponent({
  name: 'ProjectPreference',
  setup() {
    const detailRef = ref()

    return {
      detailRef
    }
  },
  render() {
    const { t } = useI18n()
    const { detailRef } = this

    return (
      <NSpace vertical>
        <Card title={t('project.preference.preference_manage')}>
          <NSpace vertical>
            <AlertRulesIndicator
              projectCode={Number(this.$route.params.projectCode)}
            />
            <PreferenceForm ref={detailRef} />
          </NSpace>
        </Card>
      </NSpace>
    )
  }
})
