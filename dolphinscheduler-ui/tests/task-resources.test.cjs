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

const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const ts = require('typescript')
const vue = require('vue')

let tests = Promise.resolve()
function test(name, run) {
  tests = tests.then(run).then(() => console.log('PASS', name))
}

const node = 'views/projects/task/components/node/'
function load(file, mocks = {}, message = { success() {} }) {
  const tsx = file.endsWith('.tsx')
  const source = fs.readFileSync(
    path.join(__dirname, '../src', tsx ? file : file + '.ts'),
    'utf8'
  )
  const { outputText } = ts.transpileModule(source, {
    compilerOptions: {
      jsx: tsx ? ts.JsxEmit.React : undefined,
      module: ts.ModuleKind.CommonJS,
      target: ts.ScriptTarget.ES2020
    }
  })
  const exports = {}
  new Function('exports', 'require', 'window', outputText)(
    exports,
    (id) => mocks[id] || require(id),
    { $message: message }
  )
  return exports
}

const { formatModel, formatParams } = load(node + 'format-data')
const { useForm } = load('components/form/use-form')
const files = (...names) =>
  names.map((name) => ({ resourceName: '/tenantA/resources/' + name }))

function edit(taskType, taskParams, changes = {}) {
  const form = useForm()
  form.state.formRef = { model: {} }
  form.setValues(formatModel({ taskType, taskParams }))
  form.setValues(changes)
  return formatParams(form.getValues()).taskDefinitionJsonObj.taskParams
}

test('a revoked directory bookmark never falls back to a writable tenant', async () => {
  const root = {
    tenantCode: 'tenantB',
    fullName: '/tenantB/resources',
    permissions: ['VIEW', 'DEVELOP']
  }
  const open = async (path) => {
    const variables = vue.reactive({
      fullName: path,
      tenantCode: path.split('/')[1],
      permissions: []
    })
    let mount
    let currentDir = '/previous/resources'
    const errors = []
    const page = load(
      'views/resource/components/resource/index.tsx',
      {
        vue: { ...vue, onMounted: (fn) => (mount = fn), onUnmounted() {} },
        'vue-router': { useRouter: () => ({}) },
        'vue-i18n': {
          useI18n: () => ({ locale: vue.ref('en'), t: (key) => key })
        },
        './table/use-table': {
          useTable: () => ({ variables, createColumns() {}, requestData() {} }),
          useDetailPageStore: () => ({ $reset() {} })
        },
        './edit/use-edit': { useIsDetailPageStore: () => ({ $reset() {} }) },
        '@/store/file/file': {
          useFileStore: () => ({ setCurrentDir: (dir) => (currentDir = dir) })
        },
        '@/service/modules/resources': {
          queryResourceRoots: async () => [root]
        },
        '@/components/card': {},
        './folder': {},
        './upload': {},
        './rename': {},
        './index.module.scss': {},
        '@/components/input-search': {}
      },
      { error: (message) => errors.push(message) }
    ).default
    page.setup({ resourceType: 'FILE' })
    await mount()
    return { variables, currentDir, errors }
  }

  const revoked = await open('/tenantA/resources/scripts')
  assert.equal(revoked.variables.tenantCode, '')
  assert.deepEqual(revoked.variables.permissions, [])
  assert.equal(revoked.currentDir, '')
  assert.deepEqual(revoked.errors, ['resource.file.directory_unavailable'])
  assert.equal((await open('')).currentDir, root.fullName)
  const valid = await open('/tenantB/resources/scripts')
  assert.equal(valid.currentDir, '/tenantB/resources/scripts')
  assert.deepEqual([...valid.variables.permissions], root.permissions)
})

test('editing a DMS task retains both files until switching to restart', () => {
  const task = {
    isJsonFormat: false,
    isRestartTask: false,
    tableMappings: 'file://mapping.json',
    replicationTaskSettings: 'file://settings.json',
    resourceList: files('mapping.json', 'settings.json')
  }
  const saved = edit('DMS', task)
  assert.equal(saved.tableMappings, task.tableMappings)
  assert.equal(saved.replicationTaskSettings, task.replicationTaskSettings)
  assert.deepEqual(saved.resourceList, task.resourceList)
  const restart = edit('DMS', saved, { isRestartTask: true })
  assert.deepEqual(restart.resourceList, [])
  assert.equal(restart.tableMappings, undefined)
  assert.equal(restart.replicationTaskSettings, undefined)
})

