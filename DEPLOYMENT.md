# Production deployment

This runbook describes the continuous delivery setup for Kartylicious. It is
written for the single Linux host that runs the production Compose stack.

## What is automated

Continuous integration is `.github/workflows/ci.yml` and continuous delivery is
`.github/workflows/cd.yml`.

CI (`ci.yml`) runs on every pull request and every push to `main`. Its `build`
job keeps the existing checks: frontend lint/build, `./mvnw -B verify` (unit and
Testcontainers integration tests), the Xray upload and the SonarCloud analysis
with the quality gate.

CD (`cd.yml`) is triggered by a `workflow_run` event when the CI workflow
completes. Its jobs only run when all of the following are true:

- the CI conclusion is `success`;
- the CI run was caused by a `push`;
- the CI run was for the `main` branch.

The `publish` job builds the backend, frontend and fleet-simulator images and
pushes them to GHCR as `sha-<full commit SHA>` and `latest`. It checks out and
tags `github.event.workflow_run.head_sha`, so the images always belong to the
commit that passed CI, not to whatever is latest on `main` at that moment.

The `deploy` job runs only after `publish` succeeds. It checks out the same
`head_sha`, copies the production Compose file and deployment script to the
server over SSH, pulls the exact `sha-<full commit SHA>` images and runs
`docker compose up -d --wait`. If the stack does not become healthy, it restores
the previous tag.

Pull requests never publish images and never deploy. A failed build, test or
quality gate means the `publish` job is skipped. A failed image build or push
means the `deploy` job is skipped because it declares `needs: publish`.

Two consequences of using `workflow_run` are worth knowing. GitHub always runs
the copy of `cd.yml` that exists on the default branch, so this split only takes
effect after it is merged to `main`. And because `head_sha` comes from the
completed CI run, re-running a CI workflow on `main` re-triggers CD for that
run's commit, which is the intended way to redeploy an existing commit.

## Files

| File | Purpose |
| --- | --- |
| `docker-compose.prod.yml` | Production stack: images from GHCR, no build, no database/backend ports, internal MQTT/simulator network, health checks, restart policies, persistent `pgdata` volume. |
| `.env.prod.example` | Template for the server-side `.env`. Placeholders only. |
| `deploy/remote-deploy.sh` | Pull, update, wait for health and roll back on the server. |
| `.github/workflows/ci.yml` | Continuous integration: build, tests, Xray and SonarCloud. |
| `.github/workflows/cd.yml` | Continuous delivery: publish images to GHCR and deploy the exact CI commit over SSH. |
| `frontend/nginx.conf` | Serves the SPA, proxies `/api/` to `backend:8080` and exposes `/healthz`. |

## Required GitHub configuration

Create an environment named `production` in the repository settings. Add the
following as **environment secrets** (or repository secrets):

| Name | Example | Notes |
| --- | --- | --- |
| `DEPLOY_HOST` | `203.0.113.10` | Hostname or IP of the Linux server. |
| `DEPLOY_USER` | `deploy` | SSH user that can run Docker. |
| `DEPLOY_SSH_KEY` | `-----BEGIN OPENSSH PRIVATE KEY-----...` | Private key for that user. Never paste it into an issue or chat. |
| `DEPLOY_KNOWN_HOSTS` | output of `ssh-keyscan -p 22 203.0.113.10` | Pins the server host key; strict host-key checking is enabled. |
| `DEPLOY_PATH` | `/opt/kartylicious` | Absolute path, no spaces. Holds `.env`, the Compose file and deployment state. |

Add the following **repository variables**:

| Name | Value | Notes |
| --- | --- | --- |
| `DEPLOY_ENABLED` | `true` | The deploy job is skipped until this is set. Remove it or set it to `false` to pause deployments. |
| `DEPLOY_PORT` | `22` | Optional; defaults to 22. |
| `DEPLOY_URL` | `https://kartylicious.example` | Optional; shown as the production environment URL in GitHub. |

The existing `XRAY_CLIENT_ID` and `XRAY_CLIENT_SECRET` secrets are unchanged.
The SonarCloud authentication uses the existing OIDC action and needs no new
secret.

