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

import type {
  ServerNode,
  ServerNodeType
} from '@/service/modules/monitor/types'
import type { ClusterNodeInfo } from './cluster-overview'
import type { WorkerGroupMembership } from '@/service/modules/worker-groups/types'

interface Heartbeat {
  serverStatus?: string
  cpuUsage?: number
  memoryUsage?: number
  threadPoolUsage?: number
  diskUsage?: number
  workerGroup?: string
  httpPort?: number
  active?: boolean
  isActive?: boolean
  coordinator?: boolean
  isCoordinator?: boolean
}

const percentage = (value: unknown): number | null =>
  typeof value === 'number' &&
  Number.isFinite(value) &&
  value >= 0 &&
  value <= 1
    ? Math.round(value * 10000) / 100
    : null

export function toClusterNodes(
  type: ServerNodeType,
  servers: ServerNode[]
): ClusterNodeInfo[] {
  return servers.map((server) => {
    let heartbeat: Heartbeat | null = null
    if (!server.metadataStale && server.heartBeatInfo) {
      try {
        const parsed = JSON.parse(server.heartBeatInfo)
        if (parsed && typeof parsed === 'object' && !Array.isArray(parsed))
          heartbeat = parsed
      } catch {
        // A registration remains visible even when its metadata cannot be decoded.
      }
    }
    const status =
      heartbeat?.serverStatus === 'NORMAL'
        ? 'normal'
        : heartbeat?.serverStatus === 'BUSY'
        ? 'busy'
        : 'unknown'
    const active =
      typeof heartbeat?.active === 'boolean'
        ? heartbeat.active
        : heartbeat?.isActive
    const httpPort = heartbeat?.httpPort
    const httpAddress =
      type === 'API' &&
      typeof httpPort === 'number' &&
      Number.isInteger(httpPort) &&
      httpPort > 0 &&
      httpPort <= 65535
        ? `${server.host}:${httpPort}`
        : undefined
    const address = `${server.host}:${server.port}`
    return {
      id: `${type}:${server.host}:${server.port}:${server.id}:${server.createTime}`,
      name: type === 'API' ? server.host : address,
      role: type === 'ALERT_SERVER' ? 'ALERT' : type,
      address,
      httpAddress,
      status,
      cpu: percentage(heartbeat?.cpuUsage),
      memory: percentage(heartbeat?.memoryUsage),
      threads: percentage(heartbeat?.threadPoolUsage) ?? undefined,
      disk: percentage(heartbeat?.diskUsage) ?? undefined,
      group: type === 'WORKER' ? heartbeat?.workerGroup : undefined,
      coordinator:
        heartbeat?.coordinator === true || heartbeat?.isCoordinator === true,
      haRole:
        typeof active === 'boolean'
          ? active
            ? 'ACTIVE'
            : 'STANDBY'
          : 'UNKNOWN',
      lastHeartbeatTime: heartbeat ? server.lastHeartbeatTime : null,
      createTime: server.createTime,
      directory: server.serverDirectory,
      processId: server.id
    }
  })
}

export function buildWorkerGroups(
  nodes: ClusterNodeInfo[],
  memberships: WorkerGroupMembership[]
): { name: string; nodes: ClusterNodeInfo[] }[] {
  const workers = nodes.filter((node) => node.role === 'WORKER')
  const byAddress = new Map(workers.map((node) => [node.address, node]))
  const groups = new Map<string, Map<string, ClusterNodeInfo>>()
  // The Master's default group includes every registered Worker, regardless of worker.group.
  if (workers.length) groups.set('default', new Map(byAddress))
  workers.forEach((node) => {
    if (!node.group) return
    if (!groups.has(node.group)) groups.set(node.group, new Map())
    groups.get(node.group)!.set(node.address, node)
  })
  memberships.forEach(({ name, addrList }) => {
    if (!groups.has(name)) groups.set(name, new Map())
    const group = groups.get(name)!
    const addresses = (addrList || '').split(',')
    addresses.forEach((address) => {
      const node = byAddress.get(address.trim())
      if (node) group.set(node.address, node)
    })
  })
  return Array.from(groups, ([name, members]) => ({
    name,
    nodes: Array.from(members.values())
  }))
}
