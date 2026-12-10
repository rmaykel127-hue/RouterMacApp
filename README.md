# Router MAC Universal

Android project for best-effort local network discovery and, over time, verified router adapters. The project files at the repository root are canonical. `RouterMacApp_compilable.zip` is retained as the original package; it is not the source used by the current GitHub Actions build.

## Current implementation

- Reads the active Wi-Fi network, IPv4 gateway, local address, and prefix through Android `ConnectivityManager`.
- Performs a bounded IPv4 reachability scan and opportunistically reads the ARP neighbor table when the OS permits it.
- Sends bounded mDNS/DNS-SD and SSDP discovery requests for selected common services.
- Displays responding hosts and unconfirmed ARP entries, with search, status filters, new-device highlighting, and a local bounded history. Missing responses are not called disconnected.
- Provides a capability-based `RouterAdapter` contract and a blocking manager that requires an authenticated session, explicit confirmation, and a matching verified resulting state.
- Includes an Android Keystore-backed credential store scaffold; it is not connected to an adapter or UI yet.
- Keeps the old CGI WebView in a separate, explicitly experimental activity. It is not auto-selected and reports its operations as unconfirmed. It is not considered a supported vendor adapter.

No router model or firmware has been tested, so router-driven blocking is unavailable in the universal screen. See [router compatibility and verification status](docs/ROUTER_COMPATIBILITY.md).

## Android limitations and security

Android apps cannot reliably obtain every LAN client's MAC address. Android 10 and newer restrict access to `/proc/net`; the ARP lookup is therefore best-effort. Reachability, mDNS, and SSDP may miss sleeping, filtered, isolated, or non-advertising devices. A manufacturer is shown as unknown unless future verified data supports it.

Credentials are not currently collected or saved by the universal screen. The legacy WebView sends credentials only to the manually selected router endpoint and disables third-party cookies and mixed content. HTTP remains enabled for legacy router firmware; use HTTPS when the router supports it, and do not bypass certificate errors. The legacy interface is not a verified blocking method. Device history is stored locally in the app sandbox; Android backup is disabled.

## Build and tests

GitHub Actions configures JDK 17, Android SDK Platform 35 / Build Tools 35.0.0, runs `gradle testDebugUnitTest`, then builds `assembleDebug`. The downloadable workflow artifact is `RouterMac-debug` and contains `app-debug.apk`.

For a local build with Android SDK Platform 35 installed:

```sh
gradle testDebugUnitTest assembleDebug
```

## Next development stages

1. Test discovery behavior and runtime permissions on multiple Android versions and Wi-Fi networks.
2. Add local history and router identification without inferring a vendor from the gateway address alone.
3. Add one router adapter at a time after testing exact model/firmware, authentication, read-back verification, and failure cases.
4. Add credentials storage backed by Android Keystore when an adapter requires it; never persist plaintext credentials.
