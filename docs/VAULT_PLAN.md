# Vault plan

Designed by architecture-reviewer (Opus), 2026-10-15. Implement step by step; each step is its own build and commit.

Requirements (from the user):
- The authorisation flow stays as it is: PIN with confirm, plus one security question whose answer works like a backup PIN. Hashing and lockout already exist in `security/` and `ui/screens/VaultScreen.kt`.
- A video in the vault must not appear anywhere in the system (gallery, file managers, other apps, MediaStore, share sheets, notifications, recents) except inside this app.
- The user can unlock a single video or bulk-unlock many.

## Verdict
- **Storage:** keep the vault in app-private `filesDir/hidden_vault`. All-files access is used only for permissions, not location:
  - When all-files access is granted, every consent dialog disappears and restore goes to the exact original path.
  - Without it, fall back to one up-front consent dialog.
- **Do not move files into `Android/data/<pkg>`:** it is visible over USB MTP and `adb`, reachable through SAF tricks on Android 11–12, and the instant rename probably fails anyway (V1).
- **Transfers:** a plain foreground `Service` of type `dataSync`, plus a journal so interrupted work recovers. No WorkManager (it pulls in Room).
- **Metadata:** one atomically written JSON index inside the vault dir.
- **Encryption:** not now. `filesDir` is in credential-encrypted storage and other apps cannot read it. AES-CTR would need re-encrypting multi-GB files and a custom seekable DataSource, for a threat the user did not raise.

## Defects found while tracing the code
1. The Resume button and the one-time launch prompt can play a vault video without the PIN: `PlayerController` sets `lastResumableVideoId` for vault ids, and `_vaultVideos` is filled at startup before authentication.
2. Vault ids are file names containing the original name (`.<stamp>_<i>_<orig>`) and are stored in `player1_prefs`, which is backed up (locked ids, `last_positions`, last resumable id, per-video subtitle config).
3. The per-item "Share" menu shares a vault video's title and path as text (the vault grid reuses `VideoGridItem`).
4. (Removed in round 5: online subtitle search no longer exists.) The online subtitle search was pre-filled with the vault video's title, which goes to a third-party server if the user taps search.
5. `lockedVideoIds` holds vault names, not MediaStore ids, so the library filter never matches. It is dead and only adds leak surface.

## Decisions

### 1. Permission and storage
- **API 24–28:** keep `WRITE_EXTERNAL_STORAGE`. Lock = copy into the vault, `File.delete()` the original, then `contentResolver.delete` its MediaStore row. Restore = write to the original path, then call the media scanner.
- **API 29:** raise the `WRITE_EXTERNAL_STORAGE` cap to `maxSdkVersion="29"` and add `android:requestLegacyExternalStorage="true"` (honoured on API 29 whatever the target SDK). Direct file deletes, no per-file dialogs.
- **API 30+ with all-files access:**
  - Manifest: `<uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" tools:ignore="ScopedStorage"/>`.
  - Check `Environment.isExternalStorageManager()`.
  - Request with `Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$pkg"))`, falling back to `Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION` on `ActivityNotFoundException`.
  - Re-check in `ON_RESUME` (Settings returns no result). Show an explanation dialog before the first lock ("Allow" / "Not now"), plus a Settings row showing the state.
  - Lock deletes originals with `File.delete()`; restore writes to the exact original path.
  - Revoking the permission kills the process; the journal covers that.
- **API 30+ without it:** call `MediaStore.createWriteRequest(resolver, uris)` once from the Activity before copying. The service then copies and deletes one file at a time with `resolver.delete(uri)` under the write grant. Benefits: one dialog before the long work, the user may leave the app, peak extra space is one file. **Fallback if V2 fails:** keep today's `createDeleteRequest` after copying, in chunks of at most 2 GB or 20 files.

