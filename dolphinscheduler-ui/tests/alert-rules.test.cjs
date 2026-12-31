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

const assert = require('assert').strict
const fs = require('fs')
const path = require('path')
const vm = require('vm')
const ts = require('typescript')
const ui = path.join(__dirname, '..')
const calls = []
const axios = Object.fromEntries(
  ['get', 'post', 'put', 'patch', 'delete'].map((method) => [
    method,
    (...args) => {
      calls.push({ method, args })
      return Promise.resolve({})
    }
  ])
)
const source = (file) => fs.readFileSync(path.join(ui, file), 'utf8')
const cache = new Map()
function load(file) {
  const full = path.resolve(ui, file)
  if (cache.has(full)) return cache.get(full)
  const module = { exports: {} }
  const context = {
    module,
    exports: module.exports,
    require: (name) => {
      if (name === '@/service/service') return { axios }
      if (name === '@/utils') return { default: { mapping: () => ({}) } }
      const candidate = name.startsWith('@/')
        ? path.join(ui, 'src', name.slice(2))
        : path.resolve(path.dirname(full), name)
      return load(
        path.relative(
          ui,
          fs.existsSync(candidate + '.ts')
            ? candidate + '.ts'
            : path.join(candidate, 'index.ts')
        )
      )
    }
  }
  vm.runInNewContext(
    ts.transpileModule(
      fs
        .readFileSync(full, 'utf8')
        .replace(/import\.meta\.glob\([^\n]*\)/g, '({})'),
      {
        compilerOptions: {
          module: ts.ModuleKind.CommonJS,
          target: ts.ScriptTarget.ES2020
        }
      }
    ).outputText,
    context,
    { filename: full }
  )
  cache.set(full, module.exports)
  return module.exports
}
function declaration(file, name, bindings = {}) {
  const text = source(file)
  const parsed = ts.createSourceFile(
    file,
    text,
    ts.ScriptTarget.Latest,
    true,
    file.endsWith('tsx') ? ts.ScriptKind.TSX : ts.ScriptKind.TS
  )
  let found
  const visit = (node) => {
    if (ts.isVariableDeclaration(node) && node.name.getText(parsed) === name)
      found = node.initializer
    if (ts.isFunctionDeclaration(node) && node.name?.text === name) found = node
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  assert.ok(found, name)
  const context = { exports: {}, ...bindings }
  vm.runInNewContext(
    ts.transpileModule(
      `const ${name} = ${found
        .getText(parsed)
        .replace(/^export\s+/, '')}; exports.value = ${name}`,
      { compilerOptions: { target: ts.ScriptTarget.ES2020 } }
    ).outputText,
    context
  )
  return context.exports.value
}
function deferred() {
  let resolve
  let reject
  const promise = new Promise((ok, fail) => {
    resolve = ok
    reject = fail
  })
  return { promise, resolve, reject }
}
function requestFixture(file, names, pickCall, bindings) {
  const parsed = ts.createSourceFile(
    file,
    source(file),
    ts.ScriptTarget.Latest,
    true,
    ts.ScriptKind.TSX
  )
  const statements = []
  const visit = (node) => {
    if (
      ts.isVariableDeclaration(node) &&
      names.includes(node.name.getText(parsed))
    )
      statements.push('let ' + node.getText(parsed) + ';')
    if (ts.isCallExpression(node) && pickCall(node, parsed))
      statements.push(node.getText(parsed) + ';')
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  const context = { ...bindings, exports: {} }
  vm.runInNewContext(
    ts.transpileModule(
      statements.join('\n') +
        '\nObject.assign(exports, {' +
        names.join(',') +
        '});',
      {
        compilerOptions: { target: ts.ScriptTarget.ES2020 }
      }
    ).outputText,
    context
  )
  return context.exports
}
const plain = (value) => JSON.parse(JSON.stringify(value))
let passed = 0
const tests = []
function test(name, run) {
  tests.push({ name, run })
}
const helpers = load('src/service/modules/alert-rule/helpers.ts')
const variables = load('src/service/modules/alert-template/helpers.ts')
const raw = {
  id: 1,
  createUserId: 99,
  ruleName: 'retry',
  scopeType: 'WORKFLOW',
  projectCode: 10,
  workflowCodes: '[20,21]',
  eventTypes: '["TASK_RETRY"]',
  conditionConfig: '{"minRetryTimes":2}',
  channelTemplateOverrides: '{"7":3,"Email":4}',
  templateId: 3,
  alertGroupId: 2,
  enabled: true,
  severity: 'WARNING',
  description: null
}
test('parse all encoded rule fields into native values without mutating the response', () => {
  const before = JSON.stringify(raw)
  const row = helpers.parseAlertRule(raw)
  assert.deepEqual(plain(row.workflowCodes), [20, 21])
  assert.equal(row.eventTypes[0], 'TASK_RETRY')
  assert.equal(row.conditionConfig.minRetryTimes, 2)
  assert.equal(row.channelTemplateOverrides.Email, 4)
  assert.equal(JSON.stringify(raw), before)
})
test('nullable optional JSON fields remain nullable', () => {
  const row = helpers.parseAlertRule({
    ...raw,
    workflowCodes: null,
    conditionConfig: null,
    channelTemplateOverrides: null
  })
  assert.equal(row.workflowCodes, null)
  assert.deepEqual(plain(row.conditionConfig), {})
  assert.equal(row.channelTemplateOverrides, null)
})
test('malformed stored rule JSON fails visibly', () =>
  assert.throws(() =>
    helpers.parseAlertRule({ ...raw, eventTypes: 'not-json' })
  ))
test('incorrect JSON shapes fail visibly', () => {
  assert.throws(
    () => helpers.parseAlertRule({ ...raw, eventTypes: '{}' }),
    /Invalid alert rule/
  )
  assert.throws(
    () => helpers.parseAlertRule({ ...raw, conditionConfig: '[]' }),
    /Invalid alert rule/
  )
})
test('rule write payload is native JSON and excludes server-owned fields', () => {
  const payload = helpers.serializeAlertRule(helpers.parseAlertRule(raw))
  assert.deepEqual(plain(payload.workflowCodes), [20, 21])
  assert.equal(typeof payload.conditionConfig, 'object')
  assert.equal(payload.id, undefined)
  assert.equal(payload.createUserId, undefined)
  assert.equal(payload.channelTemplateOverrides['7'], 3)
})
test('zero, negative and absent thresholds do not constrain workflow events', () => {
  for (const threshold of [0, -1, null, undefined]) {
    const rule = {
      ...helpers.parseAlertRule(raw),
      eventTypes: ['WORKFLOW_INSTANCE_SUCCESS'],
      conditionConfig: {
        minRetryTimes: threshold,
        minDurationSeconds: threshold,
        workflowStates: ['SUCCESS']
      }
    }
    const payload = helpers.serializeAlertRule(rule)
    assert.ok(!Object.hasOwn(payload.conditionConfig, 'minRetryTimes'))
    assert.ok(!Object.hasOwn(payload.conditionConfig, 'minDurationSeconds'))
    assert.deepEqual(plain(payload.conditionConfig), {
      workflowStates: ['SUCCESS']
    })
    assert.equal(rule.conditionConfig.minRetryTimes, threshold)
    assert.equal(rule.conditionConfig.minDurationSeconds, threshold)
  }
})
test('positive thresholds remain in the serialized rule', () => {
  const payload = helpers.serializeAlertRule({
    ...helpers.parseAlertRule(raw),
    conditionConfig: { minRetryTimes: 2, minDurationSeconds: 30 }
  })
  assert.deepEqual(plain(payload.conditionConfig), {
    minRetryTimes: 2,
    minDurationSeconds: 30
  })
})
test('legacy threshold aliases survive parsing and serialization', () => {
  const rule = helpers.parseAlertRule({
    ...raw,
    conditionConfig: '{"retryTimes":2,"durationSeconds":30}'
  })
  assert.deepEqual(plain(rule.conditionConfig), {
    retryTimes: 2,
    durationSeconds: 30
  })
  assert.deepEqual(plain(helpers.serializeAlertRule(rule).conditionConfig), {
    retryTimes: 2,
    durationSeconds: 30
  })
})
test('scope changes explicitly clear irrelevant project/workflow identifiers', () => {
  const payload = helpers.serializeAlertRule({
    ...helpers.parseAlertRule(raw),
    scopeType: 'GLOBAL'
  })
  assert.equal(payload.projectCode, null)
  assert.equal(payload.workflowCodes, null)
})
test('explicit template and channel clear stays null in the request', () => {
  const payload = helpers.serializeAlertRule({
    ...helpers.parseAlertRule(raw),
    templateId: null,
    channelTemplateOverrides: null
  })
  assert.equal(payload.templateId, null)
  assert.equal(payload.channelTemplateOverrides, null)
})
test('effective-rule query omits absent workflow code', () => {
  assert.deepEqual(plain(helpers.effectiveRuleQuery(10)), { projectCode: 10 })
  assert.deepEqual(plain(helpers.effectiveRuleQuery(10, 20)), {
    projectCode: 10,
    workflowCode: 20
  })
  assert.equal(
    helpers.ruleSummary([{ ruleName: 'A' }, { ruleName: 'B' }]),
    'A, B'
  )
})
test('mutations respect global admin and project DEVELOP permission', () => {
  assert.equal(helpers.canMutateRule(false, 'GLOBAL', ['DEVELOP']), false)
  assert.equal(helpers.canMutateRule(false, 'PROJECT', ['VIEW']), false)
  assert.equal(helpers.canMutateRule(false, 'WORKFLOW', ['DEVELOP']), true)
  assert.equal(helpers.canMutateRule(true, 'GLOBAL', []), true)
})
const fields = [
  {
    key: 'taskName',
    label: 'Task name',
    description: 'Name',
    category: 'Task'
  },
  {
    key: 'workflowInstanceUrl',
    label: 'Workflow URL',
    description: 'Link',
    category: 'Workflow'
  }
]
test('autocomplete filters keys, labels and descriptions without changing the schema', () => {
  assert.equal(variables.filterVariables(fields, 'TASK')[0].key, 'taskName')
  assert.equal(
    variables.filterVariables(fields, '{{ workflow')[0].key,
    'workflowInstanceUrl'
  )
  assert.equal(fields.length, 2)
})
test('variable picker formats copy tokens and inserts at a cursor or replaces a selection', () => {
  assert.equal(
    variables.variableToken('workflowInstanceUrl'),
    '{{workflowInstanceUrl}}'
  )
  assert.deepEqual(plain(variables.insertVariable('Hello !', 'taskName', 6)), {
    value: 'Hello {{taskName}}!',
    cursor: 18
  })
  assert.equal(variables.insertVariable('abc', 'x', 1, 3).value, 'a{{x}}')
})
test('completion replaces an unfinished token including Monaco auto-closing braces', () => {
  const text = 'Hello {{ta}}'
  const token = variables.mustacheCompletion(text, text.indexOf('}}') + 1)
  assert.equal(token.search, 'ta')
  assert.equal(
    variables.insertVariable(
      text,
      'taskName',
      token.startColumn - 1,
      token.endColumn - 1
    ).value,
    'Hello {{taskName}}'
  )
  assert.equal(variables.mustacheCompletion('plain', 6), null)
})
test('channel plugin options use sorted unique registered names and disable existing overrides', () => {
  const registeredPlugins = {
    value: [
      { pluginName: 'Slack' },
      { pluginName: 'Email' },
      { pluginName: 'Email' }
    ]
  }
  const channelKeys = { value: ['123', 'Email'] }
  const options = declaration(
    'src/views/security/alarm-rule-manage/editor.tsx',
    'pluginOptions',
    {
      registeredPlugins,
      channelKeys,
      computed: (get) => ({
        get value() {
          return get()
        }
      })
    }
  )
  assert.deepEqual(plain(options.value), [
    { label: 'Email', value: 'Email', disabled: true },
    { label: 'Slack', value: 'Slack', disabled: false }
  ])
  channelKeys.value.push('Slack')
  assert.ok(options.value.every((option) => option.disabled))
  registeredPlugins.value = []
  assert.deepEqual(plain(options.value), [])
})
test('channel override addition uses a searchable select without free-text creation', () => {
  const file = 'src/views/security/alarm-rule-manage/editor.tsx'
  const parsed = ts.createSourceFile(
    file,
    source(file),
    ts.ScriptTarget.Latest,
    true,
    ts.ScriptKind.TSX
  )
  let control
  let addHandler
  const visit = (node) => {
    if (
      ts.isJsxSelfClosingElement(node) &&
      node.attributes.properties.some(
        (attr) =>
          attr.name?.getText(parsed) === 'class' &&
          attr.initializer?.getText(parsed) === '{styles.channelName}'
      )
    )
      control = node
    if (
      ts.isJsxElement(node) &&
      node.openingElement.tagName.getText(parsed) === 'NButton' &&
      node.children.some(
        (child) =>
          ts.isJsxExpression(child) &&
          child.expression &&
          ts.isCallExpression(child.expression) &&
          child.expression.arguments[0]?.text === 'alerts.add_override'
      )
    ) {
      addHandler = node.openingElement.attributes.properties.find(
        (attr) => attr.name?.getText(parsed) === 'onClick'
      ).initializer.expression
    }
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  assert.equal(control.tagName.getText(parsed), 'NSelect')
  const attrs = control.attributes.properties.map((attr) =>
    attr.name?.getText(parsed)
  )
  assert.ok(attrs.includes('filterable'))
  assert.ok(attrs.includes('clearable'))
  assert.ok(!attrs.includes('tag'))
  const channelName = { value: 'arbitrary' }
  const selectedPlugin = { value: undefined }
  const extraChannels = { value: [] }
  const props = { readOnly: false }
  const context = {
    exports: {},
    props,
    channelName,
    selectedPlugin,
    extraChannels
  }
  vm.runInNewContext(
    ts.transpileModule(`exports.add = ${addHandler.getText(parsed)}`, {
      compilerOptions: { target: ts.ScriptTarget.ES2020 }
    }).outputText,
    context
  )
  context.exports.add()
  assert.deepEqual(extraChannels.value, [])
  selectedPlugin.value = { value: 'Email', disabled: true }
  context.exports.add()
  assert.deepEqual(extraChannels.value, [])
  selectedPlugin.value = { value: 'Email', disabled: false }
  props.readOnly = true
  context.exports.add()
  assert.deepEqual(extraChannels.value, [])
  props.readOnly = false
  context.exports.add()
  assert.deepEqual(extraChannels.value, ['Email'])
  assert.equal(channelName.value, null)
})
test('all four formats have the correct Monaco language', () =>
  assert.deepEqual(
    ['HTML', 'MARKDOWN', 'TEXT', 'JSON'].map(variables.editorLanguage),
    ['html', 'markdown', 'plaintext', 'json']
  ))
test('HTML preview document denies script and external resource execution', () => {
  const html = variables.safePreviewDocument('<script>alert(1)</script>')
  assert.match(html, /default-src 'none'/)
  assert.ok(html.includes('no-referrer'))
  const parsed = ts.createSourceFile(
    'preview.tsx',
    source('src/components/alert-preview/index.tsx'),
    ts.ScriptTarget.Latest,
    true,
    ts.ScriptKind.TSX
  )
  let sandbox
  const visit = (node) => {
    if (
      ts.isJsxSelfClosingElement(node) &&
      node.tagName.getText(parsed) === 'iframe'
    )
      sandbox = node.attributes.properties.find(
        (item) => item.name?.getText(parsed) === 'sandbox'
      )
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  assert.equal(sandbox.initializer.text, '')
})
test('workflow starts remove old routing and supply only the neutral required legacy field', () => {
  const old = {
    name: 'wf',
    warningType: 'ALL',
    warningGroupId: 8,
    alertGroups: 8
  }
  const payload = helpers.workflowStartPayload(old)
  assert.deepEqual(plain(payload), { name: 'wf', warningType: 'NONE' })
  assert.equal(old.warningGroupId, 8)
})
test('project preference saves discard persisted legacy notification bindings', () =>
  assert.deepEqual(
    plain(
      helpers.withoutLegacyAlerts({
        workerGroup: 'default',
        warningType: 'ALL',
        warningGroupId: 8,
        alertGroups: 8
      })
    ),
    { workerGroup: 'default' }
  ))
test('SQL result alerts keep the emission switch and show rule status without inline routing', () => {
  const file = 'src/views/projects/task/components/node/fields/use-sql-type.ts'
  const { reactive, computed, h } = require('vue')
  const indicator = { name: 'AlertRulesIndicator' }
  const model = reactive({ sqlType: '0', sendEmail: false })
  const useSqlType = declaration(file, 'useSqlType', {
    computed,
    h,
    styles: {},
    AlertRulesIndicator: indicator,
    useI18n: () => ({ t: (key) => key }),
    useRoute: () => ({ name: 'task-definition', params: {} }),
    inject: () => undefined,
    unref: require('vue').unref,
    DISPLAY_ROWS: declaration(file, 'DISPLAY_ROWS')
  })
  const fields = useSqlType(model, 123).map((field) =>
    typeof field === 'function' ? field() : field
  )
  assert.equal(
    fields.find((field) => field.field === 'sendEmail').type,
    'switch'
  )
  assert.ok(!fields.some((field) => ['title', 'groupId'].includes(field.field)))
  const status = fields.find((field) => field.field === 'sqlAlertRules')
  assert.equal(status.widget.type, indicator)
  assert.equal(status.widget.props.projectCode, 123)
  assert.equal(status.span.value, 0)
  model.sendEmail = true
  assert.equal(status.span.value, 24)
  model.sqlType = '1'
  assert.equal(status.span.value, 0)
  assert.ok(!source(file).includes('listAlertGroupById'))
})
test('SQL result indicator includes the current workflow and updates with editor context', () => {
  const file = 'src/views/projects/task/components/node/fields/use-sql-type.ts'
  const { reactive, computed, h, ref, unref } = require('vue')
  const route = reactive({
    name: 'workflow-definition-detail',
    params: { code: '200' }
  })
  const model = reactive({ sqlType: '0', sendEmail: true })
  const context = ref({ definition: undefined })
  const indicator = { name: 'AlertRulesIndicator' }
  const useSqlType = declaration(file, 'useSqlType', {
    computed,
    h,
    unref,
    inject: () => context,
    styles: {},
    AlertRulesIndicator: indicator,
    useI18n: () => ({ t: (key) => key }),
    useRoute: () => route,
    DISPLAY_ROWS: declaration(file, 'DISPLAY_ROWS')
  })
  const field = useSqlType(model, 123).find(
    (field) => typeof field === 'function'
  )
  const query = () => {
    const status = field()
    assert.equal(status.widget.type, indicator)
    return helpers.effectiveRuleQuery(
      status.widget.props.projectCode,
      status.widget.props.workflowCode
    )
  }
  assert.deepEqual(plain(query()), { projectCode: 123, workflowCode: 200 })
  route.name = 'workflow-definition-version-detail'
  route.params.code = '201'
  assert.deepEqual(plain(query()), { projectCode: 123, workflowCode: 201 })
  model.workflowDefinitionCode = 300
  assert.equal(field().widget.props.workflowCode, 300)
  delete model.workflowDefinitionCode
  route.name = 'task-definition-detail'
  route.params.code = '999'
  model.workflowName = 400
  assert.equal(field().widget.props.workflowCode, 400)
  model.workflowName = 401
  assert.equal(field().widget.props.workflowCode, 401)
  delete model.workflowName
  model.workflowDefinitionName = 500
  assert.equal(field().widget.props.workflowCode, 500)
  delete model.workflowDefinitionName
  assert.deepEqual(plain(query()), { projectCode: 123 })
  assert.ok(!Object.hasOwn(field().widget.props, 'workflowCode'))
  route.name = 'workflow-instance-detail'
  context.value.definition = ref({ workflowDefinition: { code: 600 } })
  assert.equal(field().widget.props.workflowCode, 600)
  context.value.definition = ref({ workflowDefinition: { code: 601 } })
  assert.equal(field().widget.props.workflowCode, 601)
  context.value.definition = undefined
  assert.ok(!Object.hasOwn(field().widget.props, 'workflowCode'))
  route.name = 'workflow-definition-create'
  assert.ok(!Object.hasOwn(field().widget.props, 'workflowCode'))
  route.name = 'workflow-definition-detail'
  for (const code of ['', 'invalid', '0', '-1', '1.5', undefined]) {
    route.params.code = code
    assert.ok(!Object.hasOwn(field().widget.props, 'workflowCode'))
    assert.deepEqual(plain(query()), { projectCode: 123 })
  }
})
test('timeout indicator uses the containing workflow rather than a sub-workflow target', () => {
  const file =
    'src/views/projects/task/components/node/fields/use-timeout-alarm.ts'
  const { reactive, computed, h, ref, unref } = require('vue')
  const context = ref({
    definition: ref({ workflowDefinition: { code: 600 } })
  })
  const route = reactive({
    name: 'workflow-instance-detail',
    params: { projectCode: '123', id: '999' }
  })
  const model = reactive({
    taskType: 'SUB_WORKFLOW',
    workflowDefinitionCode: 700,
    timeoutFlag: false
  })
  const useTimeoutAlarm = declaration(file, 'useTimeoutAlarm', {
    computed,
    h,
    ref,
    unref,
    inject: () => context,
    useRoute: () => route,
    AlertRulesIndicator: {},
    NSwitch: {},
    timeoutStrategy: helpers.timeoutStrategy,
    useI18n: () => ({ t: (key) => key })
  })
  const field = useTimeoutAlarm(model).find(
    (field) => typeof field === 'function' && field().field === 'alertRules'
  )
  assert.equal(field().widget.props.workflowCode, 600)
  context.value.definition = undefined
  delete model.workflowDefinitionCode
  assert.ok(!Object.hasOwn(field().widget.props, 'workflowCode'))
  route.name = 'workflow-definition-detail'
  route.params.code = '601'
  assert.equal(field().widget.props.workflowCode, 601)
})
test('alert rule indicator refetches workflow-scoped rules when workflow context changes', async () => {
  const file = 'src/components/alert-rules-indicator/index.tsx'
  const props = { projectCode: 123, workflowCode: 200 }
  const rules = { value: [] }
  const error = { value: '' }
  const calls = []
  let handler
  let dependencies
  requestFixture(
    file,
    ['request'],
    (node, parsed) => node.expression.getText(parsed) === 'watch',
    {
      props,
      rules,
      error,
      watch: (source, callback, options) => {
        dependencies = source
        handler = callback
        assert.equal(options.immediate, true)
      },
      effectiveAlertRules: async (projectCode, workflowCode) => {
        calls.push(plain(helpers.effectiveRuleQuery(projectCode, workflowCode)))
        return [{ ruleName: 'Migrated SQL TASK_RESULT', scopeType: 'WORKFLOW' }]
      }
    }
  )
  assert.deepEqual(plain(dependencies()), [123, 200])
  await handler()
  assert.equal(rules.value[0].scopeType, 'WORKFLOW')
  props.workflowCode = 201
  assert.deepEqual(plain(dependencies()), [123, 201])
  await handler()
  props.workflowCode = undefined
  await handler()
  assert.deepEqual(calls, [
    { projectCode: 123, workflowCode: 200 },
    { projectCode: 123, workflowCode: 201 },
    { projectCode: 123 }
  ])
})
test('SQL task saves preserve only enabled dynamic legacy titles and never group routing', () => {
  const file = 'src/views/projects/task/components/node/format-data.ts'
  const formatParams = declaration(file, 'formatParams', {
    ref: require('vue').ref,
    timeoutStrategy: helpers.timeoutStrategy
  })
  const formatModel = declaration(file, 'formatModel', {
    omit: require('lodash').omit
  })
  for (const old of [{}, { title: 'Old title', groupId: '5' }]) {
    const model = formatModel({
      taskType: 'SQL',
      taskParams: { sql: 'select 1', sqlType: '0', sendEmail: true, ...old }
    })
    const saved = formatParams(model).taskDefinitionJsonObj.taskParams
    assert.equal(saved.sendEmail, true)
    assert.equal(saved.sql, 'select 1')
    assert.ok(!Object.hasOwn(saved, 'title'))
    assert.ok(!Object.hasOwn(saved, 'groupId'))
  }
  for (const title of ['Report ${bizdate}', 'Report $[yyyyMMdd]']) {
    const model = formatModel({
      name: 'Legacy report',
      taskType: 'SQL',
      taskParams: {
        sql: 'select 1',
        sqlType: '0',
        sendEmail: true,
        title,
        groupId: '5'
      }
    })
    model.description = 'An unrelated edit'
    const saved = formatParams(model).taskDefinitionJsonObj.taskParams
    assert.equal(saved.title, title)
    assert.equal(saved.sendEmail, true)
    assert.ok(!Object.hasOwn(saved, 'groupId'))
    model.sendEmail = false
    const disabled = formatParams(model).taskDefinitionJsonObj.taskParams
    assert.equal(disabled.sendEmail, false)
    assert.ok(!Object.hasOwn(disabled, 'title'))
    assert.ok(!Object.hasOwn(disabled, 'groupId'))
  }
})
test('task timeout strategy preserves termination independently from notification rules', () => {
  assert.equal(helpers.timeoutStrategy(true), 'FAILED')
  assert.equal(helpers.timeoutStrategy(false), 'WARN')
})
test('dry-run uses accepted event fields and timestamps so duration is derived by the backend', () => {
  const event = helpers.buildDryRunContext(
    {
      alertType: 'TASK_RETRY',
      projectCode: 10,
      workflowCode: 20,
      taskCode: 30,
      taskType: 'SHELL',
      retryTimes: 2,
      duration: 60,
      workflowState: 'RUNNING_EXECUTION'
    },
    1000000
  )
  assert.equal(event.workflowDefinitionCode, 20)
  assert.equal(event.taskEndTime - event.taskStartTime, 60000)
  assert.equal(event.taskInstanceId, 1)
  assert.equal(event.retryTimes, 2)
  assert.equal(event.duration, undefined)
})
test('dry-run entity and enum controls only offer searchable registered options', () => {
  const file = 'src/views/security/alarm-rule-manage/dry-run.tsx'
  const parsed = ts.createSourceFile(
    file,
    source(file),
    ts.ScriptTarget.Latest,
    true,
    ts.ScriptKind.TSX
  )
  const controls = new Map()
  const visit = (node) => {
    if (ts.isJsxSelfClosingElement(node)) {
      const value = node.attributes.properties.find(
        (attr) => attr.name?.getText(parsed) === 'value'
      )
      if (value) controls.set(value.initializer.getText(parsed), node)
    }
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  for (const value of [
    '{form.projectCode}',
    '{form.workflowCode}',
    '{form.taskCode}',
    '{form.taskType || null}',
    '{form.workflowState || null}'
  ]) {
    const control = controls.get(value)
    assert.equal(control.tagName.getText(parsed), 'NSelect')
    const attrs = control.attributes.properties.map((attr) =>
      attr.name?.getText(parsed)
    )
    assert.ok(attrs.includes('filterable'))
    assert.ok(attrs.includes('clearable'))
    assert.ok(!attrs.includes('tag'))
  }
})
test('editor and dry-run share task types and workflow states, and task options include names', () => {
  const file = 'src/service/modules/alert-rule/types.ts'
  const states = declaration(file, 'alertWorkflowStateOptions')
  for (const value of [
    'RUNNING_EXECUTION',
    'SUCCESS',
    'FAILURE',
    'STOP',
    'PAUSE',
    'SERIAL_WAIT'
  ])
    assert.ok(states.some((option) => option.value === value))
  const types = declaration(file, 'alertTaskTypeOptions', {
    TASK_TYPES_MAP: { SHELL: {}, SQL: {} }
  })
  assert.deepEqual(plain(types), [
    { label: 'SHELL', value: 'SHELL' },
    { label: 'SQL', value: 'SQL' }
  ])
  for (const view of ['editor', 'dry-run']) {
    const text = source(`src/views/security/alarm-rule-manage/${view}.tsx`)
    assert.ok(text.includes('options={alertTaskTypeOptions}'))
    assert.ok(text.includes('options={alertWorkflowStateOptions}'))
  }
  const options = declaration(
    'src/views/security/alarm-rule-manage/dry-run.tsx',
    'taskOptions',
    {
      tasks: { value: [{ name: 'Load data', code: 123, taskType: 'SQL' }] },
      computed: (get) => ({ value: get() })
    }
  )
  assert.deepEqual(plain(options.value), [
    { label: 'Load data (#123)', value: 123 }
  ])
})
test('schedule payload keeps scheduling and execution controls without inline routing', () => {
  const build = declaration(
    'src/views/projects/workflow/definition/components/use-modal.ts',
    'getTimingData',
    {
      state: {
        timingForm: {
          startEndTime: [0, 60000],
          crontab: '0 0 * * * ?',
          timezoneId: 'UTC',
          missedFirePolicy: 'SKIP_MISSED',
          failureStrategy: 'END',
          workflowInstancePriority: 'MEDIUM',
          workerGroup: 'default',
          tenantCode: 'tenant',
          environmentCode: 1,
          warningType: 'ALL',
          warningGroupId: 5
        }
      },
      format: require('date-fns').format,
      parseTime: (value) => new Date(value)
    }
  )
  const payload = build()
  assert.equal(payload.warningType, undefined)
  assert.equal(payload.warningGroupId, undefined)
  assert.equal(JSON.parse(payload.schedule).crontab, '0 0 * * * ?')
  assert.equal(payload.failureStrategy, 'END')
})
test('opening Create after Edit clears the previous rule ID and defaults thresholds to zero', () => {
  const initial = declaration(
    'src/views/security/alarm-rule-manage/editor.tsx',
    'initial',
    { props: { projectCode: 10 }, admin: { value: false } }
  )
  const form = { id: 999 }
  Object.assign(form, initial())
  assert.equal(form.id, undefined)
  assert.equal(form.projectCode, 10)
  assert.equal(form.scopeType, 'PROJECT')
  assert.equal(form.conditionConfig.minRetryTimes, 0)
  assert.equal(form.conditionConfig.minDurationSeconds, 0)
  assert.deepEqual(plain(helpers.serializeAlertRule(form).conditionConfig), {})
})
test('template REST mutations send JSON through the form-encoding axios wrapper', () => {
  const api = load('src/service/modules/alert-template/index.ts')
  api.createAlertTemplate({
    templateName: 'T',
    alertType: 'TASK_RETRY',
    formatType: 'TEXT',
    titleTemplate: 'Hi',
    contentTemplate: '{{taskName}}'
  })
  const call = calls.pop()
  assert.equal(call.method, 'post')
  assert.equal(call.args[0], '/alert-templates')
  assert.equal(typeof call.args[1], 'string')
  assert.equal(JSON.parse(call.args[1]).templateName, 'T')
  assert.equal(call.args[2].headers['Content-Type'], 'application/json')
})
test('rule toggle and dry-run use PATCH / JSON POST with correct endpoints', () => {
  const api = load('src/service/modules/alert-rule/index.ts')
  api.toggleAlertRule(1, false)
  let call = calls.pop()
  assert.equal(call.method, 'patch')
  assert.equal(call.args[0], '/alert-rules/1/toggle')
  assert.deepEqual(JSON.parse(call.args[1]), { enabled: false })
  api.dryRunAlertRules({ alertType: 'TASK_RETRY' })
  call = calls.pop()
  assert.equal(call.args[0], '/alert-rules/dry-run')
  assert.equal(JSON.parse(call.args[1]).alertType, 'TASK_RETRY')
})
test('nine active events include retry and exclude historical fault-tolerance warning', () => {
  const types = load('src/service/modules/alert-template/types.ts')
  assert.equal(types.alertTypes.length, 9)
  assert.ok(types.alertTypes.includes('TASK_RETRY'))
  assert.ok(!types.alertTypes.includes('FAULT_TOLERANCE_WARNING'))
})
test('public template and rule routes remain available to regular authenticated users', () => {
  const routes = load('src/router/modules/security.ts').default
  for (const name of ['alarm-template-manage', 'alarm-rule-manage']) {
    const route = routes.children.find((item) => item.name === name)
    assert.ok(route)
    assert.deepEqual(plain(route.meta.auth), [])
  }
  const project = load('src/router/modules/projects.ts').default.children.find(
    (item) => item.name === 'project-alert-rules'
  )
  assert.ok(project)
  assert.deepEqual(plain(project.meta.auth), [])
})
test('Security navigation keeps the admin tenant landing page and safely redirects regular users', async () => {
  const security = load('src/router/modules/security.ts').default
  assert.deepEqual(plain(security.redirect), { name: 'tenant-manage' })
  const tenant = security.children.find(
    (route) => route.name === 'tenant-manage'
  )
  const templates = security.children.find(
    (route) => route.name === 'alarm-template-manage'
  )
  assert.deepEqual(plain(tenant.meta.auth), ['ADMIN_USER'])
  assert.deepEqual(plain(templates.meta.auth), [])
  const file = 'src/router/index.ts'
  const parsed = ts.createSourceFile(
    file,
    source(file),
    ts.ScriptTarget.Latest,
    true
  )
  let callback
  const visit = (node) => {
    if (
      ts.isCallExpression(node) &&
      node.expression.getText(parsed) === 'router.beforeEach'
    )
      callback = node.arguments[0]
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  assert.ok(callback)
  const userStore = { getUserInfo: { userType: 'ADMIN_USER' } }
  const context = {
    exports: {},
    useUserStore: () => userStore,
    NProgress: { start: () => {}, done: () => {} }
  }
  vm.runInNewContext(
    ts.transpileModule('exports.guard = ' + callback.getText(parsed), {
      compilerOptions: { target: ts.ScriptTarget.ES2020 }
    }).outputText,
    context
  )
  const { createRouter, createMemoryHistory } = require('vue-router')
  const component = { render: () => null }
  for (const [role, name, path] of [
    ['ADMIN_USER', 'tenant-manage', '/security/tenant-manage'],
    ['GENERAL_USER', 'alarm-template-manage', '/security/alarm-template-manage']
  ]) {
    userStore.getUserInfo.userType = role
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        {
          ...security,
          component,
          children: security.children.map((route) => ({ ...route, component }))
        },
        { path: '/home', name: 'home', component }
      ]
    })
    router.beforeEach(context.exports.guard)
    await router.push('/security')
    assert.equal(router.currentRoute.value.name, name)
    assert.equal(router.currentRoute.value.path, path)
    // Visiting the public fallback again must finish without another redirect.
    await router.push('/security/alarm-template-manage')
    assert.equal(router.currentRoute.value.name, 'alarm-template-manage')
    await router.push('/security/tenant-manage')
    assert.equal(router.currentRoute.value.name, name)
  }
})
test('admin alert navigation follows instances and remains visible for regular users', () => {
  const file = 'src/layouts/content/use-dataList.ts'
  const text = source(file)
  const parsed = ts.createSourceFile(file, text, ts.ScriptTarget.Latest, true)
  const icons = {}
  for (const statement of parsed.statements)
    if (
      ts.isImportDeclaration(statement) &&
      statement.moduleSpecifier.text === '@vicons/antd'
    )
      for (const item of statement.importClause.namedBindings.elements)
        icons[item.name.text] = {}
  const userStore = { getUserInfo: { userType: 'GENERAL_USER' } }
  const change = declaration(file, 'changeMenuOption', {
    ...icons,
    route: { params: { projectCode: 10 }, query: {} },
    userStore,
    t: (key) => key,
    renderIcon: () => null
  })
  for (const role of ['GENERAL_USER', 'ADMIN_USER']) {
    userStore.getUserInfo.userType = role
    const state = {}
    change(state)
    const menu = state.menuOptions.find(
      (item) => item.key === 'security'
    ).children
    assert.ok(
      menu.some((item) => item.key === '/security/alarm-template-manage')
    )
    assert.ok(menu.some((item) => item.key === '/security/alarm-rule-manage'))
    if (role === 'ADMIN_USER') {
      const instanceIndex = menu.findIndex(
        (item) => item.key === '/security/alarm-instance-manage'
      )
      assert.ok(instanceIndex >= 0)
      assert.deepEqual(
        plain(
          menu
            .slice(instanceIndex + 1, instanceIndex + 3)
            .map((item) => item.key)
        ),
        ['/security/alarm-template-manage', '/security/alarm-rule-manage']
      )
    } else {
      assert.ok(
        !menu.some((item) => item.key === '/security/alarm-instance-manage')
      )
    }
  }
})
test('Markdown renders tables and formatting while raw HTML and script URLs stay text', () => {
  const file = 'src/components/alert-preview/index.tsx'
  const h = require('vue').h
  const inline = declaration(file, 'inline', { h, styles: {} })
  const render = declaration(file, 'markdown', { h, inline, styles: {} })
  const nodes = render(
    '# Example\n<script>alert(1)</script>\n| Name | Value |\n| --- | --- |\n| **task** | [unsafe](javascript:alert(1)) |'
  )
  const tags = []
  const strings = []
  const walk = (node) => {
    if (typeof node === 'string') {
      strings.push(node)
      return
    }
    tags.push(node.type)
    if (Array.isArray(node.children)) node.children.forEach(walk)
    else if (typeof node.children === 'string') strings.push(node.children)
  }
  nodes.forEach(walk)
  assert.ok(tags.includes('table'))
  assert.ok(tags.includes('strong'))
  assert.ok(!tags.includes('script'))
  assert.ok(!tags.includes('a'))
  assert.ok(strings.includes('<script>alert(1)</script>'))
})
test('Markdown tables respect escaped pipes and backslash parity', () => {
  const file = 'src/components/alert-preview/index.tsx'
  const h = require('vue').h
  const inline = declaration(file, 'inline', { h, styles: {} })
  const render = declaration(file, 'markdown', { h, inline, styles: {} })
  const source =
    '| Key | Value |\n| --- | --- |\n| taskName | a\\|b |\n| path | c\\\\ |\n| escaped | a\\\\\\|b |\n\nparagraph \\| literal'
  const nodes = render(source)
  const rows = nodes[0].children[1].children
  assert.equal(rows.length, 3)
  for (const row of rows) assert.equal(row.children.length, 2)
  assert.equal(rows[0].children[1].children.join(''), 'a|b')
  assert.equal(rows[1].children[1].children.join(''), 'c\\')
  assert.equal(rows[2].children[1].children.join(''), 'a\\|b')
  assert.equal(nodes[2].type, 'p')
  assert.equal(nodes[2].children.join(''), 'paragraph | literal')
  const withoutOuterPipes = render('A | B | C\n--- | --- | ---\na\\\\|b|c')
  assert.equal(withoutOuterPipes[0].children[1].children[0].children.length, 3)
  assert.equal(
    withoutOuterPipes[0].children[1].children[0].children[0].children.join(''),
    'a\\'
  )
})
test('escaped Markdown punctuation stays literal instead of creating formatting nodes', () => {
  const h = require('vue').h
  const inline = declaration(
    'src/components/alert-preview/index.tsx',
    'inline',
    { h, styles: {} }
  )
  const value =
    '\\`code\\` \\[label\\]\\(https://example.com\\) \\*\\*bold\\*\\* \\_word\\_ \\\\ \\| \\! \\# \\+ \\- \\. \\{ \\} \\q'
  const nodes = inline(value)
  assert.ok(nodes.every((node) => typeof node === 'string'))
  assert.equal(
    nodes.join(''),
    '`code` [label](https://example.com) **bold** _word_ \\ | ! # + - . { } \\q'
  )
  const formatted = inline(
    '**a\\*b<br>c** `x\\`y` [a\\]b](https://example.com)'
  )
  assert.equal(formatted[0].type, 'strong')
  assert.ok(formatted[0].children.some((node) => node.type === 'br'))
  assert.equal(formatted[2].type, 'code')
  assert.equal(formatted[2].children, 'x`y')
  assert.equal(formatted[4].type, 'a')
  assert.equal(formatted[4].children.join(''), 'a]b')
})
test('Markdown line breaks are safe VNodes while HTML and script URLs remain text', () => {
  const file = 'src/components/alert-preview/index.tsx'
  const h = require('vue').h
  const inline = declaration(file, 'inline', { h, styles: {} })
  const render = declaration(file, 'markdown', { h, inline, styles: {} })
  const nodes = render(
    '| Key | Value |\n| --- | --- |\n| task | a<br>b<br/>c<br />d |\n\nfirst<br>second<br/>third<br />fourth\n<script>alert(1)</script> [unsafe](javascript:alert(1)) <img src=x onerror=alert(1)> <br onclick=alert(1)>'
  )
  const tags = []
  const strings = []
  const walk = (node) => {
    if (typeof node === 'string') {
      strings.push(node)
      return
    }
    tags.push(node.type)
    assert.ok(!node.props?.innerHTML)
    if (Array.isArray(node.children)) node.children.forEach(walk)
    else if (typeof node.children === 'string') strings.push(node.children)
  }
  nodes.forEach(walk)
  assert.equal(tags.filter((tag) => tag === 'br').length, 6)
  for (const tag of ['script', 'img', 'a']) assert.ok(!tags.includes(tag))
  assert.ok(strings.join('').includes('<script>alert(1)</script>'))
  assert.ok(strings.join('').includes('[unsafe](javascript:alert(1))'))
  assert.ok(strings.join('').includes('<br onclick=alert(1)>'))
  const escaped = inline('\\<br>')
  assert.ok(escaped.every((node) => typeof node === 'string'))
  assert.equal(escaped.join(''), '<br>')
})
test('every template operation targets the contract endpoint and HTTP verb', () => {
  const api = load('src/service/modules/alert-template/index.ts')
  const operations = [
    () => api.queryAlertTemplates({ pageNo: 1, pageSize: 10 }),
    () => api.listAlertTemplates(),
    () => api.getAlertTemplate(3),
    () => api.listAlertVariables('TASK_RETRY'),
    () => api.updateAlertTemplate(3, { description: null }),
    () => api.deleteAlertTemplate(3),
    () => api.cloneAlertTemplate(3, 'Copy'),
    () => api.previewAlertTemplate({ templateId: 3 }),
    () => api.testSendAlertTemplate({ templateId: 3, pluginInstanceId: 7 })
  ]
  const expected = [
    ['get', '/alert-templates'],
    ['get', '/alert-templates/list'],
    ['get', '/alert-templates/3'],
    ['get', '/alert-templates/variables'],
    ['put', '/alert-templates/3'],
    ['delete', '/alert-templates/3'],
    ['post', '/alert-templates/3/clone'],
    ['post', '/alert-templates/preview'],
    ['post', '/alert-templates/test-send']
  ]
  operations.forEach((run, index) => {
    run()
    const call = calls.pop()
    assert.deepEqual([call.method, call.args[0]], expected[index])
  })
})
test('project alert group clients reuse the unified project route and native JSON ID array', () => {
  const api = load('src/service/modules/projects/authorization.ts')
  api.queryProjectAlertGroups(10)
  let call = calls.pop()
  assert.equal(call.args[0], '/projects/10/alert-groups')
  api.syncProjectAlertGroups(10, [2, 3])
  call = calls.pop()
  assert.equal(call.method, 'post')
  assert.deepEqual(JSON.parse(call.args[1]), { alertGroupIds: [2, 3] })
  assert.equal(call.args[2].headers['Content-Type'], 'application/json')
})
test('historical instance lookups ignore stale successes, errors and closed sessions', async () => {
  const file = 'src/views/security/alarm-template-manage/workbench.tsx'
  const parsed = ts.createSourceFile(
    file,
    source(file),
    ts.ScriptTarget.Latest,
    true,
    ts.ScriptKind.TSX
  )
  const statements = []
  const visit = (node) => {
    if (
      ts.isVariableDeclaration(node) &&
      node.name.getText(parsed) === 'projectSequence'
    )
      statements.push('let ' + node.getText(parsed) + ';')
    if (ts.isCallExpression(node)) {
      const name = node.expression.getText(parsed)
      const argument = node.arguments[0]
      if (
        name === 'watch' &&
        (argument.getText(parsed) === 'project' ||
          (ts.isArrowFunction(argument) &&
            argument.body.getText(parsed) === 'props.show'))
      )
        statements.push(node.getText(parsed) + ';')
      if (name === 'onBeforeUnmount')
        statements.push(node.getText(parsed) + ';')
    }
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  assert.equal(statements.length, 4)
  const state = () => ({ value: null })
  const props = { show: true }
  const project = state()
  const workflow = state()
  const task = state()
  const instances = { value: [] }
  const error = { value: '' }
  const requests = []
  const handlers = {}
  const context = {
    props,
    project,
    workflow,
    task,
    instances,
    error,
    watch: (target, callback) => {
      handlers[target === project ? 'project' : 'show'] = callback
    },
    onBeforeUnmount: (callback) => {
      handlers.unmount = callback
    },
    queryWorkflowInstanceListPaging: (params, code) =>
      new Promise((resolve, reject) =>
        requests.push({ code, resolve, reject })
      ),
    timer: undefined,
    copyResetTimer: undefined,
    contentCopyTimer: undefined,
    sequence: 0,
    openSequence: 0,
    completion: undefined,
    clearTimeout: () => {},
    form: {},
    initial: () => ({}),
    insertionTarget: state(),
    copiedKey: state(),
    copiedContent: state(),
    preview: state(),
    real: state(),
    fields: state(),
    projects: state(),
    listAlertVariables: async () => [],
    queryAllProjectList: async () => [],
    refresh: async () => {}
  }
  vm.runInNewContext(
    ts.transpileModule(statements.join('\n'), {
      compilerOptions: { target: ts.ScriptTarget.ES2020 }
    }).outputText,
    context
  )
  const a = handlers.project(10)
  const b = handlers.project(20)
  assert.deepEqual(
    requests.map((request) => request.code),
    [10, 20]
  )
  error.value = 'current project B status'
  requests[1].resolve({ totalList: [{ id: 200, name: 'B' }] })
  await b
  requests[0].resolve({ totalList: [{ id: 100, name: 'A' }] })
  await a
  assert.deepEqual(plain(instances.value), [{ label: 'B (#200)', value: 200 }])
  assert.equal(error.value, 'current project B status')

  const staleError = handlers.project(10)
  const latest = handlers.project(20)
  requests[3].resolve({ totalList: [{ id: 201, name: 'B latest' }] })
  await latest
  requests[2].reject(new Error('obsolete A error'))
  await staleError
  assert.deepEqual(plain(instances.value), [
    { label: 'B latest (#201)', value: 201 }
  ])
  assert.equal(error.value, 'current project B status')

  const closing = handlers.project(30)
  props.show = false
  await handlers.show(false)
  requests[4].resolve({ totalList: [{ id: 300, name: 'Closed' }] })
  await closing
  assert.deepEqual(plain(instances.value), [])
  assert.equal(error.value, 'current project B status')

  props.show = true
  const reopening = handlers.project(40)
  project.value = 40
  props.show = false
  await handlers.show(false)
  props.show = true
  await handlers.show(true)
  requests[5].reject(new Error('obsolete previous session error'))
  await reopening
  assert.equal(project.value, null)
  assert.deepEqual(plain(instances.value), [])
  assert.equal(error.value, '')

  const unmounting = handlers.project(50)
  handlers.unmount()
  requests[6].resolve({ totalList: [{ id: 500, name: 'Unmounted' }] })
  await unmounting
  assert.deepEqual(plain(instances.value), [])
  const activeError = handlers.project(60)
  requests[7].reject(new Error('current query failed'))
  await activeError
  assert.match(error.value, /current query failed/)
})
test('workbench initialization ignores previous opens and superseded variable schemas', async () => {
  for (const staleError of [false, true]) {
    const state = () => ({ value: null })
    const props = { show: true, template: { alertType: 'TASK_FAILURE' } }
    const form = {}
    const fields = state()
    const projects = state()
    const error = { value: '' }
    const handlers = {}
    const variables = []
    const projectLists = []
    let refreshes = 0
    requestFixture(
      'src/views/security/alarm-template-manage/workbench.tsx',
      ['openSequence', 'projectSequence'],
      (node, parsed) =>
        node.expression.getText(parsed) === 'onBeforeUnmount' ||
        (node.expression.getText(parsed) === 'watch' &&
          ts.isArrowFunction(node.arguments[0]) &&
          node.arguments[0].body.getText(parsed).includes('props.show')),
      {
        props,
        form,
        fields,
        projects,
        error,
        initial: () => ({ alertType: 'WORKFLOW_INSTANCE_FAILURE' }),
        project: state(),
        workflow: state(),
        task: state(),
        instances: state(),
        insertionTarget: state(),
        copiedKey: state(),
        copiedContent: state(),
        preview: state(),
        real: state(),
        timer: undefined,
        copyResetTimer: undefined,
        contentCopyTimer: undefined,
        sequence: 0,
        completion: undefined,
        clearTimeout: () => {},
        watch: (source, callback) => {
          handlers[Array.isArray(source()) ? 'initialize' : 'show'] = callback
        },
        onBeforeUnmount: (callback) => {
          handlers.unmount = callback
        },
        listAlertVariables: (type) => {
          const request = deferred()
          variables.push({ type, ...request })
          return request.promise
        },
        queryAllProjectList: () => {
          const request = deferred()
          projectLists.push(request)
          return request.promise
        },
        refresh: async () => {
          refreshes++
        }
      }
    )
    handlers.show(true)
    const a = handlers.initialize([true, form.alertType])
    props.show = false
    handlers.show(false)
    props.template = { alertType: 'WORKFLOW_INSTANCE_SUCCESS' }
    props.show = true
    handlers.show(true)
    const b = handlers.initialize([true, form.alertType])
    assert.deepEqual(
      variables.map((request) => request.type),
      ['TASK_FAILURE', 'WORKFLOW_INSTANCE_SUCCESS']
    )
    variables[1].resolve([{ key: 'workflowName' }])
    projectLists[1].resolve([{ code: 20, name: 'B' }])
    await b
    if (staleError) variables[0].reject(new Error('stale task schema failed'))
    else variables[0].resolve([{ key: 'taskName' }])
    projectLists[0].resolve([{ code: 10, name: 'A' }])
    await a
    assert.deepEqual(plain(fields.value), [{ key: 'workflowName' }])
    assert.deepEqual(plain(projects.value), [{ label: 'B', value: 20 }])
    assert.equal(error.value, '')
    assert.equal(refreshes, 1)

    const previousType = handlers.initialize([true, 'TASK_RETRY'])
    const currentType = handlers.initialize([true, 'TASK_SUCCESS'])
    variables[3].resolve([{ key: 'currentSchema' }])
    projectLists[3].resolve([])
    await currentType
    variables[2].reject(new Error('stale alert type'))
    projectLists[2].resolve([])
    await previousType
    assert.deepEqual(plain(fields.value), [{ key: 'currentSchema' }])
    assert.equal(error.value, '')
    const unmounted = handlers.initialize([true, 'TASK_FAILURE'])
    handlers.unmount()
    variables[4].reject(new Error('unmounted request'))
    projectLists[4].resolve([])
    await unmounted
    assert.equal(error.value, '')
    assert.equal(refreshes, 2)
  }
})
test('rule loads snapshot filters and retain only latest rows, busy state and project groups', async () => {
  const filter = { projectCode: 10, pageNo: 2, pageSize: 10 }
  const rows = { value: [] }
  const total = { value: 0 }
  const busy = { value: false }
  const error = { value: '' }
  const groups = { value: [] }
  const groupError = { value: '' }
  const props = { projectCode: 10 }
  const requests = []
  const groupRequests = []
  const handlers = {}
  const api = requestFixture(
    'src/views/security/alarm-rule-manage/index.tsx',
    ['loadSequence', 'groupSequence', 'disposed', 'load', 'loadGroups'],
    (node, parsed) =>
      ['watch', 'onBeforeUnmount'].includes(node.expression.getText(parsed)),
    {
      filter,
      rows,
      total,
      busy,
      error,
      groups,
      groupError,
      props,
      admin: { value: false },
      parseAlertRule: helpers.parseAlertRule,
      queryAlertRules: (params) => {
        const request = deferred()
        requests.push({ params, ...request })
        return request.promise
      },
      queryProjectAlertGroups: (code) => {
        const request = deferred()
        groupRequests.push({ code, ...request })
        return request.promise
      },
      listAlertGroupById: () => {
        throw new Error('non-admin must use project groups')
      },
      watch: (source, callback) => {
        handlers.project = callback
      },
      onBeforeUnmount: (callback) => {
        handlers.unmount = callback
      }
    }
  )
  const a = api.load()
  filter.projectCode = 20
  filter.pageNo = 3
  const b = api.load()
  assert.deepEqual(plain(requests[0].params), {
    projectCode: 10,
    pageNo: 2,
    pageSize: 10
  })
  requests[1].resolve({ totalList: [{ ...raw, ruleName: 'B' }], total: 20 })
  await b
  requests[0].resolve({ totalList: [{ ...raw, ruleName: 'A' }], total: 10 })
  await a
  assert.equal(rows.value[0].ruleName, 'B')
  assert.equal(total.value, 20)
  assert.equal(busy.value, false)
  assert.equal(error.value, '')

  const obsolete = api.load()
  const pending = api.load()
  requests[2].reject(new Error('obsolete query error'))
  await obsolete
  assert.equal(busy.value, true)
  assert.equal(error.value, '')
  requests[3].resolve({
    totalList: [{ ...raw, ruleName: 'Newest' }],
    total: 30
  })
  await pending
  assert.equal(rows.value[0].ruleName, 'Newest')
  assert.equal(total.value, 30)

  handlers.project(10)
  props.projectCode = 20
  handlers.project(20)
  assert.deepEqual(
    groupRequests.map((request) => request.code),
    [10, 20]
  )
  assert.equal(filter.pageNo, 1)
  requests[5].resolve({
    totalList: [{ ...raw, ruleName: 'Project B' }],
    total: 40
  })
  groupRequests[1].resolve([{ id: 20, groupName: 'Group B' }])
  await Promise.resolve()
  await Promise.resolve()
  requests[4].reject(new Error('stale project rules'))
  groupRequests[0].reject(new Error('stale project groups'))
  await Promise.resolve()
  await Promise.resolve()
  assert.equal(rows.value[0].ruleName, 'Project B')
  assert.equal(total.value, 40)
  assert.deepEqual(plain(groups.value), [{ id: 20, groupName: 'Group B' }])
  assert.equal(error.value, '')
  assert.equal(groupError.value, '')
  assert.equal(busy.value, false)

  const unloadingRules = api.load()
  const unloadingGroups = api.loadGroups(30)
  handlers.unmount()
  requests[6].reject(new Error('unmounted rules'))
  groupRequests[2].resolve([{ id: 30, groupName: 'Unmounted' }])
  await Promise.all([unloadingRules, unloadingGroups])
  assert.equal(rows.value[0].ruleName, 'Project B')
  assert.deepEqual(plain(groups.value), [])
  assert.equal(error.value, '')
  assert.equal(groupError.value, '')
})
test('empty alert-rule hints clearly describe optional configuration in both languages', () => {
  assert.match(load('src/locales/zh_CN/alerts.ts').default.no_effective, /可选/)
  assert.match(
    load('src/locales/en_US/alerts.ts').default.no_effective,
    /optional/
  )
})
test('rule-list search returns to the first page while retaining the selected size', () => {
  const filter = { pageNo: 4, pageSize: 50 }
  let loads = 0
  const search = declaration(
    'src/views/security/alarm-rule-manage/index.tsx',
    'search',
    {
      filter,
      load: () => loads++
    }
  )
  search()
  assert.equal(filter.pageNo, 1)
  assert.equal(filter.pageSize, 50)
  assert.equal(loads, 1)
})
function dialogNodes(file) {
  const parsed = ts.createSourceFile(
    file,
    source(file),
    ts.ScriptTarget.Latest,
    true,
    ts.ScriptKind.TSX
  )
  const nodes = []
  const visit = (node) => {
    if (
      (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) &&
      ['Modal', 'NModal', 'NDrawer'].includes(node.tagName.getText(parsed))
    )
      nodes.push(node)
    ts.forEachChild(node, visit)
  }
  visit(parsed)
  return { parsed, nodes }
}
function dialogAttribute(file, tag, attribute, bindings) {
  const { parsed, nodes } = dialogNodes(file)
  const node = nodes.find((node) => node.tagName.getText(parsed) === tag)
  const attr = node.attributes.properties.find(
    (attr) => attr.name?.getText(parsed) === attribute
  )
  assert.ok(attr, file + ': ' + attribute)
  const context = { ...bindings, exports: {} }
  vm.runInNewContext(
    ts.transpileModule(
      'exports.value = ' + attr.initializer.expression.getText(parsed),
      {
        compilerOptions: { target: ts.ScriptTarget.ES2020 }
      }
    ).outputText,
    context
  )
  return context.exports.value
}
test('member authorization saves cannot alter or close a newer dialog session', async () => {
  for (const rejectOld of [false, true]) {
    const props = { showModalRef: true, projectCode: 10 }
    const userId = { value: null }
    const permissions = { value: [] }
    const saving = { value: false }
    const loading = { value: false }
    const error = { value: '' }
    const events = []
    const requests = []
    const handlers = {}
    const api = requestFixture(
      'src/views/projects/list/components/member-authorization-modal.tsx',
      [
        'sessionId',
        'candidatesRequestId',
        'permissionsRequestId',
        'active',
        'close',
        'save'
      ],
      (node, parsed) =>
        ['watch', 'onBeforeUnmount'].includes(node.expression.getText(parsed)),
      {
        props,
        userId,
        permissions,
        saving,
        loading,
        error,
        users: { value: [] },
        emit: (...args) => events.push(args),
        watch: (target, callback) => {
          handlers[target === userId ? 'permissions' : 'session'] = callback
        },
        onBeforeUnmount: (callback) => {
          handlers.unmount = callback
        },
        queryMemberCandidates: async () => [],
        queryMemberPermissions: async () => ['VIEW'],
        replaceMemberPermissions: (...args) => {
          const request = deferred()
          requests.push({ args, ...request })
          return request.promise
        }
      }
    )
    await handlers.session()
    userId.value = 11
    const old = api.save(['DEVELOP'])
    assert.deepEqual(plain(requests[0].args), [10, 11, ['DEVELOP']])
    api.close()
    props.showModalRef = false
    await handlers.session()
    props.projectCode = 20
    props.showModalRef = true
    await handlers.session()
    assert.equal(saving.value, false)
    userId.value = 22
    await handlers.permissions(22)
    const current = api.save(['EXECUTE'])
    assert.equal(saving.value, true)
    if (rejectOld) requests[0].reject(new Error('obsolete A save failed'))
    else requests[0].resolve()
    await old
    assert.deepEqual(plain(permissions.value), ['VIEW'])
    assert.equal(events.filter(([name]) => name === 'cancelModal').length, 1)
    assert.equal(events.filter(([name]) => name === 'updated').length, 0)
    assert.equal(saving.value, true)
    assert.equal(error.value, '')
    requests[1].resolve()
    await current
    assert.deepEqual(plain(permissions.value), ['EXECUTE'])
    assert.equal(events.filter(([name]) => name === 'cancelModal').length, 2)
    assert.equal(events.filter(([name]) => name === 'updated').length, 1)
  }
})
test('resource authorization mutations and refreshes stay bound to project, type and dialog session', async () => {
  for (const operation of ['grant', 'revoke']) {
    for (const stage of ['mutation', 'refresh']) {
      for (const rejectOld of [false, true]) {
        const props = { showModalRef: true, projectCode: 10 }
        const resourceType = { value: 'DATASOURCE' }
        const resourceKey = { value: null }
        const grants = { value: [] }
        const saving = { value: false }
        const loading = { value: false }
        const error = { value: '' }
        const mutations = []
        const refreshes = []
        let deferReads = false
        const handlers = {}
        const change = (...args) => {
          const request = deferred()
          mutations.push({ args, ...request })
          return request.promise
        }
        const api = requestFixture(
          'src/views/projects/list/components/resource-authorization-modal.tsx',
          ['sessionId', 'active', 'load', 'mutate', 'grant', 'revoke'],
          (node, parsed) =>
            ['watch', 'onBeforeUnmount'].includes(
              node.expression.getText(parsed)
            ),
          {
            props,
            resourceType,
            resourceKey,
            grants,
            saving,
            loading,
            error,
            options: { value: [] },
            emit: () => {},
            watch: (target, callback) => {
              handlers.session = callback
            },
            onBeforeUnmount: (callback) => {
              handlers.unmount = callback
            },
            queryOptions: async () => [],
            queryResourceAuthorizations: (code, type) => {
              if (!deferReads)
                return Promise.resolve([
                  { resourceKey: 'current-' + code + '-' + type }
                ])
              const request = deferred()
              refreshes.push({ code, type, ...request })
              return request.promise
            },
            grantProjectResource: change,
            revokeProjectResource: change
          }
        )
        await handlers.session()
        resourceKey.value = 'A'
        deferReads = true
        const old = operation === 'grant' ? api.grant() : api.revoke('A')
        assert.deepEqual(plain(mutations[0].args), [10, 'DATASOURCE', 'A'])
        if (stage === 'refresh') {
          mutations[0].resolve()
          await new Promise((resolve) => setImmediate(resolve))
          assert.equal(refreshes.length, 1)
          assert.equal(refreshes[0].code, 10)
        }
        props.showModalRef = false
        await handlers.session()
        props.projectCode = 20
        resourceType.value = 'WORKER_GROUP'
        props.showModalRef = true
        deferReads = false
        await handlers.session()
        assert.equal(saving.value, false)
        assert.deepEqual(plain(grants.value), [
          { resourceKey: 'current-20-WORKER_GROUP' }
        ])
        resourceKey.value = 'B'
        deferReads = true
        const current = operation === 'grant' ? api.grant() : api.revoke('B')
        assert.deepEqual(plain(mutations[1].args), [20, 'WORKER_GROUP', 'B'])
        const obsolete = stage === 'mutation' ? mutations[0] : refreshes[0]
        if (rejectOld) obsolete.reject(new Error('obsolete A request'))
        else
          obsolete.resolve(
            stage === 'refresh' ? [{ resourceKey: 'A stale' }] : undefined
          )
        await old
        assert.deepEqual(plain(grants.value), [
          { resourceKey: 'current-20-WORKER_GROUP' }
        ])
        assert.equal(resourceKey.value, 'B')
        assert.equal(saving.value, true)
        assert.equal(error.value, '')
        assert.equal(refreshes.length, stage === 'mutation' ? 0 : 1)
        mutations[1].resolve()
        await new Promise((resolve) => setImmediate(resolve))
        const latest = refreshes[refreshes.length - 1]
        assert.equal(latest.code, 20)
        assert.equal(latest.type, 'WORKER_GROUP')
        latest.resolve([{ resourceKey: 'B latest' }])
        await current
        assert.deepEqual(plain(grants.value), [{ resourceKey: 'B latest' }])
        assert.equal(saving.value, false)
        assert.equal(resourceKey.value, null)
      }
    }
  }
})
test('all modal callers cancel and all native dialogs synchronize visibility with ESC enabled', () => {
  const counts = { Modal: 0, NModal: 0, NDrawer: 0 }
  const walk = (directory) => {
    for (const entry of fs.readdirSync(path.join(ui, directory), {
      withFileTypes: true
    })) {
      const file = path.join(directory, entry.name)
      if (entry.isDirectory()) {
        walk(file)
        continue
      }
      if (!/\.tsx?$/.test(file)) continue
      const { parsed, nodes } = dialogNodes(file)
      for (const node of nodes) {
        const tag = node.tagName.getText(parsed)
        const attrs = new Map(
          node.attributes.properties.map((attr) => [
            attr.name?.getText(parsed),
            attr
          ])
        )
        counts[tag]++
        assert.ok(
          attrs.has(tag === 'Modal' ? 'onCancel' : 'onUpdateShow'),
          file
        )
        if (tag !== 'Modal') {
          assert.ok(attrs.has('show'), file + ' uses controlled show')
          assert.ok(
            ![...attrs.keys()].some((name) => name?.startsWith('v-model')),
            file
          )
          assert.ok(attrs.has('closeOnEsc'), file + ' explicitly enables ESC')
          const policy = attrs.get('closeOnEsc').initializer.expression
          assert.notEqual(policy.kind, ts.SyntaxKind.FalseKeyword, file)
        }
      }
    }
  }
  walk('src')
  assert.ok(counts.Modal >= 30)
  assert.ok(counts.NModal >= 5)
  assert.ok(counts.NDrawer >= 3)
  process.stdout.write('Audited dialogs: ' + JSON.stringify(counts) + '\n')
})
test('shared Modal forwards ESC to cancel once without mutating its show prop', () => {
  const file = 'src/components/modal/index.tsx'
  const events = []
  const onCancel = declaration(file, 'onCancel', {
    ctx: { emit: (...args) => events.push(args) }
  })
  const update = dialogAttribute(file, 'NModal', 'onUpdateShow', { onCancel })
  const { parsed, nodes } = dialogNodes(file)
  const attrs = nodes[0].attributes.properties
  assert.equal(
    attrs
      .find((attr) => attr.name?.getText(parsed) === 'show')
      .initializer.expression.getText(parsed),
    'this.show'
  )
  assert.equal(
    attrs.find((attr) => attr.name?.getText(parsed) === 'trapFocus').initializer
      .expression.kind,
    ts.SyntaxKind.TrueKeyword
  )
  update(true)
  assert.deepEqual(events, [])
  update(false)
  assert.deepEqual(events, [['cancel']])
})
test('dependencies dialog synchronizes parent visibility and nested test-send closes before drawer', () => {
  const file =
    'src/views/projects/components/dependencies/dependencies-modal.tsx'
  const events = []
  const cancelToHandle = declaration(file, 'cancelToHandle', {
    ctx: { emit: (...args) => events.push(args) }
  })
  const update = dialogAttribute(file, 'NModal', 'onUpdateShow', {
    cancelToHandle
  })
  update(true)
  update(false)
  assert.deepEqual(events, [['update:show', false]])
  const { parsed, nodes } = dialogNodes(file)
  assert.ok(
    !nodes[0].attributes.properties.some((attr) =>
      ['onClose', 'onNegativeClick'].includes(attr.name?.getText(parsed))
    )
  )
  const workbench = 'src/views/security/alarm-template-manage/workbench.tsx'
  const sendOpen = { value: true }
  const policy = () =>
    dialogAttribute(workbench, 'NDrawer', 'closeOnEsc', { sendOpen })
  assert.equal(policy(), false)
  sendOpen.value = false
  assert.equal(policy(), true)
})
test('Naive UI ESC respects IME and handled select events independently of mask closability', () => {
  const file = path.relative(
    ui,
    path.join(
      path.dirname(require.resolve('naive-ui/package.json')),
      'es/modal/src/Modal.js'
    )
  )
  const updates = []
  const props = { show: true, closeOnEsc: true, maskClosable: false }
  const isComposingRef = { value: false }
  const escape = declaration(file, 'handleEsc', {
    props,
    isComposingRef,
    eventEffectNotPerformed: (event) => !event.handled,
    doUpdateShow: (show) => updates.push(show)
  })
  escape({})
  assert.deepEqual(updates, [false])
  isComposingRef.value = true
  escape({})
  isComposingRef.value = false
  escape({ handled: true })
  props.show = false
  escape({})
  assert.deepEqual(updates, [false])
})
test('FocusTrap keeps nested ESC ownership even when autoFocus is false', () => {
  const naiveDirectory = path.dirname(require.resolve('naive-ui'))
  const vueuc = path.dirname(
    require.resolve('vueuc', { paths: [naiveDirectory] })
  )
  const file = path.relative(
    ui,
    path.join(vueuc, '../es/focus-trap/src/index.js')
  )
  const stack = []
  const closed = []
  const trap = (id) => {
    const props = {
      disabled: false,
      autoFocus: false,
      onEsc: () => closed.push(id)
    }
    const active = declaration(file, 'isCurrentActive', { stack, id })
    const activate = declaration(file, 'activate', {
      props,
      id,
      stack,
      activated: false,
      document: { addEventListener: () => {} },
      handleDocumentFocus: () => {}
    })
    activate()
    return declaration(file, 'handleDocumentKeydown', {
      props,
      isCurrentActive: active
    })
  }
  const outer = trap('drawer')
  const inner = trap('modal')
  outer({ code: 'Escape' })
  inner({ code: 'Escape' })
  assert.deepEqual(closed, ['modal'])
  stack.pop()
  outer({ code: 'Escape' })
  assert.deepEqual(closed, ['modal', 'drawer'])
})
test('Monaco hover consumes one ESC while plain editor ESC remains available to focus traps', () => {
  const file = 'src/components/monaco-editor/index.tsx'
  const hoverEscapes = new WeakSet()
  let visible = true
  let stopped = 0
  const editorRef = {
    value: {
      querySelector: () => ({ getClientRects: () => (visible ? [{}] : []) })
    }
  }
  const capture = declaration(file, 'onKeydownCapture', {
    editorRef,
    hoverEscapes,
    getComputedStyle: () => ({ visibility: 'visible' })
  })
  const bubble = declaration(file, 'onKeydown', { hoverEscapes })
  const event = {
    key: 'Escape',
    isComposing: false,
    stopPropagation: () => stopped++
  }
  capture(event)
  visible = false
  bubble(event)
  assert.equal(stopped, 1)
  const plain = { ...event }
  capture(plain)
  bubble(plain)
  assert.equal(stopped, 1)
  visible = true
  const composing = { ...event, isComposing: true }
  capture(composing)
  bubble(composing)
  assert.equal(stopped, 1)
})
async function runTests() {
  for (const { name, run } of tests) {
    await run()
    passed++
    process.stdout.write('PASS ' + name + '\n')
  }
  process.stdout.write('Passed ' + passed + ' alert UI tests.\n')
}
runTests().catch((error) => {
  process.stderr.write(error.stack + '\n')
  process.exitCode = 1
})
