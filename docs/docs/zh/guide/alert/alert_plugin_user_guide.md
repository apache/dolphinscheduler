## 告警插件与告警组

在 DolphinScheduler 中，告警通知分为四个可组合的层次：

1. **告警插件实例（联系通道）**：配置具体的邮件、钉钉、飞书、企业微信、Slack、HTTP Webhook、Prometheus AlertManager 等通道参数，并可选择性绑定一个**默认模板**。
2. **告警组**：将一个或多个告警插件实例组合为通知目标；管理员或资源管理员可在「项目管理 → 资源授权」中把告警组授权给指定项目使用。
3. **告警模板（Mustache）**：使用 `{{变量名}}` 定义告警标题与正文格式（`HTML`、`MARKDOWN`、`TEXT`、`JSON`），对所有登录用户公开可见、可复用。
4. **告警规则**：统一管理触发条件与通知路由（绑定告警组与模板），取代分散在工作流启动、定时调度、项目偏好、任务超时与 SQL 任务中的旧版告警配置。

告警模块支持场景如下：
<img src="../../../../img/alert/alert_scenarios_zh.png">

### 创建告警实例与告警组

1. 进入 `安全中心 → 告警实例管理`，点击创建告警实例，选择对应的告警插件并填写通道参数。
   - 可选配置 **默认模板**：当命中规则未显式指定模板或通道覆盖时，将使用该插件实例的默认模板。
   - 点击 `测试发送` 可验证通道连通性；已保存的实例还支持选择具体模板发送测试消息。
2. 进入 `安全中心 → 告警组管理`，创建告警组并关联一个或多个告警实例。列表会同时展示已选实例绑定的默认模板。
3. 若该告警组需要供具体项目或工作流规则使用，请前往 `项目管理 → 资源授权` 将该告警组授予对应项目。

![alert-instance01](../../../../img/new_ui/dev/alert/alert_instance01.png)
![alert-instance02](../../../../img/new_ui/dev/alert/alert_instance02.png)
![alert-instance03](../../../../img/new_ui/dev/alert/alert_instance03.png)
![alert-instance04](../../../../img/new_ui/dev/alert/alert_instance04.png)

## 告警模板管理（Mustache）

从 3.5.0 起，所有登录用户均可在 `安全中心 → 告警模板管理` 中查看和使用公共告警模板。系统内置了 36 条只读默认模板（覆盖 9 种活跃告警事件 × 4 种输出格式），你可以直接复用，或点击 **克隆** 后按需定制。

### 模板语法与安全转义

模板采用无逻辑（logic-less）的 Mustache 语法，不会执行脚本或 Java 反射，仅向模板暴露纯标量上下文，避免 SSTI 风险：

- 变量替换：`{{workflowInstanceName}}`
- 条件块 / 反转块：`{{#taskName}}任务：{{taskName}}{{/taskName}}`、`{{^taskName}}无任务上下文{{/taskName}}`
- 原始不转义输出：`{{{rawField}}}`（仅在明确需要输出原始 HTML 或 Markdown 语法时使用）

不同输出格式会自动应用对应的转义策略：

|     格式     |                              转义行为                              |                   典型适用通道                   |
|------------|----------------------------------------------------------------|--------------------------------------------|
| `HTML`     | 默认做 HTML 转义防止 XSS 与破坏表格；支持 `{{{...}}}` 原样输出                    | Email、WebexTeams、Telegram                  |
| `MARKDOWN` | 自动转义 `\|`、反引号、方括号、反斜杠与换行符，避免破坏 Markdown 表格；支持 `{{{...}}}` 原样输出 | 钉钉、飞书、企业微信、Slack                           |
| `JSON`     | 自动转义双引号、反斜杠、换行符与控制字符，渲染后校验 JSON 合法性                            | HTTP Webhook、Prometheus AlertManager、阿里云语音 |
| `TEXT`     | 原样文本输出                                                         | Script、PagerDuty、纯文本通道                     |

> 当模板渲染出现异常时，Alert Server 会自动回退到对应事件与格式的内置默认模板并在投递日志中记录原因，不会静默丢失告警。

### 模板工作台与预览

点击 **创建模板** 或 **编辑 / 查看** 即可进入三栏工作台：

- **左侧变量栏**：按「系统及链接」「工作流」「任务」分组展示当前事件的可用变量，支持搜索、悬停查看说明与示例值；编辑模式下点击即可插入光标处，任意模式下均可点击复制 `{{变量名}}`。
- **中间编辑区**：提供 Monaco 编辑器语法高亮与输入 `{{` 自动补全。
- **右侧实时预览**：支持切换 **模拟数据** 或 **历史工作流实例**（需具备对应项目的 `VIEW` 权限）进行防抖实时预览；HTML 在无脚本沙箱 `iframe` 中安全渲染。管理员还可在工作台直接选择已保存的告警实例执行 **测试发送**。

### 常用模板变量

