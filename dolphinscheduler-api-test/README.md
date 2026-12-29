<!--
Licensed to the Apache Software Foundation (ASF) under one or more
contributor license agreements.  See the NOTICE file distributed with
this work for additional information regarding copyright ownership.
The ASF licenses this file to You under the Apache License, Version 2.0
(the "License"); you may not use this file except in compliance with
the License.  You may obtain a copy of the License at

   http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
-->

# DolphinScheduler Backend API Test

## Page Object Model

DolphinScheduler API test respects
the [Page Object Model (POM)](https://www.selenium.dev/documentation/guidelines/page_object_models/) design pattern.
Every page of DolphinScheduler's api is abstracted into a class for better maintainability.

### Example

The login page's api is abstracted
as [`LoginPage`](dolphinscheduler-api-test-case/src/test/java/org/apache/dolphinscheduler/api/test/pages/LoginPage.java)
, with the following fields,

```java
public HttpResponse login(String username, String password) {
    Map<String, Object> params = new HashMap<>();

    params.put("userName", username);
    params.put("userPassword", password);

    RequestClient requestClient = new RequestClient();

    return requestClient.post("/login", null, params);
}
```

where `userName`, `userPassword` are the main elements on UI that we are interested in.

## Test Environment Setup

DolphinScheduler API test uses [testcontainers](https://www.testcontainers.org) to set up the testing
environment, with docker compose.

Typically, every test case needs one or more `docker-compose.yaml` files to set up all needed components, and expose the
DolphinScheduler UI port for testing. You can use `@DolphinScheduler(composeFiles = "")` and pass
the `docker-compose.yaml` files to automatically set up the environment in the test class.

```java

@DolphinScheduler(composeFiles = "docker/tenant/docker-compose.yaml")
class TenantAPITest {
}
```

## Notes

## Local development

### Mac M1
Add VM options to the test configuration in IntelliJ IDEA:
```
# In this mode you need to install docker desktop for mac and run it with locally
-Dm1_chip=true
```

### Running locally(without Docker)
```
# In this mode you need to start frontend and backend services locally
-Dlocal=true
```

### Running locally(with Docker)
```
# In this mode you only need to install docker locally
```

- To run the tests locally, you need to have the DolphinScheduler running locally. You should add `dolphinscheduler-api-test/pom.xml` to the maven project
  Since it does not participate in project compilation, it is not in the main project.
- Running run test class `org.apache.dolphinscheduler.api.test.cases.TenantAPITest` in the IDE.

---
## Running the OIDC API Test

The OIDC feature includes a dedicated API test suite that uses Testcontainers to spin up a full environment, including DolphinScheduler and a Keycloak OIDC provider.

### Step 1: Build the Local Docker Image

The API test requires a Docker image of DolphinScheduler that includes your latest code changes.

1.  **Build the image**: From the root of the project, run the following command. This creates a standalone server image tagged as `ci`.
    ```bash
    ./mvnw -B clean package -Dmaven.test.skip=true -Dspotless.skip=true -Ddocker.tag=ci -Pdocker,release
    ```
2.  **Verify the image**: Ensure the image `apache/dolphinscheduler-standalone-server:ci` was created successfully.
    ```bash
    docker images | grep "dolphinscheduler-standalone-server"
    ```

### Step 2: Run the Test Environment with Docker Compose

You can manually start the full test stack to inspect it before running the test cases.

1.  Navigate to the OIDC test resource directory:
    ```bash
    cd dolphinscheduler-api-test/dolphinscheduler-api-test-case/src/test/resources/docker/oidc-login/
    ```
2.  Start the services:
    ```bash
    docker-compose up --build
    ```
  * The `--build` flag is recommended to ensure the latest configurations are used.
  * To completely reset the environment (including the database), first run `docker-compose down -v`.

### Step 3: Run the API Test from your IDE

1.  Ensure the `dolphinscheduler-api-test` module is included in your Maven projects in your IDE.
2.  It's recommended to use **Java 11** for running the API tests.
> **Notes**: Ensure that you run the required `RegistryTestCase` and `TenantAPITest` before running the OidcLoginAPITest, as they set up the necessary prerequisites.
3. Navigate to the `OidcLoginAPITest.java` file and run it as a JUnit test. The test framework will automatically manage the Docker containers.
> **Note**: Before running the API test using the IDE run button, ensure that port `8081` is free, as Keycloak will use this port. Also, make sure Docker Desktop is running. If you previously started the environment with `docker-compose up --build`, run `docker-compose down -v` to avoid port conflicts. The API test will automatically manage the required containers.

### Customizing the API Test Environment

You can easily customize the test environment for your own needs:

* **To modify DolphinScheduler's configuration**: Edit the `environment` section for the `dolphinscheduler` service in `docker/oidc-login/docker-compose.yaml` to change OIDC settings or other parameters.
* **To modify the OIDC provider's behavior**: Edit the `docker/oidc-login/realm-export.json` file. You can change client settings, add new test users, or modify group mappers to test different scenarios. After making changes, restart the environment with `docker-compose up --build` to apply them.


## Local alert channel end-to-end tests

These tests use the real StandaloneServer, AlertSender and channel senders. Each of the
12 channel classes covers all nine active alert types, plus actual Shell workflow success
and failure. Docker must be running in both local and Compose modes. Testcontainers
starts a real receiver for each class and removes it at teardown:

| Channels | Receiver image | Verification API |
|---|---|---|
| Email | `axllent/mailpit:v1.27.4` | Real SMTP on mapped `1025`; message/headers/HTML/text/recipients from `/api/v1/messages` and `/api/v1/message/{id}` |
| Prometheus AlertManager | `prom/alertmanager:v0.28.1` | Real acceptance and labels/annotations from `/api/v2/alerts` |
| Other ten channels | `wiremock/wiremock:3.13.1` | Explicit provider stubs and request journal via `/__admin/mappings` and `/__admin/requests` |

The pinned images support ARM64 and AMD64; `-Dm1_chip=true` selects `linux/arm64`.
The test code implements no HTTP or SMTP server. Mailpit handles SMTP/MIME, while
WireMock handles HTTP parsing, matching, headers and provider responses. Unmatched
WireMock requests fail explicitly; no catch-all success stub hides protocol mistakes.
Run classes sequentially because WireMock publishes `8080` on host port `18080`.
Set `-Dalert.receiver.http-port=...` and the backend's endpoint properties together to
change this port. Mailpit and Alertmanager use dynamically allocated host ports.
After the first image pull, deliveries use only local Docker services, without external
provider accounts or internet endpoints.
Tests create uniquely named resources and remove them in `@AfterAll`.

Build backend modules with **JDK 8**, then start the already-built server and UI:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 1.8)
./mvnw -o -pl dolphinscheduler-bom,dolphinscheduler-standalone-server -am install \
  -DskipTests -Djacoco.skip=true -Dbuild.ui.skip=true -Dbuild.assembly.skip=true -Danalyze.skip=true
python3 dolphinscheduler-api-test/tools/start-alert-local.py --java8-home "$JAVA_HOME"
# Use --no-ui for backend-only verification, --receiver-port for a custom WireMock port.
# Use --restart to restart only the StandaloneServer PID recorded by this script.
```

Install frontend dependencies first if needed (`cd dolphinscheduler-ui && npm install`).
The helper keeps the server on `12345` and Vite on `127.0.0.1:5173` running after tests.
Logs and PIDs are in `dolphinscheduler-standalone-server/target/live/` and
`dolphinscheduler-ui/target/dsip109-live/`. The server uses its embedded H2 database and
JDBC registry. It advertises `alert.ui-base-url=http://127.0.0.1:5173` and a one-second
alert rule cache TTL for deterministic live workflow checks.

Run the separate API-test reactor with **JDK 11**:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 11)
mvn -f dolphinscheduler-api-test/pom.xml -pl dolphinscheduler-api-test-case -am test \
  -Dm1_chip=true -Dlocal=true -Dtest='org.apache.dolphinscheduler.api.test.cases.alert.*APITest'
