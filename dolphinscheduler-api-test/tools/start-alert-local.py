#!/usr/bin/env python3
# Licensed to the Apache Software Foundation (ASF) under one or more
# contributor license agreements. See the NOTICE file distributed with
# this work for additional information regarding copyright ownership.
# The ASF licenses this file to You under the Apache License, Version 2.0
# (the "License"); you may not use this file except in compliance with
# the License. You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

"""Start the already-built Java 8 StandaloneServer and Vite for alert API tests."""

import argparse
import json
import os
from pathlib import Path
import signal
import socket
import subprocess
import time
import urllib.request
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--java8-home", default=os.environ.get("JAVA_HOME"))
parser.add_argument("--no-ui", action="store_true", help="Start only the backend for temporary API verification")
parser.add_argument("--receiver-port", type=int, default=18080, help="WireMock published HTTP port")
parser.add_argument("--restart", action="store_true", help="Restart only the recorded StandaloneServer")
args = parser.parse_args()
if not args.java8_home:
    parser.error("Set JAVA_HOME to JDK 8 or supply --java8-home")
root = Path(__file__).resolve().parents[2]
runtime = root / "dolphinscheduler-standalone-server/target/live"
runtime.mkdir(parents=True, exist_ok=True)
java = str(Path(args.java8_home) / "bin/java")
version = subprocess.run([java, "-version"], capture_output=True, text=True, check=True)
if '"1.8.' not in version.stderr:
    raise SystemExit("StandaloneServer requires JDK 8: " + version.stderr)


def listening(port):
    with socket.socket() as connection:
        return connection.connect_ex(("127.0.0.1", port)) == 0


pidfile = runtime / "standalone.pid"
if args.restart and pidfile.exists():
    pid = int(pidfile.read_text())
    process = subprocess.run(["ps", "-p", str(pid), "-o", "command="], capture_output=True, text=True)
    if process.returncode == 0:
        if "org.apache.dolphinscheduler.StandaloneServer" not in process.stdout:
            raise SystemExit("Recorded PID belongs to another process; refusing to stop it")
        os.kill(pid, signal.SIGTERM)
        for _ in range(60):
            if not listening(12345):
                break
            time.sleep(1)
        else:
            raise SystemExit("StandaloneServer did not stop; inspect its log")
if listening(12345):
    raise SystemExit("Port 12345 is occupied; use --restart for this script's server or stop its owner")

dependency_file = runtime / "dependencies.txt"
environment = dict(os.environ, JAVA_HOME=args.java8_home)
with (runtime / "classpath-build.log").open("w") as log:
    subprocess.run([str(root / "mvnw"), "-o", "-pl", "dolphinscheduler-standalone-server",
                    "dependency:build-classpath", "-Dmdep.outputFile=" + str(dependency_file)],
                   cwd=root, env=environment, stdout=log, stderr=subprocess.STDOUT, check=True)
dependencies = dependency_file.read_text().strip().split(os.pathsep)
artifacts = {Path(path).parents[1].name for path in dependencies
             if "/org/apache/dolphinscheduler/" in path}
classes = [root / "dolphinscheduler-standalone-server/target/classes"]
namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
for pom in root.rglob("pom.xml"):
    if "target" in pom.parts or "node_modules" in pom.parts:
        continue
    artifact = ET.parse(pom).getroot().find("m:artifactId", namespace)
    if artifact is not None and artifact.text in artifacts:
        output = pom.parent / "target/classes"
        if not output.is_dir():
            raise SystemExit("Build required: missing " + str(output))
        classes.append(output)
classpath = os.pathsep.join([str(path) for path in classes] + [
    path for path in dependencies if "/org/apache/dolphinscheduler/" not in path])
(runtime / "runtime-classpath.txt").write_text(classpath)
endpoints = {"pagerduty": "/pagerduty", "webex": "/webex", "wechat": "/wechat",
             "telegram": "/telegram", "slack": "/slack/", "aliyunvoice": ""}
command = [java, "-Xmx2g"] + [
    "-Ddolphinscheduler.alert.endpoint." + name + "=http://127.0.0.1:" + str(args.receiver_port) + path
    for name, path in endpoints.items()]
command += ["-cp", classpath, "org.apache.dolphinscheduler.StandaloneServer",
            "--alert.ui-base-url=http://127.0.0.1:5173", "--alert.rule-cache-ttl-seconds=1",
            "--master.server-load-protection.enabled=false", "--worker.server-load-protection.enabled=false"]
with (runtime / "standalone.log").open("w") as log:
    server = subprocess.Popen(command, cwd=runtime, env=environment,
                              stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
pidfile.write_text(str(server.pid))
for _ in range(180):
    if server.poll() is not None:
        raise SystemExit("StandaloneServer exited; inspect " + str(runtime / "standalone.log"))
    if listening(12345):
        with urllib.request.urlopen("http://127.0.0.1:12345/dolphinscheduler/actuator/health") as response:
            if json.load(response)["status"] == "UP":
                break
    time.sleep(1)
else:
    raise SystemExit("StandaloneServer did not become healthy; inspect its log")
if not args.no_ui and not listening(5173):
    ui = root / "dolphinscheduler-ui"
    ui_runtime = ui / "target/dsip109-live"
    ui_runtime.mkdir(parents=True, exist_ok=True)
    with (ui_runtime / "ui.log").open("w") as log:
        process = subprocess.Popen(["npm", "run", "dev", "--", "--host", "127.0.0.1", "--port", "5173"],
                                   cwd=ui, stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
    (ui_runtime / "ui.pid").write_text(str(process.pid))
print("StandaloneServer healthy, PID", server.pid, "logs:", runtime / "standalone.log")
print("Receiver containers start and stop inside each API test class")
if not args.no_ui:
    print("UI: http://127.0.0.1:5173")