## One-time server setup

The server needs Docker Engine and the Docker Compose plugin. Compose must
support `up --wait` (2.20 or newer); check with `docker compose version`.

1. Create the deployment user and directory:

   ```sh
   sudo useradd --create-home --shell /bin/bash deploy
   sudo usermod -aG docker deploy
   sudo install -d -o deploy -g deploy /opt/kartylicious
   ```

   Log out and back in so the Docker group applies.

2. Create `/opt/kartylicious/.env` from `.env.prod.example` and fill every
   placeholder. Generate secrets with `openssl rand -base64 48`. Protect it:

   ```sh
   chmod 600 /opt/kartylicious/.env
   ```

   The file is gitignored and is never copied into an image.

3. Authenticate Docker on the server against GHCR. Use a GitHub token with
   package read permission (a classic PAT with `read:packages`, or a
   fine-grained token with package read access). The workflow `GITHUB_TOKEN`
   cannot be reused here because it expires when the run ends.

   ```sh
   echo "$GHCR_READ_TOKEN" | docker login ghcr.io -u <github-user> --password-stdin
   ```

   If the GHCR packages are made public, this login is not required.

4. Configure the firewall so that only SSH and the frontend port (or the
   reverse proxy in front of it) are reachable. Do not open 5432 or 8080.

5. Put the server host key in the `DEPLOY_KNOWN_HOSTS` secret:

   ```sh
   ssh-keyscan -p 22 <host>
   ```

6. Set the `DEPLOY_ENABLED` repository variable to `true` after the secrets
   are in place. The next push to `main` deploys automatically. To deploy
   without a new commit, re-run the latest CI workflow on `main`.

## Deployment flow

1. A pull request is reviewed and squash-merged into `main`.
2. The CI workflow `build` job runs the existing checks for that push.
3. When CI completes successfully, the `workflow_run` trigger starts `cd.yml`.
   The `publish` job reads `github.event.workflow_run.head_sha` and checks out
   that exact commit.
4. `publish` builds and pushes:
   - `ghcr.io/<lowercase-owner>/kartylicious-backend:sha-<full SHA>`
   - `ghcr.io/<lowercase-owner>/kartylicious-frontend:sha-<full SHA>`
   - `ghcr.io/<lowercase-owner>/kartylicious-fleet-simulator:sha-<full SHA>`
   - the same three images with `latest`
5. `deploy` checks out the same `head_sha`, copies
   `docker-compose.prod.yml`, `fleet-simulator/mosquitto.conf` and
   `deploy/remote-deploy.sh` into `DEPLOY_PATH`, then runs the script with the
   SHA tag.
6. The script runs `docker compose pull` and
   `docker compose up -d --remove-orphans --wait --wait-timeout 300`.
7. When every service is healthy, the tag is written to
   `.last-good-image-tag`. The GitHub job is green.
8. If the update fails, the script prints the container status, restores the
   previous tag from `.last-good-image-tag`, waits for health again and exits
   non-zero. The GitHub job is red.

The `production-deploy` concurrency group prevents two deployments from
overlapping. The workflow uses `latest` only as a convenience tag; deployment
always uses the immutable full-SHA tag.

## Rollback

Automatic rollback happens inside `deploy/remote-deploy.sh` when the new stack
does not become healthy. To roll back manually, read the last good tag and run
the same script with it:

```sh
cd /opt/kartylicious
cat .last-good-image-tag
bash deploy/remote-deploy.sh <previous-tag> ghcr.io/<owner> /opt/kartylicious
```

The script never removes volumes, so PostgreSQL data is preserved. It also
never runs `docker compose down -v`.

## Database, seed data and schema changes

- PostgreSQL data lives in the `kartylicious-prod_pgdata` named volume.
  `docker compose up` and image updates do not recreate it.
- On an empty database, `HubDatabaseSeeder` inserts three synthetic hubs and
  eleven synthetic mini-karts. It does not overwrite an existing fleet. This is
  the representative demonstration data used in production.
- `AdminBootstrap` creates the first admin from `ADMIN_USERNAME`,
  `ADMIN_EMAIL` and `ADMIN_PASSWORD` only when no admin exists.
