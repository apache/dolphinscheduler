# HTTP

If you need to use `Http script` for alerting, create an alert instance in the alert instance management and select the `Http` plugin.

## Parameter Configuration

| **Parameter** |                                           **Description**                                           |
|---------------|-----------------------------------------------------------------------------------------------------|
| URL           | The `Http` request URL needs to contain protocol, host, path and parameters if the method is `GET`. |
| Request Type  | Select the request type from `POST` or `GET` or `PUT`.                                              |
| Headers       | The headers of the `Http` request in JSON format. Not including content-type.                       |
| Body          | The request body of the `Http` request in JSON format, when using `POST` or `PUT` method to alert.  |
| Content Type  | The content-type of header.                                                                         |

> Alarm message supports the variable `${msg}`, which can be used in `URL`, `Headers`, and `Body`.
>
> **3.5.0 Template Rendering vs. Body Envelope Behavior (POST / PUT)**:
> - **Automatic built-in default rendering (no explicit template configured on the rule, channel override, or plugin instance)**: when `Body` (`bodyParams`) is non-empty, the HTTP plugin preserves your configured `Body` envelope (substituting `${msg}` with the rendered content) and configured `Content-Type`, keeping existing webhook integrations and migrated rules backward-compatible.
> - **Explicit template rendering (rule primary template, per-channel override, plugin instance default template, or template test-send)**: the HTTP plugin sends the rendered template content directly as the raw `POST` / `PUT` request body and derives `Content-Type` from the template's `formatType` (`JSON` -> `application/json`, `HTML` -> `text/html`, `MARKDOWN` / `TEXT` -> `text/plain`), bypassing `Body`. When assigning a default template or explicit rule template to an existing webhook instance, include any required envelope fields (such as `token` or `text`) directly in the template. `GET` requests and `${msg}` substitution in URL/Headers remain unchanged.

### GET HTTP

Send alert information by `Http` GET method.
The following shows the `GET` configuration example:

![http-alert-msg-config](../../../../img/alert/http-alert-example.png)
