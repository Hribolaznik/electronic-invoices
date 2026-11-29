# Running the demo in an Ubuntu VM in VirtualBox (Windows host)

This guide runs the prototype with PostgreSQL through Docker Compose inside an **existing Ubuntu 24.04 Desktop
virtual machine** in VirtualBox on a **Windows 10** laptop. You can open the registration page in Firefox inside
the VM, and, after one port-forwarding rule, in the browser in Windows too. It takes about 20 minutes, most of it
the first Docker build.

```
Windows 10 laptop                                   VirtualBox VM (Ubuntu 24.04 Desktop, Firefox → localhost:8080)
  browser    http://localhost:8080  ──NAT port fwd──▶  :8080  app container (Java 21, Spring Boot)
  PowerShell ssh -p 2222 you@localhost ─────────────▶  :22    sshd (optional)  │
                                                               postgres container ◀┘  (volume pgdata)
```

Commands marked **PowerShell** run in Windows. Everything else runs in Ubuntu's **Terminal** app inside the VM:
press `Ctrl+Alt+T`, or click *Show Apps* (the grid at the bottom of the dock) and search for *Terminal*. To paste
into the Terminal, use `Ctrl+Shift+V`.

## 1. Check the VM's resources

Shut the VM down (in Ubuntu: top-right menu → power icon → *Power Off*), select it in VirtualBox and open
**Settings**:

| Setting | Where | Minimum | Recommended | Why |
|---|---|---|---|---|
| Memory | System → Motherboard → Base Memory | 4 GB | 6 GB | the desktop and Firefox take ~2 GB; the Maven build, PostgreSQL and the JVM run at the same time on the first start |
| CPUs | System → Processor | 2 | 2–4 | the first build is CPU-bound |
| Video memory | Display → Screen | 16 MB | 128 MB | a smoother desktop |
| Free disk in the VM | `df -h /` in the Terminal | 5 GB | 10 GB | Docker images ~2 GB plus the build |

Leave roughly half of the laptop's memory to Windows. If the VM's disk is nearly full, enlarge it under
**File → Tools → Virtual Media Manager** (VirtualBox 7) and then grow the partition inside Ubuntu.

## 2. Forward ports from Windows to the VM

You can skip this step if you will only use Firefox inside the VM. To open the demo from Windows (its browser, or
an accounting program on the laptop), forward the port: with the default **NAT** network, Windows cannot reach
the VM's ports otherwise.

**Settings → Network → Adapter 1** should say *Attached to: NAT*. Open **Advanced → Port Forwarding** and add:

| Name | Protocol | Host IP | Host port | Guest IP | Guest port |
|---|---|---|---|---|---|
| web | TCP | 127.0.0.1 | 8080 | | 8080 |
| ssh | TCP | 127.0.0.1 | 2222 | | 22 |

The `ssh` rule is only needed for the SSH option in step 3. Rules can be added while the VM is running. With *Host IP*
set to `127.0.0.1`, only the laptop itself can reach the demo, not other devices on your Wi-Fi, and the Windows
firewall does not ask for permission.

The same from **PowerShell** (adjust the VM name to what VirtualBox shows):

```powershell
$vbox = "C:\Program Files\Oracle\VirtualBox\VBoxManage.exe"
& $vbox list vms                                                    # find the VM's exact name
& $vbox controlvm "Ubuntu" natpf1 "web,tcp,127.0.0.1,8080,,8080"    # VM running
& $vbox controlvm "Ubuntu" natpf1 "ssh,tcp,127.0.0.1,2222,,22"
# VM powered off: use  modifyvm "Ubuntu" --natpf1 "web,tcp,127.0.0.1,8080,,8080"  instead
```

If something in Windows already uses port 8080, pick another host port (for example 18080) and use that number
wherever this guide says `localhost:8080` in Windows. `netstat -ano | findstr :8080` in PowerShell shows whether the
port is taken.

