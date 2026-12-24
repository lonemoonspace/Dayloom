# Privacy

**English** · [中文](PRIVACY.zh-CN.md)

Dayloom has no server of its own and collects nothing: no analytics, no crash reports, no ads, no accounts.

## What stays on your phone

- Settings, saved places, to-dos, expiry reminders, cached data and news articles, and when the app ran in the background
  in the last 24 hours.
- API keys and tokens, encrypted with the Android Keystore. They are only ever sent to the service they belong to.
- There is no cloud backup. Moving to a new phone copies your settings but not your keys, which cannot be decrypted on
  another device.

## What is sent, and to whom

The app only contacts the services of the modules you turn on, and GitHub to check for updates, and sends each only what
it needs:

| Module | Service | What is sent |
|---|---|---|
| Weather | MET Norway (api.met.no) | The coordinates of the place the weather is for (Home, unless you pick another saved place), rounded to four decimals, for the forecast and the warnings |
| Temperature blanket | Open-Meteo (open-meteo.com) | The coordinates of Home, rounded to two decimals (about a kilometre); only from 20 December to 10 January, or after you open the blanket |
| Public transport | Entur | The stops you chose; what you type into stop search |
| Places | Google Places API with your key, otherwise Entur and OpenStreetMap (Nominatim) | What you type into place search |
| Traffic | Google Routes API with your key | The coordinates of the two places you chose |
| Football | football-data.org with your key; team crests from the image addresses it returns (crests.football-data.org) | The competition and team you follow; crest requests carry nothing about you |
| News (feeds) | The websites of the feeds you follow, and the address you type when adding one | A plain request for each feed; nothing about you or what you read |
| News (Miniflux) | Your own Miniflux server | Your token; read and starred changes |
| News, AI summaries | The endpoint you configure | An article's title and text, only when you tap Summarize |
| Update check | GitHub (api.github.com) | Nothing about you, only the request with the app's name and version; at most once a day while Home is open, or when you tap Check for updates. Automatic checks can be turned off under Settings › About |

Every request identifies the app as `Dayloom/<version> (+https://github.com/lonemoonspace/dayloom)`, as MET Norway asks.

## Permissions

- Internet and network state.
- Notifications, requested only when you turn on a notification switch.
- No location permission.
