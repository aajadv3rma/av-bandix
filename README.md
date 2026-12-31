# AV Bandix

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%2011%2B%20(ARM64)-green.svg)](#requirements)
[![Root Required](https://img.shields.io/badge/Root-Required-orange.svg)](#requirements)
[![Internet Permission](https://img.shields.io/badge/Network%20Permission-None-success.svg)](#privacy--security)

**AV Bandix** (`com.avtech.avbandix`) is a native Jetpack Compose Android app for Qualcomm modem RAT preference, LTE/5G NR/WCDMA/GSM band locking, NR SA/NSA control, cell locking, manual PLMN selection, and live cellular monitoring directly over **QMI/QRTR**.

It bundles an unmodified, statically linked ARM64 root helper (`qcom-bandlockd` v5.0.1) alongside its C source code and full GPL-3.0 license text.

> **Important Status Note**
> This app has been verified against an in-memory fake modem contract test suite (`DaemonContractTest`), **not** yet on a physical Qualcomm modem. Modem behavior varies across chipsets, firmware, and OEMs. Always keep the Safety Guard enabled and read the [Safety Warning](#safety--regulatory-warning) before changing modem settings.

---

## Features

### Live Monitoring & Dashboard
- **Real-time QMI/QRTR telemetry** polled every 2 seconds (no Android telephony estimation fallbacks — absent TLVs stay blank instead of showing invented values).
- **Signal hero gauge & trend charts** for serving cell **RSRP** and **SINR** (last 60 readings on chart, up to 600 samples retained per session).
- **Serving & carrier aggregation view** showing PCell, active/configured LTE SCells, NR SA/NSA anchor carrier, RAT, band, EARFCN/NR-ARFCN, PCI/PSC, bandwidth, RSRP/RSCP/RSSI, RSRQ, and SINR.
- **Registration details**: service state, technology (`2G` / `3G` / `LTE` / `5G NSA` / `5G SA`), PLMN, home operator name, roaming flag, TAC/LAC, Cell ID/NCI, and LTE RSSI.
- **Neighbour cell list**: up to 30 reported LTE intra-/inter-frequency neighbours with PCI, EARFCN, RSRP, and RSRQ, plus listed NR-ARFCNs.
- **Pause/resume & CSV export**: freeze readings while inspecting cells and share session data (`timestamp_ms,technology,band,rsrp_dbm,sinr_db`) via the Android share sheet.

### Band & RAT Control
- **Radio Access Technology (RAT) toggles**: independently allow `GSM`, `WCDMA`, `LTE`, and `5G NR` (at least one must remain enabled).
- **Hardware-validated band masks**: queries modem-reported supported bands before allowing edits and refuses unsupported bands.
- **Independent NR SA & NR NSA masks**: probes modem capability on startup; offers separate `NR SA` and `NR NSA` band lists when supported, or automatically falls back to a combined `5G NR` mask when not.
- **NR operating mode**: switch between `SA + NSA`, `SA only`, and `NSA only`.
- **Safe diff-based applying**: plans and reviews only changed settings before applying; empty band selections are never sent.
- **One-tap hardware restore**: reset band masks back to all modem-reported hardware bands.

### Cell Locking
- **One-tap lock from live cells**: lock directly onto the serving LTE cell, serving NR cell (when SCS is reported), or reported LTE neighbour cells.
- **Manual cell lock modes**:
  - **LTE cells** (single or multi-PCI up to 64 PCIs + EARFCN)
  - **NR PCI lock** (ARFCN, PCI, SCS 15–240 kHz, NR band)
  - **NR ARFCN lock** (ARFCN + SCS)
  - **NR multi-PCI lock** (ARFCN, SCS, band, up to 64 PCIs)
  - **gNB allow-list** (22–32 bit gNB ID length, up to 32 gNB IDs)
- **Strict client & daemon validation** matching Qualcomm QMI limits, plus quick **Clear LTE** / **Clear NR** actions.

### Dual-SIM, Profiles & Network Tools
- **Independent SIM 1 & SIM 2 control**: detects active, disabled, or empty SIM slots via QMI UIM `GET_CARD_STATUS` and scopes modem commands to the selected SIM.
- **Local SIM Profiles**: capture current RAT, band masks, and NR mode into named profiles (persisted with Jetpack DataStore) and reapply in two taps. *(Profiles do not store cell locks or PLMN selection.)*
- **Manual PLMN selection**: lock to a specific `MCC-MNC` or return to automatic selection.
- **Usage preference**: hint `Voice centric` or `Data centric` mode to the modem.
- **Network re-attach**: perform packet-service detach and re-attach.
- **Full Restore**: lift cell locks, clear manual PLMN, restore hardware bands, re-enable all supported RATs, and set NR to `SA + NSA` in one confirmation.

### Safety Guard, Activity Log & UI
- **30-second Safety Guard** (enabled by default): monitors service after applying band, RAT, NR mode, PLMN, or cell lock changes. If service does not return within 30 seconds (while the app remains open), AV Bandix automatically reverts the changed settings or clears the new lock. Includes manual **Keep** and **Revert now** actions.
- **Persistent Activity Log**: records every connection attempt and modem command with timestamp, SIM slot, pass/fail status, and raw modem result/error details; supports export and clear.
- **Device Check & Diagnostics**: displays device model, reported SoC, Android/ARM64 checks, root/QMI verification state, and daemon version.
- **Optional SELinux Helper**: if SELinux blocks the abstract socket connection, offers a user-initiated temporary live policy rule (`allow untrusted_app <su|magisk> unix_stream_socket connectto`) via KernelSU (`ksud`) or Magisk (`magiskpolicy`). Lasts until reboot.
- **Material 3 Expressive UI**: light, dark, and follow-system themes with an animated sun/moon toggle, edge-to-edge layout, high refresh-rate display preference, and in-app GPL-3.0 licence viewer.

---

## Requirements

- **Root access** (Magisk, KernelSU, or compatible `su`)
- **ARM64 (`arm64-v8a`)** Android device
- **Qualcomm modem** exposing QMI NAS/UIM services over **QRTR**
- **Android 11+** (`minSdk = 30`, `targetSdk = 36`)

### Not Ported / Out of Scope
The following features from upstream tools are intentionally **not** included in AV Bandix v1.0:
- DIAG metrics (MIMO layers, MCS, RBs, throughput, per-chain antenna metrics)
- EFS EARFCN-only lock
- Data-SIM switching
- Session replay

---

## Privacy & Security

- **Zero `INTERNET` permission** — the app cannot make outbound network requests, send telemetry, or display ads.
- **Local-only IPC** — communicates with its root helper over an abstract-namespace Unix domain socket protected by:
  - Kernel peer credential verification (`SO_PEERCRED` matched against the app's UID via `-uid`)
  - Ephemeral 128-bit random session token checked on every request and response
- **ICCID privacy filtering** — the bundled daemon strips ICCID TLVs from UIM `GET_CARD_STATUS` responses, returning only result and slot/app state TLVs.
- **Backup disabled** (`android:allowBackup="false"`).
- **15-minute idle timeout** — the helper exits automatically when no client is connected.
- **No external accounts or secrets** required.

---

## Safety & Regulatory Warning

- Modem settings written via QMI can **persist across reboots and app uninstalls**. Use **Restore everything** before uninstalling AV Bandix.
- Locking to unsupported or unreachable bands/cells can cut off cellular service and **interrupt calls, including emergency calls**.
- Band/cell locking may be restricted by your carrier or local telecommunications regulations. You are solely responsible for how you use this tool.
- Provided **as-is, without warranty of any kind** (see [LICENSE](LICENSE)).

---

## License, Copyright & Provenance

AV Bandix is licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for full details.

This project is **not** public domain or copyright-free; it incorporates and builds upon open-source GPL-3.0 components:

- **`daemon/qcom-bandlockd.c`** (v5.0.1, unmodified; mirrored in `app/src/main/assets/daemon-source.c` and compiled as `app/src/main/assets/avbandix-daemon`) — from [Fronsipswu/qcom-band-menu](https://github.com/Fronsipswu/qcom-band-menu) (GPL-3.0).
- **`app/src/main/java/com/avtech/avbandix/data/qmi/`** (`Qmi.kt`, `NasEnums.kt`, `NasDecode.kt`, `UimCardStatus.kt`) — ported from [Fronsipswu/qcom-band-menu](https://github.com/Fronsipswu/qcom-band-menu) (GPL-3.0), with only the package name changed.
- Additional credits acknowledged upstream: **h3nnes** and the **libqmi** project.
- All remaining Android application code, UI, ViewModel, persistence, and documentation in this repository are licensed under **GPL-3.0** as part of the combined work.
- Because the APK distributes GPL-3.0 binaries and source, this public repository provides the **complete Corresponding Source** for the entire application, including build scripts and the bundled C daemon source.

---

## Project Structure

```text
av-bandix/
├── app/
│   ├── build.gradle.kts              # Android app build config (SDK 30–36, Compose)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # No INTERNET permission, allowBackup=false
│       │   ├── assets/
│       │   │   ├── avbandix-daemon   # Prebuilt static ARM64 daemon (qcom-bandlockd v5.0.1)
│       │   │   ├── daemon-source.c   # Exact copy of daemon/qcom-bandlockd.c
│       │   │   └── LICENSE.txt       # Exact copy of LICENSE (GPL-3.0)
│       │   └── java/com/avtech/avbandix/
│       │       ├── MainActivity.kt   # Navigation drawer, scaffold, theme, high-Hz setup
│       │       ├── AppViewModel.kt   # State, polling loop, Safety Guard, command queue
│       │       ├── data/             # Protocol, RootSession, Plans, Live, Store, CellLockForm
│       │       │   └── qmi/          # QMI frame & NAS/UIM decoders (from qcom-band-menu)
│       │       └── ui/               # Compose screens, charts, components, theme
│       └── test/java/com/avtech/avbandix/
│           └── DaemonContractTest.kt # End-to-end contract tests against real C daemon
├── daemon/
│   ├── qcom-bandlockd.c              # Unmodified upstream root helper (v5.0.1, GPL-3.0)
│   ├── build.sh                      # Rebuild ARM64 static binary using zig
│   └── test/
│       ├── build-host.sh             # Compile real daemon code against fake modem for tests
│       └── fake_modem.c              # In-memory QMI/QRTR modem simulator (test only)
├── CHANGELOG.md
├── LICENSE                           # GNU General Public License v3.0
└── NOTICE                            # Third-party & upstream attribution notice
```

---

## Building & Testing

### Prerequisites
- JDK 17
- Android SDK (`compileSdk = 36`, `buildToolsVersion = "36.0.0"`)
- Linux + `gcc` (for running `DaemonContractTest`)
- `zig` (only needed to rebuild `avbandix-daemon` from C source)

### Commands

```bash
# Optional: rebuild the ARM64 static daemon binary (requires zig)
./daemon/build.sh

# Run unit & daemon contract tests (compiles daemon/qcom-bandlockd.c against fake_modem.c)
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build release APK (configure your own signingConfig or sign afterwards with apksigner)
./gradlew assembleRelease
```

---

## Troubleshooting

- **SELinux blocked the connection**: Tap **Add rule and retry** on the connection card to run a temporary live policy rule through `ksud` (KernelSU) or `magiskpolicy` (Magisk). The rule clears on reboot.
- **No Qualcomm modem interface found**: Ensure your device uses a Qualcomm modem exposing QMI NAS over QRTR, is ARM64, and has granted root permission to AV Bandix.
- **Lost service after a lock**: Keep the app open for up to 30 seconds so Safety Guard can revert automatically, or tap **Revert now** / **Restore everything**. If the app was closed or the modem stopped responding, reboot or toggle airplane mode and reopen AV Bandix to clear locks.