*Using a Bridged Adapter instead?* Then no forwarding is needed: find the VM's address with `ip -4 addr` and open
`http://<that address>:8080`. NAT with forwarding is recommended because the registration page's *Copy* button
only works on `localhost` or HTTPS pages, and the demo stays off your local network.

## 3. Copy and paste between Windows and the VM

Typing the commands below by hand is error-prone, so make copy and paste work first. Either option is fine.

**Guest Additions (recommended for the desktop).** They also let the VM window resize with the desktop. In the VM's
Terminal:

```bash
sudo apt update && sudo apt install -y bzip2 gcc make perl
```

Then in the VM window's menu choose **Devices → Insert Guest Additions CD image**. Ubuntu shows the CD in the
dock; open it, right-click in the file window → *Open in Terminal*, and run `sudo ./VBoxLinuxAdditions.run`.
Reboot the VM, then turn on **Devices → Shared Clipboard → Bidirectional**. Copy in Windows with `Ctrl+C` and
paste into the Terminal with `Ctrl+Shift+V`.

An easy alternative: open this guide in Firefox inside the VM
(<https://github.com/hribolaznik/electronic-invoices/blob/main/docs/virtualbox.md>) and copy from there.

**SSH from PowerShell.** Install the server in the VM with `sudo apt install -y openssh-server`, add the `ssh`
forwarding rule from step 2, and connect from **PowerShell** (Windows 10 has the OpenSSH client built in; if `ssh`
is not found, add it under *Settings → Apps → Optional features → OpenSSH Client*):

```powershell
ssh -p 2222 your-ubuntu-user@localhost
```

## 4. Install Docker and get the code (inside the VM)

```bash
sudo apt update && sudo apt upgrade -y
sudo apt install -y docker.io docker-compose-v2 docker-buildx git curl python3
sudo usermod -aG docker $USER
```

Log out and back in so the `docker` group applies: top-right menu → power icon → *Log Out*, then log in again
(rebooting the VM works too; over SSH, `exit` and connect again). Open the Terminal again, then:

```bash
docker compose version                 # should print "Docker Compose version v2.x"
git clone https://github.com/hribolaznik/electronic-invoices.git
cd electronic-invoices
```

If Docker is already installed as a snap (`snap list docker` shows it), remove it first with
`sudo snap remove docker`, so two Docker engines do not compete. Docker's own packages (`docker-ce` and
`docker-compose-plugin` from download.docker.com) work as well as Ubuntu's, if you already use those.

## 5. Start the prototype with PostgreSQL

```bash
docker compose up -d --build
```

The first run takes about 5 minutes: it downloads the PostgreSQL, Maven and Java images and every Maven
dependency, then builds the jar inside a container. You do not need Java or Maven installed in the VM. Later
starts take a few seconds.

Watch it start:

```bash
docker compose logs -f app             # wait for "Started EroutePrototypeApplication", then Ctrl+C
curl -s localhost:8080/actuator/health # {"status":"UP",...}
```

What Compose sets up (see [`docker-compose.yml`](../docker-compose.yml)):

* `postgres`: PostgreSQL 17, database/user/password `eroute`. Its data lives in the `pgdata` volume, so invoices
  and registered companies survive `docker compose down` and VM reboots. Port 5432 is only reachable from inside
  the VM (`psql -h localhost -U eroute eroute`, password `eroute`, after `sudo apt install postgresql-client`).
* `app`: the prototype with the `postgres` profile. Flyway creates the schema and loads the demo data on the
  first start. Stored invoice XML lives in the `payloads` volume.
* Both have `restart: unless-stopped`, so they come back by themselves after the VM reboots.

## 6. Open it in a browser

In a browser **in Windows** (needs the `web` rule from step 2), open:

* <http://localhost:8080/>: company registration (Slovenian/English). Fill it in and you get an API key and a
  ready-to-run curl command. Use `localhost` rather than the VM's IP address: the *Copy* button only works on
  `localhost` or HTTPS pages.
