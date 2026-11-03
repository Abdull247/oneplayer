# Phase 6: network streaming

## What it does
- Plays http, https and rtsp links (progressive, HLS, DASH, RTSP) and "Open with" Uris (content, file) handed over by other apps.
- Entry points: VIEW intent filters on `MainActivity`, and the link button in the Library header ("Open network stream" dialog with up to 10 recent links).
- Such an item is a transient `VideoItem(isNetwork = true)` held by `MainViewModel.transientVideo`. Its id is `net-<hash of the link>` (`NetworkIds`).
  It is never in a library list, has no thumbnail, no stored resume position, no recents shortcut and cannot enter the vault.
  `PlaybackPositionStore` ignores network ids, so every save/clear path is covered in one place.
- Recent links are stored sanitised (no query string, fragment or credentials) in `SettingsRepository` (`recent_links`); the Clear button wipes them.
  Links opened from other apps are never added to the recents.
- Playback failures are mapped to short messages (`streamErrorMessage`) with Retry/Back over the video.

## Cleartext HTTP (`usesCleartextTraffic="true"`)
Many self-hosted and LAN streams (media servers, IP cameras, local HLS) are plain `http://`. targetSdk 36 blocks cleartext by default, so the
manifest opts in. Only the user's own links and Uris from other apps are ever fetched; the app makes no cleartext requests of its own.
The cost is that an `http://` link is readable and alterable on the network; `https://` is unaffected. If this is ever tightened, replace
the flag with a `network-security-config` that allows cleartext for specific domains or local ranges only.

## Notes
- Subtitle config is looked up by video id, so a `net-` id can acquire a stored `sub_config_net-...` entry. It holds only local subtitle paths and is harmless; clean it up if it ever matters.
- `MainActivity` is `singleTask`: a VIEW intent for a running app arrives in `onNewIntent`. Intents relaunched from Recents (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`) and `file://` Uris inside the app's own data directory are ignored.
