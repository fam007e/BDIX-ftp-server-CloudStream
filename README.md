# Fam007e's BDIX CloudStream Plugin Repo

![Build](https://github.com/fam007e/BDIX-ftp-server-CloudStream/actions/workflows/build.yml/badge.svg)

Only BDIX-supported servers (accessible from Bangladeshi ISP LANs) and Bangladeshi websites are maintained here. $\color{Red}{\textbf{Please, don't request other websites.}}$

## Install

Add this repository in CloudStream (Settings → Extensions → Add repository):

```
https://raw.githubusercontent.com/fam007e/BDIX-ftp-server-CloudStream/master/repo.json
```

Or install directly: <a href="https://raw.githubusercontent.com/fam007e/BDIX-ftp-server-CloudStream/master/repo.json">repo.json</a>

## Providers

| Plugin | Type | Source |
|---|---|---|
| 9kMovies | Movies/Series | Website |
| BanglaPlex | Movies/Series | Website |
| BdixBdipTV | BDIX FTP | 172.16.50.x |
| BdixCircleftp | BDIX FTP | 172.16.50.x |
| BdixCloudTV | BDIX FTP | 172.16.50.x |
| BdixDflix | BDIX FTP | 172.16.50.x |
| BdixDhakaFlix (7/9/12/14) | BDIX FTP | DhakaFlix servers |
| BdixRoarZone | BDIX FTP | RoarZone |
| BdixCtgFun | BDIX FTP | CTG Fun |
| CineDoze | Movies/Series | Website |
| EmwBD | Movies/Series | Website |
| Mlsbd | Movies/Series | Website |
| MoviPK / Mp4Moviez / TheMoviesFlix | Movies/Series | Website |
| AniyomiProvider | Aniyomi compatibility | Installed extension APKs |

AniyomiProvider loads installed Aniyomi-compatible anime extensions through the bundled Animetail-based runtime. Install the source APK separately; see [`aniyomi-compat/README.md`](aniyomi-compat/README.md) for setup and compatibility details.

## Building

All plugins build automatically via GitHub Actions (`.github/workflows/build.yml`):

- Triggers on pushes to `master` that change plugin sources or Gradle config (README/repo.json edits don't rebuild), or via manual **Run workflow** dispatch
- Outputs `.cs3` plugins + `plugins.json` to the `builds` branch
- The app fetches `repo.json` → `builds/plugins.json` → the individual `.cs3` files

To build locally: `./gradlew make makePluginsJson` (JDK 17 + Android SDK required).

## Links
[Official CloudStream repo](https://github.com/recloudstream/cloudstream) · [CloudStream Wiki](https://cloudstream.miraheze.org/wiki/Main_Page)