test('DMS can replace an unavailable settings file in the non-JSON creation form', async () => {
  const model = vue.reactive(
    formatModel({
      taskType: 'DMS',
      taskParams: {
        isJsonFormat: false,
        isRestartTask: false,
        tableMappings: '{"rules":[]}',
        replicationTaskSettings: 'file://old-settings.json',
        resourceList: files('old-settings.json')
      }
    })
  )
  const replacement = root + '/new-settings.json'
  const form = picker(() => [
    directory('tenantA', root, [
      { name: 'new-settings.json', fullName: replacement, dirctory: false }
    ])
  ])
  const items = form.fields('dms', 'Dms', model)
  await form.mount()
  const settings = items.find(
    (item) => item.field === 'replicationTaskSettings'
  )
  const resources = items.find((item) => item.field === 'resourceList')
  assert.equal(settings?.type, 'editor')
  assert.equal(vue.unref(settings.span), 24)
  await assert.rejects(
    resources.validate.validator(null, model.resourceList),
    /old-settings.json/
  )

  const { renderEditor } = load('components/form/fields/monaco-editor', {
    '@/components/monaco-editor': { default: {} }
  })
  const editor = renderEditor(settings, model)
  assert.equal(editor.props.value, 'file://old-settings.json')
  model.resourceList = [replacement]
  editor.props.onUpdateValue('file://new-settings.json')
  await resources.validate.validator(null, model.resourceList)
  const saved = formatParams(model).taskDefinitionJsonObj.taskParams
  const reopened = formatModel({ taskType: 'DMS', taskParams: saved })
  assert.deepEqual(reopened.resourceList, [replacement])
  assert.equal(reopened.replicationTaskSettings, 'file://new-settings.json')
  assert.equal(reopened.tableMappings, '{"rules":[]}')

  model.isJsonFormat = true
  await vue.nextTick()
  assert.equal(vue.unref(settings.span), 0)
  model.isJsonFormat = false
  model.isRestartTask = true
  await vue.nextTick()
  assert.equal(vue.unref(settings.span), 0)
})

test('inline SeaTunnel drops the former config file', () => {
  const task = { useCustom: false, resourceList: files('job.conf') }
  assert.deepEqual(edit('SEATUNNEL', task).resourceList, task.resourceList)
  assert.deepEqual(
    edit('SEATUNNEL', task, { useCustom: true }).resourceList,
    []
  )
})

test('DataX datasource mode retains a selected JSON dependency after reopening', async () => {
  const model = vue.reactive(
    formatModel({ taskType: 'DATAX', taskParams: { customConfig: 0 } })
  )
  const aux = root + '/aux.json'
  const form = picker(() => [
    directory('tenantA', root, [
      { name: 'aux.json', fullName: aux, dirctory: false }
    ])
  ])
  const resources = form
    .fields('datax', 'DataX', model)
    .find((item) => item.field === 'resourceList')
  await form.mount()
  model.resourceList = [aux]
  await resources.validate.validator(null, model.resourceList)
  const saved = formatParams(model).taskDefinitionJsonObj.taskParams
  assert.deepEqual(saved.resourceList, files('aux.json'))
  const reopened = vue.reactive(
    formatModel({ taskType: 'DATAX', taskParams: saved })
  )
  form.fields('datax', 'DataX', reopened)
  await form.mount()
  assert.deepEqual([...reopened.resourceList], [aux])
})

const fields = node + 'fields/'
const job = '/tenantA/resources/scripts/job.sh'
const root = '/tenantA/resources'
const directory = (name, fullName, children) => ({
  name,
  fullName,
  dirctory: true,
  children
})
const listing = () => [
  directory('tenantA', root, [
    directory('empty', root + '/empty', []),
    directory('scripts', root + '/scripts', [
      {
        name: 'job.sh',
        fullName: job,
        currentDir: 'scripts/job.sh',
        dirctory: false,
        children: []
      }
    ])
  ])
]

