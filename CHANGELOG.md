# Changelog

## 0.2.2 — 3 December 2026

- **A video no longer plays the previous video's sound.** ViewPager2 keeps the pages on
  either side of the one on screen alive, and each of them had its own MediaPlayer: swipe
  onto the next video and the one you left behind kept playing its audio underneath.
  Players are now kept per page, and only the page on screen may make a sound - the rest
  are paused and rewound when the page changes.
- A video that was prepared while off screen starts when you swipe onto it, instead of
  showing a still frame with a play button.

## 0.2.1 — 3 December 2026

- **The viewer's action labels sit under their own icons.** Share, Edit and Details were
  three weighted columns with a wrap-content caption, and the caption lined up with the
  column's left edge while the glyph sat in the middle - so each label pointed at the
  neighbour's icon.
- **A test key both apps can share** (`keystore/nijatva-suite-test.jks`, alias
  `nijatva-suite`, password `nijatva`), wired to the debug build. Nijatva Vault's
  permission is `protectionLevel="signature"`, so the vault integration only works when
  Gallery and Nijatva Vault are signed with the same key; this key exists so that can be
  tested without the real suite key. It signs nothing that goes to a store - release
  signing still comes from `NIJATVA_KEYSTORE`.

## 0.2.0 — 2 December 2026

Nijatva Vault support, the way `nijatva-vault-prompts.md` asks for it.

- **Move to Vault** on a selection: long press a photo or video in the Photos tab, pick
  more, then Move to Vault. The action only appears when `VaultClient.isConnected`, which
  means Nijatva Vault is installed *and* this build is signed with the suite key.
- The copy is sealed in the vault **first** (`reserve` → `openOut` → close) and only then
  are the originals deleted: `MediaStore.createDeleteRequest` on Android 11+, the
  resolver on 10. Cancelling the system dialog keeps everything.
- A **Vault** tab reads the vault through its provider: photos and videos, thumbnails
  decrypted into this app's cache, and the cache is deleted when the viewer closes.
- A locked vault says so and offers to open Nijatva Vault; it never shows an empty grid
  and never falls back to ordinary storage.
- `VaultClient.java` is copied in unchanged (`com.nijatva.vault.sdk`), and the manifest
  carries `ACCESS_VAULT` (signature) plus a `<queries>` entry for the vault package.

## 0.1.7 — 29 November 2026

- **Video plays on a TextureView now, with the app's own controls.** Two things were
  wrong with the platform VideoView: its picture is a separate surface layer, which is
  why a video came out black in a screenshot, and the MediaController anchors itself to
  the bottom of the video — directly underneath the new Share / Edit / Details bar, so
  the scrub bar and the labels sat on top of each other. The controls (play/pause,
  position, seek, duration) now sit in their own row above the action bar, the picture is
  letterboxed rather than stretched, and the player is released when a page is recycled or
  the viewer closes.
- The action bar is near-opaque instead of a gradient, so nothing shows through it.

## 0.1.6 — 24 November 2026

- **Settings choices look like the app.** Sort order and grid columns opened the
  framework's grey AlertDialog, the one screen where the theme you picked stopped
  mattering. They are now a sheet in the app's own colours, with an accent ring on the
  chosen row.
- **The viewer's actions moved to the bottom, with words.** Share, Edit and Details were
  three unlabelled glyphs in the top bar; a pencil does not say "edit" to everyone. Back
  and the counter stay at the top.
- **Developer card figures brought up to date** from the suite's own generator
  (`nijatva-core/tools/generate_devinfo.py`): 28 repositories, 25 apps, 11 with code,
  read on 24 November 2026. The generator was still pointed at the old `vasudev-work`
  account, which is why the card had been drifting.

## 0.1.5 — 17 November 2026

- **Edit now actually reaches the editor.** A debug build of a Nijatva app installs under
  its own id (`com.nijatva.photo.editor.debug`), and the gallery only ever asked for the
  release id — so the hand-off found nothing and said "No app found to edit this image".
  Both ids are now tried, and `<queries>` lists both, because Android 11+ hides an
  invisible package from an explicit start.
- `editImage` falls back to `ACTION_SEND` aimed at the editor before showing the chooser:
  an editor build that advertises only SEND still opens the photo.
- `<queries>` also matches by capability (`EDIT`/`SEND` for `image/*`), so a third-party
  editor is found without naming its package.

## 0.1.4 — 17 November 2026

- An **Edit** button in the viewer. It hands the photo to Nijatva Photo Editor
  (`ACTION_EDIT`, `image/*`) when that app is installed, and to any other editor through
  the chooser when it is not. Videos say so instead of opening an editor that cannot use
  them. The gallery never depends on the editor being present.

## 0.1.3 — 17 November 2026

- Developer page and the feedback mail now use `Vasudev.work@rediffmail.com`, the address
  the rest of the suite and the site already publish.

## 0.1.2 — 15 November 2026

- The app now declares the gallery intent filters, so it appears in
  Settings -> Default apps -> Photos and in the "Open with" sheet for photos and videos.
  `MAIN`/`APP_GALLERY`, `VIEW` for `image/*` and `VIEW` for `video/*`.
- Opening a photo or video from another app shows it in the viewer, with the gallery
  underneath: Back returns to the grid instead of leaving the app.
- `launchMode` is `singleTop`, so a second shared file reuses the running app.
- The debug keystore is committed and wired into the build, so upgrades install over each
  other instead of needing an uninstall.

## 0.1.1 — 15 November 2026

- Fixes the launch crash on Android 15 and 16: the window's insets controller was read
  before `setContentView`, which throws on those versions. The palette is now applied
  after the content is set, and skipped when there is no decor view yet.
- Content is padded for the system bars, because Android 15+ draws edge to edge whatever
  the app asks for.
- New launcher icon: a white flower mark on dark slate, with generated adaptive-icon
  layers and a round variant.
- Startup failures now appear on screen with a copyable stack trace instead of closing
  the app silently.

## 0.1.0 — 15 November 2026

First cut.

- Photos tab: every photo and video in one square grid, newest first, video length in the
  corner.
- Folders tab: one card per folder with a four-up cover, item count and total size.
- Album screen: the same grid, scoped to one folder.
- Viewer: swipe to page, pinch and double-tap to zoom, video with the platform controls,
  details sheet with the file's own EXIF.
- Sharing through a cache copy with the identifying EXIF removed (location, camera, lens,
  serials, software, author, capture time). The original is never modified.
- Appearance: System, Dark, Light and Black themes; Green, Saffron and Indigo accents.
- Settings: sort order, grid columns, videos on or off, EXIF stripping, autoplay, plus
  in-app licences, privacy policy and terms.
- Developer page, matching the Nijatva site's layout and figures.
- No INTERNET permission, no analytics, no account, no ads.

Not in yet: multi-select, delete, rename, search, a web build, and unit tests.
