# CLAUDE.md

Guidance for AI assistants working in this repository.

## What this is

**`ratlizard.github.io`** — the organisation site, and the live browser
player: Cythera running in WebAssembly on the `wolflizard` fork of
systemless. It serves at the bare **https://ratlizard.github.io/**.

It was `web/` inside `ratlizard/alchemy` until 8 September 2026, split out
with `git subtree split -P web`, so its history before that date is
alchemy's and the early commit messages say "web:".

**The game is not in this repository and never will be.** The page fetches
the installer from archive.org when it opens, or takes a `game.sit` served
beside it.

**Which installer matters.** The page took archive.org's four-in-one bundle
until 16 September 2026, and the loader takes the first VISE payload it finds
in an archive — which in that bundle is **Cythera 1.0.1**, not the 1.0.4 this
project measures everything against. Tucows' mirror
(`tucows_205568_Cythera/cythera.sit`) is the 1.0.4 installer on its own: a
quarter of the size, and its `Cythera Data` is byte for byte the installed
folder's. It works where the standalone 1.0.1 and 1.0.2 archives do not,
because its data forks are stored rather than StuffIt method 13, and the
module's own reader handles stored forks only. The bundle is kept as a
fallback, and both share one IndexedDB store so a character does not vanish
from the Saves panel when the source changes.

## The repositories

The work is split across several, checked out flat beside each other. A
session that clones one gets none of the rest, so paths across them are
never assumed. **You are in `ratlizard.github.io`.**

| | |
|---|---|
| **`ratlizard/ratlizard.github.io`** | **the site. This one.** |
| `ratlizard/wolflizard` | the fork of benletchford/systemless that this binds to, on branch `cythera-detailed`. Checked out beside this one as `wolflizard/` |
| `ratlizard/alchemy` | dormant rather than archived: attempts at running the game off a Macintosh, resumable but not being worked on; this page lived there until 8 September 2026 |
| `ratlizard/grimoire` | the public site of browser tools that read Cythera's files |
| `ratlizard/cythera-workbench` | private. The Python tools and the notes |

## How it deploys

Pages is served from the **GitHub Actions source**, not a branch: the
workflow builds the module, uploads `www/` as an artifact and deploys it.
The 11 MB wasm is therefore never committed — it is a build product, it does
not delta-compress, and a copy per deploy would grow the repository without
bound. The `gh-pages` branch from before 8 September 2026 is left as a
rollback path and is no longer written to.

**GitHub Pages sends no response headers, and that is the one thing this host
cannot do.** It has not cost anything yet — the module is single-threaded —
but it is the decision to know about before the URL is treated as settled,
because the URL is the expensive part to redo:

- If threads are ever wanted, `SharedArrayBuffer` needs cross-origin
  isolation, which needs `COOP: same-origin` and `COEP: require-corp`.
- **Moving host is not the answer, and this has already been settled once
  here.** `coi-serviceworker.js` re-serves a page's own navigation with those
  two headers, which is how an origin that cannot set a header gets one; the
  retired `mobile/` attempt in `ratlizard/alchemy` did exactly this and
  `alchemy/mobile/MOBILE.md` has the measurement — **56,233 instructions/ms
  with the buffer against 1,896 without**, about thirty times, in the
  infinite-mac embed it was built around.
- `require-corp` and **not** `credentialless`: Safari does not implement the
  latter, and Safari is the browser this page exists for.
- The archive.org fetch survives `require-corp`. COEP blocks cross-origin
  *no-cors* subresources that carry no `Cross-Origin-Resource-Policy`; a
  CORS-mode `fetch()` that passes its CORS check is not blocked, and
  archive.org's `/cors/` path is exactly that. (This was stated the other way
  round in conversation on 8 September 2026 and is wrong that way.)

The hosting question was asked and answered the same day: **stay on GitHub
Pages.** Netlify's analytics is paid, Cloudflare's free tier is a beacon
script that could be added here without moving, and neither buys a header
that `coi-serviceworker` does not already give.

## The two paths that must agree

`.github/workflows/pages.yml` checks this repository out at `path: site`,
and `cythera-web/Cargo.toml` reaches the fork with `../../wolflizard`. Both
assume exactly one directory level. **Change one and you must change the
other**, or the build resolves to nothing — this bit once already, when the
fork's checkout directory was renamed from `systemless/` to `wolflizard/`.

The Cargo *dependency* is still named `systemless`, because that is the
crate's package name upstream. Do not rename it: the fork is rebased onto
upstream regularly and every rename inside the tree is a conflict to
re-resolve each time.

## The page and the module

