# Developing in IntelliJ IDEA (Ubuntu 24.04 Desktop VM)

This guide picks up after IntelliJ IDEA is installed in the Ubuntu VM from [virtualbox.md](virtualbox.md). It covers
opening the project, setting up the JDK, and running and debugging the app and its tests. The free edition of
IntelliJ IDEA (formerly Community Edition) is enough: nothing here needs Ultimate.

The repository includes what IntelliJ needs to start without manual setup:

| File | What it gives you |
|---|---|
| `pom.xml` | IntelliJ imports the project, its dependencies and Java 21 from it |
| `.run/*.run.xml` | ready-made run configurations in the toolbar (listed in step 3) |
| `mvnw` | Maven wrapper: `./mvnw test` works in a terminal without installing Maven |
| `.editorconfig` | the project's formatting (2-space indent, LF line endings) |

## 0. Before you start

* **Memory.** IntelliJ needs about 2 GB on top of the desktop. Give the VM **8 GB** if the laptop can spare it
  (VM powered off → *Settings → System → Motherboard*), or at least 6 GB.
* **Docker** from [virtualbox.md step 4](virtualbox.md#4-install-docker-and-get-the-code-inside-the-vm). It is
  only needed for the PostgreSQL configuration; the H2 configuration and the tests run without it.
* **The code.** If you already cloned it for the demo, get the latest version, which includes the files above:

  ```bash
  cd ~/electronic-invoices && git pull
  ```

  Otherwise IntelliJ can clone it for you in step 1.

## 1. Open the project

* **Already cloned:** on the Welcome screen click **Open** (or **File → Open…** in a project window), select the
  `electronic-invoices` folder, and click **OK**.
* **Not cloned yet:** **Get from VCS** (Welcome screen) or **File → New → Project from Version Control…**, URL
  `https://github.com/hribolaznik/electronic-invoices.git`, then **Clone**.

When IntelliJ asks whether to trust the project, choose **Trust Project**; otherwise it will not import the Maven
build or show the run configurations.

IntelliJ recognises `pom.xml` and imports the project. The first import downloads all dependencies and indexes them,
which takes a few minutes; watch the progress bar at the bottom right and wait until it finishes. If a pop-up offers
to *Load Maven Project*, click it.

## 2. Set up the JDK (Java 21)

Open **File → Project Structure… → Project** (`Ctrl+Alt+Shift+S`).

* If **SDK** already shows a version 21 JDK, you are done.
* Otherwise open the **SDK** list → **Download JDK…**, version **21**, vendor **Eclipse Temurin**, and click
  **Download**. IntelliJ installs it under `~/.jdks`.
  (Alternatively install it with `sudo apt install -y openjdk-21-jdk` and pick
  `/usr/lib/jvm/java-21-openjdk-amd64` under **Add JDK from disk…**.)
* **Language level:** *SDK default* (21).

Then make Maven use the same JDK: **File → Settings → Build, Execution, Deployment → Build Tools → Maven →
Runner → JRE: Use Project JDK**.

If you see red *Cannot resolve symbol* errors after this, open the **Maven** tool window (the *m* icon on the
right edge) and click **Reload All Maven Projects** (the circular arrows).

## 3. The run configurations

The run configuration list is in the toolbar at the top, next to the green ▶ and the bug icon. The repository
provides these:

| Configuration | What it does | Needs Docker |
|---|---|---|
| **App (H2)** | starts the app with the in-memory H2 database; data is gone when it stops | no |
| **App (PostgreSQL)** | first runs *PostgreSQL (Docker)*, then starts the app with the `postgres` profile against it | yes |
| **PostgreSQL (Docker)** | stops the `app` container (it would hold port 8080) and starts only the `postgres` container | yes |
| **All tests** | runs all 24 unit and integration tests | no |
| **Demo script** | runs `./demo.sh`: sends every sample invoice to the running app and prints where each ended up | no |

**Port 8080 can only be used once.** If you started the whole demo with `docker compose up -d` earlier, the `app`
container already holds port 8080. *App (PostgreSQL)* stops it for you; before *App (H2)*, run
`docker compose stop app` in a terminal (IntelliJ's own terminal: `Alt+F12`).

## 4. Run the app

1. Pick **App (H2)** (or **App (PostgreSQL)**) in the toolbar and click ▶ (`Shift+F10`).
2. The **Run** window shows the log. Wait for `Started EroutePrototypeApplication`.
3. Open <http://localhost:8080/> in Firefox for the registration page.
4. Pick **Demo script** and click ▶ to send the sample invoices. Its output appears in a second tab of the Run window.
5. Stop the app with the red square (`Ctrl+F2`).

With the port forwarding from [virtualbox.md step 2](virtualbox.md#2-forward-ports-from-windows-to-the-vm), the app
started from IntelliJ is also reachable from the browser in Windows at `http://localhost:8080`, just like the Docker
version.

To look at the PostgreSQL data, use `psql` in the terminal (`sudo apt install -y postgresql-client` first):

```bash
psql -h localhost -U eroute eroute      # password: eroute
eroute=> select id, status, channel from document order by received_at desc limit 5;
```

(The *Database* tool window is an Ultimate feature.)

## 5. Debug the app

1. Set a breakpoint by clicking in the gutter left of a line number. Good places to start:
   * `IngestionService.submit` (`src/main/java/si/eracuni/eroute/ingestion/`): every invoice that arrives over the
     REST API passes here.
   * `IngestionService.envelopeChecks`: the check that the seller is the company that owns the API key.
   * `DispatchService.dispatchDue` (`dispatch/`): picks validated documents, routes them and sends them.
2. Pick **App (H2)** and click the bug icon (`Shift+F9`).
3. Run **Demo script**, or send one invoice from the terminal (see [virtualbox.md step 7](virtualbox.md#7-send-a-sample-invoice)).
4. IntelliJ stops at the breakpoint. Step with `F8` (over) and `F7` (into), continue with `F9`, and inspect variables
   in the **Debug** window. `Alt+F8` evaluates an expression.

Tips:

* `DispatchService` runs on a background scheduler thread every 0.5 s. To keep the REST API responsive while you
  are paused there, right-click the breakpoint and set **Suspend: Thread** instead of *All*.
* The mock UJP and Peppol endpoints run in the same app (`/mock/...`), so a breakpoint in `mock/` shows what the
  "other side" receives.
* While debugging, small changes inside a method body can be applied without restarting: edit, then **Build →
  Build Project** (`Ctrl+F9`) and confirm *Reload classes*. Changes to fields, method signatures or Spring
  configuration need a restart.

## 6. Run and debug the tests

* **All tests:** pick **All tests** and click ▶. The results appear as a tree in the Run window; all 24 should be
  green in about 30 seconds.
* **One class or one test:** open it (for example `src/test/java/si/eracuni/eroute/SendPathIT.java`) and click the
  green ▶ in the gutter next to the class or a `@Test` method. Choose *Debug* there to debug a single test.
* **From the terminal**, exactly as a build server would: `./mvnw test`.

The tests use their own in-memory H2 databases and start the app on ports 18080–18083, so they run while the app
or the Docker demo is running on 8080, and they do not need Docker.

## 7. Committing your changes

IntelliJ's Git support is in the **Commit** tool window (`Alt+0`) and **Git → Push…** (`Ctrl+Shift+K`). To push to
GitHub, add your account once under **File → Settings → Version Control → GitHub → +** (*Log In via GitHub…*).
Work on a branch (**Git → New Branch…**) and open a pull request on GitHub, rather than pushing to `main`.

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| `Web server failed to start. Port 8080 was already in use.` | The Docker `app` container or another run of the app holds the port. `docker compose stop app`, or stop the other run (red square). |
| *App (PostgreSQL)*: `permission denied … docker.sock` | You have not logged out and back in since adding yourself to the `docker` group (virtualbox.md step 4). |
| *App (PostgreSQL)*: `Connection to localhost:5432 refused` | PostgreSQL is not running. Run **PostgreSQL (Docker)** and check `docker compose ps`. |
| Red *Cannot resolve symbol* everywhere, or no run configurations | The project is not trusted or not imported. **File → Invalidate Caches…** is rarely needed; first try the Maven tool window → **Reload All Maven Projects**, and check *Trust Project* was chosen. |
| `error: release version 21 not supported` | The project or Maven runner uses an older JDK. Repeat step 2, including the Maven *Runner → JRE* setting. |
| A test fails with `Address already in use` (port 1808x) | Another test run is still going. Wait for it or stop it. |
| IntelliJ is very slow or freezes | The VM is short on memory. Give it more (step 0), and check the IDE's own heap under **Help → Change Memory Settings** (2048 MB is plenty for this project). |
