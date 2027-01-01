# Changelog

All notable changes to this project are documented here. The in-app "What's New"
dialog is generated from the `changelog_*` strings in
`app/src/main/res/values/strings.xml`.

## [Unreleased]

- **Baseline profile regenerated from a real device run**: 32,878 measured
  rules replace the hand-authored interim wildcards (generated on a Redmi
  Note 15 5G, API 36). Debug APKs are now named `v<versionName>-debug.apk`
  (e.g. `v0.8.3.2-debug.apk`) so sideloaded test builds are identifiable at
  a glance.

- **AI assistant security hardening (hunt9)**: API keys, models,
  endpoints and privacy acknowledgement are partitioned per provider
  (switching provider can never send another provider's key or a
  leftover custom endpoint to the wrong host) and HTTP redirects are
  refused so credentials cannot be bounced cross-host. Plan previews
  show every field old -> new — theme swatches/contrast and the full
  automation impact included — with impact-based extra confirmation;
  read-only/suggest-only modes cannot apply plans, theme/automation/
  remember/schedule each have their own scope, and unknown/corrupt
  config fails closed. Share-off sends no snapshot, context or
  memory, and library/memory text is delimited as untrusted data.
  Model/client parsing is type-safe, attachments are size-checked
  while streaming, non-Latin titles are no longer duplicate-merged,
  AI deletes preserve posters for Undo, and Undo covers theme,
  automation, memories and scheduled checks without clobbering later
  edits. Apply now mirrors manual edits (reminders, history/streak,
  AniList push), reports only actions that actually happened, and
  never audits no-ops. Scheduled checks run in the background via
  alarms and notify (failures do not consume the schedule), chat
  state survives rotation, test-connection no longer false-positives
  on an empty model list, loopback local-model endpoints work, and
  audit/memory/scheduled data moved to device-only storage with a
  clear-history control. Every component follows the active theme.

- **Data/backup/import/QR/update/security hardening (hunt rounds 9-10)**:
  update checksum verification fails closed and downgrades are rejected
  (signing-key rotation only via certificate-history continuity);
  downloads resume with URL/size/ETag binding into internal storage;
  full backups include nested poster/theme files and skip+report unsafe
  entries instead of failing; auto-backups are atomic (`.partial` then
  rename) with snapshot-consistent extras; restore/import is
  version-guarded and fingerprint-bound by content hash, and a failed
  recovery never deletes staging originals; encrypted backups (v2)
  verify the password before streaming; stored secrets are AAD-bound to
  their entry name; merge tombstones cover reminder/spoiler/progress
  corrections and ties go to deletion; import matching no longer trusts
  title-only linkage; QR migration rejects well-known ports, shows the
  target host, caps junk connections separately and checks free space;
  previews show exact rating/status/seeded values; large
  preview/plan/apply work runs off the main thread. Every new component
  follows the active theme.
- **Widgets/notifications/calendar/a11y/perf hardening (hunt10 PR-E)**:
  widget/tile +1 carries the displayed episode with in-flight and
  journal guards; app-lock blanks widgets synchronously; reminders
  arm locally before network refresh, snooze computes at tap with a
  plain-alarm fallback, scheduler check-then-arm is locked, and
  notifications use identity tags with BigText/group. ICS UIDs are
  hashed with SEQUENCE/LAST-MODIFIED, control characters stripped,
  weekly occurrences and all-day releases exported, SAF writes use
  `wt`. Airing Today/Tonight include premiere/projection/override;
  poster decode and RemoteViews bitmaps are capped; boot sweep is
  batched with widget refresh first; DST/morning/stale timing fixed;
  shortcuts capped/deduped; locale week start; tile lock rechecks.
  Secrets load off the main thread, system reduce-motion is honoured,
  splash hides underlying semantics, sliders/switches/charts/headings
  are named, and commit/settings/share/pager/QR/FAB perf is improved.
  Every component follows the active theme.
- **Bug hunt 9 fixes — OCR/UI (H1–H6, M1–M17, LOWs)**: OCR dialog is
  gated by the app lock and resumes after unlock; review/skip races,
  Add-all ignoring edited rows past image 1, second-share loss, OCR
  bitmap OOM caps and ML Kit cancellation cleanup are fixed; dropped
  images are reported; restore/Back/double-tap no longer lose or
  double-count work. Nav slots keep 48dp targets with an RTL-correct
  indicator, Progress controls wrap (Spin/Marathon join the floating
  pill) and Undo honours the progress lock, Library selection prunes
  dead ids with a floating bar and Back exit, filter drafts are
  session-keyed, Detail share/attach and Calendar export survive
  rotation, month browsing moves the selection, Discover confirms
  survive rotation with a single TOP badge, and dialog containers,
  switches, range sliders, the Coming Soon bar and the Add-button
  shape follow the active theme. Known deferral: stock Android
  Toasts remain unthemed (P2).
- **Reminder/search/Discover/Insights/settings hardening (hunt 9+10)**:
  explicit reminder opt-out survives Coming Soon date discovery; early
  reminders name the real air time; timezone/clock changes re-arm;
  per-title boot catch-up; daily Coming Soon check runs via a
  background alarm. Unified search clears stale rows, folds diacritics,
  classifies anime by genre from any source, and reports partial/total
  source failures by name. AniList adult filter, GraphQL-error
  handling, bounded conditional HTTP cache, chart paging/backoff and
  season/day cache identity. Insights/challenges/Wrapped exclude
  future history; streak expiry + recompute; marathon pace anchoring.
  Atomic theme-code/gallery apply preserving unrelated appearance,
  settings state/persistence agreement, lazy secrets, backdrop
  commit-before-delete. Every changed component follows the active
  theme.
- **AI assistant connection fix**: provider errors surface the provider's
  own message (sanitized, API key redacted, length-capped) instead of a
  bare `http-400`, so an invalid key / wrong model / malformed request
  are distinguishable. Gemini defaults to `gemini-helium` with a model
  picker, **Fetch models** lists models the key can use
  (generateContent-capable for Gemini), and **Test connection** verifies
  key + model via the model list without a chat turn. Every component
  follows the active theme.
- **Raised center Add tile**: the bottom bar's center + button drops
  its visible "Add" label, grows to 58dp (larger than the 52dp bar
  content / other tab buttons) and is raised 11dp so its top edge
  protrudes 9dp above the tab bar container, in the user's chosen
  add-button style. The bar surface is now its own layer so the
  themed chrome clip cannot cut the tile off; TalkBack still
  announces "Add" via the button style's content description. Every
  theme family keeps its own tile shape/fill.
- **AI assistant UI polish**: tapping Chat / Plan / History returns to
  that tab and closes the Provider & key panel — only the gear toggles
  it, and the panel now owns the content area instead of stacking above
  the tab content and pushing the chat around. Typing no longer shakes
  the screen: the root column pads by the IME ∪ navigation-bar inset so
  the input bar rides the keyboard in one stable relayout, the draft
  state lives in the input row so keystrokes recompose only that row,
  and the message list has a remembered state, stable item keys and
  append-only auto-scroll. Provider chips wrap instead of overflowing.
  The sparkle button beside the bell is hidden by default and only
  appears while Settings -> Automation -> **Use assistant** is on
  (searchable; tile and list modes; provider/key stay saved either
  way, and an already-enabled config keeps the button). Every
- **AI mastery pack (all 16)**: attach image/poster/screenshot (video/
  audio on Gemini) and the AI proposes full detail info as a plan;
  screen context (tab + open title); on-device library audit with a
  mass-fix plan; smart import from CSV/messy text; explained
  recommendations from ratings; watch planner with reminder edits;
  theme designer with preview + Undo; automation rules in plain
  words; spoiler-safe recap; translation; statistics insights; voice
  commands + spoken replies; preference memory (view/delete);
  scheduled checks that report and still need approval to act; data
  health/backup warnings; safety modes (read-only / suggest-only /
  edit-with-approval) enforced at apply time. Media is sent only to
  the chosen provider, never stored; key stays in SecretStore; every
  component follows the active theme.

- **Read from image (expert OCR + batch share)**: big themed tile in Import
  collection and the add form; Seriee appears in the share sheet as "Read
  poster in Seriee" for `ACTION_SEND`/`ACTION_SEND_MULTIPLE` images. Batches
  queue sequentially (Image x/N) with per-image review — confidence percent
  per candidate, add & next / skip / back / add all confident — and resume
  after rotation/process death (app-private cache copies, deleted when the
  queue ends). On-device OCR gains preprocessing (upscale/contrast/sharpen/
  binarize), overlapping crops, sideways vertical-title passes, bundled
  Japanese/Korean/Chinese ML Kit script models beside Latin,
  tap-the-title-area re-reads, and fuzzy candidate scoring. Every new
  component follows the active theme.

### Added

- **AI assistant**: a sparkle button right of the bell opens a
  full-screen assistant with Chat / Plan / History tabs. Bring your
  own API key for Gemini, OpenAI, Claude, OpenRouter or a custom
  OpenAI-compatible endpoint (HTTPS only, loopback excepted); the key
  lives in SecretStore only — never in backups, exports or logs. The
  AI can add, edit, fix, delete, suggest and list titles, but only
  as a structured plan the user reviews and approves; destructive or
  mass plans need an extra confirmation tap, scopes (share library
  snapshot, allow add/edit/delete, assistant on/off) are
  user-controlled after a privacy disclosure, and applied plans land
  in an audit history with Undo. Every component follows the active
  theme.

- **Watch Recommended + unfinished reminder**: Discover (Trending /
  This Season) gains a swipe card suggesting titles from the current
  Discover lineup that are not in the library, scored deterministically
  by genre/tag/type overlap with the user's 4–5 star titles weighted by
  rating, each explained as "Similar to X — your rating N". Swipe or
  Add / Skip / Undo buttons; skips persist (device-local) and demote
  their genres/types, adds boost theirs, undo reverses the last
  skip/add where safe, and the empty state says honestly when there
  are not enough high ratings or no candidates left. Progress gains an
  in-app card for Watching titles started but not continued for over
  3 weeks (21 days since last watch activity), with Continue, Later
  (snooze 7 days) and Dismiss for that stale period, persisted per
  title. It reuses the existing continue-watching reminder toggle and
  stale-watching notification scheduler — no duplicate notifications,
  no new permissions. Every new component routes through the themed
  surface token, so it follows the active theme family.
- **Library collection header, full filter sheet and source badges**:
  the Library tab now opens its filter block with a header showing the
  total title count and how many are airing now, plus All / Anime /
  Movie / Series chips (Anime = AniList/MyAnimeList-linked or
  anime-tagged; the chips partition the library and share state with
  the Type dropdown). A Filters button with the active-filter count
  opens a full filter sheet — multi-select status and genre, release
  year, rating and episode-count range sliders, and sort by name,
  year, rating, episode count or recently updated (the existing
  Progress/Manual sorts stay available) — edited as a draft with
  Reset, Clear all and Apply; applying a status/genre set replaces the
  matching single-select dropdown instead of intersecting with it.
  Every Library card (grid, list, compact, banner, shelf) gains a
  small themed source badge (AniList, TMDB, TVMaze, OMDb, MyDramaList
  or Manual) with a TalkBack data-source label. All new components
  route through the themed surface token and themed slider colours.

- **Complete in-app update flow**: the automatic update check now runs
  at most once per day on first open (manual check stays in Settings),
  and the offer dialog shows old → new version, the APK size, and a
  summarized New/Fixes changelog with Download & install, Later (until
  tomorrow), and Skip this version. The themed download screen shows
  percent, MB, and time left; the download can be left with a progress
  notification and resumes with a Range request after a cancel or
  interruption. Before install, the APK is verified against the
  release SHA256SUMS (when published) and this app's signing
  certificate/package, an automatic full backup is saved to the app's
  updates folder (plus the configured auto-backup folder), and the
  one-time "Install unknown apps" permission is explained — install
  still needs the user's tap. Wi-Fi-only and background auto-download
  options live in Settings → About. Every new component routes
  through the themed surface/hero tokens, so it follows the active
  theme family.

### Changed

