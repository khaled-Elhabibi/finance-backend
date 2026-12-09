# Deploying the backend

The backend is built as a WAR (`target/finance-backend.war`) and runs on Tomcat 11 on a VM. Spring Boot 4 needs Jakarta Servlet 6.1, which means Tomcat 11. Jenkins builds it on every push to `main` and deploys it.

## Pipeline (`Jenkinsfile`)

1. **Build and test**: `./mvnw -B clean package`. A failing test stops the build.
2. **Archive**: keeps the WAR on the Jenkins build page.
3. **Deploy** (`main` only):
   1. `scp` the WAR to `/opt/tomcat/releases/` on the VM as `deploy`
   2. run `ops/deploy/remote-deploy.sh` there over `ssh`, which:
      - keeps the current WAR as `/opt/tomcat/releases/ROOT.war.prev`
      - stops Tomcat, swaps in the new WAR as `webapps/ROOT.war` (served at `/`), and starts Tomcat
      - waits up to 3 minutes for `/actuator/health` to report `UP`. If it doesn't, it prints the end of the Tomcat log and **fails the build**.

Host-key checking stays on. The VM's host key must already be in the `jenkins` user's `known_hosts`.

### Jenkins job

- Type: **Pipeline**, definition *Pipeline script from SCM*
  - Git, this repo's URL, branch `*/main`, script path `Jenkinsfile`
- Build trigger: *GitHub hook trigger for GITScm polling*. The `Jenkinsfile` also declares `githubPush()`, which takes effect after the first build.
- Credential: `finance-deploy-ssh` (SSH Username with private key, user `deploy`)
- The GitHub repo needs a push webhook to `http://<jenkins>/github-webhook/`.

## The VM

### Tomcat

`ops/vm/setup-vm.sh` sets up a fresh Debian/Ubuntu VM. It is safe to run again:

- OpenJDK 17 and Tomcat 11 in `/opt/tomcat`, checksum-verified, with the sample apps removed
- `tomcat.service`: enabled on boot, `Restart=on-failure`, reads `/etc/finance/finance.env`
- a `deploy` user for Jenkins, which may only `sudo systemctl start|stop|restart|status tomcat` and can write to `webapps/` and `releases/`
- `/etc/finance/finance.env` from `finance.env.example`. This is where the app settings and secrets go (`DB_PASSWORD`, ...); they never go in the WAR.

```bash
sudo ./setup-vm.sh "ssh-ed25519 AAAA... jenkins"
```

If the VM already runs Tomcat 11 as a `tomcat.service`, skip the script:

- create the `deploy` user, its sudo rule and `/etc/finance/finance.env` the same way
- install `ops/vm/tomcat-finance.conf` as the systemd drop-in `/etc/systemd/system/tomcat.service.d/finance.conf`. It adds the env file, the heap size, the restart delay and `UMASK=0007` without replacing the unit. Without `UMASK=0007`, `catalina.sh` falls back to 0027 and `deploy` can't replace the unpacked app.
- delete Tomcat's sample `webapps/ROOT` so `ROOT.war` can take its place

### Jenkins access

Jenkins deploys as `deploy`, with a key used only for this pipeline:

- In `deploy`'s `authorized_keys`, restrict the key to the Jenkins host: `from="<jenkins ip>",no-agent-forwarding,no-port-forwarding,no-X11-forwarding`.
- Add the VM's host key to the `jenkins` user's `known_hosts`.
- Store the private key as the Jenkins credential `finance-deploy-ssh`.

On GCP the VPC firewall decides who can connect. Jenkins and the VM talk over the internal network.

### Checks

- After a reboot, `systemctl is-active tomcat` says `active`.
- From Jenkins, `ssh deploy@<vm> sudo -n systemctl restart tomcat` works with no password.

## Rolling back by hand

On the VM, as `deploy`:

```bash
sudo systemctl stop tomcat
rm -rf /opt/tomcat/webapps/ROOT
cp -p /opt/tomcat/releases/ROOT.war.prev /opt/tomcat/webapps/ROOT.war
sudo systemctl start tomcat
```

`/opt/tomcat/releases/` also keeps the last 5 uploaded WARs (`finance-backend-<build>.war`).