`cythera-web` is a `cdylib` over `../../wolflizard` (the fork, checked
out beside this repository) with `default-features = false`, exporting a C ABI
the page calls directly; `src/lib.rs` documents each export. `build.sh`
builds it — read its comments, they are the two toolchain facts that cost a
build each. `www/index.html` is the page, and a set of `*_smoke.mjs`
beside it run the same module under Node, which is how the executor was
measured and how a change is checked without a browser: `page_smoke` executes
the page's own script under a stub document (it catches a use-before-declare
that parsing cannot); `play_smoke` and `bench` pace the guest; `audio_smoke`
counts non-silent samples; `saves_smoke` drives the store; `menus_smoke`
selects a guest menu item; `music_smoke` lifts the page's zip reader out of
`index.html` and runs the whole substitute-music path; `qt_music_smoke` renders the
game's theme on QuickTime's instruments as `qt-music.js`'s worker does and
installs it (`qt_music_probe` is the same in headless Chrome, by hand); `zip_smoke` runs the
page's zip reader, save import and patch unwrapping over real zips, Rocky the
Flying Chicken among them; `patch_smoke` proves the
Magpie patch route; `load_timing` times a save load call by call;
`layout_probe` drives the real page in headless Chrome at phone sizes and
fails if anything is off the screen — every layout fault this page has had was
a number guessed at rather than measured, and none of them is visible in the
source; `undither_probe` runs the Undither button's filter in headless Chrome
and compares its output with grimoire's own `undither()`, which it reads from
the grimoire checkout beside this repository; `pinch_probe` drives two-finger
gestures through Chrome's touch emulation and counts every press that reaches
the module, so a click in the game during a pinch is a failure. `keys_probe` is
the check of a real keyboard with some key-ups left out, as in a browser on a
Mac, of a failed store and of a lost graphics context. **Run them all after touching the page or the
module.** Two things the page does that are easy to break and easy to miss:
it holds a silent looping media element open, because iOS mutes a page that
uses only Web Audio; and it runs the guest unpaced while the screen is black
so a load is not paced out, then paces again the moment the game draws — a
guest that is ahead of the wall clock must be left to wait, never re-based
on, or the game keeps time several times too fast. The Pages
workflow checks the fork out at `cythera-detailed` and builds from that, so a
fork change reaches the site on the next push here. The game is fetched from
archive.org at run time and is never in this repository. The workbench's
`doc/mobile-web-feasibility.md` (private) has the measurements and the list of
what the page still lacks; the touch shell in `mobile/` is what to port for
the controls.

## Patches: the one add-on Cythera has

A **Magpie patch** is a Delver Archive carrying the same scenario title as
`Cythera Data` and holding only the resources to replace. Cythera has no
plug-in folder and never looks for one, so systemless's own
`import_vfs_file_relative_to_launched_app` — the call behind the plug-in
catalogue on systemless.org — has nothing to load here. The merge happens in
the page instead, between `cw_load` and `cw_start`: read the archive back off
the disk with `cw_vfs_stage`, merge in JavaScript, hand the result to
`cw_import`. The packaged copy is never touched and nothing is written back;
the patch is stored and re-merged at every load.

`mergeDelverPatch` is **grimoire's**, and `www/delv/` holds four of its
`js/` files verbatim — `delv/README.md` says which and why, and
`delv/check_copies.sh` compares them against the grimoire checkout beside this
repository. Fix format bugs there and re-copy.

Three things to know before touching it. The merge **re-serializes all 5.6 MB**
and has to: the resources a patch supplies are different lengths from the ones
they replace, so nothing can be patched in place. The rebuild is **not**
byte-identical to Ambrosia's file and is not meant to be — it lays resources
out as delvmod does, 12,542 bytes shorter — and the game accepts it; the
patched archive boots to the same tick and the same start screen as the
unpatched one. And `cw_import` records the imported file's fingerprint as
already stored, which is what stops the save scan offering the 5.6 MB archive
to IndexedDB as if the guest had written it.

The one published patch is the Pumpkin Patch, twelve tile sheets. It is
distributed as a `.hqx` wrapping a `.sit`, and the page opens all of it, zipped
or not: BinHex and MacBinary are unwrapped, and a StuffIt archive is read and the first entry
in it that is a Delver Archive taken, which is what the patch is. That last
part only works because grimoire's `js/mac-stuffit.js` learned StuffIt's
methods 13 and 15 in September 2026 — before that the page refused the
download and named what to extract, which on a phone cannot be acted on at
all. `CW_PATCH=<file>` on `drive.mjs` reproduces a patched run without a
browser.

## Conventions

**`cythera-workbench/doc/PLAYER-NEXT.md` beside this file is this repository's handoff** — what is
open and nothing else, read in full by a session working here and edited only
by one. Every item in it has a name that does not change, `player/<word>-<six
characters>`; cite the name rather than a position in the list, and grep the
six characters to find every mention of it.

**`cythera-workbench/doc/PLAYER-NOTES.md` is the companion log** — the
decisions, the measurements and what was learned, including everything that
has been closed. It is consulted, **not** read in full. Split out of the
handoff on 17 September 2026, when nearly all of a thousand-line handoff had
become a record of finished work. Neither file carries a tip or a count; the
workspace's `tools/status.sh` derives those.

**Commit messages are prose**, not conventional-commits: a sentence
describing the change from the user's side.

Plain register in UI text: say the thing once, and leave text that comes out
of the game's own data exactly as the file has it.
