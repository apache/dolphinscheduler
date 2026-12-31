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

import type { AlertVariable, AlertFormat } from './types'
export function filterVariables(
  fields: AlertVariable[],
  search: string
): AlertVariable[] {
  const query = search.toLowerCase().replace(/^\{\{\s*/, '')
  return fields.filter((field) =>
    `${field.key} ${field.label} ${field.description}`
      .toLowerCase()
      .includes(query)
  )
}
export function variableToken(key: string): string {
  return `{{${key}}}`
}
export function insertVariable(
  source: string,
  key: string,
  start: number,
  end = start
) {
  const insertion = variableToken(key)
  return {
    value: source.slice(0, start) + insertion + source.slice(end),
    cursor: start + insertion.length
  }
}
export function mustacheCompletion(line: string, column: number) {
  const prefix = line.slice(0, column - 1)
  const match = /\{\{\s*([\w.]*)$/.exec(prefix)
  return match
    ? {
        search: match[1],
        startColumn: column - match[0].length,
        endColumn:
          column +
          (line.slice(column - 1).startsWith('}}')
            ? 2
            : line.slice(column - 1).startsWith('}')
            ? 1
            : 0)
      }
    : null
}
export function editorLanguage(format: AlertFormat): string {
  return {
    HTML: 'html',
    MARKDOWN: 'markdown',
    JSON: 'json',
    TEXT: 'plaintext'
  }[format]
}
// Markdown preview is plain text with preserved whitespace: raw HTML is never inserted into the DOM.
const PREVIEW_BASE_STYLE = [
  '*{box-sizing:border-box}',
  'body{margin:0;padding:16px 18px;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,"PingFang SC","Microsoft YaHei",sans-serif;font-size:13px;line-height:1.6;color:#1f2937;background:#ffffff;word-break:break-word}',
  'h1,h2,h3,h4{margin:0 0 12px;color:#111827;font-weight:600}',
  'p{margin:0 0 10px}',
  'table{width:100%;border-collapse:collapse;border:1px solid #e5e7eb;border-radius:6px;overflow:hidden;font-size:13px}',
  'tr:nth-child(even) td{background:#fafafa}',
  'th,td{padding:8px 12px;border-bottom:1px solid #e5e7eb;text-align:left;vertical-align:top}',
  'th{width:34%;background:#f8fafc;color:#374151;font-weight:600;border-right:1px solid #e5e7eb;white-space:nowrap}',
  'tr:last-child th,tr:last-child td{border-bottom:none}',
  'a{color:#2563eb;text-decoration:none}',
  'a:hover{text-decoration:underline}',
  'code,pre{font-family:ui-monospace,SFMono-Regular,Menlo,Monaco,Consolas,monospace;font-size:12px}',
  'pre{margin:8px 0;padding:10px 12px;background:#f8fafc;border:1px solid #e5e7eb;border-radius:6px;overflow-x:auto}'
].join('')
export function safePreviewDocument(html: string): string {
  return `<!DOCTYPE html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'"><meta name="referrer" content="no-referrer"><style>${PREVIEW_BASE_STYLE}</style></head><body>${html}</body></html>`
}