function picker(queryResourceList, copy, initializing = vue.ref(false)) {
  const mounted = []
  const mocks = {
    vue: {
      ...vue,
      inject: () => initializing,
      onMounted: (fn) => mounted.push(fn)
    },
    'vue-i18n': { useI18n: () => ({ t: (key) => key }) },
    './use-resource-project': { useResourceProject: () => 123 },
    '@/service/modules/resources': { queryResourceList },
    '@/utils': {
      default: {
        isJson: load('utils/json').default,
        removeUselessChildren: load('utils/tree-format').default
      }
    },
    '@vueuse/core': {
      useClipboard: () => ({ copy, isSupported: vue.ref(true) })
    }
  }
  const resources = load(fields + 'use-resources', mocks)
  mocks['./use-resources'] = resources
  mocks['.'] = {
    ...resources,
    ...load(fields + 'use-main-jar', mocks),
    useCustomParams: () => [],
    useDatasource: () => [],
    useDeployMode: () => ({}),
    useNamespace: () => ({}),
    useYarnQueue: () => ({}),
    useDriverCores: () => ({}),
    useDriverMemory: () => ({}),
    useExecutorNumber: () => ({}),
    useExecutorMemory: () => ({}),
    useExecutorCores: () => ({})
  }
  return {
    ...resources,
    fields: (file, name, model) =>
      load(fields + 'use-' + file, mocks)['use' + name](model, 123),
    mount: () => Promise.all(mounted.splice(0).map((fn) => fn()))
  }
}

test('validation waits for a pending request and retains the selection', async () => {
  let resolve
  const pending = new Promise((done) => {
    resolve = done
  })
  const form = picker(() => pending)
  const selected = [job]
  const field = form.useResources({ resourceList: selected })
  const mounted = form.mount()
  const validation = field.validate.validator(null, selected)
  assert.equal(field.props.loading.value, true)
  assert.deepEqual(selected, [job])
  resolve(listing())
  await Promise.all([mounted, validation])
  assert.equal(field.props.loading.value, false)
  assert.deepEqual(selected, [job])
})

test('failure is retryable and only a successful empty listing marks files missing', async () => {
  let calls = 0
  const form = picker(async () => {
    if (++calls === 1) throw new Error('offline')
    return []
  })
  const selected = [job]
  const field = form.useResources({ resourceList: selected })
  const mounted = form.mount()
  await assert.rejects(
    field.validate.validator(null, selected),
    /request_failed/
  )
  await mounted
  assert.equal(field.props.loading.value, false)
  assert.deepEqual(selected, [job])
  assert.deepEqual(field.options.value, [])
  field.props.onUpdateShow(true)
  await assert.rejects(
    field.validate.validator(null, selected),
    /useless_resources_tips/
  )
  assert.equal(calls, 2)
  assert.equal(field.options.value[0].disabled, true)
  assert.deepEqual(selected, [job])
})

test('resource tags include the tenant and copy only the relative path', async () => {
  let copied
  const form = picker(listing, (name) => {
    copied = name
  })
  const field = form.useResources({})
  await form.mount()
  const [empty, scripts] = field.options.value[0].children
  assert.equal(empty[field.props.disabledField || 'disabled'], true)
  const tag = field.props['render-tag']({ option: scripts.children[0] })
  assert.equal(tag.children.default(), '[tenantA] scripts/job.sh')
  await tag.children.avatar().props.onClick({ stopPropagation() {} })
  assert.equal(copied, 'scripts/job.sh')
})

const revoked = '/revoked/resources/old.sql'

test('single-file pickers expose revoked files before checking the limit', async () => {
  for (const [file, name, config] of [
    [
      'sea-tunnel',
      'SeaTunnel',
      { useCustom: false, startupScript: 'seatunnel.sh' }
    ],
    ['spark', 'Spark', { programType: 'SQL', sqlExecutionType: 'FILE' }],
    ['hive-cli', 'HiveCli', { hiveCliTaskExecutionType: 'FILE' }]
  ]) {
    const form = picker(listing)
    const model = vue.reactive({ ...config, resourceList: [revoked] })
    const field = form
      .fields(file, name, model)
      .find((item) => item.field === 'resourceList')
    await form.mount()
    const validate = () => field.validate.validator(null, model.resourceList)
    assert.ok(
      field.options.value.some((x) => x.disabled && x.fullName === revoked),
      name
    )
    model.resourceList.push(job)
    await assert.rejects(validate(), /useless_resources_tips/)
    model.resourceList.splice(0, 1)
    await validate()
    assert.deepEqual([...model.resourceList], [job])
    assert.equal(field.options.value.length, 1)
    model.resourceList.push(job)
    await assert.rejects(validate(), /resources_limit_tips/)
  }
})

