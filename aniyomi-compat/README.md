# Aniyomi compat for CloudStream

Two parts:

| Part | What it is | Built by |
|---|---|---|
| `AniyomiProvider/` | Small CloudStream plugin. Downloads the APK, loads it, shows settings. | `build.yml` |
| `aniyomi-compat/` | The runtime APK: Aniyomi source API, networking and the CloudStream adapter. | `compat.yml`, published to the `compat` branch |

**Status: not yet compiled or run on a device.**

## Test before releasing
1. Push these files to a new branch and open a pull request. `compat.yml` builds both parts and publishes nothing.
2. Merge when it is green. The APK goes to the `compat` branch, the plugin to `builds`.
3. In CloudStream, install "AniyomiProvider", restart, and check popular, search, episodes and playback.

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
