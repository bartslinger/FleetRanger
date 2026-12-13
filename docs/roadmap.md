# Roadmap

Status: `[ ]` todo, `[~]` in progress, `[x]` done.

## Now

**Releases:** android-v0.6.0 (2026-12-06) reads the flight logs on Android 11 and later, as on the RC Plus 2, from one folder chosen in Android's folder picker (Settings shows it, with Change folder); Android 10 controllers read them as before. v0.22.2 (2026-12-13) **keeps the web app running** when a request has a path that can't be decoded, such as `/%c0`: it answers 400, where the process ended before. No migrations. v0.22.1 (2026-12-13) lets **vulnerability scanners see the packages in the images**: the backend binary carries its list of crates (cargo-auditable) and the web image has CycloneDX SBOMs of its server and browser packages, which are not served (syft reads those only with `--select-catalogers +sbom-cataloger`). No migrations. v0.22.0 (2026-12-06) counts an **upload as the controller that sent it**, whatever controller serial DJI wrote in the log: DJI Pilot 2 on the RC Plus 2 writes another serial than the one the app pairs with, so its uploads without a chosen group failed and the others named a controller nobody paired. Migration 0038 records the uploading controller with each log (filled in from the stored path for earlier logs) and processes such failed uploads again; 0039 gives earlier flights the controller that sent their log and removes controllers known only from those logs (never paired, unnamed, without flights). v0.21.0 (2026-11-27) gives apps **flight tracks** under a new scope, `flights:read`: `expand=track` on flights and `expand=flights.track` on sessions, simplified to about 5 m (sessions with tracks 10 a page). An app that names no scopes gets every scope but `flights:read`. AI assistants over MCP now ask for the API's scopes their tools read; migration 0037 ends assistants' connections made with the old scope, so they ask to connect again. v0.20.1 (2026-11-20; v0.20.0 was tagged but its images failed to build, so it has none): the **images are published on ghcr.io** by GitHub Actions and every server pulls them (`deploy/compose.yaml` names them; `ship-image.sh` is gone), `deploy/nginx.conf` is the reference proxy config, and an organisation's first admin added with `add-user --admin` is also Pilot in its first group. No migrations. v0.19.1 and android-v0.5.1 (2026-11-20). The app reports errors only to its current server's tracker (also after pairing elsewhere), without an installation id or sessions, and a lasting error once per run; the backend's log lines name the request's organisation and user or controller. v0.19.1 also opens the Users page, a user's page and a group's page again on installs without apps (MCP and the public API off, the default), which showed "Page not found" since v0.11.0, and makes whoever signs up also Pilot in the first group, so the controller app lists them at once. No migrations. v0.19.0 and android-v0.5.0 (2026-11-20): the controller app reports its **crashes and unexpected errors** to an error tracker the server names (`FLEETRANGER_ERROR_REPORTS`, fetched from the new `GET /api/controller/v1/settings` with the controller's id; none by default), and **says when it can't get at the flight logs**: an error when it can't read them, and when DJI's usual folders have none, Search controller, which finds and keeps a folder elsewhere; both name whom to contact (`FLEETRANGER_SUPPORT_EMAIL`). It also looks in the older DJI Pilot's and DJI Fly's folders. No migrations. v0.18.2 (2026-11-19) shows pairing only to who may pair, and has error pages in plain words with a way on, also when the backend is down. No migrations. v0.18.1 (2026-11-19) starts a new organisation's admins on Equipment until its first flight, with the steps to get flights in: install the app on the controller, pair it, fly. No migrations. v0.18.0 (2026-11-19) brings **invitations** (a login is an invitation until accepted), the **free tier's limits** (a plan per organisation, 2 logins and 2 controllers on the free one; archived users free their place), **sessions that keep to one outing** (flights without a pilot group by their controller, an outing is one session in whatever order its logs come in, late flights join it, and sessions a person changed or commented on stay as they are), **Flights as cards** like Sessions (a week or month beside a map of their tracks, a flight opening in their place; its old address leads there), cards that show their **whole week or month**, open on **the latest month with something in it**, and whose arrows skip empty periods, and **areas as an organisation setting**, off for new organisations (migrations 0032–0036; 0035 counts all earlier sessions as changed by a person; 0036 keeps areas on where there are some). Deploy the backend before the web app. v0.17.0 (2026-11-17) brings **self-service sign-up** where `FLEETRANGER_SIGNUP=on` (Google first, then naming the organisation; a capped number of organisations, then a waiting list), **choosing an organisation** after logging in with access to several, and login sessions of the person, so someone can be logged in before being in an organisation (migrations 0030 and 0031; 0031 ends sessions it cannot tie to a login). v0.16.1 (2026-11-13) allows several organisations, and deleting them, only where `FLEETRANGER_MULTI_TENANT=on`; by default an install holds one organisation (go to v0.16.1, not v0.16.0, on single-organisation installs). v0.16.0 (2026-11-13) lets **an organisation be deleted with everything in it**, at once: by the operator (`fleetranger delete-organisation`) and by its admins on the Administration page, typing the name to confirm; and a fresh install starts without organisations (migration 0029 removes the empty one migration 0026 left). v0.15.0 (2026-11-13) runs **the log parser in a child process** with limits on memory and processor time, so a log that crashes it fails on its own instead of stopping the backend; accepts logs of **at most 64 MB**; **streams uploads** to a scratch file instead of holding them in memory; can keep **raw logs on S3** (`FLEETRANGER_S3_BUCKET`), for the hosted service; and builds images for the server's architecture, so ARM servers work. No migrations. v0.14.0 (2026-11-13) lets **several backends process logs** (migration 0027: a claim per log, retries per log with growing delays, DJI's request rate and outages shared through the database; DJI's outage shown to every organisation with logs waiting) and has **no code that can panic** outside tests, which clippy checks before every release image; an attempt that panics in a library is tried again later. v0.13.0 (2026-11-12, deployed the same day: one organisation; logs moved; the 17 flights from 2023 with 0, 0 positions processed again, none left over 1,000 km) brings **several organisations per install** (migration 0026, row-level security, the command-line tool for organisations and their settings, the switcher in the profile panel, organisations taking turns in the processing queue, sessions in the period of their first takeoff, positions near 0, 0 as no fix). v0.12.0 (2026-11-12, deployed the same day) puts **everything in a group**: unsorted uploads go to their controller's group, the organisation keeps only Admin, and groups stay out of sight while there is one (migration 0025, which moves what had no group into a new group "General"); Edit user also edits roles, and `/api/v1` drops `app_roles.organisation` and `group=none`. v0.11.2 (2026-10-29) lets apps whose root route is in a group use the Shell component: the caller passes its home link. v0.11.1 (2026-10-26) lets debug builds add trusted apps on the developer's own computer (`http://localhost`), for apps developed locally; release builds behave as v0.11.0. v0.11.0 (2026-10-26, deployed the same day) brings **app roles**: an admin types an app's roles in on its page under Apps and gives them per person on a group or the organisation, and the app reads them from `/api/v1/me` (migration 0024); it also fixes saving an app, which showed an error. v0.10.0 (2026-10-26, not deployed) brings the **public API v1** (off unless `FLEETRANGER_API=on`), with area boundaries under `areas:read`; **trusted apps** added by admins on the Apps page (migrations 0022 and 0023), whose connections end with an impersonation; and a number input and a current row in the data table for apps built on the components. v0.9.0 runs on the first organisation's server (2026-10-25), with android-v0.4.0; the deploy dumps the database before changing the release. v0.9.0 brings **comments on sessions** (a record of what happened, written by editors; migration 0021), deleting a session explicitly, and **areas shown as the air time in each** instead of a share. v0.8.0 and v0.8.1 brought impersonation for admins and a fix for deleting cookies over HTTPS. v0.7.0 brought **groups and roles** (see below): migrations 0018–0020 turned the teams into groups with their members' roles and dropped teams, and every flight, area and user came through; the app's group step talks to the versioned controller API, while android-v0.3.0 keeps working against it (checked on a controller before and after the switch). v0.6.0 reversed **pairing**: a user creates a code in the web app ("Pair a controller", valid 1 hour to 7 days, revocable) and the pilot types it into the controller, one box per character, so nobody logs in in the field; nginx limits pairing attempts per address. See "Clients" in [architecture.md](architecture.md). v0.5.0 brought **batteries** in Equipment, with a page per battery (capacity over time, its flights), linked from each flight, and fixes in the parser's battery records; it reprocessed all 3,611 logs without failures, and nginx now also compresses JSON. See "Batteries" below. v0.4.0 reworked **Sessions**: the cards show a week or a month beside a map with all its tracks, each card with a **day strip** (the day with its flights and night, each flight's times on hover); **a session opens on the page itself** (the map flies to it, its facts replace the cards, its flights follow in a table, the arrows step through sessions across weeks and months with the filters kept); a track on the map opens its session, and in an open session points at its flight's row with its times. Tracks are **cyan** with a dot for takeoff and an X for landing; the street map follows the theme and the satellite or map choice is kept for the tab. Times carry no time-zone label. v0.3.0 brought areas and list filters.

**Groups and roles, before multi-tenancy** (user's decision, 2026-10-23): groups replaced teams, and roles as building blocks (Viewer, Pilot, Editor, Admin) replaced the three fixed roles; see "Groups and roles" in [architecture.md](architecture.md) and the packages below. Teams, the fixed roles and holders are dropped (migration 0020); released as v0.7.0 and android-v0.4.0 on 2026-10-24, with fine-tuning after the release (user, 2026-10-24). Groups replace teams in the code, every access check asks for a permission on the groups tables, a flight's pilot and group are independent, uploads without a chosen group go to the queue, a session's own group decides who changes it, only flights without a session are archived, equipment is also seen through its flights with figures over all of them, pairing puts a controller in a group the creator chooses, holders are gone from the app, and the admin pages manage groups, their members' roles and roles on the whole organisation. The web app says "group" everywhere and shows what the user's permissions allow: sessions get a group chosen by their maker and can be moved with or without their flights, pilot lists put the group's own pilots first; MCP has the user's own access. The controller app has moved over (package 8): each pilot once, then the group they fly for, with "Other group"; it talks to a versioned controller API (`/api/controller/v1`, user's decision), while android-v0.3.0 keeps working, its uploads taking the group (team) chosen with the pilot, and it stays in landscape. Serving several organisations from one install follows after.

**Now:** log processing works with one backend or several (claims, retries per log, DJI's rate and outages shared; see "Processing progress" in [architecture.md](architecture.md)), no backend code outside tests can panic, which clippy enforces, and the parser runs in a child process with limits, so a log that crashes it fails on its own. Uploads stream to a scratch file, and raw logs can be kept on S3, for the free trial on one server. Self-service sign-up for a free tier is built (2026-11-16), a login session belongs to the person, with an organisation once chosen, and a login is an invitation until accepted (2026-11-17). The free tier's limits are built (2026-11-17): a plan per organisation, 2 logins and 2 controllers on the free one. The terms of use, privacy policy and processing agreement for the hosted service are pages of the website (2026-11-18). The controller app reports its errors to an error tracker the server names and says when it can't get at the flight logs (2026-11-20). Next, before launch: email (parked). After that: the status from the database and automatic reprocessing. An app's navigation item waits (user, 2026-10-26: the first change to FleetRanger's UI from an outside app, not yet sure if and how). Controller notes are parked.

**Next:** numbers at takeoffs and landings, and perhaps a colour per pilot (teal 50 a candidate second colour).

**Public website** (fleetranger.org): the landing page, Pricing, About, the legal texts and the documentation for users and self-hosters (2026-11-20) are on GitHub Pages. Release images are on ghcr.io from v0.20.1.

Everyone is a user, with roles in groups (and Admin on the whole organisation) and an optional login; admins manage users, groups and equipment in the web app. Sessions are the start page; the logbook of all flights is under "Flights", which sets the pilot, group and session of flights in batches. Uploaded and imported flights join a session by themselves (per pilot, or controller when there is no pilot, and group, however late they come in); the rest are grouped by hand or from suggested sessions to review. The remote controller app runs on a DJI RC Pro Enterprise: it pairs with a code from the web app, asks who's flying and for which group, opens DJI Pilot 2 and uploads the finished logs the server lacks. The audit log waits until there is a working version of the app.

## Phase 1: backend skeleton

- [x] Repository, license, docs
- [x] axum app with config, logging and a health endpoint
- [x] PostgreSQL with migrations
- [x] Docker image, cross-built for x86_64
- [x] Compose stack and image shipping script
- [x] Deployed to the first install, with no public route yet

## Phase 2: ingest

- [x] Vendored dji-log-parser with fixes
- [~] Import existing raw logs from disk (works locally; not yet on the server)
- [x] DJI keychain requests, recorded per log
- [x] Parse into flights: times, time in air, distance, track, drone/controller/battery serials
- [ ] Re-processing of all logs after parser changes
- [x] Parse each log in a child process with memory and time limits (user, 2026-11-13): a log that runs the parser out of memory or into a stack overflow fails on its own, instead of taking down the backend and its API and being retried every 5 minutes
- [x] Stream uploads to disk while hashing them (user, 2026-11-13): a log was held in memory whole, so a few large uploads at once could run a small server out of memory

## Phase 3: sessions

- [x] Automatic grouping by time gap
- [x] Assigning a pilot per session (sets it on all its flights)
- [x] Splitting and merging sessions (moving a flight is splitting it off and merging)
- [x] Only new flights join sessions by themselves; the rest by hand: new session, add to session, flights without session
- [x] Suggested sessions to review (one by one; making all of them at once only if it turns out to be needed)
- [x] Comments on sessions, and deleting a session explicitly
- [x] The cards' arrows skip weeks and months without sessions and stop at the ends (user, 2026-11-18)
- [x] An overview of flights like the sessions' (user, 2026-11-18): Cards by default, a week or month beside a map of their tracks, a flight opening in their place with arrows through the flights; the table second, Suggestions behind the Without session filter
- [x] Areas an optional feature (user, 2026-11-18): a setting on Administration, off for new organisations (migration 0036)
- [ ] Rethink the open session's layout (user, 2026-10-25): long comments under the facts push the flights table down, and pointing at a flight in the table, which brings it out on the map, happens with the map scrolled out of view

## Phase 4: login and access

- [x] OIDC login (Google), server-side sessions (not yet deployed)
- [x] Users (with roles and an optional login), groups, devices (managed by admins; drones and controllers registered from logs)
- [x] Policy module and access rules (flight visibility, setting a flight's pilot, moving flights)
- [x] Impersonation: an admin acts as another user, for support, with a banner on every page
- [ ] Audit log

## Phase 5: web

- [x] Design system foundation: tokens, fonts, UI shell, 2x Grid, first components, theme setting
- [x] Page layout: Gray 10 for light mode, a dark shell with the side nav rail, page header without the band
- [x] Logbook (paging, sorting, pilot and group, batch actions to set them)
- [x] Flight detail with map
- [x] Session overview (list, and a page with all tracks on one map)
- [x] Admin pages: users, groups, equipment
- [x] Archiving flights, with an "Archived" filter to see and restore them
- [x] Push log processing and pairing status to the browser with server-sent events, instead of polling, for a snappier interface

## Phase 6: remote controller app

- [x] App skeleton: Kotlin, Compose with our own Carbon components (light only), built in a pinned Docker image
- [x] Pilot picker with the install's pilots, kept for working offline, last pilot as the default, with "Not in the list"
- [x] Launching DJI Pilot 2
- [x] Syncing finished logs over approved Wi-Fi networks, any Wi-Fi or any connection
- [x] Uploading only the logs the server lacks (asked by hash before uploading)
- [x] Pairing: linking a (new) controller to the organisation, for whoever may pair in a group, with unpairing and the download page
- [x] Pairing with a code created in the web app and typed into the controller, replacing the approval flow
- [~] Onboarding asks which logs to upload (all, or from a date that starts at today, with the number of logs each covers); today's until chosen
- [x] Stays in landscape when the controller is turned
- [x] Error reports from the controller app to the error tracker its server names (`FLEETRANGER_ERROR_REPORTS`, Sentry SDK, Bugsink on the hosted service), tagged with the controller's id; notices on the main screen when the app can't get at the flight logs, with Search controller and the server's support address (`FLEETRANGER_SUPPORT_EMAIL`) (2026-11-20)
- [x] Controller app on Android 11 and later, as on the RC Plus 2: one log folder chosen in Android's folder picker, with a dialog for a chosen folder without logs; Android 10 unchanged (2026-12-06). Not yet tried on an Android 10 controller
- [x] An upload counts as the controller that sent it, whatever serial DJI wrote in the log (the RC Plus 2 writes another); flights and controllers stored before are corrected by migrations 0038 and 0039 (2026-12-06)

## Groups and roles

Each package leaves a working app with its tests passing. Groups are added beside teams first and filled from them; the code moves over package by package, and teams and holders are dropped only at the end. Each package also removes the rules in architecture.md it replaces.

- [x] 1. Docs: the decisions in architecture.md, these packages
- [x] 2. Schema proposal and first migration: groups, memberships with roles, organisation-wide roles and a group on flights, sessions, drones and controllers, filled from teams (the final SQL approved by the user)
- [x] 3. Permission checks: permissions and built-in roles in code, the check and the list filter, on the new tables, with today's behaviour (the access tests unchanged)
- [x] 4. Flights and sessions: pilot and group independent, the queue, a session's owner and the checks on every session that changes
- [x] 5. Equipment: seen through its flights, figures over all flights, pairing into a group, holders out
- [x] 6. Web admin pages: groups with their members and roles, organisation-wide roles (Carbon expert before and after)
- [x] 7. Web app elsewhere, together with MCP (user's choice, 2026-10-23): groups instead of teams, pilot lists, a session's owner, moving flights and sessions; MCP with the user's own access, read only
- [x] 8. Controller app: the group after the pilot, with "Other group"; older apps' flights go to the queue; the controller API versioned (v1)
- [x] The organisation as the top group in the UI (user's decisions, 2026-10-23; see "Groups" in architecture.md): Users as its member list, first in Groups, first on a user's page, "Organisation" for what has no group
- [x] 10. Final migration: teams, `users.role` and holders dropped (migration 0020; the server has no all-flights user, so the fill gives nobody Editor by that rule)
- [x] Release v0.7.0 and android-v0.4.0 (2026-10-24): server and app together, with the UI changes the move from teams to groups needs; fine-tuning waits until after it (user, 2026-10-24). The update from android-v0.3.0 was tested with the release candidate through dev.fleetranger.org
- [ ] After the release, UI fine-tuning (user, 2026-10-24) left from the Carbon review of the admin pages: Delete and Archive on phones, the "Show archived" toggle in other lists; the drone, controller and battery pages edit their own fields in a dialog from the page header, as Users and Groups do. From the review of the web app's groups: the phone batch bar cuts off its count ("2 flights sel…", while Carbon says the bar always shows it), and the carbon-expert's own suggestions (archive last in the flights' overflow menu after a divider, a select or a pencil for the group on the suggestion page)
- [ ] After the release, controller app tuning (user, 2026-10-23), the carbon-expert's own suggestions: make the group on the pilot tile stand out more, the wide gutter in the lists
- [x] Always a group (user's decisions, 2026-11-11; see "Groups and roles" in architecture.md): everything in a group, starting with "General"; only Admin on the whole organisation; groups out of sight while there is one; unsorted uploads to the controller's group; `import --group` with several groups (migration 0025). `/api/v1/me` lost `app_roles.organisation`
- [x] Always a group, at the deploy: compared the users' permissions before and after migration 0025 on the first organisation's server (2026-11-12): identical, nothing missing
- [ ] Remove the unversioned controller endpoints (and android-v0.3.0's pilot list in `pairing::db`) once Equipment shows no controller with android-v0.3.0

## Public website (fleetranger.org)

- [x] Landing page: what FleetRanger does, for whom, self-hosted, source and contact
- [x] Static build reusing the web app's components
- [~] Hosting on GitHub Pages, built by a GitHub Action from main
- [x] Documentation pages from Markdown in `website/docs/` (2026-11-20)
- [x] Pricing and About pages, Log in to the hosted service, a shorter landing page, open source, not open contribution (2026-11-20)
- [x] User documentation: Getting started, the controller app, a page per part of the web app, with screenshots
- [x] Self-hosting documentation: requirements, install, configuration, the controller app, updates and backups
- [x] Release images published to ghcr.io by GitHub Actions on every vX.Y.Z tag, pulled by every server, ours too (`ship-image.sh` removed)
- [ ] Self-hosting documentation tried on a fresh server
- [ ] A way to keep the documentation current (user, 2026-11-20: later)

## MCP (AI assistants)

- [x] Read-only summary tools at `/mcp`, off unless the install switches it on
- [~] OAuth, so assistants in claude.ai and others can connect: consent page and connected apps work locally; security review in progress
- [ ] nginx routes `/mcp` to the backend too

## Areas

- [x] Schema: areas, and time and distance per flight and area
- [x] Admin page: drawing areas on the map with snapping, clipped on save
- [x] Time and distance per area for every flight, recomputed when areas change
- [x] Areas on the flight and session pages, filters in the lists, seconds per area in MCP
- [x] Redesign: one polygon per area, a list beside the map with Mapbox-style drawing tools, one Areas fact instead of a table
- [x] Carbon review of the areas UI (open: a "Discard changes?" question when cancelling a changed drawing; no keyboard alternative for drawing, see design-system.md)

## Batteries

- [x] Parser: static battery information in version 14 logs
- [x] Schema: batteries, and what each flight's log says about its battery
- [x] Equipment › Batteries, and a page per battery with its capacity over time (Carbon Charts) and flights
- [x] Carbon review of the battery UI
- [x] Parser: charge and cell records with an extra byte after the index (checked on all 3,611 logs of the first organisation)
- [x] A flight's page links its battery
- [x] Release v0.5.0: the migration reprocessed every log once, with the stored DJI keys
- [x] Compression: scripts and styles turned out to be compressed already; nginx now also gzips JSON

## Apps and the public API

See "Apps" and "Public API" in [architecture.md](architecture.md).

- [x] Public API v1 (2026-10-25): read-only, behind `FLEETRANGER_API`, its reference generated at `/api/v1/openapi.json`; OAuth's scopes per resource, and an app must name the resource. Reviewed, and the real OAuth flow run on dev. Released in v0.10.0.
- [x] Apps added by admins on an admin page (2026-10-25): name and return addresses, the client ID to copy from the app's page, no consent screen; deleting an app ends its users' access
- [ ] An app's item in the navigation
- [x] App roles (2026-10-26): typed in on the Apps page, given in the users and groups dialogs, in `/me` as `app_roles`; `/groups` also lists the groups they cover. Released in v0.11.0
- [ ] The user's permissions in `/me` in the scopes' terms
- [ ] Permissions brought in line with the API's scopes, with a summary level for people
- [ ] Example answers in the API's reference
- [x] Area boundaries for apps (2026-10-26): `areas:read` and `expand=geometry` on `/areas`, which lists all areas
- [x] Flight tracks for apps (2026-11-27): `flights:read`, `expand=track` on flights and `flights.track` on sessions (10 a page); the MCP asks for the API's scopes instead of its own `flights:read`

## Multi-tenancy

One install serving several organisations, for a hosted service where FleetRanger can be tried without a server (see "Deployment" in [architecture.md](architecture.md)). One branch, a commit per step:

- [x] Schema: organisations, an organisation on every row, row-level security, keys and uniqueness per organisation; existing data in one organisation (SQL to be approved first)
- [x] Backend: each request uses a connection of its organisation (`Db`, as `fleetranger_app`); log processing per log; controller, API and MCP tokens carry their organisation
- [x] Command-line tool: create an organisation with its settings and first admin, change its settings; the settings leave the environment
- [x] Web app: an organisation switcher for logins in several organisations
- [x] Administration page: admins change their organisation's name and settings (General), with Apps as its second tab (2026-11-13; migration 0028)
- [x] Tests that no organisation reads or changes another's data, in the database (every table, as `fleetranger_app`), at sign-in and in the processing status
- [x] Afterwards: raw logs on S3, optionally (`FLEETRANGER_S3_BUCKET`), for the free trial; Garage on dev
- [x] Deleting an organisation with everything in it, at once: `fleetranger delete-organisation` and the Administration page (2026-11-13), only where `FLEETRANGER_MULTI_TENANT=on` allows several; a fresh install starts without organisations (migration 0029)
- [x] Self-service sign-up for a free tier on the hosted service (`FLEETRANGER_SIGNUP=on`): Google, then naming the organisation; a cap with a waiting list (migration 0030), and only the waiting list while full; one organisation per admin; existing accounts get the same form with their organisations; choosing an organisation after logging in when there are several (2026-11-16)
- [x] A login session belongs to the person, with an organisation once chosen (2026-11-16; migration 0031): someone in several organisations is in none until they choose
- [x] Invitations: a login is tied to an organisation only once the person accepts; an organisation always keeps an Admin who has logged in (user, 2026-11-16; before launch; see "Invitations before launch" in [architecture.md](architecture.md))
- [x] Free-tier limits: a plan per organisation (migration 0033), 2 logins and 2 controllers on the free one (2026-11-17)
- [x] Terms of use, privacy policy and processing agreement for the hosted service, as pages of the website (2026-11-18; see "Public website" in [architecture.md](architecture.md))
- [x] `deploy/compose.yaml` passes the sign-up settings to the backend (`FLEETRANGER_SIGNUP`, its cap, `FLEETRANGER_TERMS_URL`, `FLEETRANGER_PRIVACY_URL`), so an install can switch sign-up on

## Before production use

- [x] Backups: PostgreSQL dumps and raw logs
- [ ] Restrict development access to servers: a deploy user without sudo, or no access at all
- [ ] External secrets (DJI app key, OIDC client secret) only in a vault that developers can't decrypt

## Later

- Figures recorded per session, right after flying (such as custom fields)
- Sharing flights, also outside the organisation
- Invite links for accounts
- Link media
- Tooltips without JavaScript: the current ones let a fast-moving cursor select their text (user, 2026-11-11)
- Random (UUIDv4) ids for rows users see, instead of UUIDv7, which reveals when a row was created (user, 2026-11-12)
- The web image on distroless Node: about 150 MB instead of 378, mostly Debian and npm it doesn't use (parked by the user, 2026-11-13)
- Prune the tests to those that prevent future mistakes (user, 2026-11-13)
- Revise the whole code base against Chrome's modern web guidance, https://developer.chrome.com/docs/modern-web-guidance (user, 2026-11-16)
- A login's email follows its Google account: once tied, the email is only a label and goes stale when the Google address changes; update it at login, or show admins the new address with "Use this address" (skipped when another login there has it) (user, 2026-11-16: not important for now)
- Dialogs show a loading state on their primary button while they work (Carbon, Modal "Loading"; from the review of deleting an organisation, 2026-11-13); needs a loading icon that shows on a coloured button
- A download of flight summaries (CSV) from the flights list, with its filters, so an admin can hand a pilot their flights as a file; possibly a download of raw logs for admins, which would change "raw logs are not exposed" (user, 2026-11-17: nothing before launch, built when an organisation first needs it)

## Open questions


- Where figures recorded per session live: custom fields in FleetRanger, or elsewhere. Postponed (user, 2026-10-25): apps start without them.