test('an empty new task shows a failed listing and can retry', async () => {
  let calls = 0
  const form = picker(async () => {
    if (++calls === 1) throw new Error('offline')
    return listing()
  })
  const field = vue.reactive(form.useResources({}))
  await form.mount()
  assert.match(field.props.placeholder, /request_failed/)
  assert.match(field.slots.empty(), /request_failed/)
  field.props.onUpdateShow(true)
  await field.validate.validator(null, [job])
  assert.equal(calls, 2)
  assert.equal(field.props.placeholder, 'project.node.resources_tips')
  assert.equal(field.options.length, 1)
})

test('DataX allows manual removal of a stale JSON dependency in datasource mode', async () => {
  const model = vue.reactive(
    formatModel({
      taskType: 'DATAX',
      taskParams: {
        customConfig: 0,
        resourceList: files('old.json', 'scripts/job.sh')
      }
    })
  )
  const form = picker(listing)
  const field = form
    .fields('datax', 'DataX', model)
    .find((item) => item.field === 'resourceList')
  await form.mount()
  assert.equal(vue.unref(field.span), 24)
  assert.deepEqual([...model.resourceList], [root + '/old.json', job])
  await assert.rejects(
    field.validate.validator(null, model.resourceList),
    /old.json/
  )
  model.resourceList = [job]
  await field.validate.validator(null, model.resourceList)
  assert.deepEqual(
    formatParams(model).taskDefinitionJsonObj.taskParams.resourceList,
    files('scripts/job.sh')
  )
})

test('DataX keeps datasource dependencies after a round trip through custom mode', async () => {
  const model = vue.reactive(
    formatModel({
      taskType: 'DATAX',
      taskParams: {
        customConfig: 0,
        resourceList: files('aux.json', 'core-site.xml')
      }
    })
  )
  const form = picker(() => [])
  form.fields('datax', 'DataX', model)
  await form.mount()
  model.customConfig = true
  await vue.nextTick()
  model.customConfig = false
  await vue.nextTick()
  const saved = formatParams(model).taskDefinitionJsonObj.taskParams
  const reopened = formatModel({ taskType: 'DATAX', taskParams: saved })
  assert.deepEqual(reopened.resourceList, [
    root + '/aux.json',
    root + '/core-site.xml'
  ])
})

test('loading a saved custom DataX job does not mark it as a datasource dependency', async () => {
  const initializing = vue.ref(true)
  const form = picker(() => [], undefined, initializing)
  const model = vue.reactive({ taskType: 'DATAX', customConfig: false })
  form.fields('datax', 'DataX', model)
  await form.mount()
  model.customConfig = true
  model.resourceList = [root + '/job.json']
  await vue.nextTick()
  initializing.value = false
  model.customConfig = false
  await vue.nextTick()
  assert.deepEqual(model.resourceList, [])
})

test('DataX removes only a file used as the custom job on switching modes', async () => {
  const jobFile = root + '/job.JSON'
  const xml = root + '/core-site.xml'
  for (const [json, selected, expected, error] of [
    [undefined, [jobFile, xml], [xml]],
    ['{\n }', [jobFile, xml], [xml]],
    ['{"job":{}}', [jobFile, xml], [jobFile, xml]],
    ['{', [jobFile], [jobFile], 'project.node.json_format_tips'],
    [
      '',
      [jobFile, root + '/aux.json'],
      [jobFile, root + '/aux.json'],
      'project.node.datax_custom_json_resource_tips'
    ]
  ]) {
    const model = vue.reactive({
      taskType: 'DATAX',
      customConfig: true,
      json,
      resourceList: selected
    })
    const form = picker(() => [])
    const editor = form
      .fields('datax', 'DataX', model)
      .find((item) => item.field === 'json')
    await form.mount()
    assert.equal(editor.validate.validator()?.message, error)
    model.customConfig = false
    await vue.nextTick()
    assert.deepEqual([...model.resourceList], expected)
  }
})

const jarForms = [
  ['java', 'Java', { taskType: 'JAVA', runType: 'FAT_JAR' }],
  ['java', 'Java', { taskType: 'JAVA', runType: 'NORMAL_JAR' }],
  ['spark', 'Spark', { taskType: 'SPARK' }],
  ['flink', 'Flink', { taskType: 'FLINK' }],
  ['flink', 'Flink', { taskType: 'FLINK_STREAM' }],
  ['mr', 'Mr', { taskType: 'MR' }]
]

