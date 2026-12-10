# Router MAC Universal

Android project for best-effort local network discovery and, over time, verified router adapters. The project files at the repository root are canonical. `RouterMacApp_compilable.zip` is retained as the original package; it is not the source used by the current GitHub Actions build.

## Current implementation

- Reads the active Wi-Fi network, IPv4 gateway, local address, and prefix through Android `ConnectivityManager`.
- Performs a bounded IPv4 reachability scan and opportunistically reads the ARP neighbor table when the OS permits it.
- Sends bounded mDNS/DNS-SD and SSDP discovery requests for selected common services.
- Displays responding hosts and unconfirmed ARP entries, with search, status filters, new-device highlighting, and a local bounded history. Missing responses are not called disconnected.
- Provides a capability-based `RouterAdapter` contract and a blocking manager that requires an authenticated session, explicit confirmation, and a matching verified resulting state.
- Includes an Android Keystore-backed credential store scaffold; it is not connected to an adapter or UI yet.
- Keeps a manual HTTPS-only view of the router interface in a separate activity. JavaScript and router-side automation are disabled; the app does not claim to block devices.

No router model or firmware has been tested, so router-driven blocking is unavailable in the universal screen. See [router compatibility and verification status](docs/ROUTER_COMPATIBILITY.md).

## Android limitations and security

Android apps cannot reliably obtain every LAN client's MAC address. Android 10 and newer restrict access to `/proc/net`; the ARP lookup is therefore best-effort. Reachability, mDNS, and SSDP may miss sleeping, filtered, isolated, or non-advertising devices. A manufacturer is shown as unknown unless future verified data supports it.

Credentials are not collected or saved by the universal screen. The legacy WebView opens only an explicitly selected private IPv4 host over HTTPS, disables JavaScript, DOM storage, file/content access and mixed content, and keeps normal TLS certificate validation. Cleartext traffic is disabled for the app. Router login forms that require HTTP or JavaScript are not supported by this screen. Device history is stored locally in the app sandbox; Android backup is disabled. See [security audit and Play Protect review procedure](docs/SECURITY_AUDIT.md).

## Build and tests

GitHub Actions is configured for pushes to `main` and manual runs. It configures JDK 17, Android SDK Platform 35 / Build Tools 35.0.0, runs `gradle testDebugUnitTest`, then builds `assembleDebug`. The downloadable workflow artifact is `RouterMac-debug` and contains `app-debug.apk`.

For a local build with Android SDK Platform 35 installed:

```sh
gradle testDebugUnitTest assembleDebug
```

## Next development stages

1. Test discovery behavior and runtime permissions on multiple Android versions and Wi-Fi networks.
2. Add local history and router identification without inferring a vendor from the gateway address alone.
3. Add one router adapter at a time after testing exact model/firmware, authentication, read-back verification, and failure cases.
4. Add credentials storage backed by Android Keystore when an adapter requires it; never persist plaintext credentials.
