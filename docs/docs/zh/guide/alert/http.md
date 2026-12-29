# HTTP告警

如果您需要使用到`Http`（GET或POST）进行告警，请在告警实例管理里创建告警实例，选择`Http`插件。

## 参数配置

|    **参数**    |                     **描述**                     |
|--------------|------------------------------------------------|
| URL          | 访问的`Http`连接URL,需要包含协议、Host、路径，如果是GET方法可以添加参数   |
| 请求方式         | 当前支持`GET`和`POST`以及`PUT`三种请求方式                  |
| 请求头(Headers) | `Http`请求的完整请求头，以JSON为格式(注意不包含Content-Type)，非必填 |
| 请求体(Body)    | Http`请求的完整请求体，以JSON为格式，非必填                     |
| Content-Type | 请求体的`Content-Type`，默认为`application/json`       |

> 告警消息支持变量 `${msg}`，可在 `URL`、`请求头`、`请求体` 中使用，非必填。
>
> **3.5.0 模板渲染与请求体行为说明（POST / PUT）**：
> - **自动内置默认渲染（规则未显式指定主模板、分通道覆盖，且该实例未绑定默认模板）**：如果配置了非空的 `请求体(Body)`，HTTP 插件会继续保留 `请求体(Body)` 包装（将其中的 `${msg}` 替换为渲染结果）以及配置的 `Content-Type`，确保历史存量 Webhook 与升级迁移规则不受影响。
> - **显式模板渲染（规则主模板、分通道模板覆盖、插件实例默认模板或模板测试发送）**：HTTP 插件会直接将渲染后的模板内容作为 `POST` / `PUT` 的原始请求体发送，并按模板的 `formatType` 设置 `Content-Type`（`JSON` → `application/json`、`HTML` → `text/html`、`MARKDOWN` / `TEXT` → `text/plain`），此时不再套用 `请求体(Body)` 包装。因此，为已有 HTTP 实例绑定默认模板或配置显式模板时，请将目标接口所需的完整包装字段（例如 `token`、`text` 等）直接写入模板内容中。`GET` 请求及请求头/URL 中的 `${msg}` 替换行为保持不变。

### GET Http告警

GET `Http`告警指将告警结果作为参数通过`Http` GET方法进行请求。
下图是GET告警配置的示例:

![http-alert-msg-config](../../../../img/alert/http-alert-example.png)