test('JAR and dependency pickers share one listing per form and reload grants on reopen', async () => {
  for (const [file, name, config] of jarForms) {
    const requests = []
    const form = picker(({ projectCode }) => {
      requests.push(projectCode)
      return requests.length === 1 ? listing() : []
    })
    for (const count of [1, 0]) {
      const model = vue.reactive({ ...config, programType: 'JAVA' })
      const items = form
        .fields(file, name, model)
        .filter((item) => item.type === 'tree-select')
      await form.mount()
      assert.deepEqual(
        items.map((item) => item.options.value.length),
        [count, count],
        config.taskType
      )
      if (file === 'java') model.runType = 'NORMAL_JAR'
      else model.programType = 'PYTHON'
      await vue.nextTick()
    }
    assert.deepEqual(requests, [123, 123], config.taskType)
  }
})

test('active main packages and SQL files validate deleted and revoked paths', async () => {
  for (const [file, name, config] of [
    ...jarForms,
    ['sql', 'Sql', { sqlSource: 'FILE' }]
  ]) {
    const key = file === 'sql' ? 'sqlResource' : 'mainJar'
    const model = vue.reactive({
      ...config,
      programType: 'JAVA',
      [key]: revoked
    })
    const form = picker(listing)
    const field = form
      .fields(file, name, model)
      .find((item) => item.field === key)
    await form.mount()
    for (const path of [revoked, root + '/deleted.jar']) {
      model[key] = path
      assert.ok(
        field.options.value.some((x) => x.disabled && x.name.includes(path)),
        name
      )
      await assert.rejects(
        field.validate.validator(null, path),
        /useless_resources_tips/
      )
      assert.equal(model[key], path)
    }
    model[key] = job
    await field.validate.validator(null, job)
    assert.equal(field.options.value.length, 1)
    if (file === 'sql' || file === 'spark' || file === 'flink') {
      model.sqlSource = 'SCRIPT'
      model.programType = 'SQL'
      await field.validate.validator(null, revoked)
    }
  }
})

test('SQL and JAR pickers preserve selections through a failed load and retry', async () => {
  for (const [file, name, key] of [
    ['sql', 'Sql', 'sqlResource'],
    ['java', 'Java', 'mainJar']
  ]) {
    let reject
    let calls = 0
    const form = picker(() => {
      if (++calls === 1)
        return new Promise((_, fail) => {
          reject = fail
        })
      return listing()
    })
    const model = vue.reactive({
      [key]: job,
      sqlSource: 'FILE',
      runType: 'FAT_JAR'
    })
    const field = form
      .fields(file, name, model)
      .find((item) => item.field === key)
    const mounted = form.mount()
    const validation = field.validate.validator(null, model[key])
    assert.equal(field.props.loading.value, true)
    assert.equal(field.options.value.length, 0)
    reject(new Error('timeout'))
    await assert.rejects(validation, /request_failed/)
    await mounted
    assert.equal(model[key], job)
    assert.equal(field.options.value.length, 0)
    field.props.onUpdateShow(true)
    await field.validate.validator(null, model[key])
    assert.equal(calls, 2)
    assert.equal(model[key], job)
  }
})

test('flattened files use relative paths without repeating real directory names', async () => {
  const names = ['dev/job.sql', 'prod/job.sql']
  const form = picker(() => [
    directory(
      'tenantA',
      root,
      names.map((currentDir) => ({
        currentDir,
        fullName: root + '/' + currentDir,
        name: 'job.sql',
        dirctory: false,
        children: []
      }))
    )
  ])
  const field = form
    .fields('sql', 'Sql', { sqlSource: 'FILE' })
    .find((item) => item.field === 'sqlResource')
  await form.mount()
  const options = field.options.value[0].children
  assert.deepEqual(
    options.map((item) => item.name),
    names
  )
  for (const option of options)
    await field.validate.validator(null, option.fullName)
  const nested = picker(listing)
  const deps = nested.useResources({})
  await nested.mount()
  assert.equal(deps.options.value[0].children[1].children[0].name, 'job.sh')
})

tests.catch((error) => {
  console.error(error)
  process.exitCode = 1
})
