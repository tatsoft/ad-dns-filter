# Ad DNS Filter

Independent Android app: blocks ad/tracking domains at the DNS layer, fully on the phone.
No server, no account, no root. The app creates a local `VpnService`, intercepts DNS
queries to the public resolvers, answers blocked names itself and forwards the rest
to a configurable upstream resolver.

## How it works

- `FilterVpnService` opens a VPN that routes **only** the IPs of common public resolvers
  (`8.8.8.8`, `1.1.1.1`, `9.9.9.9`, ...), so the tunnel stays small and the device keeps
  normal connectivity for everything else.
- Every UDP/53 packet arriving on those routes is parsed (`Dns.kt`).
- If the name is blocked (`Blocklist`, exact or suffix match), the app answers
  `0.0.0.0` / `::` without touching the network.
- Otherwise the raw query is sent upstream through a `DatagramSocket` protected with
  `VpnService.protect()`, and the answer is returned to the client.
- Blocklists are `hosts`-format files (StevenBlack + AdGuard), plus custom block/allow
  rules stored in app preferences.

Limitations of this design (deliberate for a first version):
- DoH/DoT clients (Chrome's secure DNS, many apps) bypass port 53 and are not blocked.
- Queries to resolvers other than the hardcoded IPs (e.g. a router's DNS) bypass the app.
- IPv6 DNS is not routed, so an IPv6-only network would bypass filtering.

## Project layout

```
app/
  settings.gradle.kts
  build.gradle.kts
  gradle.properties
  app/
    build.gradle.kts
    src/main/AndroidManifest.xml
    src/main/java/com/tatsoft/adsdnsfilter/
      MainActivity.kt
      filter/Dns.kt
      filter/Blocklist.kt
      filter/FilterVpnService.kt
```

## Build

The build image (JDK 17 + Android SDK 35 + Gradle 8.9) is built on the Unraid host:

```bash
cd toolchain
docker build -t android-toolchain:17 .
```

Then build the debug APK in a container with the source mounted (Gradle 8.9, no wrapper needed):

```bash
./build_apk.sh
```

APK: `AdDnsFilter-debug.apk` (copy of `app/app/build/outputs/apk/debug/app-debug.apk`).
`gradle-cache/` holds the downloaded dependencies so rebuilds are fast; delete it to start clean.

(From a workstation with Android Studio: open `app/` and run Build > Build Bundle(s)/APK.)

## Operational notes

- The user must approve the VPN prompt once per device.
- Turn off "Private DNS" (DoT) in Android settings, otherwise the system bypasses
  the app's DNS handling.
- Only one VPN can run at a time.