### 2. Large-file operations
- **Service:** `VaultTransferService`, type `dataSync`; needs `FOREGROUND_SERVICE_DATA_SYNC`; started only from foreground UI (API 31+ rule).
- **Timeout:** API 35+ limits `dataSync` to 6 h/day. Implement `onTimeout(int,int)`: cancel cleanly, keep the journal, offer "Resume" on next launch.
- **Notification:** generic text only, never file names ("Moving 3 of 12 · 41%"), a public-visibility version for the lock screen, and a Cancel action. Superseded (see "Notifications" below): only a silent progress notification while bytes are copied.
- **Per-file copy:**
  1. Free-space check: `StatFs.availableBytes ≥ size + 256 MB`; on shortfall skip the file and report "not enough space".
  2. Copy to `<uuid>.part` with `FileChannel.transferTo` in 64 MB slices; check cancellation and update progress between slices.
  3. `fd.sync()`, verify the size.
  4. Rename atomically to `<uuid>`.
  5. Write the index entry as `COMMITTED`.
  6. Delete the original.
  7. Mark the journal item `DONE`.
- **Cancel:** finish or roll back the current file only (delete the `.part`); completed files stay completed.
- **Journal:** `hidden_vault/ops.json` via `AtomicFile`. Fields: `opId`, `kind` (`LOCK`/`UNLOCK`), `items[{vaultId, srcPath/uri, state}]`. Item states: `PENDING`, `COPYING`, `COPIED`, `DELETED_SRC`, `DONE`, `FAILED(reason)`.
- **Recovery on Activity start:**

  | Op | Found on disk | Action |
  |---|---|---|
  | Lock | `.part` and the original still exists | Delete the `.part`, item back to `PENDING` |
  | Lock | Committed file and the original still exists | Delete the original |
  | Lock | Committed file, original gone | `DONE` |
  | Unlock | Target is a pending MediaStore row or temp file, vault file present | Delete the target, retry |
  | Unlock | Complete target and vault file present | Delete the vault file |

  Then offer to resume whatever remains.
- **Rules:** never delete a source before its destination is synced and size-verified. Never delete a vault-dir file the index doesn't know; adopt it as an orphan.
- **Reporting:** failures only, in an in-app snackbar ("2 failed (not enough space)"); success is never announced and no result notification is posted. Failed items stay selected and are listed with a reason.
- **Progress:** a `StateFlow<VaultTransferState>` in an app-scoped `VaultTransfers` holder shared by the VM and the service; progress bar/overlay in the library and vault screens.

