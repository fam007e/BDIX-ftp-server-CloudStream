# Aniyomi compat for CloudStream

Two parts:

| Part | What it is | Built by |
|---|---|---|
| `AniyomiProvider/` | Small CloudStream plugin. Downloads the APK, loads it, shows settings. | `build.yml` |
| `aniyomi-compat/` | The runtime APK: Aniyomi source API, networking and the CloudStream adapter. | `compat.yml`, published to the `compat` branch |

## Install
1. Add this repository to CloudStream and install `AniyomiProvider`.
2. Install the Aniyomi-compatible source APK separately; this plugin loads extensions already installed on the device.
3. Restart CloudStream. Use the provider's settings menu to update the compat APK after a new build.

The provider plugin is published to `builds`; the runtime APK is published to `compat`. The loader accepts extension library versions 12–17. Yuzono's current extension build supports versions 14–16.

## Update to a newer Animetail
`./aniyomi-compat/sync-upstream.sh <commit>`, review the diff, open a pull request.
The pinned commit is in `UPSTREAM`.

## Limits
- Extensions must be installed on the device as apps (lib 12 to 17).
- Torrent-only sources do not work.
- The APK is downloaded once. Use "Update compat APK" in the plugin settings after a new build.
- The downloaded APK is not signature-checked. Anyone who can push to the `compat` branch can run code in users' CloudStream.

## Credits
Source API and networking: Animetail / Aniyomi (Apache-2.0, `LICENSE.Animetail`).
Adapter mapping: CranberrySoup/AniyomiCompat (Apache-2.0, per its README).