- **系统与链接**：`uiBaseUrl`、`workflowInstanceUrl`、`taskInstanceUrl`、`alertTime`、`severity`、`ruleName`、`alertType`、`event`、`warnLevel`、`duration`
- **工作流**：`projectCode`、`projectName`、`owner`、`workflowDefinitionCode`、`workflowDefinitionName`、`workflowDefinitionVersion`、`workflowInstanceId`、`workflowInstanceName`、`workflowExecutionStatus`、`commandType`、`modifyBy`、`recovery`、`runTimes`、`workflowStartTime`、`workflowEndTime`、`workflowHost`
- **任务（任务类事件可用）**：
  - 任务定义：`taskDefinitionCode`、`taskDefinitionName`、`taskDefinitionVersion`、`taskDefinitionDescription`、`taskModifyBy`
  - 任务实例：`taskInstanceId`、`taskCode`、`taskName`、`taskInstanceName`、`taskType`、`taskState`、`taskExecutionStatus`、`retryTimes`、`taskMaxRetryTimes`、`taskRetryInterval`、`taskFirstSubmitTime`、`taskSubmitTime`、`taskStartTime`、`taskEndTime`、`taskDuration`、`taskHost`、`taskPriority`、`taskWorkerGroup`、`taskEnvironmentCode`、`taskExecutorName`、`taskAppLink`、`taskExecutePath`、`taskPid`、`taskDryRun`、`logPath`、`taskResult`、`taskResultTitle`、`errorLogSnippet`

> **如何生成可点击的工作流 / 任务实例链接**：在 Master 与 API Server 的 `application.yaml` 中配置 `alert.ui-base-url`（例如 `https://ds.example.com/dolphinscheduler/ui`），系统会自动拼接 `{{workflowInstanceUrl}}` 与 `{{taskInstanceUrl}}`。未配置时这两个变量为空。

## 告警规则管理

告警规则是工作流与任务通知的统一配置入口，支持在 `安全中心 → 告警规则管理`（全局视图）或项目左侧菜单 `项目告警规则` 中查看与维护。**告警规则完全按需配置，不强制每个项目或全局都必须存在规则。**

### 核心配置项

- **作用域（Scope）**：
  - `GLOBAL`（全局）：由系统管理员维护，对所有项目生效。
  - `PROJECT`（项目）：对指定项目内的所有工作流/任务生效。
  - `WORKFLOW`（工作流）：仅对指定项目下选中的工作流定义生效。
- **触发事件（9 种活跃类型）**：工作流失败、工作流成功、工作流阻塞（串行等待）、工作流超时、任务失败、任务成功、任务超时、任务结果（SQL 查询任务开启发送结果开关时触发）、任务重试。
- **高级过滤条件（可选）**：支持按最小重试次数、最小持续时间（秒）、任务类型、任务编码与工作流状态进一步过滤。
- **通知路由与分通道模板覆盖**：
  - 为规则绑定一个告警组（`PROJECT` / `WORKFLOW` 规则仅可选择已授权给该项目的告警组）及可选的规则主模板。
  - 当同一个告警组内包含多种不同格式的通道（如同时发送 Email HTML、钉钉 Markdown 和 HTTP JSON）时，可展开 **分通道模板覆盖（可选）**，按告警实例或已注册插件类型为特定通道指定专属模板。

### 模板生效优先级

Alert Server 会针对告警组内的每个通道实例独立渲染，模板按以下优先级解析（从高到低）：

1. **分通道模板覆盖**：按告警实例 ID 匹配 > 按告警插件注册名称匹配
2. **规则主模板**
3. **告警插件实例默认模板**
4. **内置默认模板**（按事件类型与通道默认格式自动匹配）

> **HTTP 通道（POST / PUT）提示**：未显式指定模板而走「内置默认模板」自动渲染时，若实例配置了 `请求体(Body)`，仍保留原有 `Body` 包装与配置的 `Content-Type`；一旦显式绑定了规则模板、分通道覆盖、实例默认模板或执行模板测试发送，则直接发送渲染后的原始正文并按模板格式设置 `Content-Type`，此时需在模板中包含目标接口所需的全部字段（详见 [HTTP 告警](http.md)）。

### 试运行与缓存刷新

- 点击工具栏的 **试运行（Dry-Run）**，选择模拟事件与级联的项目 / 工作流 / 任务参数，即可预览哪些已启用规则会被命中，整个过程不会落库也不会发送真实告警。
- 独立部署场景下，Master 与 API 侧的规则评估器缓存支持通过 `alert.rule-cache-ttl-seconds` 配置刷新周期（默认 60 秒）；Alert Server 侧的编译模板与通道覆盖缓存按固定 60 秒周期刷新。

### 既有表单的收敛变化

工作流启动、定时调度、项目偏好、任务超时与 SQL 查询任务页面已移除内联的告警类型与告警组选择项，改为只读展示当前生效的告警规则数量与摘要。任务超时设置仍保留「超时阈值」与「超时终止任务」策略；SQL 查询任务仍保留结果通知开关（开启后在查询完成时触发 `TASK_RESULT` 事件交由告警规则路由）。
