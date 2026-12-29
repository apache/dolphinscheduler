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

import { defineComponent, PropType, h } from 'vue'
import { NAlert, NEmpty, NSpin, NTag } from 'naive-ui'
import { useI18n } from 'vue-i18n'
import { safePreviewDocument } from '@/service/modules/alert-template/helpers'
import type { TemplatePreview } from '@/service/modules/alert-template/types'
import styles from './index.module.scss'

function inline(text: string): (string | ReturnType<typeof h>)[] {
  const nodes: (string | ReturnType<typeof h>)[] = []
  const tokens =
    /\\[\x21-\x2f\x3a-\x40\x5b-\x60\x7b-\x7e]|<br\s*\/?>|\*\*(?:\\.|[^*\\])+\*\*|\x60(?:\\.|[^\x60\\])+\x60|\[(?:\\.|[^\]\\])+\]\(https?:\/\/(?:\\.|[^\s)\\])+\)/g
  const literal = (value: string) =>
    value.replace(/\\([\x21-\x2f\x3a-\x40\x5b-\x60\x7b-\x7e])/g, '$1')
  let end = 0
  let match: RegExpExecArray | null
  while ((match = tokens.exec(text)) !== null) {
    if (match.index > end) nodes.push(text.slice(end, match.index))
    const part = match[0]
    if (part.startsWith('\\')) nodes.push(part.slice(1))
    else if (part.startsWith('<br')) nodes.push(h('br'))
    else if (part.startsWith('**'))
      nodes.push(h('strong', inline(part.slice(2, -2))))
    else if (part.charCodeAt(0) === 96)
      nodes.push(
        h('code', { class: styles.mdInlineCode }, literal(part.slice(1, -1)))
      )
    else {
      const link =
        /^\[((?:\\.|[^\]\\])+)\]\((https?:\/\/(?:\\.|[^\s)\\])+)\)$/.exec(part)!
      nodes.push(
        h(
          'a',
          {
            href: literal(link[2]),
            target: '_blank',
            rel: 'noopener noreferrer',
            class: styles.mdLink
          },
          inline(link[1])
        )
      )
    }
    end = tokens.lastIndex
  }
  if (end < text.length) nodes.push(text.slice(end))
  return nodes
}
function markdown(source: string) {
  let code: string[] | null = null
  const nodes: ReturnType<typeof h>[] = []
  const lines = source.split('\n')
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i]
    if (line.startsWith('```')) {
      if (code) {
        nodes.push(
          h(
            'pre',
            {
              class: styles.mdCodeBlock
            },
            code.join('\n')
          )
        )
        code = null
      } else code = []
      continue
    }
    if (code) {
      code.push(line)
      continue
    }
    if (
      line.includes('|') &&
      /^\s*\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)+\|?\s*$/.test(
        lines[i + 1] ?? ''
      )
    ) {
      const cells = (value: string) => {
        const row = value.trim()
        const result: string[] = []
        let cell = ''
        for (let index = 0; index < row.length; index++) {
          const char = row[index]
          if (char === '\\' && index + 1 < row.length) {
            cell += char + row[++index]
          } else if (char === '|') {
            result.push(cell.trim())
            cell = ''
          } else cell += char
        }
        result.push(cell.trim())
        if (row.startsWith('|')) result.shift()
        if (row.endsWith('|') && result[result.length - 1] === '') result.pop()
        return result
      }
      const header = cells(line)
      const body: string[][] = []
      i++
      while (i + 1 < lines.length && cells(lines[i + 1]).length > 1)
        body.push(cells(lines[++i]))
      nodes.push(
        h(
          'table',
          {
            class: styles.mdTable
          },
          [
            h('thead', [
              h(
                'tr',
                header.map((cell) =>
                  h(
                    'th',
                    {
                      class: styles.mdTableHeader
                    },
                    inline(cell)
                  )
                )
              )
            ]),
            h(
              'tbody',
              body.map((row) =>
                h(
                  'tr',
                  row.map((cell) =>
                    h(
                      'td',
                      {
                        class: styles.mdTableCell
                      },
                      inline(cell)
                    )
                  )
                )
              )
            )
          ]
        )
      )
      continue
    }
    const heading = /^(#{1,6})\s+(.*)$/.exec(line)
    nodes.push(
      heading
        ? h(
            `h${heading[1].length}`,
            { class: styles.mdHeading },
            inline(heading[2])
          )
        : /^[-*] /.test(line)
        ? h('ul', { class: styles.mdList }, [h('li', inline(line.slice(2)))])
        : h(
            'p',
            {
              class: styles.mdParagraph
            },
            inline(line)
          )
    )
  }
  if (code) nodes.push(h('pre', code.join('\n')))
  return nodes
}
function formatJson(content: string): string {
  try {
    return JSON.stringify(JSON.parse(content), null, 2)
  } catch {
    return content
  }
}
export default defineComponent({
  props: {
    preview: { type: Object as PropType<TemplatePreview>, default: undefined },
    loading: Boolean
  },
  setup(props) {
    const { t } = useI18n()
    return () => (
      <div class={styles.preview}>
        <NSpin show={props.loading} class={styles.spinner}>
          {props.preview ? (
            <>
              <div class={styles.renderedHeader}>
                <NTag size='small' type='info' bordered={false}>
                  {t('alerts.rendered_title')}
                </NTag>
                <strong class={styles.renderedTitle}>
                  {props.preview.renderedTitle}
                </strong>
              </div>
              {props.preview.truncated && (
                <NAlert type='warning' showIcon>
                  {t('alerts.truncated')}
                </NAlert>
              )}
              {props.preview.fallbackUsed && (
                <NAlert type='warning' showIcon>
                  {t('alerts.fallback')}
                </NAlert>
              )}
              {props.preview.renderingError && (
                <NAlert type='error' showIcon>
                  {props.preview.renderingError}
                </NAlert>
              )}
              <div
                class={[
                  styles.previewBody,
                  props.preview.formatType === 'HTML' && styles.htmlBody
                ]}
              >
                {props.preview.formatType === 'HTML' ? (
                  <iframe
                    title={t('alerts.preview')}
                    sandbox=''
                    srcdoc={safePreviewDocument(props.preview.renderedContent)}
                    class={styles.htmlFrame}
                  />
                ) : props.preview.formatType === 'MARKDOWN' ? (
                  <div class={styles.markdownBody}>
                    {markdown(props.preview.renderedContent)}
                  </div>
                ) : (
                  <pre class={styles.plainBody}>
                    {props.preview.formatType === 'JSON'
                      ? formatJson(props.preview.renderedContent)
                      : props.preview.renderedContent}
                  </pre>
                )}
              </div>
            </>
          ) : (
            <div class={styles.emptyBody}>
              <NEmpty description={t('alerts.preview_empty')} />
            </div>
          )}
        </NSpin>
      </div>
    )
  }
})