* <http://localhost:8080/openapi.yaml>: the API description, for the accounting-program integration.

The same addresses work in **Firefox inside the VM**, without any port forwarding.

The demo company is preloaded with API key `demo-key-123`. The admin listing of registrations (inside the VM):

```bash
curl -s localhost:8080/api/v1/registrations -H 'X-Admin-Key: admin-dev-key' | python3 -m json.tool
```

To use a different admin key, start with `EROUTE_ADMIN_KEY=something-secret docker compose up -d`.

## 7. Send a sample invoice

### All samples at once (inside the VM)

```bash
./demo.sh
```

Expected result, after about 8 seconds:

```
eslog-invalid.xml                    INVALID    -
eslog-rejected-by-recipient.xml      REJECTED   UJP     RCPT-…
eslog-to-local-recipient.xml         DELIVERED  LOCAL   local-receipt-…
eslog-to-ujp-recipient.xml           APPROVED   UJP     RCPT-…
eslog-unknown-recipient.xml          FAILED     -       No route for recipient tax ID 31415920 …
ubl-peppol-invoice.xml               DELIVERED  PEPPOL  AS4-RCPT-…
```

The [README](../README.md#run-it) explains why each sample ends where it does.

### One invoice, step by step (inside the VM)

This is the call an accounting program makes. The samples are issued by the demo company, so send them with
`demo-key-123`; the platform rejects an invoice whose seller tax number does not match the company that owns the
API key.

```bash
cd samples

# 1. can the buyer receive e-invoices, and over which channel?
curl -s localhost:8080/api/v1/recipients/55512348 -H 'X-Api-Key: demo-key-123' | python3 -m json.tool

# 2. send it; note the "id" in the response
curl -s -X POST localhost:8080/api/v1/documents \
  -H 'X-Api-Key: demo-key-123' -H 'Content-Type: application/xml' -H 'Idempotency-Key: ERP-2026-0001' \
  --data-binary @eslog-to-ujp-recipient.xml | python3 -m json.tool

# 3. follow it: RECEIVED → VALIDATED → DISPATCHING → SENT → DELIVERED → APPROVED within ~6 s
ID=<id from step 2>
curl -s localhost:8080/api/v1/documents/$ID -H 'X-Api-Key: demo-key-123' | python3 -m json.tool
curl -s localhost:8080/api/v1/documents/$ID/events -H 'X-Api-Key: demo-key-123' | python3 -m json.tool
curl -s localhost:8080/api/v1/documents/$ID/receipt -H 'X-Api-Key: demo-key-123' | python3 -m json.tool
```

Sending the same file again, or anything with an `Idempotency-Key` already used, returns the first document with
HTTP 200 and `"duplicate": true` instead of sending it twice. So if you already ran `./demo.sh`, step 2 shows the
document that `demo.sh` sent. To send a fresh one, change the invoice number and the key:

```bash
sed 's/2026-ESLOG-0001/2026-ESLOG-0002/g' eslog-to-ujp-recipient.xml > /tmp/invoice-0002.xml
# then repeat step 2 with  --data-binary @/tmp/invoice-0002.xml  and  Idempotency-Key: ERP-2026-0002
```

### From Windows PowerShell

The port forward makes the API reachable from Windows too, which is how an accounting program on the laptop would
call it. In Windows PowerShell 5, `curl` is an alias for `Invoke-WebRequest`, so call `curl.exe` (built into
Windows 10) explicitly:

```powershell
curl.exe -s -O https://raw.githubusercontent.com/hribolaznik/electronic-invoices/main/samples/eslog-to-ujp-recipient.xml
curl.exe -s http://localhost:8080/api/v1/recipients/55512348 -H "X-Api-Key: demo-key-123"
curl.exe -s -X POST http://localhost:8080/api/v1/documents -H "X-Api-Key: demo-key-123" `
  -H "Content-Type: application/xml" -H "Idempotency-Key: ERP-2026-0003" --data-binary "@eslog-to-ujp-recipient.xml"
curl.exe -s http://localhost:8080/api/v1/documents/<id> -H "X-Api-Key: demo-key-123"
```

## 8. Day-to-day commands (inside the VM)

| Task | Command |
|---|---|
| Status of the containers | `docker compose ps` |
| Follow the app log | `docker compose logs -f app` |
| Stop (data kept) | `docker compose down` |
| Start again | `docker compose up -d` |
| Update to the latest code | `git pull && docker compose up -d --build` |
| Wipe all invoices and companies, start fresh | `docker compose down -v && docker compose up -d` |
| Shut the VM down cleanly | `sudo poweroff` |

Take a VirtualBox snapshot (*Machine → Take Snapshot*) after step 7 if you want to return to a known-good demo
state before showing it to someone.

To work on the code in IntelliJ IDEA inside the VM, continue with [intellij.md](intellij.md).

## 9. Without Docker (alternative)

If you would rather run the jar directly in the VM:

```bash
sudo apt install -y openjdk-21-jdk-headless maven postgresql
sudo -u postgres psql -c "CREATE USER eroute PASSWORD 'eroute';" -c "CREATE DATABASE eroute OWNER eroute;"
mvn -B package -DskipTests
java -jar target/eroute-prototype-0.1.0-SNAPSHOT.jar --spring.profiles.active=postgres
```

Leave out `--spring.profiles.active=postgres` to use the built-in in-memory H2 database instead (everything is
lost when the app stops).

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Windows browser: *can't reach this page* on `localhost:8080` | Check `docker compose ps` in the VM shows `app` as *Up*, and that the `web` port-forwarding rule exists (*Settings → Network → Advanced → Port Forwarding*) on the adapter that is *NAT*. `curl localhost:8080` inside the VM tells you which side the problem is on. |
| VirtualBox: *port 8080 already in use* / forwarding rule does nothing | Another Windows program uses 8080 (`netstat -ano \| findstr :8080` in PowerShell). Change the rule's host port (e.g. 18080) and open `localhost:18080`. |
| Green turtle icon in the VM's status bar, or the build takes far longer than 5 minutes | Windows' Hyper-V is active and VirtualBox runs on top of it, much slower. Hyper-V is switched on by WSL 2, Docker Desktop, Windows Sandbox, or *Core isolation → Memory integrity* in Windows Security. If you do not need those, turn them off: Memory integrity in *Windows Security → Device security → Core isolation*; then in an administrator PowerShell `bcdedit /set hypervisorlaunchtype off` and reboot. `bcdedit /set hypervisorlaunchtype auto` turns it back on. |
| VM will not start: `VERR_VMX_NO_VMX`, `VT-x is not available` or `AMD-V is disabled` | Either Hyper-V holds the CPU's virtualisation (fix as in the row above) or virtualisation is off in the laptop's BIOS/UEFI (enable *Intel VT-x* / *AMD-V / SVM*). |
| Only 1 CPU can be selected for the VM | Same causes as the row above. |
| `ssh: connect to host localhost port 2222: Connection refused` | `openssh-server` is not installed in the VM, or the `ssh` forwarding rule is missing. |
| `permission denied … /var/run/docker.sock` | You have not logged out and in since `usermod -aG docker`. Run `exit` and SSH in again. |
| Build stops with `Killed` or exit code 137 | The VM ran out of memory. Power it off, give it 4 GB (more for Ubuntu Desktop), start again. |
| Build fails downloading Maven dependencies | The VM has no internet access. Check `curl -I https://repo.maven.apache.org` in the VM; with NAT it uses the laptop's connection, including a company VPN, which may need a proxy. |
| `app` keeps restarting | `docker compose logs app`; usually PostgreSQL is not up yet (it retries) or the database was created with other credentials, in which case `docker compose down -v` resets it. |
| Invoices stay at `VALIDATED` | The dispatcher runs every 0.5 s; wait a few seconds. If they stay there, look for errors in `docker compose logs app`. |
