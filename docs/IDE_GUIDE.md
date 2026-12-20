<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rupaka: IntelliJ IDEA, PyCharm and VS Code

How to open Rupaka in the three IDEs, build and test it, and run and debug it against a Drishti framework install. The IDE setup of the framework itself (its server launchers, the settings
file, the console's environment, the PKIX note behind a company proxy) is the framework's [IDE guide](https://github.com/drishti-platform/drishti/blob/main/docs/guides/IDE_GUIDE.md) and is not
repeated here. Deploying is [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md); testing is [QA_GUIDE.md](QA_GUIDE.md).

| IDE | Use it for | Open this |
|---|---|---|
| IntelliJ IDEA | the Java of `modules/rupaka`: build, debug in a running server | the root `pom.xml` of this repository |
| PyCharm | the Python: `tools/app.py`, the console part, the standalone host (`tools/rupaka.py`, `standalone/`) | this repository's folder |
| VS Code | both, in one window | `drishti-rupaka.code-workspace` |

## 1. The launchers

Launchers are named `<Product>: <verb>` and are checked in as visible files (`run-configs/*.run.xml`, and the tasks and launch entries of `drishti-rupaka.code-workspace`); there is no
`.idea`, `.run` or `.vscode` folder in the source.

| Launcher | Runs | Where |
|---|---|---|
| `Drishti Rupaka: check` | `tools/app.py check` | PyCharm, VS Code |
| `Drishti Rupaka: build` | `tools/app.py build --tests` | PyCharm, VS Code |
| `Drishti Rupaka: build module` | Maven `clean package -DskipTests -pl modules/rupaka` | IntelliJ, VS Code |
| `Drishti Rupaka: pack` | `tools/app.py pack` | PyCharm, VS Code |
| `Drishti Rupaka: install` | `tools/app.py install` | PyCharm, VS Code |
| `Drishti Rupaka: it` | `tools/app.py it` (the module's server tests) | PyCharm, VS Code |
| `Drishti Rupaka: test` | `tools/app.py test` (the console part's tests) | PyCharm, VS Code |
| `Drishti Rupaka: attach to server (port 5005)` | a remote JVM debug session on port 5005 | IntelliJ, VS Code |

The standalone host has no launcher of its own: run `tools/rupaka.py` from a terminal, or add a Python run configuration for it with `RUPAKA_DRISHTI_URL` and `RUPAKA_DRISHTI_TOKEN` in its environment; its unit tests are `standalone/tests` (pytest or unittest).

Nothing writes a machine path, creates an environment or installs a library. The launchers read environment variables you set once for the IDE:

| Variable | Value |
|---|---|
| `DRISHTI_FRAMEWORK` | the framework folder (the install Rupaka is built for) |
| `DRISHTI_LOCAL_MAVEN_REPO` | Maven's local repository folder |
| `DRISHTI_APP_HOME`, `DRISHTI_ENVS` | `install` only: Rupaka's own folder and the settings folder |

In IntelliJ and PyCharm set them under **Run, Edit Configurations, Edit configuration templates**, or in the environment you start the IDE from; in VS Code in the environment you start it from
(Windows: user environment variables, then restart VS Code). The Python is the interpreter you choose: 3.11 or newer; `test` needs `pytest` in it. Drishti makes no virtual environment.

## 2. IntelliJ IDEA (Java)

1. **Open** the root `pom.xml` as a project; the JDK is Java 25.
2. **Maven settings, once:** **Settings, Build Tools, Maven**: *User settings file* `<framework>/sdk/settings.xml` (override ticked), *Local repository* your Maven repository folder. The framework revision is the line `-Drevision=` of `.mvn/maven.config`, which Maven reads by itself.
3. Reload the Maven project; the folder **IntelliJ-rupaka** lists the Maven and Remote launchers. Run `Drishti Rupaka: build module`. A packed, installable result comes from `pack` and `install` (PyCharm or the command line).
4. **Debug in a running server:** add `-agentlibjdwp=transport=dt_socket,server=y,suspend=n,address=localhost:5005` to the server's JVM options file (`<settings>/jvm-<profile>.args`), restart, run `Drishti Rupaka: attach to server (port 5005)`. Remove the line afterwards.

## 3. PyCharm (Python)

1. Open this repository's folder (not at the same time as IntelliJ: *module not specified*).
2. **Settings, Project, Python Interpreter:** choose your Python 3.11+.
3. The folder **PyCharm-rupaka** lists the launchers: `check`, `build`, `pack`, `install`, `it`, `test`. Stop the framework before `install`.
4. Run one console test: right-click it in `console-plugin/rupaka/tests` and **Run pytest**, with `DRISHTI_FRAMEWORK` set in the run configuration.

## 4. VS Code

1. Install the recommended extensions (Python, Python Debugger, Extension Pack for Java, YAML).
2. **File, Open Workspace from File:** `drishti-rupaka.code-workspace`.
3. Set `JAVA_HOME` (JDK 25) and the variables of section 1 before starting VS Code; **Python: Select Interpreter**.
4. **Terminal, Run Task** lists the tasks under the launcher names (`build` is the default build task, `test` the default test task); **Run and Debug** lists the launch entries and the Java attach. Python is `python3`, or `py -3.13` on Windows.

## 5. When it does not work

| Symptom | Cause and fix |
|---|---|
| `check` names two revisions | the framework folder is another revision than `.mvn/maven.config`: fix `DRISHTI_FRAMEWORK` |
| IntelliJ cannot resolve the framework's artifacts | the Maven *User settings file* is not `<framework>/sdk/settings.xml`, or `build sdk --framework` was not run in the framework |
| the server refuses the `.dmod` | packed against another exec jar: `pack` and `install` again |
| `install` cannot replace a file on Windows | the framework is still running: stop it |
| the debugger cannot attach | the JVM options line is missing, or the server was not restarted |

## Known limitations and workarounds

- **JDK 25 is the project SDK.** IntelliJ: File, Project Structure, Project SDK; VS Code: the Java home of the Java extension. An IDE left on an older JDK builds nothing.
- **Maven settings and one repository.** Give Maven the framework's `sdk/settings.xml`, and one local repository shared by Risk, Rupaka and Banking, so that each finds the others it was built beside (see "Building Banking beside Risk" in the deployment guide).
- **A module's run configuration needs the framework folder by its full path:** the environment variable `DRISHTI_HOME` and the Maven option `-Ddrishti.home`, both absolute (a relative `..` misses the jar).

```bash
export DRISHTI_HOME="$(cd .. && pwd)"
mvn -s "$DRISHTI_HOME/sdk/settings.xml" -Ddrishti.home="$DRISHTI_HOME" verify
```

```powershell
$env:DRISHTI_HOME = (Resolve-Path ..).Path
mvn -s "$env:DRISHTI_HOME\sdk\settings.xml" "-Ddrishti.home=$env:DRISHTI_HOME" verify
```

PyCharm and VS Code run the console, tests and the module the same way: put `DRISHTI_HOME` in the run configuration's environment, as a full path.