- `FaultSchemaInitializer` applies one idempotent schema adjustment for older
  databases.
- `docker-compose.fixtures.yml`, `e2e-fixture-init.sql` and
  `performance/seed.sql` are destructive or disposable fixtures. They are not
  part of the production Compose file and must not be run against production.

### Flyway migrations and the payment schema cutover

The backend now ships a versioned Flyway migration set in
`backend/src/main/resources/db/migration`. Flyway runs before Hibernate on
startup. `spring.flyway.baseline-on-migrate=true` and
`spring.flyway.baseline-version=0` let it adopt an existing database without
recreating data.

The payment migration is deliberately expand-first and non-destructive:

| Version | Purpose |
| --- | --- |
| `V1__payment_expand.sql` | Creates `payment_customers`, `payment_instruments`, `payment_attempts`, `payment_operations`, `payment_authorization_generations`, `ride_settlements` and `stripe_webhook_events`. Adds a `provider` marker to the legacy `payment_methods` and `payment_authorizations` tables when they exist. |
| `V2__payment_legacy_markers.sql` | Marks legacy synthetic rows as `SIMULATED`. No Stripe identifiers are invented. |

The legacy payment tables are kept for audit and rollback. They are no longer
written by the application. `spring.jpa.hibernate.ddl-auto` remains `update`
for this release so the existing demonstration database can be adopted without
a manual schema freeze.

Cutover checklist for an existing environment:

1. Take a database backup (`pg_dump`) before deploying the new image.
2. The staging and production Compose files use Stripe test mode; they never
   select the simulator. Set `STRIPE_SECRET_KEY`, `STRIPE_PUBLISHABLE_KEY` and
   `STRIPE_WEBHOOK_SECRET` from your Stripe test-mode dashboard in the
   deployment `.env`. Live Stripe keys are rejected at startup.
3. Configure the Stripe webhook endpoint as `https://<host>/api/stripe/webhook`.
   The deployed Compose files require a webhook secret and verify webhook
   signatures.
4. Deploy and confirm the Flyway history table contains `V1` and `V2`, and
   that `/actuator/health` is up.
5. Users whose only card was stored by the retired PAN-based simulator must
   re-add a payment method through the new secure setup screen. Legacy rows
   remain visible to operators but are ignored by the new adapters.

After the migration has been verified in every environment, a follow-up change
can set `SPRING_JPA_HIBERNATE_DDL_AUTO=validate` and remove `ddl-auto=update`
from the production Compose file. Do not switch to `validate` in the same
release that first applies the migrations; verify the generated schema first.

Schema changes are coupled to the image rollout. Roll back the image if an
application regression is found, but do not drop the new tables during a
rollback: they are additive and harmless to the previous image.

## Security notes

- Only the frontend publishes a host port. PostgreSQL, the backend, Mosquitto
  and the simulator have no published ports.
- `data` and `fleet` are internal Compose networks. MQTT and the simulator are
  reachable only from the backend and from each other.
- Secrets come from GitHub environment secrets and from the server-side
  `.env`; they are not baked into images. `.dockerignore` excludes `.env*`.
- SSH uses a dedicated key and strict host-key checking.
- The workflow does not print secret values. Container logs are left on the
  server rather than dumped into the GitHub log.
- The frontend listens on HTTP. If the host is public, put a TLS-terminating
  reverse proxy in front of it and set `FRONTEND_BIND_ADDRESS=127.0.0.1`.
  No reverse proxy or certificate is configured by this repository.

## Known limitations

- There is one deployment environment (production). No staging server is
  provisioned.
- The stack is recreated by Docker Compose on one host, so a short interruption
  is possible while the backend and frontend containers restart. This is not a
  zero-downtime deployment.
- There is no automated database backup. Use host-level snapshots or a
  scheduled `pg_dump` for the production volume.
- The images currently run with their base image default user. Running the
  backend and nginx as non-root users is a sensible hardening follow-up.
- The deployment job stays disabled until the server, `.env`, GHCR login and
  GitHub secrets above are configured.
