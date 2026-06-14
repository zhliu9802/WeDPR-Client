# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

WeDPR 站点端 — WeBank's multi-party privacy-computing platform (站点端 / institutional site). It is a layered system: a Vue2 admin console talks over `/api` to a Spring Boot Java backend, which persists business data in MySQL, syncs cross-institution resources via FISCO BCOS blockchain, and drives C++ privacy-compute nodes (PSI/PIR/MPC/modeling) through a JNI Gateway SDK.

Top-level layout:
- `site/` — the site-end stack: Java backend (Gradle multi-module wedpr-site/worker/pir) + Vue2 frontend (wedpr-web) + Solidity contracts (wedpr-sol) + build scripts.
- `privacy-compute/` — C++ privacy-compute core (PSI/PIR/MPC/modeling), built with CMake + vcpkg. Also a Python ML toolkit under `privacy-compute/python`.
- `docs/` — architecture notes (`docs/architecture/`) and the authoritative build/deploy guide `docs/站点端本地构建与服务器部署指南.md`.
- `deploy.sh` + `deploy.conf.example` — one-click deploy orchestrator (see below).

## Common commands

Deployment and lifecycle are driven by `./deploy.sh` (reads `deploy.conf`, copied from `deploy.conf.example` on first run):

```bash
cp deploy.conf.example deploy.conf   # then edit SITE_IP, ADMIN_IP, MySQL creds, etc.
./deploy.sh all        # config + build + init-db + start + nginx
./deploy.sh build      # compile backend + frontend, sync config into dist
./deploy.sh config     # regenerate config files from deploy.conf only
./deploy.sh init-db    # create MySQL db/tables + seed data
./deploy.sh start|stop|restart|status
./deploy.sh dev        # build + start site, then run web dev server
```

### Java backend (wedpr-site, Spring Boot, port 8005)

Build from `site/` (Gradle multi-module, JDK 8 expected):

```bash
cd site
./gradlew build -x test                  # full build, skip tests
./gradlew :wedpr-site:build -x test       # single module
./gradlew :wedpr-site:test                # run a module's tests
./gradlew :wedpr-site:test --tests "com.webank.wedpr.site.SomeTest"   # single test
```

Run the site service (after build, with config staged into `wedpr-site/dist/conf/`):

```bash
cd site/wedpr-site/dist
java -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -DserviceName=WEDPR-SITE \
  -DserviceConfigPath=$(pwd)/conf -Xmx512m \
  -cp "conf/:apps/*:lib/*" com.webank.wedpr.site.main.SiteServiceApplication
```

### Web frontend (wedpr-web, Vue2, port 3000)

```bash
cd site/wedpr-web
npm install
npm run serve     # dev server on 0.0.0.0:3000, proxies /api → 127.0.0.1:8005
npm run lint
npm run build:pro # production build
```

Default login: `admin` / `123456`. devServer proxies `/api` to the site service at `127.0.0.1:8005` (see `wedpr-web/vue.config.js`).

### C++ core (privacy-compute)

Built with CMake + vcpkg (`privacy-compute/cpp/`, `privacy-compute/vcpkg.json`); a Python federated-ML toolkit lives under `privacy-compute/python` (`ppc_model`). This is a vendored copy of WeDPR-Component, consumed at runtime by the Java side as the gateway/pro-node binaries plus the `wedpr-gateway-sdk` JAR, not usually rebuilt for site-end work. **Deploying these C++ nodes is required to actually run privacy-compute tasks** (PSI/MPC/PIR) — the site only schedules; without them tasks queue forever. The C++ gateway is built/configured separately via `privacy-compute/cpp/tools/ppc-builder`, not by `deploy.sh`.

## Architecture

Read `docs/architecture/WeDPR系统架构说明.md` for the full picture; the deploy/build guide in `docs/` is the most detailed operational reference.

Key structural facts that span multiple files:

- **Modular monolith.** `site/settings.gradle` wires ~40 Gradle modules. The shared business logic lives in `wedpr-components/*` (dataset, project, authorization, scheduler, transport, sync, blockchain, user, etc.). Deployable services — `wedpr-site`, `wedpr-worker`, `wedpr-pir` — assemble those components and start independently.
- **Thin controllers, thick components.** `wedpr-site/src/main/java/.../site/controller/*` only exposes REST endpoints; real logic is delegated into `wedpr-components`. When changing behavior, the logic usually lives in a component module, not in the site controller.
- **Cross-institution sync.** `wedpr-components/sync` + `wedpr-components/blockchain` replicate resource metadata across agencies via FISCO BCOS. The Solidity contracts are in `site/wedpr-sol/` (`ResourceLogRecord`, `ResourceSequencer`, and factories); their deployed addresses are configured in `deploy.conf` (`RECORDER_FACTORY_CONTRACT`, `SEQUENCER_CONTRACT`).
- **Gateway / compute path.** `wedpr-components/transport` loads the `wedpr-gateway-sdk` (JNI) to reach the C++ `ppc-gateway-service` (gRPC, default port 40600). The site dispatches privacy-compute tasks (PSI/PIR/MPC/modeling) to C++ nodes over HTTP RPC and routes cross-agency traffic through the gateway. Each agency has a unique `AGENCY_NAME` and transport `nodeID` (`wedpr-site-node-${AGENCY_NAME}`). **Topology: one gateway per agency** — the site connects only its own gateway (gRPC 40600); gateways interconnect via P2P (40300) by listing every agency's endpoint in each other's `peers` (configured in the gateway's own `config.toml`, not `deploy.conf`).
- **Config flow.** `deploy.sh config` renders `deploy.conf` values into the site's `.properties` / `config.toml` and the web build, then copies them into `wedpr-site/dist/conf/`. Treat `deploy.conf` as the single source of truth for environment wiring (IPs, MySQL, ports, contract addresses, gateway token, storage backend); editing dist configs by hand will be overwritten on the next `config`/`build`.
- **Storage backend.** Uploaded datasets land in either local disk or HDFS, chosen by `wedpr.storage.type` (LOCAL/HDFS) in `application-wedpr.properties`, driven from `deploy.conf`'s `STORAGE_TYPE` / `STORAGE_LOCAL_BASEDIR` / `HDFS_*` keys. Raw data always stays on the originating site (never uploaded to the admin end, never copied cross-agency). The `dataSourceType=HDFS` (a data *source*) is orthogonal to `wedpr.storage.type=HDFS` (the *backend*) — don't conflate them.

## Documentation

Substantial architecture docs live in `docs/`. Read these before deep work in a given area rather than reverse-engineering from scratch:

- `docs/站点端本地构建与服务器部署指南.md` — the most detailed build/deploy manual.
- `docs/architecture/WeDPR系统架构说明.md` — layered architecture and component relationships.
- `docs/architecture/phase1_admin_site_integration.md` — admin↔site metadata sync, admin APIs.
- `docs/architecture/phase2_site_runtime.md` — startup, scheduling, API layering.
- `docs/architecture/Phase3_数据上传全流程解析.md` — dataset upload, persistence, storage backend, on-chain sync, differential privacy.
- `docs/architecture/Phase4_隐私计算任务详解.md` — PSI/MPC/ML/PIR data I/O specs (how tasks consume datasets).
- `docs/architecture/phase4_privacy_compute_task_flow_and_io.md` — task creation, scheduling, cross-agency execution.
- `docs/architecture/phase5_blockchain_contract_deploy_and_onchain_data_sync.md` — contract deployment and on-chain resource sync.

Note the two distinct Phase4 files: `Phase4_隐私计算任务详解.md` (task data I/O) vs `phase4_privacy_compute_task_flow_and_io.md` (task scheduling flow).

## Conventions

- The build/deploy guide and `deploy.conf.example` are heavily commented in Chinese and document exactly which config key writes to which file — consult them before changing ports, IPs, or DB settings.
- `deploy.conf` may contain DB passwords and the gateway API token; it is git-ignored and must not be committed.
