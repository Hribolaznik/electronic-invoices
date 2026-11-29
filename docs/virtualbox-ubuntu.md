# Running the demo in VirtualBox on Ubuntu 24.04

This guide sets up the prototype in a VirtualBox virtual machine on an Ubuntu 24.04 LTS host, runs it with
PostgreSQL through Docker Compose, and opens the registration page and the API from the host's browser and
terminal. Plan for about 45 minutes, most of it the Ubuntu install and the first Docker build.

```
Ubuntu 24.04 host                                   VirtualBox VM "eracuni-demo" (Ubuntu Server 24.04)
  browser  http://localhost:8080  ──NAT port fwd──▶  :8080  app container (Java 21, Spring Boot)
  terminal ssh -p 2222 you@localhost ─────────────▶  :22    sshd                │
                                                             postgres container ◀┘  (volume pgdata)
```

## 1. Install VirtualBox on the host

```bash
sudo apt update
sudo apt install -y virtualbox                        # VirtualBox 7.0 from Ubuntu's repositories
sudo usermod -aG vboxusers $USER                     # log out and back in afterwards
```

Oracle's own packages (7.1 or newer, from virtualbox.org) work the same way if you prefer a newer release.

Two things can stop VMs from starting on an Ubuntu host:

* **Secure Boot.** During the install apt asks you to set a password to enrol a key (MOK). Reboot, choose
  *Enroll MOK* in the blue screen, and enter that password. Without it the `vboxdrv` kernel module will not load
  (`modprobe vboxdrv` fails, or VirtualBox says the kernel driver is not installed).
* **KVM holding the CPU's virtualisation extensions.** Newer kernels load KVM at boot, and VirtualBox then fails
  with `VERR_VMX_IN_VMX_ROOT_MODE` (Intel) or `VERR_SVM_IN_USE` (AMD). Fix for the current boot:
  `sudo modprobe -r kvm_intel kvm` (or `kvm_amd kvm`). To make it permanent, add `kvm.enable_virt_at_load=0` to
  `GRUB_CMDLINE_LINUX_DEFAULT` in `/etc/default/grub`, then `sudo update-grub` and reboot.

Also make sure virtualisation (Intel VT-x / AMD-V) is turned on in the BIOS/UEFI.

## 2. Download the guest operating system

Download the **Ubuntu Server 24.04 LTS** ISO (`ubuntu-24.04.x-live-server-amd64.iso`) from
<https://ubuntu.com/download/server>. A desktop ISO also works, but the server image is smaller and is all the
demo needs.

## 3. Create the VM

### Sizing

| Resource | Minimum | Recommended | Why |
|---|---|---|---|
| CPUs | 2 | 2–4 | the Maven build in the first `docker compose up` is CPU-bound |
| Memory | 3 GB | 4 GB | Maven build, PostgreSQL and the JVM run at the same time on the first start |
| Disk | 20 GB | 25 GB, dynamically allocated | Ubuntu ~5 GB, Docker images ~2 GB, Maven cache inside the build ~0.5 GB |
| Network | NAT | NAT with port forwarding (below) | the host reaches the VM through `localhost`, nothing is exposed to your LAN |

### In the VirtualBox window

1. **Machine → New.** Name `eracuni-demo`, ISO image: the file from step 2, type *Linux*, version *Ubuntu (64-bit)*.
   Tick **Skip Unattended Installation**, so you choose the user name and enable SSH yourself.
2. **Hardware:** memory 4096 MB, 2 processors. Keep *Enable EFI* off (either works, off is simpler).
3. **Hard disk:** create a virtual disk of 25 GB, VDI, dynamically allocated.
4. **Finish**, then select the VM → **Settings → Network → Adapter 1**: *Attached to: NAT* → **Advanced → Port
   Forwarding**, and add:

   | Name | Protocol | Host IP | Host port | Guest IP | Guest port |
   |---|---|---|---|---|---|
   | web | TCP | 127.0.0.1 | 8080 | | 8080 |
   | ssh | TCP | 127.0.0.1 | 2222 | | 22 |

   If something on the host already uses port 8080, choose another host port (for example 18080) and use that
   number wherever this guide says `localhost:8080` on the host.

### Or from the host terminal

The same VM with `VBoxManage` (run with the VM powered off):

```bash
VM=eracuni-demo
ISO=~/Downloads/ubuntu-24.04.3-live-server-amd64.iso      # adjust to the file you downloaded
VBoxManage createvm --name $VM --ostype Ubuntu_64 --register
VBoxManage modifyvm $VM --memory 4096 --cpus 2 --nic1 nat --graphicscontroller vmsvga --vram 16
VBoxManage modifyvm $VM --natpf1 "web,tcp,127.0.0.1,8080,,8080" --natpf1 "ssh,tcp,127.0.0.1,2222,,22"
VBoxManage createmedium disk --filename ~/"VirtualBox VMs/$VM/$VM.vdi" --size 25600 --variant Standard
VBoxManage storagectl $VM --name SATA --add sata --controller IntelAhci
VBoxManage storageattach $VM --storagectl SATA --port 0 --device 0 --type hdd --medium ~/"VirtualBox VMs/$VM/$VM.vdi"
VBoxManage storageattach $VM --storagectl SATA --port 1 --device 0 --type dvddrive --medium "$ISO"
VBoxManage startvm $VM
```