# A single channel, including its nine alert types and two workflow executions:
mvn -f dolphinscheduler-api-test/pom.xml -pl dolphinscheduler-api-test-case -am test \
  -Dm1_chip=true -Dlocal=true -Dtest=TelegramAlertChannelAPITest
```

The helper sets the following **server JVM properties**, never REST request parameters:

| Property suffix after `dolphinscheduler.alert.endpoint.` | Local value | Default when unset |
|---|---|---|
| `pagerduty` | `http://127.0.0.1:18080/pagerduty` | `https://events.pagerduty.com/v2/enqueue` |
| `webex` | `http://127.0.0.1:18080/webex` | `https://webexapis.com/v1/messages` |
| `wechat` | `http://127.0.0.1:18080/wechat` | `https://qyapi.weixin.qq.com` |
| `telegram` | `http://127.0.0.1:18080/telegram` | `https://api.telegram.org` |
| `slack` | `http://127.0.0.1:18080/slack/` | Only `https://hooks.slack.com/services/` webhooks |
| `aliyunvoice` | `http://127.0.0.1:18080` | Existing instance endpoint and SDK protocol |

For example, an existing operator-managed launch command can add
`-Ddolphinscheduler.alert.endpoint.pagerduty=http://127.0.0.1:18080/pagerduty` before
`-cp ... org.apache.dolphinscheduler.StandaloneServer`. Configure all six properties
for the complete suite. WeChat routes token, application-message and app-chat requests
under its base. Telegram appends `/bot{token}/sendMessage`. Slack overrides restrict
scheme, host, port and path prefix; user-info and lookalike hosts remain rejected.
AliyunVoice configures the real SDK endpoint and protocol from the operator URI.
Production behavior is unchanged when these properties are unset; do not enable the
local overrides on production servers.

All classes retain `@DolphinScheduler(composeFiles = "docker/basic/docker-compose.yaml")`.
Without `-Dlocal=true`, the existing Testcontainers mode starts the Standalone image;
its compose file routes the same six properties to `host.docker.internal:18080` and
mounts the script callback fixture. Build an image containing the current backend
first. Stop native services before Docker mode to free `12345`. Both modes start their receiver containers on the test host; `-Dlocal=true` skips only
the DolphinScheduler Compose container. Email and Alertmanager use their mapped
host ports; Compose reaches them through the same `host.docker.internal` mapping.

The receiver integration test uses ephemeral ports and requires no running DolphinScheduler:

```bash
mvn -f dolphinscheduler-api-test/pom.xml -pl dolphinscheduler-api-test-case -am test \
  -Dm1_chip=true -Dlocal=true -Dtest=AlertTestReceiverTest
```

It verifies provider responses, typed immutable deliveries, case-insensitive headers,
JSON/form decoding, Mailpit MIME/recipients/dot-stuffed text, Alertmanager schema
validation and alert updates, timeout diagnostics, request resets and container cleanup.

See the official [WireMock Docker documentation](https://wiremock.org/docs/standalone/docker/),
[Mailpit API documentation](https://mailpit.axllent.org/docs/api-v1/) and
[Alertmanager alerts API](https://prometheus.io/docs/alerting/latest/alerts_api/).
Aliyun's [OpenAPI SDK configuration](https://github.com/aliyun/darabonba-openapi/blob/master/main.tea)
provides the endpoint and protocol settings used by the loopback voice test.
