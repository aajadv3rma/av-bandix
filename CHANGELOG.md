# Changelog

All notable changes to **AV Bandix** are documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project follows semantic versioning.

## [1.0] - 2026-12-31

### Added
- **Initial public release** of AV Bandix (`com.avtech.avbandix`), a native Jetpack Compose Android console for Qualcomm QMI/QRTR modem control (Android 11+, ARM64, root required).
- **Dashboard & Live Network Monitor**:
  - Real-time QMI/QRTR polling every 2 seconds (`GET_SYS_INFO`, `GET_SIG_INFO`, `GET_CELL_LOCATION_INFO`, `GET_RF_BAND_INFO`, `GET_ARFCN_LIST`, `GET_LTE_CPHY_CA_INFO`, `GET_HOME_NETWORK`).
  - Animated RSRP signal gauge and live RSRP / SINR trend charts (600-sample session history).
  - Serving PCell, LTE carrier aggregation SCells (active/configured), NR SA/NSA anchor carrier, and up to 30 reported LTE neighbour cells.
  - Registration details (technology, PLMN, operator, roaming, TAC/LAC, Cell ID/NCI, LTE RSSI) and listed NR-ARFCNs.
  - Pause/resume polling and CSV session export via Android share sheet.
- **Band & RAT Control**:
  - Per-SIM RAT toggles (`GSM`, `WCDMA`, `LTE`, `5G NR`).
  - Hardware-validated band mask editing with diff-based review before applying.
  - Automatic detection of independent NR-SA / NR-NSA mask support with fallback to combined NR mask.
  - NR operating mode switcher (`SA + NSA`, `SA only`, `NSA only`).
  - One-tap restore to all hardware-supported bands.
- **Cell Locking**:
  - One-tap lock from live serving LTE/NR cells and reported LTE neighbours.
  - Manual lock modes: LTE single/multi-PCI, NR PCI, NR ARFCN, NR multi-PCI, and gNB allow-list (22–32 bit ID length, up to 32 IDs).
  - Clear LTE / Clear NR lock controls and strict client-side range validation.
- **Dual-SIM & Profiles**:
  - Independent SIM 1 and SIM 2 configuration with UIM `GET_CARD_STATUS` slot state detection (active, disabled, empty).
  - Save, inspect, apply, and delete local SIM profiles via Jetpack DataStore.
- **Network Tools**:
  - Manual PLMN (`MCC-MNC`) lock and automatic selection restore.
  - Voice-centric / data-centric usage preference toggle.
  - Packet-service re-attach action and one-tap **Restore everything** command.
- **Safety Guard & Security**:
  - 30-second Safety Guard that monitors service after write operations and automatically reverts changes or clears new cell locks if service does not recover while the app is open.
  - Peer-UID (`SO_PEERCRED`) and ephemeral 128-bit random token authentication between app and bundled daemon.
  - Zero `INTERNET` permission, `android:allowBackup="false"`, and ICCID stripping inside the daemon.
  - Optional user-triggered SELinux live policy rule helper for KernelSU (`ksud`) and Magisk (`magiskpolicy`).
- **UI, Logging & Compliance**:
  - Material 3 light/dark/system themes with animated day/night toggle and preferred high refresh-rate display mode.
  - Persistent activity log (up to 200 entries) with export and clear actions.
  - Device compatibility check screen and in-app GPL-3.0 licence viewer.
  - Bundled unmodified `qcom-bandlockd` v5.0.1 ARM64 daemon, its C source (`daemon-source.c`), and full `LICENSE.txt`.
  - Host-side contract test suite (`DaemonContractTest`) running the real C daemon against `fake_modem.c`.

### Changed / Cleaned Up for Public Release
- Removed unused `coil-compose` and `coil-network-okhttp` dependencies (keeping the app completely free of unnecessary network libraries).
- Added `.gitignore` to exclude local configuration (`local.properties`), IDE state, build outputs, APKs, and signing keystores.
- Updated `rootProject.name` to `AVBandix` in `settings.gradle.kts`.
- Added `NOTICE` documenting GPL-3.0 provenance and third-party attributions.
