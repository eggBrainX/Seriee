# Third-Party Notices

Seriee is licensed under the Apache License 2.0 (see [LICENSE](LICENSE)). It
depends on the following software and data sources.

## Runtime libraries

| Component | License |
|---|---|
| Kotlin standard library and coroutines | Apache-2.0 |
| AndroidX Core, AppCompat, Activity, Lifecycle | Apache-2.0 |
| Jetpack Compose (UI, Foundation, Material 3, extended icons) | Apache-2.0 |
| Coil (image loading) | Apache-2.0 |
| Android `org.json` | Apache-2.0 |

Test-only:

| Component | License |
|---|---|
| JUnit 4 | Eclipse Public License 1.0 |

Full license texts are available from each project and from the dependency
artifacts resolved by Gradle.

## Data sources and services

### TMDB

This product uses the TMDB API but is not endorsed or certified by TMDB.

TMDB's terms require the notice above and the TMDB logo in an About or Credits
section of the application. This repository shows the notice and links to TMDB
in the in-app About screen, but does **not** bundle the TMDB logo, because the
mark is a trademark and must be used unmodified from TMDB's approved assets:

- <https://www.themoviedb.org/about/logos-attribution>

Distributors of a public build must add an approved TMDB logo to the About
screen. Keep it less prominent than the Seriee name and do not imply
endorsement.

### JustWatch

Watch-provider availability data shown by the TMDB integration is provided by
JustWatch. The app displays "Watch-provider data is provided by JustWatch." in
the About screen.

### AniList

Anime metadata, cover images, and public collection import are provided by the
AniList GraphQL API. <https://anilist.co>

### MyAnimeList

Collection import reads an XML export that you download from MyAnimeList. The
file is parsed entirely on-device and is never uploaded. MyAnimeList is a
trademark of MyAnimeList Co., Ltd.; Seriee is not affiliated with or endorsed by
MyAnimeList. <https://myanimelist.net>

### TVmaze

TV metadata and episode schedules are provided by the TVmaze API.
<https://www.tvmaze.com/api>

### OMDb / IMDb

Optional movie and TV metadata is provided by OMDb, based on IMDb data.
<https://www.omdbapi.com>

### Trakt

One-time collection import reads public Trakt profiles (watched,
watchlist, and ratings) with your own Trakt Client ID. Trakt data,
including poster images served by Trakt, remains the property of its
respective rights holders. <https://trakt.tv>

### Simkl

One-time collection import reads your Simkl lists with your own Simkl
Client ID and access token; Simkl poster images are served from
simkl.in. Simkl data remains the property of its respective rights
holders. <https://simkl.in>

## Images and metadata

Posters, titles, descriptions, and other metadata displayed in the app remain
the property of their respective rights holders. Seriee stores URLs or
user-provided files and displays this content for identification and
informational purposes only. The app does not host or distribute copyrighted
video content.

If you are a rights holder and believe content shown by the app infringes your
rights, open an issue at <https://github.com/eggBrainX/Seriee/issues> with
details, and the maintainer will respond promptly.

## Liquid glass lens shader

The Liquid Glass theme's lens effect (in `app/src/main/java/com/seriee/app/ui/lens/`)
is a Jetpack Compose port of the AGSL lens shader from
[QWEA0/Liquid-Glass-Android](https://github.com/QWEA0/Liquid-Glass-Android),
used under the MIT License:

```
MIT License

Copyright (c) 2025-2026 pandadog

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
