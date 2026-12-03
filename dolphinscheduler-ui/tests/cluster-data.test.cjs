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

// Exercise the production TypeScript helper without introducing a second test toolchain.
const source = fs.readFileSync(
  path.join(__dirname, '../src/views/monitor/cluster/cluster-data.ts'),
  'utf8'
)
const compiled = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS }
}).outputText
const context = { exports: {} }
vm.runInNewContext(compiled, context)
const { buildWorkerGroups, toClusterNodes } = context.exports
const plain = (value) => JSON.parse(JSON.stringify(value))
const worker = (host, group, metadataStale = false) => ({
  host,
  port: 1235,
  id: 1,
  createTime: '2026-11-27 10:00:00',
  metadataStale,
  heartBeatInfo: JSON.stringify({
    workerGroup: group,
    serverStatus: 'NORMAL',
    memoryUsage: 0.5,
    cpuUsage: 0
  })
})
const addresses = (groups, name) =>
  plain(
    groups
      .find((group) => group.name === name)
      .nodes.map((node) => node.address)
  )
let passed = 0
const test = (name, run) => {
  run()
  passed++
  console.log(`PASS ${name}`)
}

test('a Worker belongs to configured and persisted groups without duplicating instances', () => {
  const nodes = toClusterNodes('WORKER', [worker('worker-a', 'default')])
  const before = JSON.stringify(nodes)
  const groups = buildWorkerGroups(nodes, [
    { name: 'analytics', addrList: 'worker-a:1235' }
  ])
  assert.deepEqual(addresses(groups, 'default'), ['worker-a:1235'])
  assert.deepEqual(addresses(groups, 'analytics'), ['worker-a:1235'])
  assert.equal(nodes.length, 1)
  assert.equal(JSON.stringify(nodes), before)
})

test('default includes Workers configured in other groups', () => {
  const nodes = toClusterNodes('WORKER', [
    worker('worker-a', 'etl'),
    worker('worker-b', 'analytics')
  ])
  const groups = buildWorkerGroups(nodes, [
    { name: 'default', addrList: 'offline:1235' }
  ])
  assert.deepEqual(addresses(groups, 'default'), [
    'worker-a:1235',
    'worker-b:1235'
  ])
  assert.deepEqual(addresses(groups, 'etl'), ['worker-a:1235'])
})

test('same-named configured and persisted groups union and deduplicate addresses', () => {
  const nodes = toClusterNodes('WORKER', [
    worker('worker-a', 'analytics'),
    worker('worker-b', 'etl')
  ])
  const groups = buildWorkerGroups(nodes, [
    {
      name: 'analytics',
      addrList: 'worker-a:1235, worker-b:1235,worker-b:1235,offline:1235'
    },
    { name: 'analytics', addrList: 'worker-a:1235' }
  ])
  assert.deepEqual(addresses(groups, 'analytics'), [
    'worker-a:1235',
    'worker-b:1235'
  ])
  assert.equal(groups.filter((group) => group.name === 'analytics').length, 1)
})

test('registered Workers with unavailable metadata retain persisted memberships', () => {
  const nodes = toClusterNodes('WORKER', [worker('worker-a', 'etl', true)])
  const groups = buildWorkerGroups(nodes, [
    { name: 'analytics', addrList: 'worker-a:1235' }
  ])
  assert.deepEqual(addresses(groups, 'analytics'), ['worker-a:1235'])
  assert.equal(
    groups.find((group) => group.name === 'analytics').nodes[0].status,
    'unknown'
  )
  assert.equal(nodes[0].memory, null)
  assert(!groups.some((group) => group.name === 'etl'))
})

test('empty and offline-only persisted groups do not invent service instances', () => {
  const groups = buildWorkerGroups(
    [],
    [
      { name: 'empty', addrList: '' },
      { name: 'offline', addrList: 'offline:1235' }
    ]
  )
  assert.deepEqual(addresses(groups, 'empty'), [])
  assert.deepEqual(addresses(groups, 'offline'), [])
  assert(!groups.some((group) => group.name === 'default'))
})

test('live metrics preserve zero and convert utilization ratios', () => {
  const nodes = toClusterNodes('WORKER', [worker('worker-a', 'default')])
  assert.equal(nodes[0].cpu, 0)
  assert.equal(nodes[0].memory, 50)
})

test('an API registration never substitutes its RPC port for missing HTTP metadata', () => {
  const api = {
    host: 'api-node',
    port: 12346,
    id: 1,
    createTime: '2026-11-27 10:00:00',
    metadataStale: false,
    heartBeatInfo: JSON.stringify({ serverStatus: 'NORMAL', httpPort: 12345 })
  }
  const [live] = toClusterNodes('API', [api])
  assert.equal(live.httpAddress, 'api-node:12345')
  assert.equal(live.address, 'api-node:12346')

  const [stale] = toClusterNodes('API', [{ ...api, metadataStale: true }])
  assert.equal(stale.id, live.id)
  assert.equal(stale.name, 'api-node')
  assert.equal(stale.httpAddress, undefined)
  assert.equal(stale.address, live.address)
  assert.equal(stale.status, 'unknown')

  for (const httpPort of [undefined, '12345', 0, 65536, 12345.5]) {
    const [invalid] = toClusterNodes('API', [
      { ...api, heartBeatInfo: JSON.stringify({ httpPort }) }
    ])
    assert.equal(invalid.httpAddress, undefined)
  }
})
console.log(`${passed} cluster data tests passed`)