To add a forwarding rule to a VM that is already running, use `VBoxManage controlvm eracuni-demo natpf1
"web,tcp,127.0.0.1,8080,,8080"`.

## 4. Install Ubuntu Server in the VM

Start the VM and go through the installer with the defaults, except:

* **Profile:** pick your user name and password (this guide uses `demo`).
* **SSH:** tick **Install OpenSSH server**.
* **Featured server snaps:** leave everything unticked. In particular, do **not** pick the `docker` snap; Docker
  is installed from apt in the next step.

When it finishes, choose *Reboot Now* (press Enter if it asks you to remove the installation medium). Log in once
on the VM console to check it boots, then from now on work from the host terminal:

```bash
ssh -p 2222 demo@localhost
```

Copy and paste work in an SSH session, which makes the rest of the guide much easier than typing into the VM
window.

## 5. Install Docker and get the code (inside the VM)

```bash
sudo apt update && sudo apt upgrade -y
sudo apt install -y docker.io docker-compose-v2 docker-buildx git curl python3
sudo usermod -aG docker $USER
exit                                   # log out so the docker group applies, then:
```

```bash
ssh -p 2222 demo@localhost
docker compose version                 # should print "Docker Compose version v2.x"
git clone https://github.com/hribolaznik/electronic-invoices.git
cd electronic-invoices
```

Docker's own packages (`docker-ce` and `docker-compose-plugin` from download.docker.com) work equally well, if you
already use those.

## 6. Start the prototype with PostgreSQL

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

## 7. Open it from the host

On the **host**, open:

* <http://localhost:8080/>: company registration (Slovenian/English). Fill it in and you get an API key and a
  ready-to-run curl command. Use `localhost` rather than the VM's IP address: the *Copy* button only works on
  `localhost` or HTTPS pages.
* <http://localhost:8080/openapi.yaml>: the API description, for the accounting-program integration.

The demo company is preloaded with API key `demo-key-123`. The admin listing of registrations:

```bash
curl -s localhost:8080/api/v1/registrations -H 'X-Admin-Key: admin-dev-key' | python3 -m json.tool
```

To use a different admin key, start with `EROUTE_ADMIN_KEY=something-secret docker compose up -d`.

## 8. Send a sample invoice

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

### One invoice, step by step (from the host or the VM)

This is the call an accounting program makes. The samples are issued by the demo company, so send them with
`demo-key-123`; the platform rejects an invoice whose seller tax number does not match the company that owns the
API key.

```bash
# get a sample (on the host; inside the VM it is already in samples/)
curl -sO https://raw.githubusercontent.com/hribolaznik/electronic-invoices/main/samples/eslog-to-ujp-recipient.xml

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
sed -i 's/2026-ESLOG-0001/2026-ESLOG-0002/g' eslog-to-ujp-recipient.xml   # then send with Idempotency-Key: ERP-2026-0002
```

From a clone of the repository on the host, `./demo.sh` works as well, because the port forward makes the VM's
port 8080 the host's `localhost:8080`.

## 9. Day-to-day commands (inside the VM)

| Task | Command |
|---|---|
| Status of the containers | `docker compose ps` |
| Follow the app log | `docker compose logs -f app` |
| Stop (data kept) | `docker compose down` |
| Start again | `docker compose up -d` |
| Update to the latest code | `git pull && docker compose up -d --build` |
| Wipe all invoices and companies, start fresh | `docker compose down -v && docker compose up -d` |
| Shut the VM down cleanly | `sudo poweroff` |

Take a VirtualBox snapshot (*Machine → Take Snapshot*) after step 8 if you want to return to a known-good demo
state before showing it to someone.

## 10. Without Docker (alternative)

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
| Host browser: *connection refused* on `localhost:8080` | Check `docker compose ps` in the VM shows `app` as *Up*, and that the `web` port-forwarding rule exists (*Settings → Network → Advanced → Port Forwarding*). `curl localhost:8080` inside the VM tells you which side the problem is on. |
| VirtualBox: *port 8080 already in use* when starting the VM | Another program on the host uses 8080. Change the rule's host port (e.g. 18080) and open `localhost:18080`. |
| `permission denied … /var/run/docker.sock` | You have not logged out and in since `usermod -aG docker`. Run `exit` and SSH in again. |
| Build stops with `Killed` or exit code 137 | The VM ran out of memory. Power it off, give it 4 GB, start again. |
| Build fails downloading Maven dependencies | The VM has no internet access. Check `curl -I https://repo.maven.apache.org` in the VM; with NAT it uses the host's connection. |
| `app` keeps restarting | `docker compose logs app`; usually PostgreSQL is not up yet (it retries) or the database was created with other credentials, in which case `docker compose down -v` resets it. |
| Invoices stay at `VALIDATED` | The dispatcher runs every 0.5 s; wait a few seconds. If they stay there, look for errors in `docker compose logs app`. |