- **Navigation redesign + unified search** (#601): the bottom bar is now
  Progress, Library, Add in the center (the chosen add-button style,
  opening the existing add form), Insights, Discover — over a four-page
  pager, with the Add slot as an action, not a page. Calendar leaves
  the tab bar for a top-bar icon left of Look & Feel, opening
  full-screen (reusing `CalendarScreen`, Back closes). The old + FAB
  position becomes a search magnifier opening unified search: library
  results on top (tap to open), external metadata results below with a
  + add button (existing `MetadataRepository.search` /
  add-from-metadata flow), All / Anime / Movie / Series chips (Anime =
  AniList-sourced). The old Library search field and collapsed-pill
  search icon are removed; Discover had no search field; Progress
  search stays. Deep links remap: search opens unified search,
  calendar/tonight open the Calendar overlay, stats stays Insights.
  The start-tab setting drops Calendar (stored value falls back to
  Last used) and the last-used tab moves to a v2 storage key so old
  indices are never misread. Every new component routes through the
  themed surface tokens.
- **Detail top card tidied**: title and season ratings move inside the
  card on two rows (no more single scrolling row that sank/clipped),
  chips are compact and aligned, an episode progress bar shows watched
  progress, and Share Card sits aligned beside the ratings, wrapping
  below on narrow screens. All parts route through the themed surface
  token, so they follow the active theme family.

- **Detail sheet redesign**: a Continue-next-episode button in the hero
  (plays the offline file when one is attached), title and season
  ratings on one row, and a single episode grid — season chips, 1–50
  range pages for long seasons, a status legend, and a play badge on
  episodes with an offline file. Tapping an episode opens its action
  panel (VLC/MX/other player only when a file exists, note, mark
  watched or up to here, attach/replace file, scan folder), replacing
  the separate offline-player section and its duplicated episode
  numbers. Ongoing & reminders, Collection & lists, Poster & language
  and History move into collapsed accordions. Every new component
  routes through the themed surface token, so shape, border, shadow
  and glass/flat/neon treatment follow the active theme family.

### Fixed

- **Theme consistency across every tab and dialog**: Neo-Brutalism now
  caps every package corner at 8dp (pills and circles become square-ish
  tiles, like Metro's square and Cyber's chamfer shims), and plain
  background-only surfaces — Progress header/toolbar/section icon
  buttons, smart-order/lock toggles, Library collection cards, Discover
  season/filter pills, Look & Feel segmented mode and theme tiles,
  detail/add-edit chips, share/migration cards and the shared
  FilterChip/RadioCard/SegmentedTabs/PrimaryButton primitives — route
  through one themed surface token (Neo thick border + hard shadow,
  Cyber neon panel, Metro flat square, Glass specular). Hero/Banner/
  Focus cards are flat solid slabs in Neo/Metro/Cyber instead of rounded
  gradients; Glass/Classic keep the gradient. Translucent tints composite
  over the card in Neo instead of turning saturated solid.

## [0.8.3.2] — 2026-12-25

### Changed

- **Progress tab total redesign**: compact header with streak/goal ring
  chips (tap for the detail card), icon-only toolbar (search, filter,
  smart order, lock, view, spin, marathon; long-press names an icon),
  and ten icon-only view styles — Hero, Focus, Card, Compact, Grid 2,
  Grid 3, Banner, Rail, Timeline, Episode queue — chosen by tap-to-cycle
  or a long-press preview picker that also reorders sections. Smart
  sections (Finale this week, Almost done, Not continued for a while)
  move titles out of Watching without duplicating them; every section
  collapses, empty sections hide, and quick actions (+1, snooze, finish
  season, spin from a section) reuse the existing lock/unaired gates.
  Swipe, snooze, manual/smart order and the old density preference
  (migrated to Card/Compact) are preserved.

### Added

- **Easy share-list creation**: Share a list no longer needs
  detail-page editing first. Create a list in the dialog with a
  multi-select picker (search/filter, select all filtered, drag to
  reorder — order persists per list), start from the current Library
  view or a tag/status/genre slice, or long-press a Library title to
  select many at once and add them to a list. Saved lists show an
  automatic poster-collage cover and can be edited, duplicated, and
  reshared. Per-share privacy toggles decide what rides along
  (rating on by default; watch progress and share notes off);
  extras seed only newly imported titles, never overwrite the
  receiver's own data, and older builds ignore the extra columns
  and import as before.

- **Coming Soon TBA + batch date refetch**: Coming Soon titles now
  carry a schedule precision — exact date, month-and-year, or TBA
  (optionally with a known year). Month-year/TBA titles store no
  timestamp at all, so Calendar, .ics export, countdowns, widgets,
  and reminders never invent a fake day for them; they show their
  month/TBA label instead. The add/edit form gains a precision
  selector (exact date picker / month-year picker / TBA), and the
  Calendar tab gains a Coming Soon list with **Refetch dates**: it
  re-checks every TBA/month title against its linked source
  (AniList `startDate`, TMDB, TVMaze, OMDb as available;
  MyDramaList has no fetch API and reports no-source, with an
  exact-title search fallback) showing `x/N` progress and a result
  per title. A newly found exact date installs the reminder and
  posts a notification; a date set manually is never overwritten
  without confirmation. An optional daily auto-check (Settings →
  Automation, off by default) re-checks stale titles on app open
  and respects Data Saver. Backups stay compatible both ways: old
  backups read a dateless Coming Soon title as TBA, and new
  month-year/TBA rows write no timestamp for older builds.
### Changed

- **Look & Feel theme picker compacted** (device feedback): compact
  System / Light / Dark segmented control, small three-column theme
  tiles, and an inline accordion panel under the selected theme row
  with its short description, one scrollable row of compact Metro /
  Neo-Brutalism / Cyber accent swatches (48dp touch targets kept) and
  a collapse chevron. Custom opens the studio from the same panel;
  categories below stay visible and every setting is preserved.

- **Look & Feel tile redesign** (#583): Look & Feel now opens as the same
  blurred panel as Settings (same backdrop, dismiss and back behaviour,
  no search field) with two-column theme-shaped tiles grouped into
  Theme, Display, Poster, Background & screen and Accessibility. Theme
  styles are preview tiles with an accent border on the active style;
  toggles are tiles with icon, name, On/Off status and the switch on the
  tile, and their long descriptions open in a detail dialog on
  long-press instead of truncating. Every existing Look & Feel control
  is preserved (appearance mode, Metro/Neo/Cyber accents, Custom studio,
  poster accent/language, custom background, display size, data saver,
  AMOLED in battery saver, status/navigation bar, keep screen on,
  reduce transparency/motion, add-button style), Settings search still
  routes into Look & Feel, and the popup display-size density behaviour
  is unchanged.

### Fixed

- **Progress header duplication and filter placement**: streak and
  weekly-goal chips now show only while the Progress header is
  collapsed (the expanded streak card already shows both, so they no
  longer appear twice); the All / New episode / Almost done / Not
  started quick filters moved from a chip row into the filter dropdown
  beside Search — quick entries first with counts, status filters
  below them, same menu in the floating pill — and picking an entry
  sets both filter dimensions; the empty-state Add CTA gets bottom
  reserve and less top padding so the floating tab bar no longer
  clips it.

- **Undo expiry, Discover retry, health revalidation, migration
  applying, export cancel safety** (hunt round 8, package C): the
  delete-Undo window is owned by a ViewModel timer (generation +
  delay) instead of the snackbar coroutine, so rotating the phone
  can no longer leave a delete undoable forever or resurrect it
  into a later Undo; a fresh Discover/chart cache no longer shields
  a partial or failed refresh from auto-retry once the 5-minute
  failure backoff expires (previously up to the 6-hour TTL); a
  library-health repair revalidates that the issue still applies
  before each attempt, so it cannot undo a manual fix (good poster,
  relinked source, refreshed airing) made while it ran; a migration
  apply callback for a superseded session still clears the applying
  state, so the sheet can never stick undismissable with backup
  actions blocked; a cancelled/failed PDF or CSV export only
  deletes a destination that is provably still empty, never a
  pre-existing file a provider returned for the chosen name; CSV
  share builds its document before entering the non-cancellable
  Write commit point (like PDF share); and the catalog-export Write
  commit point is generation-checked atomically against guard
  ownership changes, so a stale export can never flip another
  process to non-cancellable.
- **Settings save coalescing; restore/migration/automation guards
  (hunt round 8, package B)**: rapid settings edits (sliders,
  colours, UI scale) no longer queue one whole-file DataStore
  rewrite per tick — a snapshot superseded by a newer queued edit
  coalesces away, the newest snapshot always persists, and a
  `commit()` superseded while queued persists the newer snapshot
  instead of blocking behind the backlog or returning before its
  edit is durable. A pending Replace confirmation and the
  encrypted-backup password prompt now expire after 30 minutes
  (held password wiped) and revalidate the picked document's
  size/mtime fingerprint at confirm time, so a file swapped after
  the preview/check is refused with a re-pick notice instead of
  being restored under the old count/prompt. Holder processes
  (restore, preview, check, backup/catalog export, import apply,
  auto-backup) refuse to start against a QR-migration
  transfer/apply or an automation pass, and the pending dialogs
  disable Confirm with a busy hint meanwhile; a busy refusal keeps
  the pending confirmation/prompt and typed password for a retry
  instead of consuming them, and the check/preview callbacks now
  fire exactly once on busy and cancel too. A Replace restore's
  carried automation master/rules refresh the ViewModel cache
  immediately (acted records are kept explicitly, fingerprint-gated
  as before) instead of reverting on the next toggle/pass, and
  automation runs, previews and toggles refuse while a restore or
  migration owns the library.
- **Progress MED polish (hunt round 8, package E)**: sections and quick
  filters are status-aware (Completed/Dropped/OnHold titles move to a
  collapsed Finished & paused section, Tonight needs an unwatched episode
  today, New episode needs an aired unwatched episode, Almost done needs
  at least half watched, Not started excludes Coming Soon/Dropped);
  section counts include the hero and the hero only appears in the
  default view, naming the real next season/episode; day groups run in
  chronological dated order with undated titles last under their own
  header; snoozing ends at tomorrow midnight with Undo, a TalkBack custom
  action, expired/deleted-entry cleanup, a snoozed-count indicator and a
  progress-lock guard; quick filters show counts, 48dp selectable chips
  and an active-filter indicator in the sticky strip and floating pill;
  header actions are labelled chips with expanded/density state, collapse
  hides chips/actions/streak/marathon/hero, and the marathon toggle works
  with an active plan; dots use theme shapes and fit their column, new
  surfaces go through the theme glass/Neo/Cyber treatment, and the hero
  uses contrast-adjusted gradient fills and grows at large fonts; badges
  are guarded and colour-coded by kind, countdowns use calendar days
  (today/tomorrow), and remaining time counts aired episodes only with
  hours formatting; confetti fires on season completion (never on a
  no-op or while locked); list regrouping is day-keyed instead of
  per-minute, and cards/hero/quick filters expose proper TalkBack roles
  and selected/expanded state.
- **Progress HIGH fixes (hunt round 8)**: the Continue Watching hero's
  Mark next episode and card swipe now share the stepper gate — the
  progress lock, Coming Soon status and the aired-episode rule all
  apply, and a no-op step no longer shows "Progress updated" with an
  Undo that removed a real watched episode (or fires confetti). Swipe
  uses a density-based 72dp threshold instead of raw 120px, follows the
  finger, handles cancel, ignores vertical-dominant and reorder-drag
  gestures, reads fresh callbacks instead of composition-time captures,
  snoozes from the tap time, and snooze now offers Undo. Smart Order
  renders flat so its ranking is the shown order; manual order is
  preserved inside each section, Watching weekday groups sort Mon-Sun
  with undated last, and drag/TalkBack reorder operates inside one
  section/day group only (the hero and hidden Not started titles never
  take part, and a group drag no longer rewrites their stored slots).
  Clear filters also clears the quick filter and all snoozes, and the
  sticky control bar shows active quick-filter/snooze state with a
  clear action. Episode dots scale to the available card width instead
  of overflowing from ~16 episodes, the badge/countdown/remaining row
  wraps instead of clipping, and the header goal chip shares the weekly
  goal state and Mon-Sun week count with the goal block below it.
- **Calendar/tag/automation/PDF-lock/Shelf fixes** (hunt round 8,
  package D): the Calendar tab and the .ics export share one candidate
  derivation, so Completed/Dropped titles no longer show as upcoming
  (or become the "Next up" hero) and weekly-projected episodes are
  exportable; tag/list filter chips match padded stored values
  (trimmed on both sides) and automation's Favorites/Watchlist checks
  trim too, so a padded " Favorites " is never duplicated; acted
  records whose trigger lapses while the automation master switch is
  off are pruned on that pass, so a later re-trigger acts again
  instead of honouring a stale manual override forever; PDF/CSV
  catalog terminal results route through the holder process notice
  (shown only while unlocked, with PDF/CSV wording) and share renders
  hand their file to the notice so the shell opens the share sheet
  unlocked instead of the render job popping it over the app-lock
  gate; Shelf manual-reorder accessibility moves follow the flattened
  shelf-section order instead of the collection-row order; and the
  automation Preview/Run-now results live in the ViewModel (preview
  invalidated by a library/config change), so rotation or dialog
  dismiss/reopen no longer loses them.
- **Assorted hunt8 fixes (package F)**: Indonesian What's New no longer
  duplicates one entry or hides two others and two loading entries are
  listed again; unreadable encrypted backups report the read failure
  instead of posing as plain, cancelled/failed backup exports remove the
  picker-created empty file (never a non-empty pre-existing destination),
  password copies are wiped even when the file turns out plain, and
  process results queue behind the app lock instead of overwriting each
  other. Screenshot import no longer auto-adds a same-title remake on a
  missing year or an alt-title-only match; cancelling a metadata search
  disconnects its in-flight HTTP and detail fetches; Data Saver also
  listens to the default network so Wi-Fi becoming active is noticed;
  duplicate detection treats a single-season entry and its linked-season
  copy as the same identity; folder-scan Apply passes duplicate copies
  to the matcher's cancel-out rule and scan saved-state is versioned;
  `discoverTrending` no longer swallows cancellation; Chart/Discover
  AniList loads share one gate and per-selection caches are capped;
  migration reset clears the entered code/job/transfer state and closing
  cleans the session; a second foreign QR restarts the hint and the same
  code can re-trigger it after expiry; share-card poster decode is
  bounded by pixels and long edge. Dialog drafts no longer resurrect
  after cancel, startup Retry skips the splash replay, Settings search
  survives rotation, Insights daily activity counts series episodes
  only, background computation caches weakly and survives compute
  failures, library-issue and write-failure banners stack, and the
  process banner clears the Undo snackbar. Rating filter ranges are
  clamped, the filter block re-measures when content shrinks, Insights
  share is disabled while stale/busy, process byte counts format GB and
  clamp negatives, transfer ETA uses a recent window and recovers from
  clock jumps, Coming Soon automation lapses when manually returned,
  and shell saved state is validated. Progress gains a night greeting,
  honest new-today title counts with real plurals, denser compact
  cards, corrected episode-dot scaling/alignment, and Spin skips
  snoozed titles.

- **Migration/PDF/CSV survive rotation, sheet close and app lock;
  cancel can no longer lie** (hunt7 B): the QR-migration session and
  its jobs moved from the dialog composition into the ViewModel, so
  rotating the phone or the app-lock gate no longer cancels a
  transfer, a committed apply always reports Done/error, migration
  temp files are swept at startup, cancelling a send stops the
  export/encrypt work (no double export on retry), and migration
  refuses to overlap a restore/export. PDF and CSV catalog exports
  now run as guarded holder processes with the same theme-following
  step card, global banner and safe cancel as backup export: the X
  button and rotation no longer kill a render, Write is a
  non-cancellable commit point entered atomically against cancel
  (a complete file is never reported "cancelled", for PDF/CSV and
  backup export alike), and a cancelled/failed export deletes the
  empty picker-created document instead of leaving a 0-byte file.
  Share-card posters decode sampled/bounded at card size instead of
  full-size (OOM on multi-megapixel legacy posters), update-download
  progress/cancel transitions are atomic and a stale failure clears
  when the update dialog is dismissed, and the QR scanner's
  Preparing state times out into Failed with retry.
- **Restore/backup process-guard fixes (hunt round 7)**: encrypted
  Replace no longer loses the typed password between the title-count
  preview and confirmation; the encrypted-check hand-off, password
  prompt, Replace confirmation and terminal results live in the
  holder, so closing the sheet or rotating cannot lose them, results
  are reported after unlock (never over the app-lock gate) and never
  dismiss a reopened sheet; a stale guard is only recovered from a
  *completed* job, so cancelling cannot release the guard while
  cleanup/rollback is still unwinding, and cancelling now shows a
  visible state; import-apply and auto-backup refuse/defer while a
  restore/export process runs and vice versa, with auto-backup
  controls locked meanwhile; a cancel accepted in the final window
  (restore Copy→Apply, export before Write) stops before the commit
  point instead of committing silently; Merge/Replace mode is frozen
  at file-pick time, locked during a process, and reset when the
  sheet is reopened from the banner; restore merge/history and
  reminder re-arming run off the main thread with Apply progress;
  process percent detail never exceeds its total, Decrypt/Check/
  Archive steps complete at 100%, plain encrypted export reports a
  determinate Encrypt percent, and the progress throttle resets per
  step.

- **Library health, folder scan and screenshot import safety**
  (hunt round 7): duplicate detection is season-aware — Season 1 and
  Season 2 entries with the same base title (or entries distinguished
  only by linked season) are no longer reported as duplicates, and
  title/linkage groups are never unioned transitively into one
  destructive merge. A health repair recomputes from the current
  title instead of committing a stale snapshot over newer edits, a
  poster refetch never overwrites a poster/title/linkage changed
  while it searched, the fix lock is view-model state so rotation
  cannot unlock a running fix, stale confirmations clear on rescan,
  and a duplicate merge that no longer applies reports failure
  instead of "fixed". Folder-scan Apply revalidates every proposal
  against the current library (already-assigned rows and episodes
  that gained a different file since the scan are skipped, two
  checked copies of one episode cancel out) and reports how many
  episodes actually changed; SAF aliases/cycles are deduped by
  document ID so they cannot produce duplicate rows or crash the
  result list. Screenshot import treats the same exact title from
  two metadata sources as corroboration instead of a zero-margin
  ambiguity (a same-title remake from a different known year still
  blocks auto-add), and image decode sampling is overflow-safe for
  extreme header dimensions.
- **Library state (hunt round 7)**: the Library filter block collapses
  again after rotating while collapsed (the restored collapse is
  rebuilt from a saved fraction once the block is re-measured);
  undoing a delete keeps its local poster (the file is protected for
  the whole Undo window) and sequential deletes stack into one Undo
  instead of the newest snackbar dropping the previous title; the
  write-behind save-failure banner clears when a restore or history
  clear supersedes the failed snapshot, Retry can clear it, and a new
  snapshot gets a fresh retry budget instead of failing instantly;
  an automation pass whose library/config kept moving past the
  snapshot-retry cap aborts instead of committing a stale list over
  newer edits, and its acted records persist once the items write
  lands (a history failure no longer blocks them); Insights
  daily/monthly/90-day figures roll over at midnight and follow
  timezone changes; sharing a custom list over 500 titles warns how
  many titles will not be shared; Watch Together's truncation count
  and Copy use the effective candidate selection, so Copy can no
  longer produce an empty packet from a stale selection.
- **Discover/search state honesty (hunt round 7, B1-B8)**: a Seasonal
  Chart / This Season lineup whose later AniList page fails is now an
  explicit partial result — shown with a "some titles are missing"
  banner and Retry, an honest loaded-of-total count, and failure
  backoff — instead of being cached as a complete fresh lineup for
  the 6 h Discover TTL; cancellation during paging propagates instead
  of masquerading as partial success. A pull-to-refresh queued during
  a load remembers its season/mode and is dropped if the user moved
  on, instead of force-loading the new target past Data Saver. The
  Data Saver deferred screen clears when Wi-Fi returns even inside
  failure backoff, and a fresh (even empty) Discover lineup is no
  longer mislabelled deferred on metered data. Returning to a failed
  season shows the failed state, and returning to a still-loading
  season restores its partial titles and loaded count. Data Saver's
  unmetered judgement only trusts the active network, not any
  available one. Streaming metadata search publishes snapshots in
  settling order (never backwards), and editing the query, applying
  a result, or starting a new search cancels the superseded search
  instead of letting it spend data/rate-limit quota to its timeouts.
  Loading surfaces are unchanged and keep following the active theme
  and Reduce Motion.
- **Calendar, reminder dialog, and large-display polish (hunt7 F)**:
  the week-strip jump counts the loading row, so tapping a date
  while grouping runs lands on the right day; the "Next up" hero
  hides when every entry already aired today instead of showing a
  0-minute countdown; the selected date/month reset to today after
  midnight or process death instead of reopening stale. Settings
  search "Scan episode folder" switches to Library like the other
  moved tools. The continue-watching reminder dialog joins
  `shellDialogOpen`, uses the themed dialog surface (Metro square,
  Cyber chamfer, Neo thick border, Glass rounded) with a selectable
  day-pill group, and refreshes its notifications-off warning on
  resume. `SerieeLoadingRow` is one polite TalkBack live region.
  The Library toolbar drops its View/Tools labels only when 125%
  display size or large font would overflow the row (icons, 48dp
  targets, and TalkBack labels stay), and Settings tiles grow past
  their minimum height instead of clipping text at font scale 2.0.
  A missing/corrupt custom-background photo clears the backdrop to
  the theme background and hides its sliders behind a "photo not
  found" note instead of showing a stale picture. A failure in the
  post-load startup step now lands on the Retry state instead of
  crashing, with `isLoaded` flipping only after that step succeeds.

- **Restore no longer fails against its own file check**: picking a
  backup ran the encrypted check as a holder process whose result
  callback synchronously started the restore, but the check released
  its busy guard only in a `finally` after that callback — so every
  restore was rejected with "Another restore is still running". All
  holder processes (check, preview, export, restore) now release a
  generation-token guard before invoking their result callback, a
  finishing process can never clear the next process's guard, and a
  guard orphaned by a dead job recovers at the next entry point (or
  via the banner's cancel) instead of blocking retries forever; a
  live job is never timed out. The process card with cancel also
  renders next to the restore button, not only at the sheet top.

### Added

- **Progress redesign**: greeting header with streak/weekly-goal chips,
  Spin and Marathon as header icons, collapsible stats, a Continue
  Watching hero, Tonight/Watching/Not started sections (ongoing grouped
  by air day), episode dots, status badges, next-episode countdown,
  remaining-time estimate, quick filters, swipe right to mark / left to
  snooze, comfortable/compact card density, larger gradient posters,
  and a season-complete confetti burst. Search, status filter, smart
  order and the progress lock stay in the sticky strip and floating
  pill. All surfaces follow the active theme and Reduce Motion.

- **Backup process status**: restore, the Replace preview/encrypted
  check and manual backup export now share one status card — ordered
  steps (restore: Read → Decrypt → Check → Copy → Apply; export:
  Prepare → Archive → Encrypt → Write), a determinate percent only
  when a real byte/file total is known, an explicit cancel while it
  is safe (restore Apply and export Write cannot be cancelled), and
  a global banner while the sheet is closed so a running process is
  never invisible. Closing the sheet no longer cancels an export.
- **Loading and safety polish**: a startup load that outlasts the
  splash safety threshold now shows a "Loading your library…"
  indicator (the deliberate 1.8 s splash minimum is unchanged), and a
  failed initial library read shows an error state with Retry instead
  of holding the splash forever. Calendar grouping/export, Insights
  aggregation, and Collections grouping now compute on a background
  dispatcher with a one-entry cache and a visible loading state
  (previous results stay on screen, dimmed, while a pass runs;
  Calendar re-groups per day, not per minute tick). A write-behind
  save that exhausts its automatic retries now shows a persistent
  "Couldn't save changes" banner with a manual Retry instead of
  failing silently. Deleting a title (from Detail or Discover) can be
  undone from a snackbar. Posters deferred by Data Saver show a
  cloud-off glyph and label, distinct from a missing poster. All of
  these loading surfaces follow the active theme (Metro square
  accent, Cyber chamfer, Glass/Liquid/Frost glass, Neo-Brutalist
  thick border) over the custom background, with static indicators
  under Reduce Motion.
- **Progressive Discover & search loading**: the Seasonal Chart and
  This Season now show the first AniList page as soon as it arrives,
  with an honest "Loaded X of Y titles — loading more…" count while
  later pages stream in (partial pages are never cached as fresh, and
  a refresh keeps the full old lineup until the new one completes).
  Metadata search shows each source's results as that source answers
  and names the sources still pending, instead of waiting for the
  slowest one. Cold-start Discover shows a theme-palette skeleton with
  stage text ("Loading from AniList…", then a slow-connection note),
  and a Data Saver hold with no cache now explains itself with a
  Load now action instead of looking like an empty feed. All loading
  surfaces follow the active theme's form and palette — Metro accent
  squares, Cyber chamfered neon, Glass/Liquid/Frost glass over the
  custom background, Neo-Brutalist thick borders — and freeze under
  Reduce Motion. Data Saver,
  the adult-title filter, and cache TTL/backoff rules are unchanged.

- **Library view modes**: the Library view button now cycles Grid 3,
  Grid 2, List, Compact (dense rows), Banner (wide cards) and Shelf
  (grouped by watch status); long-press opens a picker and the choice
  is remembered. An existing grid/list preference maps to Grid 3 /
  List. The old Grid/List quick buttons are gone — the cycling view
  button covers every mode.
- **Migration / import / PDF progress**: the QR migration sender now
  names its phase (preparing backup → encrypting → connecting →
  sending) instead of sitting at a determinate 0% during export, and
  the sending phase shows MB sent of total, percent, speed and a
  rough time-left estimate. Applying an external import
  (AniList/Trakt/Simkl/file) now runs off the main thread with entry
  percent; cancelling before the commit point leaves the library and
  its reminders untouched and returns to the preview, and once
  committing starts the sheet says so instead of offering a cancel
  that cannot be honoured. The PDF catalog export/share shows page
  and title percent (pages done of planned, titles done of scope)
  with an explicit cancel that stops rendering; dismissing the sheet
  no longer silently cancels it. All three loading surfaces follow
  the active theme — palette tokens and theme shape throughout
  (Metro square accent, Cyber chamfered neon, Glass/Liquid
  translucent sheen over the custom background, Frost matte glass,
  Neo-Brutalist thick borders) for the bar, the migration step row
  and the progress banner card — with TalkBack live announcements,
  Reduce Motion and EN + ID strings.

### Changed

- **Library tools loading states**: episode folder scan is one phase
  state from folder walk through matching — matching shows determinate
  files-done/total progress, Pick/Change/checkboxes/Apply stay locked
  for the whole scan, and the previous result is invalidated as soon
  as a rescan starts so stale proposals can never be applied.
  Screenshot import shows a preparing state while a gallery image
  decodes (a second image cannot race the first), matching shows
  titles-done/total with the title being searched and the running
  summary, and a Stop button ends matching with the partial summary,
  keeping titles already added. Library health keeps the previous
  list visible while rechecking after a fix, labelled "Checking
  again…" with fix buttons locked, and the "Fixed" toast now appears
  only after the repair has actually been committed. Loading
  follows the active theme in shape and colour — Metro square
  accent panel/bar/spinner, Cyber chamfered neon panel with octagon
  spinner, Liquid glass gradient pill, Frost matte glass, Neo-
  Brutalist thick border with hard shadow, Classic palette card —
  with an alpha floor so banners stay readable over a custom
  background photo, frozen spinner/bar under Reduce Motion, and
  stage + count announced to TalkBack (English and Indonesian).
- **Loading states for background actions**: Automation Preview / Run now
  run off the main thread with the dialog controls locked while they work;
  Check for updates shows an inline spinner/status in Settings (tile and
  list) until the result; custom-background import and the poster picker
  show decode/encode busy states, with Save/dismiss blocked while a poster
  import is in flight so it cannot be lost to a save race; share-card
  preparation shows a skeleton preview (with Cancel) from the tap; the QR
  scanner shows a Preparing camera state and a failure retry, and QR image
  import shows a busy row while decoding; Watch Together and Shared List
  QR codes encode behind a same-size skeleton placeholder. Loading
  follows the active theme in shape and colour — Metro square accent
  tiles, Cyber chamfered neon panels, Glass/Liquid/Frost translucent
  surfaces over the custom background, Neo-Brutalist thick borders —
  with static skeletons and a frozen spinner under Reduce Motion.
  Status text is announced to TalkBack.

- **Settings tiles**: Settings is now a two-column tile grid whose shape
  follows the active theme — sharp accent-filled Metro tiles, chamfered
  Cyber panels, rounded Glass/Liquid/Frost tiles, Neo-Brutalist hard
  shadows — with the current value and toggles on the tile, wide
  Backup & Restore / Migration tiles, and search filtering tiles. The
  classic list stays available as a Look & Feel option.
- **Top bar**: the duplicate calendar icon was removed; the Calendar tab
  remains the way to the airing calendar.
- **Custom background for every theme**: Look & Feel can pick a gallery
  photo (photo picker, no broad permission) that sits crop-fitted behind
  any theme, with blur, dim and card-opacity sliders and a reset to the
  theme default. The image is copied downscaled into app-private storage;
  full backups bundle that downscaled copy (never the original), so
  backup size grows by at most that one screen-sized image.
- **Calendar redesign**: hero next-episode countdown, a week strip with
  airing dots (tap jumps the agenda), episode cards with poster, time,
  season, countdown, reminder bell, premiere/finale and catch-up marks,
  an Agenda/Month toggle with a mini-poster month grid, and
  All/Watching/Premiere-finale filters — in theme tile shapes over the
  custom background.

- **Library toolbar**: Countdown widget, Import collection, Scan
  episode folder, Watch together, Library health and the
  continue-watching reminder (labelled with its current days, clear
  "within X days since the last episode watched" copy, example
  notification, and a don't-remind-me-about-this-title notification
  action) moved from
  Settings into a labelled Tools dropdown in the Library toolbar
  (View left, gap, then Dice | Tools | Share right-aligned), each
  entry with icon, name and a
  short description. Share a list
  merged into the Share button (Export list / Share a list menu),
  and Poster language moved into the Look & Feel palette panel. The
  duplicate Settings rows are gone; Settings search still finds
  them all and routes to the Library tab (or Look & Feel for Poster
  language) with the target flow open.

## [0.8.3.1] — 2026-12-19

### Changed

- **Seasonal Chart**: This Season now loads the full season lineup (not
  the top 20), adult titles are excluded from Discover, and a split-cour
  "Part 2" entry takes its season number from an explicit season name
  (title, then synonyms, then the query) before falling back to the part
  number.

### Fixed

- **UI polish**: compact active-filter chips in Discover, a tighter
  Collections row in the Library, and the catch-up estimate on Progress
  wraps instead of being cut off.

## [0.8.3] — 2026-12-19

### Added

- **Ongoing per season**: progress and reminders follow the active
  season (header total stays combined), aired episodes unlock weekly
  while unaired ones cannot be checked, reminder timing choices
  (release / 1h before / morning of / day before) with snooze, weekly
  schedule detection + manual override, catch-up notice after a missed
  episode or reboot, premiere follow, hiatus/finale/newly-aired badges,
  calendar and countdown widget per active season, spoiler guard for
  unaired episodes, and day-H / weekly-streak stats.

- **Phone migration**: Settings > Data & Backup > Migrate between phones
  moves the library, progress, history, settings and theme to another
  phone offline. The receiver shows a one-time QR pairing code, the
  receiving phone's operator types in the 6-digit session code shown on
  the sender, and the existing password-encrypted full backup travels
  over the same Wi-Fi or a hotspot inside a token-keyed encrypted
  session. Merge (default) or Replace on arrival; no account or server.
  API keys stay on the device, as with backups. Both phones must run
  this version: older pairing codes are rejected.
- **Discover redesign**: mode tabs (Trending / This Season / Seasonal
  Chart) with a season and year picker, a filter sheet for sort, type and
  genre/tag with active-filter chips, a two/three-column grid toggle, and
  score badges with a quick-add button on every poster.
- **Discover removal**: tapping a title already in your library now offers
  to remove it, behind a confirmation dialog, instead of ignoring the tap.
- **In-app update download**: updates download into Seriee's own folder
  (nothing lands in your Downloads folder) and open the system installer
  when finished.

### Fixed

- **Predictive-back crash**: swiping back to dismiss a sheet/dialog no
  longer crashes with "This input is not added to any dispatcher" —
  redundant in-window back handlers that disposed the window mid-gesture
  were removed and AndroidX Activity was aligned with the Compose BOM's
  navigation-event dispatcher.
- **Release safety**: the release workflow now refuses to publish when
  the tag does not match the version inside the APK or the What's New
  list was not updated, pre-release tags can no longer become the
  "Latest" release, and re-publishing a release removes stale assets.
  Update downloads also pick the exact current-version APK for your
  device and never offer an APK built for another CPU architecture.
- **Restore merge scope**: merging a backup (or a phone migration) now
  restores the library and history only — theme, custom extras, settings
  (automation, data saver, collection view, poster language) and streak
  stay as they are on this phone instead of regressing to the backup's
  copies; Replace still applies them. An interrupted restore now
  recovers at startup instead of waiting for the next restore, a restore
  refuses to overwrite edits made while it ran, Replace from an empty
  backup works, import Replace clears the old watch history and previews
  its real counts, stale import fetches can no longer overwrite newer
  ones, backup preview matches restore validation, future-format
  backups are refused, and WatchTogether/SharedList matching no longer
  guesses on ambiguous or year-mismatched titles.
- **Theme/UI polish (hunt round 5)**: widgets keep your Metro/Cyber/Neo
  accent after a reboot instead of resetting to the default; Liquid Dark
  muted text and chips clear AA contrast on every gradient stop;
  SharedList warnings are readable in Neo/Frost/Metro Light; dialogs and
  sheets follow the display-size setting like the main UI; rotating no
  longer closes Settings or the SharedList sheet or loses a typed API
  key; Material You follows wallpaper changes live; the Cyber add
  button is a chamfered neon slab; season chips and filter-clear buttons
  announce correctly to TalkBack with 48dp targets.
- **Phone migration hardening**: cancel and New code now stop the
  in-flight transfer immediately (including the accepted connection)
  and can no longer disturb a newer pairing or an apply in progress;
  the pairing token never crosses the network, the receiver must prove
  itself before anything is sent, junk connections cannot hold the
  listener past its expiry, and a failed transfer can retry with the
  same code instead of burning it.
- **Seasonal Chart**: loads the full season lineup instead of only the
  top 50 titles, respects Data Saver on metered data, shows how many
  titles the filters leave on screen, resets scroll on season/filter
  changes, keeps the cached grid visible while refreshing, queues
  pull-to-refresh during a load, and asks before adding a title.
  "Series" now means TV/TV Short (OVA/ONA/Special/Music stay under
  All), "Airing soon" ignores past release dates, HOT/NEW badges are
  relative to the viewed season, the year dropdown marks and scrolls
  to the active year, and titles already in the library from another
  source are recognised instead of duplicating.
- **Spin to watch**: the pointer still indicates the winner after
  rotating the phone, the pool label separates pool size from the
  titles actually on the wheel, preview segments spread across the
  pool, genre chips only count spinnable titles, filter chips look
  disabled while spinning, the dialog fits short screens, and filters
  plus recent picks survive closing the dialog.
- **Tab bar / chrome**: fling scrolling now hides and reveals the tab
  bar like finger scrolling (no reappearing mid-fling), swiping to
  another tab restores the FAB and top bar, and enabling
  hide-tabs-while-scrolling brings the FAB back immediately.
- **Settings search** now finds Look & Feel settings (theme, hide
  tabs, data saver, display size, reduce motion and more) and opens
  Look & Feel from the result.
- **Update notes** now show the release header (version and signed-release
  line) together with the What's new section.
- **Update APK matching**: the download now matches your device's CPU
  architecture instead of taking the first APK on the release.
- **Failed update downloads** no longer reach the installer; the update
  dialog stays open so you can retry.
- **Widgets and reminders**: widget refreshes now finish rendering even
  when the app process was cold, a removed Random Pick widget no longer
  leaves its pick behind for the next widget, and resize updates inside
  the anti-spam window render a moment later instead of being dropped.
  Reminder chains survive a failed notification post, stale
  continue-watching reminders keep their original time instead of being
  pushed back on every app open, and orphan alarms for deleted or
  muted titles are cleaned up after reboot or permission changes.
  Finishing a title from a widget or the Quick Settings tile cancels
  its airing reminder and runs automation right away, the tile always
  advances the title its subtitle names, and a Coming Soon title that
  already aired is pinned even if the app was not opened for days.

### Changed

- **Documentation** is organised into development and per-release sections.

## [0.8.2] — 2026-12-17

### Added

- **Seasonal Chart year browsing**: the year stepper now reaches back to
  1970, and a year dropdown jumps directly to any supported year instead
  of sending repeated AniList requests through the chevrons.
- **Seasonal Chart filters**: Type can select All, Series or Movie, while
  Tag now lists tags from the current season's full lineup and filters
  the displayed titles by matching label.

### Fixed

- **Seasonal Chart layout**: season chips have their own full-width row
  and the year stepper is centered below them, removing the clipped
  chip sliver beside the chevrons.
- **Seasonal Chart filter stability**: tag options remain stable while
  filtering, and tag matching handles whitespace consistently.

## [0.8.1.5] — 2026-12-16

### Fixed

- **Episode folder scan matching**: joined/mistyped titles (e.g.
  `AnglBeats`) now match their shows, and OVA/ONA/OAD/SP files map to
  Season 0 specials instead of landing unmatched; decimal recaps
  (`E13.5`) no longer propose as the integer episode.
- **Update dialog notes** showed raw markdown (headings, bold, code
  fences); only the cleaned What's new section is shown now. Update
  checks also run on every app open instead of at most once a day.
- **Library scrolling jumped** when the filter block auto-collapsed
  (timed shrink animation fighting the fling); collapse is now driven
  1:1 by the scroll delta. Tags are a dropdown after Recent, matching
  Type/Status/Sort.
- **Ghost sticky strip** above the top bar removed, and the floating
  controls pills sit a little higher (cutout clearance preserved).

## [0.8.1] — 2026-12-16

### Changed

- **Per-ABI release APKs**: releases now publish arm64-v8a, armeabi-v7a,
  x86 and x86_64 APKs (plus a universal APK and the AAB) instead of one
  45 MiB universal APK. Most phones should download the arm64-v8a file,
  which is roughly a third of the size; the bundled OCR native library
  is no longer duplicated for architectures the device cannot run.

### Fixed

- **Library filter labels blank**: Type/Status/Sort fields showed only a
  chevron on phone widths (dropdowns squeezed by the toggle, Spin dice,
  and Share buttons). Dropdowns now get their own full-width row.
- **Monthly challenges month label vertical**: "December 2026" wrapped
  one letter per line; the label now renders beside the card title.
- **Floating controls pill sat low** over the first card's title while
  scrolling; both floating pills (Progress and Library) now dock 8dp
  higher, still clearing the display cutout.

## [0.8.0] — 2026-12-14

> **⚠️ New signing key — read before installing:** this release is signed
> with a new key because the previous release keystore was lost. Android
> will not install it over an older Seriee install. First make a backup
> inside the app (gear → Settings → Backup & Restore), then uninstall the
> old app, install 0.8.0, and restore your backup. Your library is only
> carried over if you back it up before uninstalling.

### Added

- **Categorized Settings & Spin relocation**: the gear menu is a grouped
  Settings sheet (General, Appearance, Library Tools, Sharing, Data &
  Backup, Automation, About) with search by title, group, or keyword.
  Spin to watch moved to a card in the Progress header plus a dice
  button in the Library toolbar; the app shortcut still opens it.
- **Hide tabs while scrolling**: full-screen lists hide the bottom tab
  bar, which returns on scroll up, at the top, or after 2s idle
  (toggle in Look & Feel).
- **Import from almost anywhere**: Trakt, Simkl, Letterboxd, IMDb and
  MyDramaList joins AniList/MyAnimeList, plus quick add from the share
  sheet and import from a screenshot; linked seasons are remembered.
- **Backups & recovery**: optional password-encrypted backups,
  automatic backups now include posters and theme, a quarantine
  recovery screen for damaged data, and merge-restore that respects
  deliberate deletions.
- **Widgets, shortcuts & Spin**: Tonight and Countdown widgets, app
  shortcuts (Add/Search/Tonight/Random), a Quick Settings tile, and
  Spin to watch.
- **Insights & sharing**: yearly Wrapped, watch journal, monthly
  challenges and badges, Just finished / Top 5 share cards, poster-grid
  and PDF catalog exports, .ics calendar export, and shared lists /
  watch-together sync by QR or file.
- **Library & Progress**: manual drag reorder, Smart Continue Watching
  order, collection view, Marathon focus mode, catch-up prediction,
  and a stale-watching reminder.
- **Automation & health**: automation rules with on/off toggles, a
  library health check with one-tap fixes, and episode-folder scanning.
- **Themes & display**: theme gallery with QR sharing, poster-following
  accent, animated posters, poster-language preference, data saver
  mode, and the Discover Seasonal Chart.

### Fixed

- **Backup, merge & storage safety**: legacy data is no longer deleted
  when it cannot be quarantined, invalid backups are rejected,
  encrypted backups are size-capped and streamed, and failed writes
  keep the newest snapshot for retry.
- **Import parsers hardened**: CSV/HTML/ZIP imports are bounded and
  say when they hit a cap, poster imports require HTTPS allowlisted
  hosts, and screenshot/episode-folder matching picks clearer winners.
- **Sync & linkage**: AniList pushes no longer target the wrong
  season, send unrated scores, or downgrade Completed; library
  health repairs duplicates and linkage more safely; shared-list and
  watch-together packets are hardened.
- **App lock & privacy**: deep links require the per-install launch
  token, enabling lock no longer locks you out instantly, the Quick
  Settings tile no longer leaks titles on the lockscreen, and widget
  broadcasts/notification IDs cannot be spoofed or collide.
- **Fit, drag & rotation**: menus and dialogs follow display size,
  drag reorder auto-scrolls and protects manual order, in-progress
  work (Spin, imports, Marathon, scans) survives rotation, and
  clipping/touch-target issues are polished.
- **Widgets & accessibility**: widget rows fit their height and
  refresh coalesces, launches no longer replay on rotation, the theme
  QR scanner keeps scanning, and TalkBack labels/states are fixed.
- **Automation & hygiene**: rules run locally (even metered/Data
  Saver), no longer bump edit times or fight manual undos; unused
  strings removed and CI now builds the release variant.

## [0.7.0] — 2026-12-12

### Changed

- **Streaming-provider region follows the device**: TMDB watch-provider
  lookups now use the system region (ISO country code of the current
  locale, re-read on every search) instead of always `ID`, so the
  "where to watch" links match where the phone actually is. When the
  locale has no country code the English default (`US`) is used.

### Fixed

- **Merge-restore no longer regresses your data**: merging a backup now
  merges same-title entries field by field — furthest progress, unioned
  tags/lists/notes/ratings, newest edit wins for the rest — instead of
  overwriting the local copy wholesale with the older backup. Restoring a
  full backup also keeps the restored theme backdrop after a restart
  (the restored theme extras are now persisted, not just shown).
- **Interrupted restores roll back cleanly**: restoring a full backup now
  writes a commit journal before moving any image files, and staging moved
  out of the purgeable cache. If the app dies mid-restore, the next
  restore puts the original files back instead of leaving a half-restored
  mix, and a failed rollback no longer deletes the only copy of an
  original file.
- **Media form guards against destructive mistakes**: removing a
  season and switching Series to Movie now ask for confirmation, Add
  Season refills a deleted season number, invalid episode counts and
  dateless reminders/Coming Soon titles show a message instead of
  being silently coerced, the release date survives toggling the
  reminder off, and a possible duplicate can be saved anyway (remakes).
  Creating a list with an existing name no longer removes the title
  from it, pasting comma-separated tags adds each tag, and re-adding a
  tag says so.
- **Clipping, go-to episode and rotation leftovers**: go-to episode now
  accepts up to 6 digits (matching episode totals) and explains itself
  when the target is already filled in "Missing only" mode instead of
  silently clearing. Discover chips, the detail episode header and the
  reminder/streaming preset rows scroll sideways instead of clipping;
  the poster preview is capped by screen height in landscape, the
  add-to-list popup scrolls, the Look & Feel popup never exceeds the
  window width, list-card tags share the row width, and the Insights
  month label can grow. The weekly-goal stepper disables at 1/99, the
  Insights hero summary for TalkBack includes hours and completion, and
  streak days announce their day and watched state. The Library rating
  dialog, confirm-delete, share mode, poster/list popups and import
  replace confirmation survive rotation, and opening import no longer
  restarts (wiping a preview) after recreation.
- **Insights counting**: rewatches now count toward watched episodes
  and estimated watch time, movie watches no longer inflate episode
  totals, duplicate tags count once per title, the retained-history
  total is labelled "Last year" instead of "All time", and the full
  history header counts the events actually shown.
- **CSV and share progress**: CSV export order no longer depends on the
  device locale, progress percentages clamp at 100%, multi-season share
  cards label overall progress unambiguously ("S2 • Episode 30/36"),
  and long Receipt values ellipsize instead of overlapping their label.
- **Library filters mean what they say**: narrowing the rating range now
  excludes unrated titles (0-4 stars no longer includes everything
  unrated), an active release-year range excludes undated titles, and the
  status counts in the filter menu are computed against your other active
  filters and search, so each count matches what selecting it shows.
- **Empty states offer a next step**: an empty Calendar now offers Add and
  Discover, Progress's filtered-empty state offers Add beside Clear
  filters, and Insights hides its Share button while the library is empty.
- **Honest backup copy and safer exports**: the JSON backup description no
  longer claims poster covers are included (poster images live in the full
  ZIP backup), export/share buttons guard against double-taps while an
  export is in progress, and a failed Share PDF now shows an error instead
  of failing silently.
- **Theme discoverability**: Material You is not selectable before
  Android 12 (with an explanation), the low-contrast accent hint suggests
  a brighter accent on dark backgrounds and a darker one on light
  backgrounds, Glass/High contrast explain that turning one on turns the
  other off, and the What's New "New" badge only shows while this
  version's notes are unread.
- **Progress status sync**: watching an episode of a Plan to Watch,
  Coming Soon, On Hold or Dropped title now moves it to Watching, and
  episode jumps / mark-season-complete push progress to AniList like
  the steppers already did. Parsed data also enforces watched ≤ total,
  dedupes tags, keeps one file per episode, and preserves episode-note
  whitespace on round-trips.
- **Import sheet recovery**: after a preview appears you can now fetch
  again (AniList) or choose another file (MyAnimeList), or start over,
  in both Merge and Replace modes — a mistyped username no longer traps
  you. Source, mode, username and file controls are locked while a load
  is in flight, and the username is trimmed and entered without
  autocorrect.
- **API keys sheet**: save buttons and confirmation toasts no longer
  have swapped wording, the description mentions the AniList token,
  pasted keys are cleaned of whitespace and empty/unchanged saves are
  disabled, closing with an unsaved edit asks first, deleting a key
  asks for confirmation, TalkBack labels name each service, and a
  revealed key no longer resurrects after the sheet is closed.
- **Widgets mirror the app theme**: home-screen widgets now resolve the
  same effective palette as the app, including Custom token overrides and
  background-photo surface opacity, and they switch to AMOLED with the app
  when battery saver is on. Widget shapes follow the style too — Metro
  square, Cyber chamfered, Neo-Brutalism with its hard shadow (cream on
  Neo dark instead of invisible black). Several text/icon colours that
  bypassed the accessible AA foreground variants (detail Save/Create,
  auto-backup failure, the API-key warning, widget counts and button
  labels) now use them.
- **Battery-saver AMOLED copy**: the setting only ever applied to Classic
  in dark mode; the description now says so (EN + ID) and the switch is
  disabled with an explanation in styles/modes where it cannot take
  effect.
- **Episode/movie file picking is safer**: while picked files are being
  added the form shows progress and Save/dismiss wait, so a pick cannot
  be lost by saving early; a folder with no usable videos now says so
  (and `.mkv` files served as generic binary are recognised). Assigned
  episode and movie files can be cleared, orphan episode entries
  (E0 / above the season total) are pruned on save, and the picker
  target season survives process death.
- **Safer restore**: the backup sheet now always opens in Merge mode, and
  Replace asks for confirmation showing your current title count vs the
  backup's before anything is overwritten. Automatic backup can no longer
  be switched on without a folder, a failed folder permission is reported
  honestly instead of toasting success, the chosen folder's name is shown
  with a way to remove it, re-picking the folder retries right away, and
  the copy now states auto-backup is JSON-only (poster/theme images need
  the full .zip backup).
- **Fetch metadata no longer overwrites the form silently**: applying a
  search result now asks for confirmation (with a summary of what will
  change) whenever data already typed in the form would be replaced,
  empty fetched descriptions no longer erase a typed description, and
  local seasons missing from the result keep their progress and episode
  files. Editing the search query clears stale results, and searching
  with an empty query now says so instead of doing nothing.

### Changed

- **Liquid glass performance**: on the Liquid style the real AGSL lens
  (backdrop record + blur + refraction shader) now applies only to
  floating chrome, the add button, pills and small controls. Full-width
  cards — Progress, Library list, streak and surface cards — render as
  translucent glass with the specular sheen instead, so scrolling no
  longer pays a backdrop blur per card. Remaining lenses also reuse
  their render effect while scrolling instead of recreating it as they
  move. Cards lose the backdrop refraction; everything else about the
  Liquid look is unchanged.
- **Background efficiency**: unchanged episode reminders are no longer
  cancelled and re-armed on every app open (and the sweep runs off the
  main thread), poster pruning only scans the poster folder when the
  referenced posters actually change, widget refreshes skip the library
  snapshot load entirely when no widget is placed and no longer arm the
  daily refresh alarm for widgets that do not exist, repeat metadata
  fetches revalidate with ETag/Last-Modified instead of re-downloading,
  and debug-log persistence coalesces bursts into one write.
- **Leaner release build**: verbose/debug/info logcat calls are stripped
  from release builds (the in-app log and warning/error logging are
  unchanged), the poster image caches are a little smaller (25% of heap,
  100 MB disk) to ease GC pressure on low-RAM devices, and tagged releases
  now also publish a signed `.aab` Android App Bundle alongside the
  direct-install `.apk`.

- **Smoother theme switching**: changing style or light/dark mode now
  cross-fades the whole screen over ~340 ms — colours morph on one shared
  clock while a snapshot of the outgoing theme fades above the new one,
  so shapes, typography and the backdrop no longer hard-cut underneath.
  Accent picks and Theme Studio colour tweaks keep their colour-only
  fade, and Reduce Motion still switches instantly.

### Fixed

- **Settings and secrets can no longer roll back or vanish after a
  Keystore hiccup**: settings and API-key saves are now persisted
  strictly in the order they were made, so a slow earlier save can no
  longer overwrite a newer one (including a deleted or rotated secret
  coming back) after a restart. If encrypted secrets temporarily
  cannot be read — Keystore unavailable or an entry failing to decrypt
  — saving another key now preserves the unreadable entries instead of
  erasing them, so they recover when the Keystore does; only
  explicitly overwriting, deleting, or clearing that same key removes
  it.
- **Library data integrity**: a stored title whose data can no longer be
  read is no longer dropped silently — it is preserved in the existing
  recovery quarantine, the recovery banner reports it, and normal saves
  (including the first save before the library loads) can never delete
  it; only confirming the discard, or restoring a backup and resolving
  the banner, removes it. Deleting a very large number of titles at
  once is now chunked so it cannot exceed SQLite's variable limit, and
  a failed background save no longer crashes every later backgrounding
  flush — the pending snapshot is kept and retried. The one-time import
  of pre-Room library/history data now only marks itself done after it
  succeeds (a failure is retried on the next access), and corrupt or
  superseded legacy library/history payloads are quarantined and
  reported instead of being deleted unseen.
- **MyAnimeList import**: real MAL exports now parse — fields directly
  under `<anime>` (no `<entry>` wrapper), numeric `my_status` codes
  (1/2/3/4/6) and decimal scores are understood, instead of the import
  finding no entries or marking everything Plan to Watch. Re-importing
  an AniList/MAL list also no longer truncates your local tags to eight.
- **AniList import**: the fetch cap rises from 2,000 to 10,000 entries,
  duplicate rows served during pagination are deduped, and if a list is
  still longer than the cap the import preview now warns that only the
  first entries will be imported instead of silently cutting the list.
- **Import merge correctness**: importing a season-1 entry no longer
  moves your active season while you are rewatching a later one, the
  flat episode counter can no longer exceed the season total after a
  merge, and the import preview now counts updated/unchanged exactly
  as the merge will. A locally renamed title is recognised on
  re-import through its alternate titles instead of duplicating, and a
  same-source remake with a different id no longer merges into the old
  entry by title alone.
- **Episode ratings/notes cleanup**: deleting or renumbering seasons
  (or shrinking a season) in the edit form now prunes the ratings and
  notes that belonged to the removed episodes instead of leaving them
  orphaned or attached to the wrong episode; backup files with junk
  rating keys or oversized notes are cleaned up on restore.
- **Secret and poster-host hardening**: legacy API keys and the AniList
  token are never written into the backup-eligible settings store while
  they migrate into the secret store, user-approved poster hosts now
  live in device-local preferences excluded from Auto Backup/device
  transfer, poster CDN allowlisting matches exact image hosts instead
  of whole domains, and crafted poster values (content/file URIs,
  absolute paths, traversal) render the placeholder instead of
  reaching the image loader or widgets.
- **Privacy and log hygiene**: the privacy policy now describes the
  AniList sync token, Discover, airing refresh, the GitHub update
  check, folder auto-backup and Room/DataStore storage accurately;
  the unused wake-lock permission is gone; auto-backup pruning only
  ever deletes files with the exact generated name shape; and crash
  logs redact file paths, URL query strings and credential-looking
  values before they can be shared in a bug report.
- **Widget and app-lock hardening**: widget deep links and Quick
  Actions destinations now carry a per-install token, so other apps
  cannot spoof widget navigation into Seriee; spoofed widget
  update/delete/disable broadcasts are verified against actually
  placed widgets and update bursts are coalesced; the app-lock flag
  is device-local (no longer transferred by Auto Backup) and cannot
  be turned off without authentication while biometrics are only
  temporarily unavailable; backdrop replacement only deletes files
  inside the theme folder; and update-check download/page URLs are
  pinned to GitHub HTTPS hosts.
- **Reminder taps and re-arming**: tapping a reminder notification now
  opens that title's detail (the tap extra was never read), a widget
  deep link tapped on cold start is no longer consumed before the
  library loads, the next-episode alarm still arms from locally known
  dates when the airing refresh fails or returns nothing, a failed
  airing refresh retries after 15 minutes instead of consuming the
  full backoff, granting the exact-alarm permission re-arms reminders
  immediately, and the reminder popup now warns with a settings link
  when notifications are turned off for the app.
- **Airing surfaces and Discover**: the Airing Today widget and the
  notification centre no longer show completed, dropped or planned
  titles (or episodes already watched), a past airing is labelled
  "aired" instead of "today" forever, the Calendar follows the device
  12/24-hour preference and a stale past air date no longer hides a
  future release date. Discover now backs off after a failed load
  instead of retrying on every mode switch, a pull-to-refresh during
  a load runs when the load finishes, and a failed refresh over
  cached results shows a stale-data banner with retry.
- **Landscape / large-text layout traps**: the app-lock gate now compacts
  its mascot and scrolls on short viewports, so the Unlock button is always
  reachable in landscape or at 125% font/display size. The Library filter
  block is height-capped relative to the viewport and scrolls internally,
  so results — and the empty-state Clear-filters button — always keep a
  usable share of the screen. The debug-log overlay now closes on Back,
  its buttons and filter chips meet the 48 dp touch-target minimum,
  clearing logs asks for confirmation first, and an expanded log entry
  stays expanded on the same entry when newer logs arrive.

- **Top bar, widget Search and Back navigation**: the top bar no longer
  stays in the TalkBack semantics tree while hidden on scroll, and
  Progress no longer exposes duplicate search/filter/lock controls
  (sticky strip plus floating pill) to TalkBack — only the visible set
  is announced. The top-bar Schedule action now opens the Calendar tab
  its icon and label promise instead of the Progress Coming Soon filter.
  The Quick Actions widget Search action expands the Library filter
  block, focuses the search field and shows the keyboard instead of
  only switching tabs. Back now closes open search/filter UI first,
  then returns from another tab to Progress, and only exits from
  Progress with nothing open.
- **Offline player prompt and rewatch correction**: tapping an offline
  episode chip no longer advances progress before watching — it now
  plays the file and offers the "Finished watching?" prompt on return,
  like the VLC/MX buttons. The prompt only appears when there is an
  unwatched target (not at the last episode or for an already-watched
  movie), a failed player open no longer leaves a prompt that surfaces
  on a later resume, and the prompt survives rotation/process death
  while the external player is open. Completed titles also get a
  "− Rewatch" correction next to "+ Rewatch" (clamped at zero), so an
  accidental tap is no longer permanent on the Receipt share.
- **Weekly goal stepper and Coming Soon badge**: the goal steppers are
  announced once by TalkBack ("Decrease goal" / "Increase goal")
  instead of twice, and the goal value now follows external changes to
  the stored goal. A Coming Soon title's Progress badge reads
  "Coming Soon" instead of "Ongoing", and its premiere countdown keeps
  precedence over the generic label.
- **Discover / sync identity**: TMDB movie and TV ids share one numeric
  space, so Discover no longer marks a show as already added just
  because you own the movie with the same id (or vice versa). AniList
  progress sync now pushes the active season's progress instead of the
  all-seasons total, airing refresh updates duplicate and
  leading-zero AniList ids instead of skipping them, and a releasing
  show on hiatus (no next-episode data) no longer reads as not started.
- **Widgets and update check**: the Random Pick widget no longer
  erases its pick while the app lock is on (re-roll says to unlock
  instead of claiming the plan list is empty), Catch-Up labels the
  already-aired episode instead of a future one, Continue Watching
  points at the next season at a season boundary and hides "last
  watched" when no watch history exists instead of showing edit time,
  On This Day observes Feb 29 watches on Feb 28 in non-leap years,
  and an update whose APK asset has no download URL falls back to
  the release page instead of a dead Download button.
- **Splash and permission prompt**: the splash now consumes touches
  so the covered UI cannot be activated blind during its 1.8s minimum
  and reads as one "Seriee" node to TalkBack; the notification
  permission request also waits until the app is unlocked instead of
  appearing over the lock gate.
- **Theme Studio guards and preview fidelity**: theme codes and backups can
  no longer make text, background or accent invisible through a near-zero
  alpha (text/background/accent are clamped opaque, surfaces keep a 50%
  floor), and pasting an 8-digit ARGB value into a hex field now reads as
  ARGB instead of a different hue. The Material You swatch shows true light
  and dark halves, the Neo swatch uses the selected tone, the Custom swatch
  reflects gradient/photo/glass/high-contrast state, and the theme preview
  chip uses the readable accent foreground with Neo treatment only for Neo
  palettes. In Theme Studio, Reset all, pasting a theme code and removing
  the background image ask for confirmation first; applying a non-Custom
  code closes the Studio coherently instead of leaving a mixed editor.
  Action chips are 48dp, the colour picker and sliders announce their
  values to TalkBack, colour rows expose expanded state, switch rows are a
  single toggle control, and a stale background-image import can no longer
  overwrite a newer pick or undo a removal.
- **Custom theme backdrop and popups**: gradient/high-contrast toggles and
  backdrop dim/blur/opacity or file swaps now cross-fade like other theme
  changes (rapid re-taps blend from the displayed frame); Look & Feel,
  dropdown and overflow popups stay readable over a backdrop photo even
  with glass off, and high-contrast surfaces/popups stay opaque; picked
  photos keep their EXIF orientation and transparency; a missing or
  corrupt backdrop file no longer traps Theme Studio or leaves surfaces
  translucent; editing a card/surface colour no longer bakes the photo
  opacity in twice; and text colours are judged against the scrimmed
  photo, with a readability scrim floor when surface opacity is low.

- **Labels and locale**: Progress "x minutes ago" labels now tick while
  the screen is open; relative times use proper singular/plural forms
  ("1 minute ago", "1 year ago") and roll months up into years; the star
  rating badge uses the locale decimal separator ("4,0" in Indonesian);
  the poster field label matches the URL/device source, its button says
  "Pick Image", and toggling sources no longer loses the other value;
  poster-copy failures and test-reminder results now report honestly;
  the alarm pill label stops rotating when Reduce Motion is on; and the
  mascot scenes' arc text (NOT FOUND / CONNECTION TIMEOUT / LOCKED) is
  localized.
- **Accessibility touch targets**: dropdown fields, the Library view
  toggle and collapsed filter pill, backup interval chips, poster-source
  and missing-only chips, list-membership rows and episode file buttons
  now have 48dp hit areas; pin buttons announce Pin/Unpin correctly,
  the backup Merge/Replace choice is a real radio group, the
  auto-backup switch is labelled, and resetting the streak asks for
  confirmation first.

- **Poster cleanup safety**: pruning unused poster files now compares
  referenced paths in normalized form, so a poster referenced by a
  restored library under a non-canonical spelling (for example
  `posters//x.jpg`, `./posters/x.jpg`, or a case variant) is no longer
  mistaken for an orphan and deleted while still in use.
- **Faster metadata search**: AniList, TVMaze, TMDB and OMDb are now
  queried in parallel instead of one after another (results keep the
  same priority order, and one source failing still doesn't fail the
  search), per-hit detail calls overlap too, TVMaze posters use the
  card-sized `medium` image instead of the multi-megapixel `original`,
  and the airing refresh fetches TVMaze shows four at a time instead
  of sequentially.
- **Backdrop rendering cost**: the glass/photo backdrop now sits in its
  own cached layer (like Cyber already did) instead of being replayed
  into every scroll frame, and a custom background photo's blur is baked
  into the bitmap once — cached by photo and blur amount — instead of a
  full-screen GPU blur. The Welcome slides and the Liquid glow drift
  also read their animation values in the draw phase, so swiping and
  drifting no longer recompose those screens every frame. Reduce Motion
  and Reduce Transparency behaviour is unchanged; the photo blur now
  also works on Android versions below 12, where it previously did
  nothing.
- **Theme-transition snapshot no longer taxes every frame**: the
  snapshot cross-fade used to record and composite the full screen on
  every frame so the outgoing theme was always ready to fade. It now
  records the outgoing frame only at the moment a structural theme
  change starts (the new theme applies two frames later, under the
  same ~340 ms fade) and discards the recorded layers when the fade
  ends, so scrolling in every theme no longer pays for the transition
  machinery. Reduce Motion, app-lock and rapid re-switch behaviour are
- **Idle animation cost**: the tab pager no longer keeps all five
  screens composed forever — only the neighbouring tabs stay ready, so
  off-screen minute tickers and perpetual animations (idle cats, FAB
  styles, indeterminate bars) pause instead of redrawing unseen content
  every frame. They also pause while a dialog covers the screen or the
  app is backgrounded, and resume the moment the page is visible again.
  Adjacent swipes and tab taps feel the same; Reduce Motion is
  unchanged.
- **Library storage efficiency**: reordering titles no longer rewrites
  every shifted title's stored data — only its position column changes.
  Single-title lookups (episode reminders) and payload-free listings
  read just the rows/columns they need instead of parsing the whole
  library, and locked widgets no longer load the library only to
  discard it for their empty state.
- **Media form typing**: the add/edit form no longer re-encodes every
  episode file and recomposes the whole sheet on each keystroke — the
  discard-protection signature is now checked only when a dismiss is
  attempted, and the fetch, title/description and seasons sections are
  separate composables so typing recomposes only its own section.
- **Startup main-thread work**: opening the app no longer blocks the
  first frame on the secret store (Keystore + DataStore) or on parsing
  the stored debug log — secrets resolve on first API-key use and the
  log loads in the background. The settings snapshot and database now
  warm up on a background thread behind the splash, shared as one
  repository instance across Application, activity and ViewModel
  instead of being rebuilt at each step. Splash timing, theme/lock
  first-frame state and widget behaviour are unchanged.
- **Library filtering performance**: searching and dragging the
  rating/year sliders no longer re-filter and re-sort the whole library
  on the main thread for every keystroke — search input is debounced
  and the filter pass runs in the background as a single pass with
  precomputed sort keys. Tag and custom-list chip rows are lazy, the
  Discover tab checks "already added" against a lookup set instead of
  scanning the library per result, and watch-history rows share one
  clock per screen instead of each running its own minute ticker.

- **Library scroll smoothness**: scrolling the poster grid no longer
  runs a marquee animation on nearly every card title (titles now
  ellipsize), posters no longer crossfade in one by one during a
  fling, entering cards no longer fade in, and the Cyber grid backdrop
  and CRT overlay are cached as static layers instead of being
  re-composited over every scroll frame. Applies in every theme, not
  just Cyber.

- **Derived theme colours cached**: the accessible foreground/on-fill
  colour tokens are now computed once per palette instead of on every
  read (each read ran a contrast binary search, and the tokens are read
  per card and chip). Colours are unchanged — only the repeated
  computation is gone, which also lightens theme cross-fades and
  Theme Studio slider drags.
- **List scroll smoothness beyond Library**: Progress, Calendar and
  Discover cards/rows no longer fade in one by one during a fling
  (placement animation for genuine data changes is kept, matching
  Library), and every lazy list now declares a constant content type
  per row kind — Progress cards share one reuse pool instead of one
  per media type — so scrolling recycles compositions instead of
  rebuilding them.

- **Touch targets**: small controls across the app now have at least a
  48dp touch target — Progress episode +/-, Library pin and rating
  badge, search clear icons, filter/tag/genre chips, top-bar pills,
  dialog close buttons, segmented tabs, theme accent swatches, the
  Discover Add pill, notification rows, detail-view actions, the
  Welcome Skip button, and wider inactive bottom-nav slots. Visual
  faces mostly keep their size; the tappable area around them grew.

### Added

- **Full watch history**: the Insights recent-activity card gains a
  "See all" entry opening the complete stored history (up to 500 events
  over 365 days) as a day-grouped lazy list with the same posters and
  episode labels as the card. Clear history stays available from both
  places.

- **Cyber theme**: a ninth look in Look & Feel — a neon terminal with a
  void-black canvas, chamfered (cut-corner) panels, monospace type, a
  graph-paper grid backdrop and one full-screen CRT pass (scanlines,
  vignette, a one-shot boot sweep). Eight neon accents (Cyan, Matrix,
  Magenta, Violet, Amber, Crimson, Lime, Azure) pair into duotone
  gradients and are picked under the style grid; the light variant is a
  printed-blueprint version with ink-dark accents and no glow. "Reduce
  transparency" turns the glow and scanlines off while the shapes, type
  and colours stay. The accent is part of shareable theme codes.
  Polished after the first pass: every small label now uses the terminal
  monospace face under Cyber (not just the chrome), imports get a
  segmented sweeping-cell progress bar instead of the stock spinner bar,
  and the dark palette's panel borders glow stronger (accent at 50%
  instead of 34%) so cards separate more clearly from the void-black
  canvas.

- **CSV export**: the backup sheet gains Export CSV / Share CSV beside the
  PDF export — one row per title with type, status, season/episode
  progress, rating, tags and release year, in a spreadsheet-safe CSV
  (RFC 4180 quoting, UTF-8 BOM, and a formula-injection guard for cells
  starting with `=`, `+`, `-` or `@`) for use in spreadsheets or other
  trackers.
- **Baseline Profile**: the app now ships a baseline profile covering its
  own classes and the Compose hot paths, so Android can compile them ahead
  of time at install instead of JIT-ing them on the first launches —
  colder starts get noticeably quicker.
- **Floating controls pill on Progress**: while scrolling, a small glass
  pill (search, filter, progress lock) now floats at the top — the same
  arrangement as the Library filter pill. The sticky control strip alone
  slid underneath the top bar, so the controls were unreachable until the
  list was scrolled all the way back up. The pill's buttons work in
  place: search expands it into a search field, filter opens the status
  menu anchored to it, and the lock toggles where it sits.
- **Start tab setting**: choose which tab the app opens on — the last
  one you used, or always Progress, Library, Insights, Calendar or
  Discover.
- **Haptic feedback toggle**: the light tap and tab-change vibrations
  can be turned off.
- **Reduce motion setting**: tab jumps land instantly and the splash
  wordmark appears without its spring animation — kinder to older GPUs
  and to motion-sensitive users.
- **App lock re-lock delay**: the biometric lock can re-engage
  immediately, or after 30 seconds (as before), 1 minute or 5 minutes
  in the background.
- **Auto-backup interval**: the automatic backup to your chosen folder
  can now run weekly instead of daily.
- **Display size slider**: the Look & Feel settings now carry a slider
  that scales the whole interface from 85% to 125% in 5% steps, with a
  live preview while it is dragged. On large, high-resolution screens
  the icons, buttons, cards and text no longer have to stay small; one
  slider resizes everything at once, applied as a scaled density for
  the entire app.
- **Per-episode and per-season ratings, and readable episode notes**:
  the detail view's Episodes section now shows a star row for the
  active season next to the season switcher, and long-pressing any
  episode button opens a small editor with that episode's own star
  rating and note. Rated episodes carry a star marker in the grid and
  episodes with a note carry a dot; the current episode's note text is
  printed under its Note chip so it can be read without opening the
  editor. The ratings and notes themselves were already stored — they
  simply had no surface until now.

### Changed

- **Library storage moved to Room**: the collection and watch history now
  live in a small database instead of one JSON string in the app's
  preferences file. Each edit writes only the titles that changed, so
  progress ticks stay fast on large libraries, and existing data is
  imported once on first launch. Backup files and their format are
  unchanged.
- **Imports now merge per season**: re-importing from AniList or
  MyAnimeList used to move only a title's flat episode counters, so for
  a title tracked season by season the imported progress never reached
  the season it belonged to — the season list the app actually shows
  stayed behind while the counters moved. The merge now attributes the
  imported progress to its season and raises that season inside the
  title's season list (adding the season when it isn't tracked yet),
  with the flat counters kept as the derived totals.
- **The Theme popup is now Look & Feel**: it holds more than themes, so
  it takes the broader name. Appearance is picked with symbols (system,
  sun, moon) instead of text, the styles form a two-column grid instead
  of one long list, and the switches and display size below them are no
  longer buried under a long scroll.
- **The add button is now the cat — and you can pick it**: the round
  + button in the bottom bar is replaced by the app's cat as an
  animated button — it blinks, looks around and twinkles while idle,
  and when tapped its paws press down while the + spins a quarter
  turn. Look & Feel gains an **Add button** choice with six styles —
  Cat, Classic (the previous themed orb), Clapperboard, Spinning
  plus, Neon and Coin, each with a tap animation and a gentle idle
  motion — and every preview in the menu is the real
  button, tap animation included.
- **The lock screen gets the cat too**: the app-lock gate now shows
  the cat chained to its padlock — sad brows, a falling tear, and
  every few seconds it tugs at the chain while the padlock rattles
  and the LOCKED banner pulses.
- **Not found gets the cat too**: when a Library or Progress
  search or filter matches nothing, the plain icon is replaced by
  the cat — it looks left and right, shakes its head, and the X on
  its desk rattles under the NOT FOUND banner.
- **Discover's failure state gets the cat too**: when Discover
  cannot load (offline, timeout), the plain error text is joined
  by the sleepy cat — it nods off waiting, startles when the
  connection fails (Wi-Fi arcs die, the X badge rattles), then
  taps the desk impatiently while the hourglass turns.
- **Look & Feel fits on one screen**: the style grid is now four
  columns of vertical swatch-and-name cells instead of two, and the
  toggle rows are tightened (slimmer padding, one-line subtitles), so
  the whole popup — appearance, every style, all six switches and the
  display-size slider — is visible at once on a typical phone instead
  of the lower settings hiding below the fold. The style swatches are
  also redrawn as rounded-square mini previews in one consistent set
  (Custom gets an artist's-palette glyph), with the style names
  centred under them.

- **The background glow settles**: on glass themes the luminous background
  used to drift back and forth forever, keeping the GPU busy for as long
  as the app was open. It now drifts once when a theme appears and then
  rests — an idle screen is now truly idle.
- **Splash hand-over follows the logo**: the extra fixed pause after the
  logo animation is gone; the splash hands over as soon as the animation
  finishes, with a short minimum so a fast install still shows it.
- **Weekly-goal steppers turn to glass under Liquid**: the − and +
  buttons in the streak card kept their solid accent fill in every
  style; under Liquid they now take the same liquid-glass treatment as
  the floating chrome around them — an accent-tinted lens on
  Android 13+, sheened translucent glass below that. Every other style
  keeps the solid fill, and the 48dp touch target is unchanged.

### Fixed

- **Small security hardening**: API-key fields now use a password
  keyboard with autocorrect off, so secrets stay out of the keyboard's
  learned suggestions; if the encrypted key store is unavailable on a
  device, the API-key settings now say keys are stored unencrypted
  instead of falling back silently; the Random Pick widget's dice
  button moved to a non-exported receiver so other apps cannot spoof
  re-rolls; and shared exports (CSV/PDF, share cards, debug logs, bug
  reports) use unique file names pruned after a day, so a previous
  recipient can never re-read a newer export through an old grant.
- **Remote posters only auto-load from known hosts**: poster URLs that
  arrive via a restored backup or an import used to be fetched from
  any HTTPS host as soon as the library rendered, so a crafted backup
  could plant a tracking URL (or a LAN address) and learn when the
  app was opened. Coil now only auto-fetches posters from the poster
  CDNs of AniList, TMDB, TVMaze, MyAnimeList and OMDb/IMDb, plus any
  host the user explicitly entered a poster URL for in the add/edit
  form; anything else renders as the placeholder tile. Approvals are
  stored on-device only and never travel in backups.
- **Reminder notifications respect the app lock**: with the lock enabled,
  airing reminders now post generic text with secret lockscreen visibility
  instead of the series title, so titles no longer show on the lockscreen
  (the same redaction widgets already had).
- **Imported linkage is no longer trusted blindly**: episode video URIs
  from a backup must now be plain `content://` URIs outside Seriee's own
  file provider before they can reach an external player, and the read
  grant is only forwarded for files picked inside the app. AniList
  linkage restored from a backup no longer pushes progress to your
  AniList account until an in-app AniList list import re-confirms it,
  and TVMaze show IDs are validated as plain numbers before use in
  request URLs.
- **The app lock gate no longer leaves the app alive underneath it**:
  while locked, only the lock screen is composed — menus or dialogs that
  were open when the lock re-engaged are closed instead of staying
  tappable above the gate, and the library is no longer reachable by
  TalkBack traversal behind the lock screen. A temporarily unavailable
  biometric sensor also no longer unlocks the app by itself (only a
  device with no biometric hardware or no credential set still fails
  open, so nobody is trapped), and the home-screen widget's +1 button
  now refuses to change progress while the lock is on.
- **Untrusted input is bounded everywhere it is parsed**: network
  responses (metadata search, AniList list/sync, update check) are now
  read through a 16 MiB cap enforced while reading — including the
  gzip expansion `HttpURLConnection` performs transparently — and every
  JSON payload from the network or from stored preferences (which Auto
  Backup / device transfer can deliver) is depth-capped before the
  recursive parser sees it, so a hostile or broken endpoint can no
  longer exhaust memory or the stack. MAL import scanning is now a
  linear index-based pass instead of DOTALL regexes (a file full of
  unclosed `<anime>` tags no longer rescans quadratically), and exports
  are capped at 20,000 entries.
- **Damaged settings can no longer crash-loop the app**: if a stored
  history or settings value ever ends up with the wrong type (corruption,
  or preferences restored from a version that stored it differently), the
  app now falls back to that setting's default instead of crashing on
  every launch. Saving the setting again overwrites the bad value.

- **Streak and history counting**: travelling back across the date line
  and forward again no longer earns the same calendar day twice (the
  last-watch day never moves backwards), a restored streak is clamped to
  sane bounds instead of trusting negative/huge counts and far-future
  days from the backup file, a zero streak with activity today counts as
  one day, and jumping progress backwards now un-logs as many history
  counts as the forward jump logged — jumping back and forward again no
  longer double-counts episodes in weekly-goal and Insights totals.
- **Removing the main widget no longer freezes feature widgets**: the
  shared daily refresh alarm was cancelled when the main widget was
  removed, even while Countdown/Airing Today/Mini Calendar widgets were
  still placed, so they stopped refreshing at midnight. The alarm is now
  cancelled only when no Seriee widget of any kind remains.
- **Overflow menu no longer clips on short screens**: the overflow /
  settings menu (root, Language, Start tab and Experiments pages) now
  caps its height at 90% of the screen and scrolls, like the Look &
  Feel page already did. In landscape, split-screen or at large font
  sizes the bottom rows (app lock, haptics) used to be cut off below
  the dialog with no way to reach them.
- **Narrow screens no longer squeeze rating stars, detail pills, or the
  top bar**: the season-rating row stacks its label above the stars with
  the rating word underneath, the episode editor does the same, and the
  star bar itself drops its word label below (then closes its gaps, then
  wraps) instead of shrinking the fifth star's 48dp touch target. The
  detail header's Alarm/Share pills now cap at 180dp but shrink to the
  title column with ellipsized labels, and the top bar tightens its
  padding/gaps and ellipsizes the wordmark at narrow widths (e.g. 125%
  display size) so the action buttons never clip.

- **Backup restore now lands all-or-nothing**: a restore used to commit
  its bundled poster/theme files, swap the library in memory, and then
  save history, streak and theme extras one by one — so a failure midway
  rolled the files back and reported "restore failed" while the restored
  library stayed on screen (and its queued save could still land). Files
  now commit first, items/history/streak/extras persist in a single
  synchronous commit, and the screen only swaps to the restored data once
  that commit has landed; a failure before it leaves data, files and UI
  exactly as they were.
- **Restoring an old backup no longer wipes watch history**: backups
  made before the history field existed silently cleared the current
  watch history on a replace-restore, even though an absent streak was
  already preserved. A backup without a history field now keeps the
  current history; only a backup that explicitly carries a history
  (including an empty one) replaces or merges it.
- **Debug logs and restore staging stay off cloud backup**: shareable
  log/bug-report files and the backup-restore staging area now live in
  the cache directory (never backed up, system-purgeable), the Auto
  Backup and device-transfer rules explicitly exclude the old
  `logs/` and `.restore-staging/` folders, the restore extraction cap
  dropped from 500 MB to a poster-library-shaped 200 MB, and staging
  refuses to eat into the last 32 MB of free space.
- **Library "Clear filters" now clears the custom-list filter too**: the
  empty-state button reset search, type, status, tag, rating and year but
  left an active custom-list filter in place, so the empty state stayed
  stuck. A selected tag or list that no longer exists in the library is
  also dropped automatically instead of silently hiding every title.
- **Full backup now restores the theme itself, not just its extras**: the
  .zip gains a `theme_preset.txt` entry holding the theme snapshot (mode,
  style, Custom accent/background/gradient/glass/high-contrast, Reduce
  Transparency, and the Neo/Metro/Cyber accent choices) as a theme code,
  applied on restore through the same path as a pasted code — so on a
  fresh install the restored background image and extras are actually
  activated instead of sitting dormant under Classic. Older backups
  without the entry restore as before, and older app versions skip the
  unknown entry when restoring new backups.
- **Deleting a title can no longer break another title's poster**:
  poster cleanup now happens only through the reference-counted prune
  after a save, so a poster file shared by several titles (possible
  after restore/import duplicates) survives until the last title using
  it is gone. Posters belonging to quarantined, still-recoverable
  entries are kept too, and a poster just picked in the add/edit form
  can no longer be pruned by a background save before the form itself
  is saved.
- **Media-form discard protection survives rotation**: the add/edit form
  compared against a snapshot that was recomputed from the restored fields
  after rotation or process death, so edited forms could be dismissed
  without the discard confirmation. The opening snapshot is now kept in
  saveable state. A tag typed into the tag field but not yet added is also
  kept across rotation, counts as an unsaved change, and is committed when
  the form is saved instead of being silently dropped.
- **Episode reminders actually arm, survive reboots, and stop when they
  should**: a title added from Discover/metadata carries a premiere date
  in the past, and that past date used to win over the future next-episode
  date when picking the alarm time — so the reminder silently never
  armed. Reminders and the daily widget refresh are now also re-armed
  after a reboot or app update, a fired reminder refreshes the title's
  airing state and re-arms for the next episode instead of firing once,
  and alarms are cancelled when a title is completed, dropped, muted,
  reminder-disabled, or removed by a backup restore instead of firing as
  ghosts.
- **Interrupting a tab tap no longer desyncs the tab state**: tapping a
  distant tab and grabbing the pager mid-animation to settle on a
  different page left the internal tab pointing at the abandoned target,
  so the add button could stay hidden on Progress (or appear where it
  shouldn't) until the next swipe. When scrolling stops, the tab now
  resyncs to the page the pager actually settled on.
- **Damaged-library recovery now sticks**: restoring a backup clears the
  preserved damaged copy and its warning banner instead of leaving the
  old payload restorable over the restored library, and discarding the
  preserved copy also repairs the stored library — previously the next
  save re-preserved the still-damaged stored data and the banner came
  back despite the confirmed discard.
- **Per-season AniList/MyAnimeList entries merge into the right show**:
  an imported "X Season 2" now matches the local multi-season "X" that
  tracks season 2 (instead of becoming a duplicate), and several season
  entries for the same show accumulate into it. Import merges also keep
  Completed honest — growing the episode total past what was watched, or
  completing one season of an unfinished show, returns the item to
  Watching — and a season whose total the source doesn't know yet is no
  longer born looking finished.
- **Automatic backup can no longer write an empty backup**: the runner
  used to fire at first composition, racing the asynchronous library
  load — on a cold start it could export an empty (or salvaged-subset)
  library and stamp the interval, locking out the real backup for a
  full day or week. It now runs only after the library has loaded (and
  is skipped, without stamping, while a load issue is present), keeps
  only the newest 7 auto-backup files in the folder, deletes partial
  files from failed writes, and surfaces a warning in the backup sheet
  after repeated failures (e.g. a revoked folder permission) instead of
  failing silently forever.
- **Damaged or duplicated season data no longer loses seasons silently**:
  one malformed nested season/episode entry used to drop a title's whole
  season list on load or restore. Stored entries with nested damage are
  now skipped and quarantined like other damaged entries, backup restore
  salvages every valid season/episode and counts the dropped nested
  entries, and duplicate or out-of-order seasons are merged and sorted
  (furthest progress, largest total, episode files unioned) at decode and
  import. Duplicate stored item ids are now counted as skipped instead of
  vanishing before the next save.
- **Widget +1 no longer lost to a concurrent in-app edit**: widget progress,
  history and streak updates are now applied atomically against the newest
  stored snapshot, and an in-app save that detects a widget change underneath
  it merges per title instead of overwriting it — so tapping +1 on the home
  screen while the app is open (split-screen, overlay) keeps both changes.

- **Reduce transparency now actually flattens**: borders used to turn
  solid white (Frost/Liquid) or near-black (Custom glass) because their
  alpha was forced opaque before compositing, and the background
  gradient, accent tint, custom photo and overflow-menu window blur all
  stayed active. Borders and tints now composite over the background
  with their own alpha, the gradient and photo hide, and the overflow
  menu opens with an opaque card and no blur. Cyber is unchanged (glow
  and scanlines off, character kept).
- **Glass popups and lens backdrop**: Look & Feel and dropdown popups
  now keep a near-opaque container (alpha floor composited over the
  background) instead of floating translucent text over the screen or
  photo underneath — most visible with a Custom glass theme plus
  background image at low surface opacity. The liquid-glass lens also
  samples the Custom background image now, instead of refracting only
  the gradient under it.
- **Reduce Motion is now honored across the app**: press scales, staggered
  list entrances, the Liquid backdrop drift, segmented-pill springs, theme
  cross-fades, overflow-menu page slides, Neo-Brutalist and stock
  indeterminate progress, Metro tile tilt/turnstile, the welcome float and
  the splash logo all land instantly or rest still while the setting is on
  (previously only Cyber, the pager, the cat scenes and title marquees
  respected it).

- **Picked poster photos no longer keep their EXIF metadata**: a gallery
  photo used as a poster used to be stored as-is unless it was large
  enough to be downscaled, so small JPEGs and all HEIC/GIF/BMP posters
  kept their EXIF GPS coordinates and timestamps — and full backups zip
  the posters folder verbatim, sharing that metadata with the backup.
  Posters are now stripped of embedded metadata at import (losslessly
  for JPEG/PNG/WebP, by conversion to JPEG/PNG for the other formats,
  with EXIF rotation baked into the pixels), a poster whose metadata
  cannot be removed is refused instead of stored, and a one-time pass
  cleans posters imported by older versions.
- **Oversized or absurd backup data can no longer break the app**: restores
  now enforce generous sanity caps (20,000 titles, 5,000 history events,
  bounded per-title tags/lists/seasons/episode files/ratings/notes) —
  a backup past the title/history caps is refused with a clear message
  instead of restoring into a giant payload that is re-serialized on every
  save. Giant or far-future timestamps in a backup are dropped or clamped
  at parse, so they can no longer head the full watch history with absurd
  dates or leak into Insights/CSV export, and future-dated events cannot
  crowd real ones out of
  the history cap. Sharing the collection CSV now reports failures with
  a toast instead of crashing.
- **"Today" no longer goes stale overnight**: the full watch-history
  view, the Progress streak day circles and the Insights activity
  heatmap froze "today" (and the time zone) at first composition, so
  leaving the app open across midnight — or changing time zone — left
  Today/Yesterday labels, the highlighted streak day and the heatmap's
  today marker a day behind. They now follow the same ticking clock the
  Calendar already used. The watch-history view also stops painting an
  opaque background over the theme backdrop: the gradient/image/Cyber
  grid shows through again, day headers float as themed pills, and
  history rows get a proper themed surface (Cyber panel, glass, or
  card) instead of floating borderless.

- **CSV export polish**: the Release Year column now uses the device's
  local time zone like the rest of the UI (a 1 January 00:30 WIB release
  no longer exports as the previous year), and a missing/invalid release
  date exports blank instead of 1970. Building and writing the CSV run
  off the main thread, so very large collections cannot jank or freeze
  the app. The spreadsheet formula guard now also sees past CR/LF,
  vertical tab, form feed, non-breaking space, BOM and other control
  characters, and covers the DDE-style `|` and `%` cell triggers.
- **Minor consistency fixes**: rating, note, pin, custom-list,
  share-comment, mute and rewatch changes now refresh a title's
  last-updated time so recency sorting stays honest; an import whose
  source id matches two library entries no longer silently merges into
  one of them; the one-time poster shrink pass is retried after a
  failure instead of being marked done; legacy API keys are moved into
  the secret store in a crash-safe order without overwriting a newer
  saved key; and flushing pending writes on backgrounding serializes on
  the writer thread instead of the main thread.
- **TalkBack can now tell what is selected**: the cat add button (and
  every other add-button style) announces "Add" as a button instead of
  an unlabeled clickable; filter chips, bottom-nav tabs, the Library
  grid/list toggle and the add-button style picker expose their
  selected state; dropdowns announce expanded/collapsed and mark the
  current option; long-pressing a Library card is labelled "Change
  status" for accessibility services.
- **Backups Seriee writes are backups Seriee can restore**: full (.zip)
  export now validates against the restore limits before writing — entry
  count, 50 MB per bundled file, the 200 MB total budget and restorable
  file names — and refuses with an explanation instead of producing an
  archive restore would reject wholesale. Plain JSON and automatic backups
  likewise refuse payloads over the restore read limit. Backup, CSV, PDF
  and stats-card exports also serialize and write off the main thread, so
  large libraries and slow storage providers no longer freeze the UI.
- **Widget/background polish bundle**: the daily widget refresh is now a
  one-shot alarm to the next local midnight (re-armed when it fires and
  on clock/timezone changes) instead of a fixed 24 h repeat that drifted
  after DST changes; the main widget's subtitle counts every Watching
  title instead of capping at the three shown rows; the notification
  permission is requested only once ever (the asked flag is persisted,
  so a denial is not re-asked on every cold start); the Liquid Glass
  lens self-test verdict is keyed by app version and OS build
  fingerprint and a dark first frame no longer caches a false "broken"
  verdict; Discover results expire after six hours instead of living
  for the whole process; a failed update check no longer starts the
  24 h quiet period, and prerelease versions compare older than the
  matching release; picked posters are size-capped, copied atomically,
  and heic/gif/bmp/avif posters are shrunk and re-encoded like other
  formats; widget posters honour EXIF orientation; metadata HTTP errors
  without a body no longer mask the status behind a null-stream crash;
  and the airing refresh backs off across app opens instead of hitting
  AniList/TVmaze for every title every time.
- **Detail-dialog polish**: episode grid buttons now announce their rating
  and note state to TalkBack ("Episode 12, rated 4 of 5, has a note")
  instead of leaving the star/dot markers visual-only, and the circles
  grow with the system font scale so the number and markers cannot clip
  at large fonts. Saving the episode editor without changes no longer
  rewrites the whole library. Stored watch history with duplicate
  entries (from an older version or an edited backup) is de-duplicated
  on load and restore instead of crashing the full history view, whose
  relative-time labels also keep ticking while it stays open.
- **Small security hardening**: API-key fields now use a password
  keyboard with autocorrect off, so secrets stay out of the keyboard's
  learned suggestions; if the encrypted key store is unavailable on a
  device, the API-key settings now say keys are stored unencrypted
  instead of falling back silently; the Random Pick widget's dice
  button moved to a non-exported receiver so other apps cannot spoof
  re-rolls; and shared exports (CSV/PDF, share cards, debug logs, bug
  reports) use unique file names pruned after a day, so a previous
  recipient can never re-read a newer export through an old grant.
- **UI small-items polish**: the Progress filtered-empty state gains the
  same "Clear filters" action Library already had; a stored Library year
  filter stays visible and clearable when the library's years collapse to
  one (previously the slider vanished while the filter kept hiding dated
  titles); form fields now announce their visible label to TalkBack
  instead of only their placeholder; the Insights activity heatmap is a
  single TalkBack summary instead of 84 cells, and its month/day labels
  no longer clip; Welcome slides scroll with a capped illustration on
  short or landscape screens instead of clipping; Calendar, Discover and
  notification-centre titles ellipsize instead of clipping or wrapping
  without bound; and the detail description More/Less toggle is a proper
  button with a full-size touch target.
- **Rotation no longer resets scroll positions and drafts**: Library
  (grid and list), Insights, Calendar and the full watch-history list
  keep their scroll position across rotation, tab switches and
  grid/list toggles; the detail sheet keeps its selected season, an
  open episode rating/note editor with its draft, the share-comment
  draft and a half-typed new-list name; the backup sheet keeps its
  Merge/Replace choice and the API-key sheet keeps unsaved input.
  The episode editor and new-list dialogs also follow the active
  theme's surface colours like the other detail dialogs.
- **Cutout and banner placement**: the top bar, debug overlay and
  welcome screen now clear a taller punch-hole cutout when the status
  bar is hidden (previously only the page content did, so the bar could
  sit under the camera), and the top bar, page content, bottom chrome
  and import sheet inset horizontally for landscape side cutouts. The
  library warning / backup-reminder banner moved out of the auto-hiding
  top chrome — it stays visible while scrolling, slides up as the bar
  hides, and its measured height is reserved in the page inset so it no
  longer covers the first content rows. Its action/close targets grew
  to 40dp.
- **Theme codes, appearance reset and Material colours are strict and
  complete**: a pasted theme code with malformed fields (e.g.
  `glass=false`, short or signed colours, unknown mode/style/accent
  names, or plain garbage after the prefix) is now rejected instead of
  silently applying factory defaults, and a code carrying both glass
  and high contrast is normalized to high contrast only. Resetting the
  appearance — manually or via crash safe-mode — now also clears the
  whole Custom theme (colours, gradient, glass, high contrast, extras
  and the background image file), Reduce Motion and battery-saver
  AMOLED. Custom high contrast stock Material components follow the
  user's accent and background, and the Cyber/Metro/Neo schemes
  populate their tertiary-container, inverse and surface bright/dim
  tokens instead of leaving baseline Material values.
- **Theme polish**: the Cyber style swatch now shows the pale blueprint
  variant in Light mode instead of always the dark void tile, glass
  previews honour Reduce Transparency, and swatch corners no longer
  inherit the active style's square/chamfer shim. Neo-Brutalism shadows,
  Cyber HUD ticks and progress fills, and the Metro turnstile now mirror
  correctly in RTL locales. The liquid lens paints its translucent
  fallback surface when it cannot sample (generic shape or backdrop not
  laid out yet) instead of rendering transparent. A custom background
  image whose file has gone missing no longer keeps surfaces translucent,
  and backdrop photos now respect EXIF orientation. The display-size
  slider commits on dismiss so accessibility/keyboard adjustment is not
  discarded, the add-button picker cells fit the popup, and Theme Studio
  colour picking no longer fights the scroll column, forces translucent
  tokens opaque, or hides the hex field behind the keyboard.
- **Theme colours now meet WCAG AA contrast**: text on accent/primary fills
  is chosen by computed contrast (black wins on bright fills such as Liquid
  Dark's accent, 2.26:1 → 9.27:1), accent and signal colours get dedicated
  foreground variants so bright Metro/Neo/Cyber fills stay bright while
  their text and icon forms clear 4.5:1, Liquid Light signal colours are
  darkened, Custom themes classify saturated backgrounds by computed
  contrast (dark text on green/amber instead of near-white at ~2:1), and
  the Neo-Brutalism dark outline turns cream so it stays visible.

- **A damaged library entry can no longer wipe the library**: the saved
  library used to be parsed all-or-nothing, so one malformed entry made
  the whole collection load as empty — and the next edit then saved that
  empty list over the real data. Entries are now decoded strictly and
  skipped one by one (the same policy watch history already used), every
  save first preserves a damaged stored payload under a separate
  quarantine key, and a persistent warning offers restore, export or
  discard for the preserved copy until it has been dealt with — damaged
  data is surfaced and recoverable instead of being silently dropped.
- **Corrupt season progress no longer crashes displays**: negative
  `totalEp` / `currentEp` values in stored or restored seasons are clamped
  to safe bounds instead of making `coerceIn` throw.
- **Streaks survive clock and time-zone shifts**: a last-watch day in
  the future keeps the current streak instead of resetting it to 1.
- **Imports match non-Latin titles safely**: title normalization keeps
  Unicode letters and numbers; ambiguous duplicate titles no longer
  silently overwrite or receive progress for a different title.
- **Discover no longer goes blank on an empty feed**: when AniList
  answered successfully but returned no titles, the Discover tab used
  to show only its header above an empty area, which read as a broken
  screen. It now shows an explicit empty state with a Try Again action.
- **The Weekly Stats widget streak matches the app again**: the widget
  used to recount the streak from the watch history, but the history
  only keeps the newest 500 events and can be cleared on its own —
  either one made the widget's streak quietly drift away from the
  streak shown in the app. The widget now reads the same persisted
  streak the app shows.
- **The add/edit form no longer loses your input on rotation**: every
  field in the add/edit sheet used to live in plain in-memory state, so
  rotating the phone (or a font-size, theme or language change) reopened
  the sheet wiped clean. All fields — including the per-season episode
  drafts — are now held in saveable state and come back exactly as you
  left them.
- **The Library year filter can no longer crash on a shrunken library**:
  the year range slider remembered the years you picked while its limits
  come from the titles currently in the library, so deleting the oldest
  or newest titles could leave the slider holding years outside its own
  range. The value is now clamped to the years the library actually
  spans before the slider sees it.
- **A fixed start tab survives an app kill**: with a fixed start tab
  chosen in the settings, reopening the app after it had been killed
  restored whichever tab happened to be open last — the tab state is
  restored from the saved UI state, so the start-tab setting was never
  re-applied. The chosen start tab is now applied once per process
  start and wins over the restored tab; "Last used" still reopens
  exactly where you left off.
- **Episode notes can finally be edited**: the note editor in the detail
  sheet could never open — no control in the UI ever triggered it, so a
  note could only arrive inside an imported backup and never be changed.
  A Note chip under the episode grid now opens the editor for the current
  episode, and its label gains a check once that episode has a note.
- **The offline episode picker stays where you left it**: its chip row
  re-scrolled to the current episode after every episode change made
  from inside the picker itself, yanking the row away mid-browse. It now
  scrolls to the current episode only when the sheet opens or the season
  changes.
- **Screen readers name the controls they land on**: the weekly-goal
  steppers, the rating stars and the progress lock and search pills
  carried their spoken labels on inner text or icons, so TalkBack
  focus landed on an unlabeled button. The labels now sit on the
  clickable elements themselves.
- **Small controls are easier to tap**: the weekly-goal −/+ steppers,
  the rating stars in the form and on the detail poster, and the
  progress lock button kept their look but their touch targets now
  meet the 48dp accessibility minimum, so they no longer need a
  precise tap.
- **Poster paths stay inside the posters folder**: a stored poster
  value is now checked against the posters directory before the file
  is opened or deleted, so a value that points anywhere else — for
  example one carried in by a restored backup — is treated as
  "no poster" and never reaches other app files.
- **Stream links only open web addresses**: the watch-online link on a
  title's detail sheet now opens http(s) URLs only. A stream link carrying
  any other kind of scheme — something a malformed or hand-crafted backup
  could plant in a title — is refused with the usual "cannot open link"
  message instead of being handed to the system.
- **MyAnimeList imports are size-capped**: the export file and its gzip
  expansion are now read through the same streaming limit as backups
  (64 MB), so an oversized or crafted export is refused with the usual
  "invalid file" message instead of being loaded into memory without bound.
- **Poster images now only load over HTTPS**: image loading enforces
  the same no-cleartext rule the rest of the app already follows, so a
  poster link that still points at plain HTTP — typed in by hand or
  arriving through an import — no longer loads in the clear and simply
  stays blank. Local posters and HTTPS posters are unaffected.
- **Restored backups are depth-checked before parsing**: a backup file
  crafted with absurdly deep JSON nesting is now rejected as invalid
  by a quick pre-scan instead of driving the JSON parser into the
  ground. Normal backups are completely unaffected.
- **API keys and the AniList token are now encrypted at rest**: they
  used to sit in a plaintext preferences file (already excluded from
  backups and device transfer). They now live in an
  EncryptedSharedPreferences store whose key is held by the Android
  Keystore; keys saved by older versions are migrated automatically on
  first launch, and a device whose Keystore is unavailable keeps using
  the existing store so no keys are lost.
- **Widgets respect the app lock**: the home-screen widgets sit outside
  the biometric lock, so they used to keep showing your titles, posters
  and progress to anyone holding the phone. While the app lock is on,
  widgets now receive no library content at all and show their neutral
  empty states instead; turning the lock off brings them back.
- **Restored themes no longer trust a foreign background path**: a
  backup's custom-theme image is kept only when the backup actually
  bundled the image file, re-rooted under this device's theme folder;
  otherwise the image is dropped instead of pointing the app at the
  other device's absolute path. The background picture is also decoded
  with bounds now, so a very large image file can no longer be loaded
  into memory at full size.
- **The Calendar no longer piles up the past**: elapsed airing and
  release dates used to stay listed in the Calendar tab forever, so it
  grew longer and longer with dates that had already gone by. Only
  today and upcoming days are shown now.
- **The Calendar keeps up with the clock**: its "today" used to be read
  once, when the screen was first opened, so after midnight — or a
  timezone change — the day labels and grouping stayed stuck on the old
  day until the app was restarted. It now follows the same ticking clock
  as the Progress tab, so the current day rolls over on its own.
- **One damaged entry can no longer fail a whole backup restore**:
  backup items used to be parsed all-or-nothing, so a single malformed
  entry in the items array rejected the entire file with a generic
  error. Items are now skipped one by one — the same policy watch
  history already used — so a restore keeps every entry that is intact,
  and the restore result now reports how many damaged or duplicate
  entries were skipped instead of dropping them silently.
- **App lock now also protects the recents thumbnail and screenshots**:
  while the biometric app lock is turned on, the window is flagged
  secure, so the recents screen shows a blank card instead of your
  library and screenshots / screen recording are blocked. Turning the
  lock off restores both immediately.
- **The display-size slider drags smoothly**: every 5% step used to
  write straight to the root density, so the whole app re-measured on
  each step and the drag stuttered. A preview sample in the menu now
  scales live while the thumb moves, and the whole interface
  rescales once when the thumb is released.
- **The notification permission waits until you are in the app**: the
  system dialog used to pop up over the splash screen, because the
  request only waited for the welcome slides — a state that is already
  settled before the splash finishes. It now asks once the splash is
  done, the library is loaded and the welcome and What's New flows are
  finished, and at most once per session so a rotation cannot re-prompt
  after a denial.
- **The splash logo plays in full again**: on a fast first install the
  data load finishes almost instantly and Lottie reported its animation
  as finished before it had even loaded, so the splash handed over
  immediately and the logo was barely seen. The splash now waits for the
  animation to load and play to its end, with a minimum on-screen time.
- **The top bar clears the front camera on every device**: the floating
  chrome only respected the status-bar inset, so with the status bar
  hidden it could slide up into the punch-hole zone and sit under the
  camera (on a Redmi Note 15 it covered the top-bar buttons). The top
  inset is now floored at the display cutout's height, so the bar always
  stays below the camera.
- **The Library filter pill clears the front camera**: the floating pill
  hung centred at the top, right where a punch-hole camera sits, and the
  page inset never accounted for the display cutout (with the status bar
  hidden it lost that height entirely). The pill's drop is now
  cutout-aware, with a little more air below the top bar.
- **Smoother library scrolling, faster posters**: gallery imports are no
  longer stored at full camera size - posters are shrunk once at import
  (960 px longest edge) and posters from older versions are migrated once
  in the background, so scrolling never re-decodes multi-megabyte files.
  EXIF orientation is baked into the pixels when a poster is shrunk, so
  gallery photos keep the orientation they had in the gallery.
  Coil now uses larger memory (30%) and disk (150 MB) caches and does not
  re-download posters against CDN cache headers; the poster crossfade is
  snappier (120 ms).

- **Liquid Glass no longer turns black on old GPUs**: on first launch (and
  again after each app update) Seriee quietly test-renders its glass lens
  off-screen. On GPUs whose driver returns a black backdrop — for example a
  Galaxy Note 9 running a ported ROM — Liquid now automatically uses the
  classic translucent glass instead of black surfaces. GPUs that pass keep
  the real lens.
- **Faster startup, smoother saving**: the library no longer loads and
  re-saves as one big JSON string on the main thread. It now loads in the
  background behind the splash, and every edit is written by a background
  writer (bursts are merged into one write), so ticking off episodes and
  returning to the app stay smooth even with a large library. The APK is
  also smaller: unused language packs from libraries are no longer bundled.
- **Smoother scrolling**: the scroll-aware top bar no longer recomposes and
  re-measures every page on each animation frame — the pages now slide in the
  draw phase while the inset stays constant. List rows also share one clock
  per screen and memoize their date labels instead of each row ticking and
  recomputing on its own.
- **Discover no longer reloads on every visit**: results are cached per tab
  (Trending / This season) in the ViewModel, so returning to Discover shows
  the list instantly with its scroll position instead of refetching from
  AniList. Pull down on the list to refresh it manually.
- **Backup actions look like buttons**: "Back up everything (.zip)",
  "Export PDF", "Share PDF", and "Choose backup folder" in Backup & Restore
  were bare text links with no background; they are now proper pill buttons —
  full-width with centred labels, and Export PDF / Share PDF split their row
  into two equal halves.

### Added

- **120 Hz refresh-rate capability**: on displays that support it, Seriee can request a 120 Hz mode (`preferredRefreshRate`/`preferredDisplayModeId`, version-gated, re-applied on resume) so smooth scrolling can run at up to 120 Hz; it is a no-op on 60 Hz screens and the system can still decline. The request is controlled by **Experimental features > High refresh rate (120 Hz)**. (Note: actual 120 Hz presentation also needs the OS to render at 120 and per-frame work to fit ~8.3 ms.)
- **Experimental features**: a new **Experimental features** page in the menu holds opt-in/opt-out toggles, starting with **High refresh rate (120 Hz)**.
- **Hide status bar (immersive mode)**: a new switch in the theme settings
  hides the system status bar while Seriee is open, for a full-screen view
  of your progress and posters; swipe down from the top edge to peek at the
  clock and battery. On by default; turn it off in the same menu.
- **Hide navigation bar**: a companion switch for full immersion — the
  system navigation bar hides too and peeks back on a swipe from the
  bottom edge. Off by default.
- **Keep screen on**: a switch that stops the screen sleeping while Seriee
  is open, handy for long schedule or list sessions. Off by default.
- **Library filters collapse on scroll**: the Library search and filter
  block no longer stays pinned while you browse — scrolling down shrinks
  it into a small floating pill (with a badge counting the active filters)
  so posters get the screen, even on small phones. Tap the pill, or pull
  back to the top of the list, to bring the filters back.
- **Progress controls slim down on scroll**: the sticky search / filter /
  lock pill on the Progress tab tightens while you scroll down — the
  search pill folds to just its icon and the filter dropdown goes compact
  — and expands again on the way back up, so episode cards get a little
  more room without the controls ever disappearing.
- **Biometric app lock**: turn on **Biometric lock** in the menu and Seriee asks
  for your fingerprint, face, or device PIN when it opens, and again after it
  has spent 30 seconds in the background.
- **Settings popup**: the app-bar menu now uses a gear icon, and the menu opens
  as a centred popup card over a blurred backdrop that follows the active theme
  — frosted glass on glass themes, a flat scrim on Metro and Neo-Brutalism. On
  older Android versions the blur is replaced by a dim.
- **Detail view layout**: the detail view is one tidy single column.
  The title card carries a mute bell in its top-right corner, a
  **Share Card** button at its bottom-right (opening a popup with the
  thought bubble and the style picker) and an **Alarm reminder**
  button whose label alternates between the airing countdown and its
  name every few seconds, opening the schedule & reminder popup; the
  two buttons share one width and a right edge. The title's rating
  now sits under the poster, and tapping the poster opens a large
  preview of it. Long descriptions collapse to a few lines behind a
  More/Less toggle. The Episodes section opens with a chip header —
  the season's progress, an **Add to list** chip that opens the
  custom-list popup, and the season switcher — above a grid of round
  episode buttons paged 20 at a time with a < range / total > pager.
  The old Seasons cards, the season rating row and the **Finish
  Season** button are gone (tapping the last episode button finishes
  a season). The two title-card buttons now stack snugly on the right,
  and the rating stars span exactly the poster's width with the rating
  label centred beneath them.
- **Quick status change**: tap the status chip in a title's detail view, or
  long-press its card in the Library, to switch between Watching, Completed,
  Plan to Watch, Coming Soon, On Hold and Dropped without opening the full
  edit form.
- **Progress steppers**: Progress cards now have a **−** button next to **+**
  that takes back the last episode together with its watch-history entry, a
  lock toggle that disables both steppers while you browse, and an **Undo**
  snackbar after every +/− tap.
- **Twelve new home-screen widgets**: Airing Today, Countdown, Weekly Stats
  (with streak and a daily chart), Random Pick with a re-roll dice button,
  Continue Watching, Quick Actions (Search / Add / Calendar / Stats), Catch-Up,
  Mini Calendar, Backlog, Weekly Goal, On This Day and Poster Wall. All of them
  follow the app's current theme and refresh together with the existing
  Watching widget. The Weekly Goal widget is backed by a new **weekly episode
  goal** stepper on the Progress screen (default 12 episodes).
- **Compact Progress header**: the weekly episode goal now lives inside the
  streak card instead of its own card, with a caption and slim bar showing
  how many episodes you have watched this week, and the search field, status
  filter and progress lock share one sticky row — search collapses to a
  button that expands into the full field when tapped, and the lock button
  fills with the accent colour while progress is locked.

### Fixed

- **Calendar in dark themes**: the heading, day labels, titles and the empty
  state now use the theme's text colours instead of near-black defaults, so
  they stay readable in every dark theme.
- **Add (+) button visibility**: the floating add button now carries a ring and
  a shadow (and a stronger fill on glass themes), so it no longer blends into
  the "+ Add" buttons on the Discover tab.

### Changed

- **Mungkis is now a cat**: the mascot has been redrawn as a tabby
  kitten peeking over a ledge, paws draped on top — it peeks up on
  arrival, blinks, breathes, glances around, and its whiskers and
  paws stir.
- **Share card redesign**: a title's share card now uses the poster as a
  full-bleed background, with the title, status, rating, progress and comment
  over a dark gradient at the bottom. The status chip and the progress bar
  take their accent colour from the poster itself. The card now comes in
  eight modes chosen from a single Style menu in the detail dialog — Full, Minimal, Quote, Square,
  Clean, Milestone, Receipt and Magazine — and the text shared with the card
  includes the status, progress, rating and comment next to the title.
  Before sharing, a preview shows the exact card and its caption.
- **Liquid Glass is bolder**: dark mode gets a saturated aurora gradient —
  deeper jewel tones — while light mode is now a clean, near-white design
  where the colour arrives as soft glows and from the content itself, so
  text stays readable; the active tab pill and filter chips are soft
  light-glass in light mode, the Discover Add button and the sticky
  Progress controls are glass pills, cards and chips are more transparent,
  borders are brighter, and the sheen on liquid-glass surfaces is
  stronger. On Android 13 and newer, liquid surfaces are now real lenses:
  an AGSL shader refracts the app background at their edges, with colour
  dispersion and a specular rim; older Android versions keep the previous
  translucent rendering. Frost Glass is unchanged in this PR.
- **Progress controls pill on every theme**: the sticky search / filter /
  lock row on Progress now floats in one rounded pill container on all
  themes — the arrangement the glass themes introduced — instead of three
  separate controls on a full-width band. The pill renders per theme:
  glass on Frost/Liquid, a solid surface with the theme border on Classic
  and AMOLED, an offset-shadow box on Neo-Brutalism, square on Metro.
- **Frost Glass is matte now**: the Frost Glass theme has been reworked into
  a true frosted look — a static, neutral slate gradient instead of the
  blue-to-pink one it shared with Liquid Glass, milkier higher-opacity
  surfaces, and a desaturated steel-blue accent. Liquid Glass is unchanged
  and stays the colourful glass theme.

### Fixed

- **Biometric lock prompt**: rapid Unlock taps (or repeated taps on the
  disable-lock switch) no longer stack multiple biometric prompts, rotating
  while locked no longer re-fires the automatic prompt after it was
  cancelled, and a failed prompt launch now shows an error instead of a
  dead Unlock button. On Android 9/10 the app-lock copy no longer promises
  a device PIN, which is only available on Android 11+.
- **Share cards**: cards for titles with an uploaded poster now include
  that poster instead of a gradient fallback, and a card that cannot be
  prepared or shared now shows a message instead of failing silently.

## [0.6.0-stable] — 2026-11-29

### Added

- **In-app update check**: Seriee checks GitHub Releases once a day and offers
  a newer version with its release notes (the changelog) and a download button.
  You can also check anytime from the menu: **Check for updates**.
- **Full backup (.zip)**: Backup & Restore now also offers a full backup that
  packs the usual backup data together with all app-owned images (custom
  posters and the custom theme background) and the custom theme settings into
  a single ZIP file. Restore accepts both the plain .json backup and the full
  .zip format.
- **Metro is now the default theme style on first install.** It can be changed
  anytime in the theme menu; a style you already picked is never overridden.
- **Metro**, a new theme style inspired by Windows Phone: pure black or white
  canvas, flat solid tiles, light lower-case headings, square corners on every
  surface and dialog, ring-style app-bar buttons, and tiles that tilt away from
  your finger. Choose from twenty accent colours; page swipes use a turnstile
  transition. Light and dark modes are both supported, and the accent is
  included in shareable theme codes.
- **Theme Studio**, a full-screen editor opened from the Custom theme: live
  preview, per-token colours (text, secondary text, cards, panels, borders,
  success, warning, danger, info, reminder, stars), a background photo with
  overlay, blur (Android 12+), and card-opacity controls, artwork-sampled
  accents, and shareable theme codes.
- Six selectable **Neo-Brutalism tones** (yellow, orange, pink, purple, blue,
  mint). The choice is persisted and applied to the home-screen widget too.
- First-run **welcome slides** (skippable, shown once), with notification
  permission prompts deferred until onboarding finishes.
- **Report Bug** in the overflow menu, which zips the in-app logs and device
  details and opens the share sheet without including library data.
- Add/edit form: episode lists start collapsed per season, and pressing back
  twice within two seconds warns before discarding a new title.
- Hidden alternate titles (romaji, native, synonyms, original title) are stored
  when metadata is fetched from AniList/TMDB and used to recognise episode files
  whose name carries a translated title. Release-group names such as
  `CHFY--01.mkv` or `[Group] Show - 07 (1080p)` now resolve by their last safe
  number, and unnumbered files fall back to natural-sorted order.
- **Next-episode reminders**: ongoing titles can arm an alarm for their next
  airing date, with the episode number in the notification. The alarm is
  re-armed whenever the airing schedule refreshes and cancelled once the source
  reports the show has finished.
- **Per-episode ratings and notes**, keyed by season and episode, plus a
  rewatch count on every title.
- **Calendar tab** with airing schedules, and a **Discover tab** with trending
  and seasonal picks from AniList and TVmaze.
- **Custom lists**: organise titles into your own named lists on top of the
  built-in statuses.
- **AniList sync**: push watched progress and scores to your AniList account
  with your own OAuth token.
- **Daily automatic backup** to a storage folder you choose, written when the
  last backup is more than a day old.
- **Shareable stats card** (a 1080×1350 image of your Insights) and per-title
  share cards whose colours are sampled from the poster.
- **New app icon**: a green leaf in front of a clapperboard, drawn from the
  owner's artwork; the in-app mark stays theme-adaptive and the "Seriee"
  wordmark is unchanged.
- **"Mungkis"**, a living clapperboard mascot (Compose-drawn, spring-animated)
  on the first-run empty states, and an animated **Lottie splash logo**.
- **Contributors** section on the About page: eggBrainX and Xyzerk, linked to
  their GitHub profiles.
- Real episode durations are taken from AniList when available, and the Detail
  screen gained a release countdown, rating/year filter sliders, and a PDF
  export of the library.

### Changed

- The theme entry moved from the overflow menu to a palette button in the top
  bar; **Custom** now opens Theme Studio instead of an in-menu colour page.
- Theme codes now also carry per-token colours, image tuning, and the Neo tone.
  The background image file itself stays device-local and is never shared.
- The top-bar fade over a custom background image uses the readability scrim
  instead of a solid band, and the palette honours the new colour overrides.
- The bottom nav bar was rebuilt around a single motion source: only the
  active tab shows its label, long library titles scroll (marquee) instead of
  wrapping, and tab switches fire one light haptic.
- Motion was overhauled across the app — one shared set of springs and easings
  for list entrances, page changes, and press feedback — and the add/edit form
  now asks before discarding unsaved changes from any exit (back, close,
  cancel, or swipe-down), for new and edited titles alike.
- Detail screens borrow dynamic colours from the title's poster.

### Fixed

- Newly fetched or manually added series start at episode 0, so episode 1 is no
  longer counted in Insights before it is watched and the first `+` records
  episode 1 in history instead of jumping to episode 2.
- The episode list's **Missing only** chip stays available after the last gap is
  filled (or the episode count shrinks below the assigned episodes). It used to
  hide itself while the filter was still on, leaving an empty list with no way
  to switch back to all episodes.
- The six Neo-Brutalism tone swatches now have TalkBack names; unselected tones
  are no longer announced as unnamed radio buttons.
- Theme Studio's accent and gradient swatches are named the same way, so TalkBack
  announces "Blue", "Pink to violet", and so on instead of an unnamed radio button.
- Editing any appearance setting now refreshes the home-screen widget right away
  instead of waiting for the next library change or the midnight alarm.
- Importing a MyAnimeList export with a malformed numeric entity no longer
  crashes with an invalid code point; the entity is left as written instead.
- Posters picked from a document provider get a validated image extension, so an
  unexpected MIME type or file name can no longer shape the stored file name.
- Imported entries without a source id get a stable positive id even when the
  title hash is `Int.MIN_VALUE`.
- The Ongoing badge no longer wraps across the small Progress poster or collides
  with the pin button in the Library grid, and it disappears once the source
  reports the show has finished.
- Ongoing cards in the Library no longer show a contradictory "Coming Soon"
  strip; that countdown belongs only to unreleased titles.
- Countdown labels agree on calendar days: a title three days away now reads
  "Airing in 3 days" everywhere instead of "2 days", and on-screen text keeps
  up with the clock instead of freezing at composition time.
- Long-running shows whose source has no total episode count (e.g. One Piece,
  episode 1181) now use the reported next-episode number instead of the
  12-episode form default, and episode numbers above 999 are accepted when
  matching video files.
- Sharing a stats or title card no longer crashes: the shared PNG folder is
  now declared in the FileProvider paths.

## [0.5.0] — 2026-11-16

### Added

- **Insights**, a third pager tab (Progress → Library → Insights) with a
  dedicated nav item, swipe support, and TalkBack next/previous clamping.
- Hero summary: episodes watched, estimated watch time (24 minutes per
  episode), completion rate, and completed-title progress.
- Series/movie/rating quick tiles, a stacked status breakdown with legend,
  5-star distribution bars, and a top-genres chip cloud.
- Accessible 12-week activity heatmap (date + count per cell, today outline)
  and a recent watch timeline with posters, relative time, and detail-sheet
  navigation.
- `WatchEvent` history model with a 500-event cap, 365-day retention, exact
  de-duplication, and a clear-history action that leaves library, progress,
  and streak untouched.
- Backup format **version 4** with watch history: replace restores the file's
  history (or clears it), merge unions and de-duplicates, and v1–v3 backups
  still import.
- Pure-JVM tests for history trimming and every Insights metric.

### Changed

- Episode `+` and manual episode jumps now log the watched season/episode;
  manual edits, collection imports, and backup-merge backfills do not.
- Library and Progress filters are compact dropdowns backed by one shared
  status list, with counts kept in the menu and long labels ellipsized. The
  top-bar search shortcut was removed, and the calendar quick action now
  selects **Coming Soon** directly.
- `versionCode` is **15** (14 was already used by 0.4.2).

### Fixed

- History survives renaming or deleting a title through a stored title/type
  snapshot, so the timeline never develops holes.

## [0.4.2] — 2026-11-15

### Added

- **Material You** style that follows the wallpaper palette on Android 12 and
  newer, with Classic colours as the fallback on older devices.
- Custom theme upgrades: two-stop gradient presets, an accent sampled from a
  poster's artwork, and copy/paste **theme codes** for sharing a setup.
- **Reduce transparency** switch (collapses glass surfaces to solid ones) and an
  optional **AMOLED in battery saver** mode.
- Appearance × style theme menu with live swatches, a WCAG contrast warning for
  custom accents, and a full in-menu preview.
- Vibrant status tokens (`info`, `reminder`, `star`) and a complete Material 3
  colour scheme so stock dialogs, fields, and switches never fall back to
  purple.

### Changed

- Themes are now two independent axes: appearance (Follow system / Light / Dark)
  and style (Classic / AMOLED / Frost Glass / Liquid Glass / Material You /
  Custom). Every style ships both a light and a dark variant; the previous flat
  theme list is migrated automatically on upgrade.
- Palette colours cross-fade when the theme changes, and Liquid Glass drifts its
  background gradient.
- Glass surfaces use specular gradient borders and translucent chrome instead of
  flat outlines.
- Built-in styles use the same colour for accent and primary, so the wordmark,
  badges, and selection tints stay in sync.
- Screens, dialogs, chips, and buttons now draw from palette tokens instead of
  hardcoded brand colours.

### Fixed

- Light themes no longer flash the dark window background during startup.
- Text and icons on filled buttons, chips, badges, and switches stay readable on
  light accents.

## [0.4.0] — 2026-11-12

### Added

- Seven themes: Follow system, Dark, AMOLED, Frost Glass, Liquid Glass, Light,
  and Custom (eight accent presets plus a solid or gradient background).
- Two-level theme menu with live previews, descriptions, radio semantics, and
  back-navigation through the page stack.
- **On Hold** and **Dropped** as real statuses, with colours, filters, and
  import mapping (`PAUSED` / `On-Hold` and `DROPPED`).
- Horizontal swipe between Progress and Library, with a floating navigation pill
  that follows the drag, haptic settle, and TalkBack next/previous actions.
- Collection import from a public **AniList** username or a **MyAnimeList**
  `.xml` / `.xml.gz` export, with a preview and a merge/replace choice.
- Non-destructive merge: progress and totals only grow, statuses only upgrade,
  and local-only fields survive. Replace requires explicit confirmation.
- Pure-JVM tests for import mapping, MAL parsing (including gzip), merge
  behaviour, and enum/status persistence.
- System default as a third language option.

### Changed

- Detail, add/edit, backup/restore, and import screens are now bottom sheets
  with drag handles, IME padding, and independently scrolling content.
- Redesigned header with the launcher mark, gradient wordmark, and search /
  schedule quick actions.
- Filled search pill, gradient progress bars, status-coloured badges, richer
  empty states, and a press-scale FAB that hides while scrolling.
- Filter chips wrap with `FlowRow`, so horizontal pager swipes are no longer
  swallowed by horizontal chip rows.
- Metadata and import errors, empty states, and theme descriptions are localised
  in English and Indonesian.

### Fixed

- Imported entries are matched by source ID first, then by normalized title and
  type, so re-importing the same list is idempotent.
- Movies imported from either source are normalised to one watched/unwatched
  unit instead of an episode count.

## [0.3.0] — 2026-11-11

### Added

- Apache-2.0 license, `NOTICE`, and contributor/security/privacy documentation.
- In-app **About** screen with version information, data-source credits, privacy
  summary, and links to the license and third-party notices.
- TMDB, JustWatch, AniList, TVmaze, and OMDb attribution.
- Unit tests for season parsing and episode filename parsing.
- CI workflows for lint, unit tests, dependency review, and CodeQL.
- Dependabot configuration and issue/PR templates.

### Changed

- Application ID is now `com.seriee.app` (previously the AI Studio default
  `com.aistudio.seriee.twvpmz`). **Android treats this as a new app** — export a
  JSON backup before installing.
- `compileSdk` / `targetSdk` 36 (Android 16); AGP 8.13.2.
- Release builds are minified and resource-shrunk with R8.
- Releases now publish a `SHA256SUMS.txt` asset and the signing certificate
  fingerprint.
- API keys moved to an isolated preferences file and excluded from Android
  backup and device transfer.
- Cleartext HTTP is blocked app-wide.

### Removed

- The public `debug-latest` APK channel. Debug builds are CI artifacts for
  contributors only; end users should install signed releases.

### Fixed

- `gradlew` is now executable in the repository.
- README build instructions match the Gradle wrapper and CI.

## [0.2.7] — 2026-11-06

- OMDb as an optional metadata source.
- README refresh, overflow-menu cleanup.

## [0.2.6] — 2026-11-05

- Daily streak tracking.
- TVmaze next-episode schedule fallback.

## [0.2.5] — 2026-11-04

- Library UI polish, movie labels, duplicate guard.

## [0.2.4] and earlier

- Initial progress tracking, multi-season support, backups, reminders, themes,
  localization, and metadata search (AniList, TVmaze, TMDB).
