# Router compatibility

## Verified support status

No router model or firmware has been physically tested with this repository yet. The app therefore advertises **no verified vendor adapter**. Network discovery is best-effort and is separate from router administration. A gateway IP alone does not identify a vendor or prove that a router can list or block clients.

| Vendor / family | Current status | Evidence and next verification needed |
| --- | --- | --- |
| TP-Link | No adapter implemented or tested | TP-Link documents Access Control in its router UI, but interfaces and steps vary by product family and UI generation. Capture a supported local API or exact authenticated workflow for a model and firmware before implementing an adapter. [TP-Link Access Control guide](https://www.tp-link.com/us/support/faq/1009/) |
| Huawei | No adapter implemented or tested | Identify exact model, ISP firmware, local API availability, authentication, client-list semantics, and a verifiable block/unblock response. |
| ZTE | No adapter implemented or tested | Same model- and ISP-specific verification is required; no endpoint is assumed. |
| FiberHome | No adapter implemented or tested | Same model- and ISP-specific verification is required; no endpoint is assumed. |
| Nokia | No adapter implemented or tested | Same model- and ISP-specific verification is required; no endpoint is assumed. |
| ASUS | No adapter implemented or tested | Identify exact model/firmware and a documented or captured local interface before coding. |
| Tenda | No adapter implemented or tested | Identify exact model/firmware and a documented or captured local interface before coding. |
| Xiaomi | No adapter implemented or tested | Identify exact model/firmware and whether management is local or account/cloud mediated. |
| D-Link | No adapter implemented or tested | Identify exact model/firmware; do not reuse another D-Link generation's endpoints without validation. |
| Mercusys | No adapter implemented or tested | Identify exact model/firmware and its relationship to the applicable TP-Link interface. |
| MikroTik RouterOS | Candidate for a future adapter; not implemented or tested here | RouterOS has an official REST API (RouterOS 7.1beta4+); wireless registration tables expose associated clients, while access lists control association. These are different operations, and the required service, permissions, Wi-Fi package, and version need testing. Prefer HTTPS and a least-privilege account. [REST API](https://help.mikrotik.com/docs/spaces/ROS/pages/47579162/REST%2BAPI), [WiFi access lists and registration table](https://help.mikrotik.com/docs/spaces/ROS/pages/224559120/WiFi) |
| ISP-provided routers | No adapter implemented or tested | ISP branding can conceal distinct OEMs, locked firmware, remote management, and disabled local interfaces. Record the exact model, firmware, and ISP build. |

## Protocol boundaries

- **ARP / neighbor table:** useful only when the OS exposes entries. Android 10 and later restrict app access to `/proc/net`, so this path is opportunistic and is expected to be unavailable on those versions. A stale neighbor entry is shown as unknown, not confirmed connected. [Android 10 privacy changes](https://developer.android.com/about/versions/10/privacy/changes)
- **Reachability probes:** a response means that an address answered a best-effort probe; it does not prove that the device is a Wi-Fi client. No response does not prove disconnection. Large subnets are capped and marked partial.
- **mDNS/DNS-SD:** the current scan asks for a small set of common service types. Devices that do not advertise them will not be found by this method. A returned service label is not a manufacturer identification.
- **SSDP/UPnP:** SSDP `M-SEARCH` responses identify devices/services that answer discovery. UPnP discovery is not a universal client-blocking API; it must not be treated as one. [UPnP Device Architecture](https://upnp.org/specs/arch/UPnP-arch-DeviceArchitecture-v1.1.pdf)
- **TR-064:** a LAN-side CPE management specification, not a promise that every retail/ISP router enables it or exposes Wi-Fi client controls. Implementations can restrict the accessible data model and require protected/authenticated control. [Broadband Forum TR-064](https://www.broadband-forum.org/technical-library/specifications/TR-064i2)
- **TR-369 / USP:** requires an Agent and a trusted Controller relationship plus exposed data-model capabilities. It is not a generic unauthenticated phone-to-router API, and device blocking is not assumed to be present. [Broadband Forum TR-369](https://www.broadband-forum.org/technical-library/specifications/TR-369)

## Adapter acceptance checklist

An adapter can be marked supported only after recording the exact model and firmware and demonstrating all of the following on that hardware:

1. Authenticated local session establishment and safe credential handling.
2. Accurate associated-client listing with a documented mapping to IP/MAC/name.
3. A supported block/unblock operation with a response that can be independently read back.
4. Correct behavior for duplicate requests, missing clients, router errors, session expiry, and device reconnection.
5. HTTPS validation where available; no certificate bypass or external credential relay.

Until then, the app leaves router blocking disabled for that device.