### 3. Metadata store
- File `hidden_vault/index.json`, written with `androidx.core.util.AtomicFile`. Format `{version:1, migratedLegacy:bool, entries:[...]}`. Already excluded from backup.
- `VaultEntry`: `id` (UUID), `storedName`, `originalPath`, `relativePath`, `volumeName`, `displayName`, `mimeType`, `sizeBytes`, `durationMs`, `width`, `height`, `dateAdded`, `dateModified`, `lockedAt`, `mediaStoreId`, `positionMs`, `subtitleConfigJson`.
- `VideoItem.id` for vault items becomes `"vault-<uuid>"` (opaque, safe in a nav route, can't collide with MediaStore ids).
- **Migration (idempotent, once):**
  1. Run the existing `.part` recovery first.
  2. For each remaining file in `hidden_vault` except `.nomedia`, `index.json`, `ops.json`: new entry with a new UUID and `storedName = existing name` (no rename, zero risk to the file).
  3. Read `orig_path_/duration_/width_/height_/size_/date_<name>` from `vault_prefs`.
  4. `displayName` = the original path's name, else the stored name minus the `^\.\d+_\d+_` prefix.
  5. `mimeType` from `MimeTypeMap`.
  6. Move `last_positions[name]` and subtitle config from `player1_prefs` into the entry.
  7. Write the index. **Only then** remove the `orig_path_*` etc. keys from `vault_prefs` (leave the PIN keys untouched) and the locked-ids, position and config keys from `player1_prefs`.

### 4. Leak surfaces
| Surface | Change |
|---|---|
| Thumbnails | Vault thumbnails go to `hidden_vault/thumbs/<uuid>.jpg` (private, excluded from backup) via a new `ThumbnailGenerator.vaultThumbnail(entry)`. On lock, delete `cacheDir/video_thumbnails/<mediaStoreId>`. On unlock/delete, remove the vault thumbnail. |
| Resume positions, subtitle config | Callers route `vault-` ids to `VaultStore`; never write them to `player1_prefs`. |
| Last-resumable shortcut, launch prompt | Never set `lastResumableVideoId` for a vault id. |
| Player access | Resolve a vault id only with an active `VaultSession` (unlocked since the PIN was entered; ended by Activity `ON_STOP` or by leaving the vault to any route other than the player). Replace `VaultScreen`'s `onDispose` auth reset with the session. Don't load `_vaultVideos` until unlocked; clear it when the session ends. |
| Library, search, folders | Already MediaStore-only. Delete the dead `lockedVideoIds` filter. |
| Coil | `imageLoader.memoryCache?.clear()` when the session ends. |
| MediaSession, notification | Keep "Private video", no artwork, `mediaId = "private"`. For vault playback: no background playback, pause on `ON_STOP`, don't start the playback FGS. |
| PiP | Disabled for vault videos. |
| Recents, screenshots | `FLAG_SECURE` in a `DisposableEffect` on the vault route (PIN screen included) and in the player while a vault video is current; clear on dispose. |
| Subtitle files | On unlock/delete, remove `cacheDir/video_subtitles/<id>` and `temp_sync_<id>_*`. |
| Online subtitle search (removed in round 5) | No pre-filled query for vault videos. |
| Share | Hide per-item Share for locked items (bulk share already excludes them). |
| Logs | Never log paths or names in vault code; log opId and error class only. |
| Details dialog | Show `displayName`, not the stored path. |
| Galleries, scanners | `filesDir` is never scanned and unreadable by other apps; keep `.nomedia`. Debug builds are reachable with `run-as`. |
| Out of app control | Copies already uploaded to Google Photos or other clouds stay there; say so in the explanation dialog. |

### 5. Unlock
- **Entry points:** single via the item menu; bulk via the existing selection bar plus "Unlock all" in the vault overflow menu.
- **Destination:** the exact `originalPath`.
  - With all-files access or API ≤ 29: recreate the folder if gone. Write to `.<name>.p1tmp` in the target folder, sync, rename to the final name, `setLastModified(dateModified)`, then batch `MediaScannerConnection.scanFile`; await the callback (via `suspendCancellableCoroutine`) before `scanVideos()`.
  - Without all-files access on 30+: `MediaStore` insert with `IS_PENDING=1` and the original `RELATIVE_PATH` when its top-level folder is allowed, else `Movies/Player1/`; then `IS_PENDING=0`.
- **Name clashes:** `name (1).ext`, `name (2).ext`… (MediaStore auto-renames).
- **After restore:** delete the vault file, index entry and thumbnail, then rescan.
- **Ordering:** restored videos get a new `DATE_ADDED` (cannot be set), so they appear first in date sort. Accepted.

## Steps

**Step 1: VaultStore and migration** (no lock/unlock UX change)
- Create `vault/VaultEntry.kt`, `vault/VaultStore.kt` (`load()`, `entries()`, `put(e)`, `remove(id)`, `update(id){}`, serialised by a Mutex on IO), `vault/VaultJson.kt` (pure, unit-testable), `vault/LegacyVaultMigration.kt` (`migrate(dir, vaultPrefs, settingsPrefs, store)`).
- `MainViewModel`'s `scanVaultVideos` and the commit/unlock/delete paths use the store and `vault-<uuid>` ids. Remove locked ids from `SettingsRepository`.
- Tests: JSON round trip, name-prefix parsing, migration with fake prefs (JVM `org.json` is stubbed, so add `testImplementation("org.json:json:<current>")`).
- Preserve: every existing vault file still shows, plays and unlocks.
- Device check: install over the current build with several vault videos (spaces and unicode names): all appear with real names, unlock one, the PIN still works.

**Step 2: Leak hardening**
- Change `PlaybackPositionStore`, `PlayerController` (no lastResumable, generic mediaId, no PiP/background for vault), `PlayerScreen` (session gate, `FLAG_SECURE`, no pre-filled query), `MainActivity`/`AdaptiveNavShell` (VaultSession), `VaultScreen` (`FLAG_SECURE`), `LibraryScreen` (Share hidden for locked, Details name), `ThumbnailGenerator`.
- Device check: play a vault video then go home (Resume disabled, no prompt); Recents blank, screenshot blocked; no PiP, pauses in background, notification says "Private video"; backup output contains no vault names.

**Step 3: Transfer engine, service and journal** (lock and unlock, plus the `createWriteRequest` fallback)
- Create `vault/VaultTransferEngine.kt` (`lock(op)`, `unlock(op)`, `recover()`), `vault/VaultJournal.kt`, `vault/VaultTransfers.kt`, `vault/VaultTransferService.kt`. Move lock/unlock out of `MainViewModel`; keep the `PendingConsent` flow only for library delete.
- Manifest: the service and `FOREGROUND_SERVICE_DATA_SYNC`.
- Device check on a 4+ GB file: progress advances; cancel mid-file leaves no `.part` and the original intact; swiping the app away mid-copy continues; killing mid-copy then relaunching recovers with nothing duplicated or lost; low space skips with a message; bulk-lock 100+ small files; API 30+ with and without the grant, and API 29.

**Step 4: All-files access and the legacy path**
- Manifest: `MANAGE_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` max 29, `requestLegacyExternalStorage`.
- `permissions/AllFilesAccess.kt`, the explanation dialog and a Settings row; engine branches for direct delete and exact-path restore.
- Device check: grant then lock 20 files (no dialogs); unlock restores to the exact folder including non-standard top-level folders; revoking mid-transfer recovers on relaunch; restored videos appear in Files/Photos promptly.

## To verify on a device or emulator
- **V1:** whether `File.renameTo` from `/storage/emulated/0/Movies/x` into `getExternalFilesDir()` works with all-files access on API 30–36 (expected EXDEV). Doesn't change the recommendation.
- **V2:** whether a `createWriteRequest` grant lets `resolver.delete(uri)` succeed, and how long the grant lasts.
- **V3:** whether a MediaStore insert with any `RELATIVE_PATH` is allowed with all-files access. The plan uses file I/O plus the media scanner, so this only matters if that path fails.
- **V4:** that `requestLegacyExternalStorage` gives file-path deletes on an API-29 device with targetSdk 36.
- **V5:** whether Media3 strips `localConfiguration` from MediaItems sent to external controllers in 1.11. Opaque ids are used either way.

## Risks
- Migration bugs could hide existing videos. Mitigations: no file renames, index before key removal, orphan adoption.
- FGS start restrictions: start only from UI actions.
- `dataSync` timeout on API 35+.
- A user who refuses all-files access on API 30+ still gets one dialog per operation.

## Fast path: hidden shared vault folder (instant lock/unlock)
Added after the copy engine. With all-files access (or legacy storage) and a source on the primary shared volume, lock is one `File.renameTo` into `<external storage>/.Player1Vault/` (a `.nomedia` file is created there), and unlock renames back to the exact original path (same conflict naming as the copy path). No bytes are copied, so a lock or unlock completes immediately regardless of file size.
- `VaultEntry.location` is `PRIVATE` (old entries, `filesDir/hidden_vault`) or `SHARED`; `VaultStore.fileFor(entry)` resolves the file. No migration: private entries keep unlocking through the copy path. If the rename fails (other volume, permission) the item falls back to the copy path, for lock and for unlock.
- Journal: the item goes PENDING -> COPYING (with `viaRename`, target and `location=SHARED` journaled) -> rename -> index write -> DONE (`RENAMED` event, no COPIED stage). `RecoveryPlanner` treats a rename item by where the file is: only at the source means retry, at the target means finish (LOCK: DONE with the entry written idempotently, even if the source still exists; the entry is never removed while the target file exists), at neither means FAILED/SOURCE_GONE. Nothing is ever deleted during rename recovery.
- After the rename the media scanner is run for the old path (lock) or new path (unlock) so the library updates at once; `onLocked`/`onUnlocked` clear thumbnails and caches as before.
- Playback opens the file path directly, so videos play from the hidden folder.
- Trade-off: the shared folder is not encrypted and not app-private. Any file manager that shows hidden folders, and any app with all-files access, can see and open these files; the app PIN only gates the in-app vault UI. Revoking all-files access makes shared entries unreadable until it is granted again. `VaultStore.sharedListingTrusted` (API 30+: `isExternalStorageManager()`; below: transfer mode FILE) says whether the shared listing can be believed; when it is false, `settle()` keeps every SHARED entry and the vault delete path counts the item as failed instead of dropping its entry. MediaStore mode (no all-files access) is unchanged and still copies into private storage. When the listing is trusted, `settle()` (startup, under the transfer lock only, never during a live transfer) adopts files in `.Player1Vault` that have no index entry (skipping `.nomedia` and `.part`) as SHARED entries, which also recovers the files after clearing app data. An exception during a rename lock leaves the item COPYING when its file is at the target, so the next start's recovery indexes it. On API below 30 a rename lock deletes the stale MediaStore row of the old path; on API 30+ the row moves with the file.
- Device check: lock and unlock a large throwaway clip (instant, no progress bar), confirm it disappears from and returns to the gallery/library, play it from the vault, unlock with an original name taken, kill the app during a batch and relaunch.

## Notifications
- The only notification is the foreground-service progress notification for a real copy transfer (Android requires it for long `dataSync` work). It is low importance and silent, shows generic text with a progress bar and Cancel, and is removed when the transfer ends.
- The service is started with plain `startService` and promotes itself to the foreground (`VaultTransferEngine.onCopyStart`, fired from the copy loop) only when bytes are about to be copied. The rename fast path (and a batch that is all renames) never becomes a foreground service and posts nothing. If the promotion is refused (app already in the background), the run is interrupted: the current file rolls back, the journal stays and the app offers Resume.
- No "moved to vault", "restored", "finished" or "paused" notifications. Results are in-app only: a failure snackbar, and the Recoverable "Resume" snackbar. The journal and crash recovery are unchanged.
- The foreground notification therefore appears only when bytes are really copied: unlocking a legacy private-storage entry, or a rename that falls back to a copy (other volume).

## All-files access is required
- The vault does not work without direct file access (all-files access on API 30+; legacy storage below). Lock, Unlock, Unlock all and Resume do nothing without it: a toast ("Allow all files access to use the vault") and the `AllFilesAccessDialog` (Allow opens system settings, Not now dismisses) appear, and every later attempt asks again. There is no Settings row, no "ask each time" mode and no MediaStore copy fallback for new transfers.
- Listing: shared entries are kept in the vault list (not dropped, never pruned from the index; `settle()` stays trust-gated) even when their folder cannot be read; opening the vault without access shows the same toast and dialog once per session.
- Unfinished journals are still recovered at startup; Resume asks for access first.
- Left in place, now unreachable from the ViewModel: the engine's MEDIASTORE transfer mode (covered by engine tests), and the ViewModel's `createWriteRequest` plumbing (`requestWriteGrant`, `onWriteGrantResult`, the Activity launcher), which is untested.
