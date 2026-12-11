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

// Exercise the production tooltip builder without introducing a second test toolchain.
const source = fs.readFileSync(
  path.join(
    __dirname,
    '../src/views/projects/workflow/definition/tree/use-d3-tree/util.ts'
  ),
  'utf8'
)
const compiled = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS }
}).outputText
const context = {
  exports: {},
  require: (name) =>
    name === '@/common/common'
      ? { renderTableTime: (value) => value }
      : require(name)
}
vm.runInNewContext(compiled, context)
const { rtInstancesTooltip } = context.exports

const tooltip = rtInstancesTooltip(
  {
    id: 7,
    host: 'host',
    name: '<img src=x onerror=alert(1)>',
    state: 'SUCCESS',
    type: 'SHELL'
  },
  { SUCCESS: { desc: 'Success' } }
)
assert.doesNotMatch(tooltip, /<img\b/i, tooltip)
assert.ok(
  tooltip.includes('name : &lt;img src=x onerror=alert(1)&gt;</br>'),
  tooltip
)
assert.ok(tooltip.includes('state : Success（SUCCESS）</br>'), tooltip)
console.log('PASS task fields are escaped in the tree view tooltip')
