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

import { useRouter } from 'vue-router'
import {
  defineComponent,
  onMounted,
  onUnmounted,
  ref,
  getCurrentInstance,
  PropType,
  toRefs,
  watch
} from 'vue'
import {
  NIcon,
  NSelect,
  NSpace,
  NDataTable,
  NButtonGroup,
  NButton,
  NPagination,
  NBreadcrumb,
  NBreadcrumbItem
} from 'naive-ui'
import { useI18n } from 'vue-i18n'
import { SearchOutlined } from '@vicons/antd'
import { useTable, useDetailPageStore } from './table/use-table'
import { useIsDetailPageStore } from './edit/use-edit'
import { useFileStore } from '@/store/file/file'
import Card from '@/components/card'
import ResourceFolderModal from './folder'
import ResourceUploadModal from './upload'
import ResourceRenameModal from './rename'
import styles from './index.module.scss'
import type { Router } from 'vue-router'
import Search from '@/components/input-search'
import { ResourceType } from '@/views/resource/components/resource/types'
import {
  queryResourceRoots,
  type ResourceRoot
} from '@/service/modules/resources'

const props = {
  resourceType: {
    type: String as PropType<ResourceType>,
    default: undefined
  }
}

export default defineComponent({
  name: 'ResourceList',
  props,
  setup(props) {
    const router: Router = useRouter()
    const { t, locale } = useI18n()
    const fileStore = useFileStore()
    const breadListRef = ref<Array<string>>()

    const {
      variables,
      tableWidth,
      requestData,
      updateList,
      createColumns,
      handleCreateFile
    } = useTable()

    const roots = ref<ResourceRoot[]>([])

    variables.resourceType = props.resourceType

    const handleUpdatePage = (page: number) => {
      variables.pagination.page = page
      requestData()
    }

    const handleUpdatePageSize = (pageSize: number) => {
      variables.pagination.page = 1
      variables.pagination.pageSize = pageSize
      requestData()
    }

    const handleConditions = () => {
      requestData()
    }

    const handleCreateFolder = () => {
      variables.folderShowRef = true
    }

    const handleUploadFile = () => {
      variables.isReupload = false
      variables.uploadShowRef = true
    }

    const handleRenameFile = () => {
      variables.renameShowRef = true
    }
    const detailPageStore = useDetailPageStore()
    const isDetailPageStore = useIsDetailPageStore()

    const handleDetailBackList = () => {
      if (isDetailPageStore.getIsDetailPage) {
        variables.resourceType = detailPageStore.getResourceType
        variables.fullName = detailPageStore.getFullName
        variables.tenantCode = detailPageStore.getTenantCode
        variables.searchRef = detailPageStore.getSearchValue
        variables.pagination.page = detailPageStore.getPage
        variables.pagination.pageSize = detailPageStore.getPageSize
        detailPageStore.$reset()
        isDetailPageStore.$reset()
      } else {
        detailPageStore.$reset()
        isDetailPageStore.$reset()
      }
    }

    onUnmounted(() => {
      isDetailPageStore.$reset()
    })
    const openDirectory = (root: ResourceRoot, path: string) => {
      variables.fullName = path
      variables.tenantCode = root.tenantCode
      variables.permissions = root.permissions
      fileStore.setCurrentDir(path)
      breadListRef.value = [
        root.tenantCode,
        ...path.slice(root.fullName.length).split('/').filter(Boolean)
      ]
      requestData()
    }

    onMounted(async () => {
      handleDetailBackList()
      createColumns(variables)
      roots.value = await queryResourceRoots()
      const path = variables.fullName
      const root = roots.value.find(
        (item) =>
          path === item.fullName ||
          path.startsWith(item.fullName.replace(/\/$/, '') + '/')
      )
      if (root) {
        openDirectory(root, path)
      } else if (path) {
        variables.tenantCode = ''
        variables.fullName = ''
        fileStore.setCurrentDir('')
        window.$message.error(t('resource.file.directory_unavailable'))
      } else if (roots.value.length) {
        openDirectory(roots.value[0], roots.value[0].fullName)
      }
    })

    const trim = getCurrentInstance()?.appContext.config.globalProperties.trim

    const goDirectory = (prefix: string, tenantCode: string) => {
      router.push({
        name: 'resource-file-subdirectory',
        query: { prefix, tenantCode }
      })
    }

    const changeTenant = (tenantCode: string) => {
      const root = roots.value.find((item) => item.tenantCode === tenantCode)
      if (root) goDirectory(root.fullName, tenantCode)
    }

    const handleBread = (index: number) => {
      const root = roots.value.find(
        (item) => item.tenantCode === variables.tenantCode
      )
      if (!root || !breadListRef.value) return
      const prefix = [
        root.fullName.replace(/\/$/, ''),
        ...breadListRef.value.slice(1, index + 1)
      ].join('/')
      goDirectory(prefix, root.tenantCode)
    }

    watch(locale, () => {
      createColumns(variables)
    })

    return {
      breadListRef,
      roots,
      changeTenant,
      tableWidth,
      updateList,
      handleConditions,
      handleCreateFolder,
      handleCreateFile,
      handleUploadFile,
      handleRenameFile,
      handleUpdatePage,
      handleUpdatePageSize,
      handleBread,
      trim,
      ...toRefs(variables)
    }
  },
  render() {
    const { t } = useI18n()

    const {
      handleConditions,
      handleCreateFolder,
      handleCreateFile,
      handleUploadFile,
      tableWidth
    } = this
    const manageTitle = t('resource.file.file_manage')
    const readable = this.permissions.includes('VIEW')
    const writable = this.permissions.includes('DEVELOP')

    return (
      <NSpace vertical>
        <Card>
          <NSpace justify='space-between'>
            <NSpace>
              <NSelect
                size='small'
                filterable
                style={{ width: '200px' }}
                placeholder={t('resource.file.tenant_name')}
                value={this.tenantCode || null}
                options={this.roots.map((root) => ({
                  label: root.tenantCode,
                  value: root.tenantCode
                }))}
                onUpdateValue={this.changeTenant}
              />
              <NButtonGroup size='small'>
                <NButton
                  type='primary'
                  onClick={handleCreateFolder}
                  disabled={!writable}
                  class='btn-create-directory'
                >
                  {t('resource.file.create_folder')}
                </NButton>
                {
                  <NButton
                    onClick={handleCreateFile}
                    disabled={!writable}
                    class='btn-create-file'
                  >
                    {t('resource.file.create_file')}
                  </NButton>
                }
                <NButton
                  onClick={handleUploadFile}
                  disabled={!writable}
                  class='btn-upload-resource'
                >
                  {t('resource.file.upload_files')}
                </NButton>
              </NButtonGroup>
            </NSpace>
            {readable && (
              <NSpace>
                <Search
                  placeholder={t('resource.file.enter_keyword_tips')}
                  v-model:value={this.searchRef}
                  onSearch={handleConditions}
                />
                <NButton size='small' type='primary' onClick={handleConditions}>
                  <NIcon>
                    <SearchOutlined />
                  </NIcon>
                </NButton>
              </NSpace>
            )}
          </NSpace>
        </Card>
        {readable && (
          <Card title={manageTitle}>
            {{
              header: () => (
                <NBreadcrumb separator='>'>
                  {this.breadListRef?.map((item, index) => (
                    <NBreadcrumbItem>
                      <NButton
                        text
                        disabled={
                          index > 0 && index === this.breadListRef!.length - 1
                        }
                        onClick={() => this.handleBread(index)}
                      >
                        {item}
                      </NButton>
                    </NBreadcrumbItem>
                  ))}
                </NBreadcrumb>
              ),
              default: () => (
                <NSpace vertical>
                  <NDataTable
                    remote
                    columns={this.columns}
                    data={this.resourceList?.table}
                    striped
                    size={'small'}
                    class={styles['table-box']}
                    row-class-name='items'
                    scrollX={tableWidth}
                  />
                  <NSpace justify='center'>
                    <NPagination
                      v-model:page={this.pagination.page}
                      v-model:pageSize={this.pagination.pageSize}
                      pageSizes={this.pagination.pageSizes}
                      item-count={this.pagination.itemCount}
                      onUpdatePage={this.handleUpdatePage}
                      onUpdatePageSize={this.handleUpdatePageSize}
                      show-quick-jumper
                      show-size-picker
                    />
                  </NSpace>
                </NSpace>
              )
            }}
          </Card>
        )}
        <ResourceFolderModal
          v-model:show={this.folderShowRef}
          resourceType={this.resourceType}
          onUpdateList={this.updateList}
        />
        <ResourceUploadModal
          v-model:show={this.uploadShowRef}
          isReupload={this.isReupload}
          resourceType={this.resourceType}
          name={this.reuploadInfo.name}
          fullName={this.reuploadInfo.fullName}
          description={this.reuploadInfo.description}
          userName={this.reuploadInfo.user_name}
          onUpdateList={this.updateList}
        />
        <ResourceRenameModal
          v-model:show={this.renameShowRef}
          resourceType={this.resourceType}
          name={this.renameInfo.name}
          fullName={this.renameInfo.fullName}
          description={this.renameInfo.description}
          userName={this.renameInfo.user_name}
          onUpdateList={this.updateList}
        />
      </NSpace>
    )
  }
})
