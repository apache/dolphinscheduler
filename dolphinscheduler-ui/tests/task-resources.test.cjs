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
function load(file, mocks = {}) {
  const source = fs.readFileSync(
    path.join(__dirname, '../src', file + '.ts'),
    'utf8'
  )
  const { outputText } = ts.transpileModule(source, {
    compilerOptions: {
      module: ts.ModuleKind.CommonJS,
      target: ts.ScriptTarget.ES2020
    }
  })
  const exports = {}
  new Function('exports', 'require', 'window', outputText)(
    exports,
    (id) => mocks[id] || require(id),
    { $message: { success() {} } }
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

test('inline SeaTunnel drops the former config file', () => {
  const task = { useCustom: false, resourceList: files('job.conf') }
  assert.deepEqual(edit('SEATUNNEL', task).resourceList, task.resourceList)
  assert.deepEqual(
    edit('SEATUNNEL', task, { useCustom: true }).resourceList,
    []
  )
})

test('DataX datasource mode drops only the custom job definition', () => {
  const task = {
    customConfig: 1,
    resourceList: files('hdfs.keytab', 'job.JSON', 'core-site.xml')
  }
  assert.deepEqual(edit('DATAX', task).resourceList, task.resourceList)
  assert.deepEqual(
    edit('DATAX', task, { customConfig: false }).resourceList,
    files('hdfs.keytab', 'core-site.xml')
  )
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

function picker(queryResourceList, copy) {
  const mounted = []
  const mocks = {
    vue: { ...vue, onMounted: (fn) => mounted.push(fn) },
    'vue-i18n': { useI18n: () => ({ t: (key) => key }) },
    './use-resource-project': { useResourceProject: () => 123 },
    '@/service/modules/resources': { queryResourceList },
    '@/utils': {
      default: { removeUselessChildren: load('utils/tree-format').default }
    },
    '@vueuse/core': {
      useClipboard: () => ({ copy, isSupported: vue.ref(true) })
    }
  }
  const resources = load(fields + 'use-resources', mocks)
  return {
    ...resources,
    mocks,
    mount: () => Promise.all(mounted.splice(0).map((fn) => fn()))
  }
}

test('validation waits for a pending request and retains the selection', async () => {
  let resolve
  const pending = new Promise((done) => {
    resolve = done
  })
  const form = picker(() => pending)
  const field = form.useResources()
  const selected = [job]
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
  const field = form.useResources()
  const selected = [job]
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
  const field = form.useResources()
  await form.mount()
  const [empty, scripts] = field.options.value[0].children
  assert.equal(empty[field.props.disabledField || 'disabled'], true)
  const tag = field.props['render-tag']({ option: scripts.children[0] })
  assert.equal(tag.children.default(), '[tenantA] scripts/job.sh')
  await tag.children.avatar().props.onClick({ stopPropagation() {} })
  assert.equal(copied, 'scripts/job.sh')
})

test('Java JAR and dependency pickers share one listing until the form closes', async () => {
  const requests = []
  const form = picker(({ projectCode }) => {
    requests.push(projectCode)
    return requests.length === 1 ? listing() : []
  })
  const { mocks } = form
  mocks['./use-resources'] = form
  mocks['.'] = {
    ...form,
    ...load(fields + 'use-java-task-main-jar', mocks),
    useCustomParams: () => []
  }
  mocks[
    '@/views/projects/task/components/node/fields/use-java-task-normal-jar'
  ] = load(fields + 'use-java-task-normal-jar', mocks)
  const { useJava } = load(fields + 'use-java', mocks)
  const open = async () => {
    const items = useJava({ runType: 'FAT_JAR' }).filter(
      (item) => item.type === 'tree-select'
    )
    await form.mount()
    assert.equal(items.length, 3)
    return items.map((item) => item.options.value.length)
  }
  assert.deepEqual(await open(), [1, 1, 1])
  assert.deepEqual(await open(), [0, 0, 0])
  assert.deepEqual(requests, [123, 123])
})

tests.catch((error) => {
  console.error(error)
  process.exitCode = 1
})
