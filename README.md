# Keybind Coup — Mod Specification

**Mod ID:** `keybind-coup`
**Working title:** Keybind Coup
**Platform:** Fabric (Minecraft 26.3, Java 25)
**Status:** Draft v1.0
**Author:** arcade2885

---

## 1. Summary

Keybind Coup is a social/chaos mod for multiplayer Minecraft. On a fixed interval,
the server opens a **vote**: every player is offered a small set of candidate
**keybind changes** (e.g. "Sneak → Q", "Attack → Space"), and the option with the
most votes is applied **globally** to every player on the server for the rest of
the round. Then the old bindings are restored and the cycle repeats.

The fun comes from the shared consequence: everyone lives with the same scrambled
controls, and everyone gets a say in which scramble wins.

> **Interpretation note:** "global keybind change" here means *one identical
> remapping forced on all players at once*, decided by a server-wide vote. It does
> **not** mean a keybind whose action is broadcast to the server. If that is what
> you meant, see §18 Open Questions before implementation.

---

## 2. Goals

- A fully automatic, low-maintenance loop: timer → nominations → vote → apply →
  restore → repeat.
- One shared, server-authoritative outcome per round. No per-player divergence.
- Voting that is quick (≤ 30 s), readable in chat and in a small GUI, and works
  without voice chat.
- Safe by default: never brick a client, never leave a player unable to open
  their inventory or menu, always restorable.
- Works on a dedicated server with vanilla clients **plus** the mod (see §7 for the
  client requirement), and degrades gracefully otherwise.
- Configurable and datapack-friendly enough for server owners to theme the pool.

## 3. Non-Goals

- Anti-cheat or competitive fairness. This mod is meant for friends/servers who
  opt in to chaos.
- Remapping *modded* keybinds that are not in the configured pool.
- Cross-version compatibility beyond the declared Fabric/MC version.
- A web dashboard, Discord integration, or economy hooks (possible later, out of
  scope for v1).
- Forcing keybinds on clients that do not have the mod installed.

---

## 4. Definitions

| Term | Meaning |
|---|---|
| **Round** | One full cycle: nomination → vote → apply → restore. |
| **Interval** | Wall-clock time between the *start* of one round and the start of the next, measured in ticks while the server is running. |
| **Proposal** | A single candidate keybind mutation, e.g. `sneak:key.keyboard.q`. |
| **Ballot** | The set of proposals presented to players in a given round (default 3). |
| **Global binding** | The mapping from a vanilla action to a physical key that all clients are told to use for the round. |
| **Restore point** | The snapshot of each client's original bindings, used to undo the round. |
| **Quorum** | Minimum number of votes required before a result is valid. |
| **Pool** | The configured list of actions and allowed keys from which proposals are drawn or built. |

---

## 5. Core Loop

```
IDLE ──timer──▶ NOMINATION ──ballot ready──▶ VOTING ──timer/early close──▶ RESOLVE
  ▲                                                                          │
  └──────────────── RESTORE ◀── round duration elapses ◀── ACTIVE ◀──────────┘
```

1. **IDLE** — server running, counting down to the next round.
2. **NOMINATION** (default 5 s) — the server generates the ballot (§6). Players
   may submit a preferred proposal if `allow-player-proposals` is on; otherwise
   the ballot is drawn from the pool. This phase can be zero-length.
3. **VOTING** (default 20 s, capped) — players cast exactly one vote. Votes can be
   changed until the phase closes. Early close when every eligible player has
   voted or when `early-close` is enabled and a strict majority is reached.
4. **RESOLVE** (instant) — tally, apply tie rules (§8), announce the winner.
5. **ACTIVE** (default 120 s) — the winning remap is live on all clients. A
   countdown is shown on the action bar / HUD.
6. **RESTORE** (instant) — all clients revert to their restore point, then the
   next round is scheduled.

If the round has no valid result (no quorum, all abstain, no proposal), the loop
returns to IDLE without changing anything.

---

## 6. Ballot Generation

Each round produces a ballot of `ballot-size` (default 3) proposals. A proposal
is a **mutation** of one or more bindings:

| Proposal type | Example | Notes |
|---|---|---|
| `REBIND` | `sneak → Q` | Most common. |
| `SWAP` | `sneak ↔ sprint` | Two actions exchange keys. |
| `ROTATE` | `forward → left → back → right → forward` | N actions, N keys, circular. |
| `UNBIND` | `jump → unbound` | Disabled by default (`allow-unbind=false`). |

Rules for a valid ballot:

- Proposals in the same ballot must be **distinct** after normalization.
- At least one proposal must be a `REBIND` or `SWAP` unless the pool is restricted
  to a single type.
- No proposal may bind an action to a key already used by another action in the
  same resulting state, unless the mutation explicitly swaps them. Conflicts are
  resolved by unbinding the loser (see §9), and the UI must warn about it.
- Proposals must not reference actions or keys in the blacklist (§10).
- Generation is seeded from the world seed + round number so server restarts do
  not reroll a pending ballot (the seed and round counter are persisted).

**Pool format (JSON, datapack-loadable):**

```json
{
  "actions": [
    { "id": "key.jump",       "label": "Jump" },
    { "id": "key.sneak",      "label": "Sneak" },
    { "id": "key.attack",     "label": "Attack" },
    { "id": "key.use",        "label": "Use Item" },
    { "id": "key.drop",       "label": "Drop Item" },
    { "id": "key.inventory",  "label": "Inventory" }
  ],
  "keys": [
    "key.keyboard.q", "key.keyboard.e", "key.keyboard.f",
    "key.keyboard.z", "key.keyboard.x", "key.keyboard.c",
    "key.keyboard.space", "key.keyboard.left.shift", "key.mouse.right"
  ],
  "weights": { "key.jump": 3, "key.attack": 2 }
}
```

Servers can override this with a data pack at
`data/keybind-coup/keybind_coup/pool.json`, and a world-specific copy in
`saves/<world>/keybind-coup/pool.json`.

---

## 7. Client Requirement & Sync

Keybindings live on the client, so the mod must be **installed on both sides** for
remapping to work. The server is authoritative for timing and results; the client
is authoritative for its own `options.txt`-level binding state.

- A vanilla client without the mod joins fine and is **counted as ineligible** for
  voting and is never remapped. The server announces this clearly:
  `Keybind Coup: 2 players are running a vanilla client and will not be affected.`
- Clients with a mismatched mod protocol version are also treated as vanilla.
- Server → client messages carry the round ID, ballot, display strings, and the
  winning mutation. Client → server messages carry `vote(roundId, proposalId)` and
  `ack(roundId, applied | failed)`.
- The server keeps a per-player ack. A client that fails to apply a mutation is
  reported to ops and excluded from the round's effect (its bindings are left
  untouched).

**Why both sides:** Fabric's keybind API is client-only; there is no vanilla
server-side mechanism to change input, and writing to a client's `options.txt`
from the server would be a security violation and is out of scope.

### 7.1 No dedicated server: singleplayer and "Open to LAN"

A dedicated server is **not required**. The mod must run correctly against
Minecraft's **integrated server**, which is what hosts a singleplayer world and
what "Open to LAN" exposes.

- All server-side logic lives in the `main` source set and uses only
  `MinecraftServer` APIs, so it runs unchanged on an integrated server. Do not
  reference client classes from `main`.
- The host is both the server and a player: it votes, and it is remapped like
  everyone else.
- Commands need cheats. Either create the world with cheats on, or enable
  **Allow Cheats** in the "Open to LAN" screen. Without cheats only `/coup vote`
  and `/coup abstain` are needed during normal play — admin commands
  (`start`, `stop`, `revert`, `config`) are optional for a friends' LAN world.
- Timer semantics: use server ticks, as specified in §5. A LAN world does not
  pause when the host opens the pause menu (multiplayer keeps the integrated
  server running), so rounds continue. A solo world pauses, and the timer pauses
  with it — which is the desired behaviour.
- `restore-on-disconnect=true` matters more here: when the host quits, the world
  unloads and all clients are disconnected. On the next load, the previous round
  is cancelled and every client is told to restore (§11).
- Configure `min-players: 2` (new, default `1`) so a solo world does not start
  pointless rounds.
- Networking is plain Fabric `CustomPayload` over the LAN connection; no ports,
  config, or forwarding are involved beyond Minecraft's own LAN port.
- Discovery works via **Multiplayer → LAN** on the same subnet. Over a VPN or
  tunnel (Tailscale, ZeroTier, Radmin, etc.) automatic discovery often fails
  across subnets; players should **Direct Connect** to the host's VPN IP and the
  LAN port shown in chat (`Local game hosted on port 54321`).
- The host must keep the world open for rounds to be visible. If the host leaves,
  the LAN session ends; this is a limitation of LAN hosting, not of the mod.
- Version rules from §7 still apply: every player needs the same mod build, and
  vanilla clients can join but are not counted or remapped.

### 7.2 Testing without a dedicated server

Use two client instances (the existing `clienta` / `client2` run configs) and
have one **Open to LAN**, then direct-connect the other to the reported port. This
exercises the integrated-server path, which is the one most players will use.

### 7.3 Essential Mod hosting

Essential's world hosting is another way to expose an integrated server. It does
not change the mod's architecture: Keybind Coup still detects the integrated
server, schedules rounds on server ticks, and exchanges custom payloads with
modded clients. The differences are operational:

- **Everyone installs both mods.** Host and every friend need Essential *and*
  Keybind Coup, on matching Minecraft, Fabric loader, and mod versions. Joining
  through Essential's friends list does not bypass the client requirement; a
  friend without Keybind Coup is treated as a vanilla client (§7).
- **Cheats still gate admin commands.** Essential does not add a cheats toggle.
  If the world was created without cheats, `/coup start|stop|config` are
  unavailable to the host until cheats are enabled. Voting with `/coup vote` does
  not need cheats, so the core loop works regardless. Recommended: create the
  world with cheats on, or expose it once via Open to LAN with **Allow Cheats**.
- **Custom payloads should pass through**, but verify early with the `hello`
  payload. Essential relays the play channel; if a future version filters unknown
  channels, the fallback is to carry the winning mutation in a chat message (the
  same mechanism §18 option 1 describes). Keep payloads small and version-gated.
- **Essential's keybindings are yielded, not walled off.** They are not pool
  targets, but their keys are not reserved either. If a proposal claims an
  Essential key, that binding is unbound for the round only and restored at
  `RESTORE` (§10.4). Essential is never permanently changed, and its keys never
  make a ballot option unusable.
- **Mod-set mismatch warnings.** Essential may warn or refuse when the host's and
  guest's mod sets differ. Keep the Keybind Coup jar identical on all sides; do
  not ship a dev build of a different protocol version.
- **Host lifecycle is unchanged.** The host must stay in the world. If the host
  quits, everyone disconnects and the round is restored on the next load (§7.1).
- **No IP, port, or firewall setup.** Essential handles the connection; nothing in
  the mod needs a public address.

---

## 8. Voting Rules

- One vote per eligible player per round, identified by UUID.
- **Tie handling** (configurable `tie-break`):
  - `random` (default, seeded by the round seed so it is reproducible),
  - `oldest-proposal` (first generated),
  - `runoff` (a second 10 s vote between tied options),
  - `no-change` (void the round).
- **Quorum:** default `ceil(eligible / 2)`; a round below quorum is void.
- **Plurality** by default; `majority` requires > 50 % of cast votes, otherwise a
  runoff or void per config.
- **Abstain** is an explicit third option shown alongside the proposals and is
  counted separately. Abstain does not count toward quorum.
- Live tallies are hidden until a player votes; after voting they see percentages
  (configurable `show-live-results=true`).
- Chat is the primary surface:
  ```
  ┌ Keybind Coup ─ Round 7 ─ vote with /coup vote <1|2|3> ─ 20s
  │ 1. Sneak → Q
  │ 2. Attack → Space
  │ 3. Swap Sneak ↔ Sprint
  └ /coup vote 1  ·  /coup abstain
  ```

### 8.1 Voting algorithm

**Eligibility is snapshotted at `round_begin`.** The eligible set is every online
player running a compatible Keybind Coup client. It is fixed for the round: a
player who joins during voting is eligible from the *next* round, and a player who
disconnects does not shrink the denominator (their vote, if already cast,
still counts).

**One ballot action per player:** `VOTE(index)` or `ABSTAIN`. A player may change
it any number of times until the phase closes; the **last valid action wins**.

**Server-side validation.** A `vote` payload is accepted only if:

1. `roundId` matches the current round and the phase is `VOTING`;
2. the sender's UUID is in the eligible snapshot;
3. `index` is within the current ballot (or is `ABSTAIN`);
4. the per-player rate limit (5/s) is not exceeded.

Rejected votes are dropped silently; the reason is logged at debug level only.
Clients that time out or desync are never told how to "fix" their vote.

**Tally at close.**

```
cast      = valid non-abstain actions (one per player)
abstain   = valid abstain actions
quorum    = ceil(eligible * quorum-fraction)      # default fraction 0.5
if cast < quorum:                 void the round, no mutation
counts[i] = number of actions for ballot[i]
winner    = argmax(counts)
if unique:                        apply winner
else:                             resolve tie per §8.2
```

**Early close.** Voting ends immediately when every eligible player has acted
(vote or abstain), or when `early-close=true` and one proposal has an
unreachable strict majority of the eligible set. The deadline always ends the
phase otherwise.

**Result announcement** is the same for every player: winner, the mutation text,
and optionally the final counts. Individual votes are **never** broadcast, logged
to chat, or exposed through the API; the tally is aggregate only.

### 8.2 Ties and runoffs

- `random`: winner picked from the tied set using the persisted round seed, so a
  restart does not reroll the result.
- `oldest-proposal`: the tied proposal with the lowest ballot index.
- `no-change`: void the round.
- `runoff`: open a second `VOTING` phase of `runoff-seconds` (default 10) on the
  tied proposals only. Voters may change their runoff vote; abstains carry over.
  If the runoff is still tied, fall back to `tie-break-after-runoff` (default
  `random`; may be `no-change`).

A round with zero proposals, zero eligible players, or `eligible < min-players`
is never started and does not consume the timer.

### 8.3 Edge cases

| Situation | Behaviour |
|---|---|
| Player joins mid-vote | Not eligible this round; gets the next ballot. |
| Player leaves after voting | Vote stays and counts; denominator is unchanged. |
| Player leaves before voting | Round proceeds; quorum may fail and void it. |
| Player reconnects | Vote is keyed by UUID and preserved. |
| Duplicate or replayed packet | Same `(roundId, UUID)` slot; last valid action wins. |
| Vote after deadline | Dropped; UI shows "voting closed" if the player tries. |
| Client without the mod | Not eligible, not counted, not remapped. |
| Server stops mid-vote | Round is cancelled on next start (§11); no mutation is applied. |
| Singleplayer / LAN host | Votes like any player; no cheats needed to vote. |

### 8.4 How players actually vote

Voting is **text-based and click-based in chat**; there is no required menu, so it
works while walking, flying, or mid-fight. The open-chat key is protected and GUI
clicks are unaffected by keybind scrambling (§10).

1. The round starts with one chat message per player (and a HUD countdown):

   ```
   ┌ Keybind Coup — Round 7 — 20s
   │ [1] Sneak → Q
   │ [2] Attack → Space
   │ [3] Swap Sneak ↔ Sprint
   │ [Abstain]  [Show ballot]
   └ /coup vote <1|2|3>
   ```

   The `[1] [2] [3]` labels are clickable `run_command` buttons that run
   `/coup vote <n>`; `[Show ballot]` reproduces the message at any time.
2. A player either **clicks a number**, types `/coup vote 2`, or types
   `/coup abstain`. `/coup vote` with no argument reprints the ballot and shows
   their current choice.
3. Confirmation goes to that player only:
   `Vote recorded: 2. Attack → Space. You can change it until voting closes.`
4. If `show-live-results` is on, they now see percentages; clicking another option
   replaces their vote (last valid action wins).
5. At close: `Voting closed. Winner: 2. Attack → Space (3 of 5 votes).`
6. Clicking after close returns `Voting is closed for this round.`

Tab completion after `/coup vote ` lists only valid indices for the current
ballot, so nobody needs to remember the numbers. Vanilla clients can read the
ballot and click, but get `Keybind Coup is not installed on your client` and are
not counted.

No item, GUI, or confirmation dialog is involved, which is deliberate: the vote
must remain usable while the player's movement keys are scrambled.

---

## 9. Applying a Mutation

### 9.1 Restore point

Before applying anything, the client snapshots the current `KeyBinding` map for
**all** bindings it can see (vanilla + other mods) into memory and, on disk, to
`config/keybind-coup/restore-<uuid>.json`. The server also stores the winning
mutation so it can re-issue it after a client reconnect.

### 9.2 Conflict resolution

Applying a mapping may collide with an existing binding. Resolution order:

1. If the mutation is a `SWAP`/`ROTATE`, apply atomically as a cycle.
2. Else if the target key is already bound to another action, that action is
   **unbound** for the round and restored afterwards. Three exceptions:
   - **protected** bindings (§10.1) are never unbound; the proposal is invalid at
     generation time;
   - **yieldable** bindings (§10.4) are unbound for the round and restored, like a
     normal conflict, but they never block generation;
   - **inventory** may be displaced only if the proposal also gives it a new key;
     otherwise the proposal is rejected (§10.3).
3. Never silently overwrite `key.keyboard.escape`, `key.keyboard.f3`, or any
   key-combo reserved by the game.
4. A physical key held by a protected binding is **reserved for the round**: the
   ballot generator must not use it as a destination. This keeps the virtual
   keyboard shortcut from being stolen or duplicated. Yieldable keys are *not*
   reserved; they are yielded on demand.

The client shows a toast: `Sneak is now Q. Sprint was unbound for this round.`

### 9.3 Applying at the input layer

- Use an access widener or a small mixin to make `KeyBinding.key` writable, then
  update the live `KeyBinding` map and the `options.txt` entry in memory.
- Do **not** write `options.txt` immediately; persist only the restore point and
  the active mutation. The file is written on `RESTORE` only if the client
  enabled `persist-changes` (default off).
- Re-run `KeyBinding.updateKeysByCode()` (or the 26.3 equivalent) after mutation
  so immediate input reflects the change.
- The "Keybinds" options screen must show the forced mapping with a lock icon and
  a tooltip: `Set by Keybind Coup until the round ends`.

### 9.4 Restoring

On `RESTORE` (server command or round end), the client restores every binding from
its restore point, re-syncs input, and deletes the restore file. Restoration is
idempotent and runs on:
round end, `/coup revert`, world unload, client disconnect (if
`restore-on-disconnect=true`), and mod unload.

---

## 10. Safety & Blacklist

Protection has three layers. A binding is **protected** when it is on the action
list, matches a protected mod prefix, or is reachable through a reserved key.
Bindings can also be **yieldable** (§10.4), which sits between protected and
normal.

### 10.1 Layer 1 — actions that are never targets

| Binding | Why |
|---|---|
| `key.pause` (Esc) | Must always open the pause menu. |
| `key.chat` (T) | Voting and the keyboard command depend on chat. |
| `key.command` (`/`) | Same; also the `/coup` entry point. |
| `key.screenshot` (F2), `key.togglePerspective` (F5), `key.fullscreen` (F11) | Utility keys should not be scrambled or shadowed. |
| `key.keybind-coup.virtual_keyboard` | Keeping the explanation reachable. |

Any binding whose translation key starts with a configured prefix
(`blacklist-mod-prefixes`, default `["key.keybind-coup."]`) is treated as
protected, so other UI mods can be added without a code change.

`key.inventory` is deliberately **not** protected: it is a normal pool target.
It is still covered by the reachability invariant in §10.3, so a round can move
it (e.g. `Inventory → Q`) but can never leave it unbound or unreachable.

### 10.2 Layer 2 — keys that are never destinations

- `Escape`, `F1`, `F2`, `F3`, `F5`, `F11` by default; the list is configured via
  `blacklist-keys` and clamps to the current version's real key codes.
- The **current physical key of every protected binding**, recomputed each round:
  if chat is on `T`, no proposal may move another action onto `T`. This prevents
  duplicate bindings and prevents a protected action from being shadowed.
- Reservations are therefore **per client**, and clients can rebind chat or the
  keyboard shortcut. Each client reports its reserved key codes in the `hello`
  payload on join (§14); the server takes the **union across eligible clients** at
  `round_begin` and excludes that union from the pool. A player who has chat on
  `Enter` reserves `Enter`, not `T`, for that round.
- Keys held by **yieldable** bindings are *not* reserved: a proposal may claim
  them, and the yieldable binding is unbound for the round (§10.4).
- A physical key reserved this way is returned to the pool as soon as the binding
  is cleared or the protection is removed.
- Modifier-only targets (`SHIFT`, `CTRL`, `ALT`, `SUPER` alone) are rejected.

### 10.3 Layer 3 — invariants checked after every generated ballot

- `key.pause`, `key.inventory`, `key.chat`, and `key.command` must each remain
  reachable and distinct; otherwise the proposal is rejected. For inventory this
  means it can be *moved*, but no mutation may unbind it, and a conflict may not
  free its key without giving it a new one.
- `allow-unbind` defaults to `false`, so no proposal may leave an action with no
  key.
- No mutation may produce an identical state to the current one.
- A conflict never unbinds a protected binding; it is skipped at generation time
  instead (§9.2). Yieldable bindings are unbound instead (§10.4).
- `unsafe-override=true` (operator opt-in, logged at startup) drops layers 1–3 for
  experimental servers. It is off by default and never enabled by the pool file.

### 10.4 Yieldable bindings — other mods (Essential)

A binding is **yieldable** when its translation key matches
`yieldable-mod-prefixes` (default `["key.essential."]`). Yieldable bindings are
*not* protected and *not* proposal targets; they behave as follows:

- Their physical keys are **not reserved**, so a proposal may use them.
- If a proposal claims a key held by a yieldable binding, that binding is
  **unbound for the round only** and restored from the snapshot at `RESTORE`.
  This is announced in the apply toast: `Essential menu (Right Shift) is disabled
  until the round ends.`
- They never block ballot generation, never cause a round to be voided, and never
  appear in the pool as actions.
- If a yieldable key is not claimed by the mutation, the binding is left alone.
- `yieldable-mode` controls the policy: `on-claim` (default) yields only when a
  proposal claims the key; `always` unbinds every yieldable binding for the whole
  ACTIVE phase; `off` treats them as ordinary bindings for conflict purposes
  (still not targets). `on-claim` is recommended because it avoids disabling
  Essential's UI when nothing needs its keys.
- They are still snapshotted and restored with everything else. If Essential is
  absent, the prefix matches nothing and the rule is a no-op.

This keeps Essential's hosting keys from acting as an invisible wall of
unavailable keys, without permanently breaking them.

Protected bindings are still **snapshotted and restored** like everything else;
protection only means "not a proposal target". Movement, jump, sneak, sprint,
attack, use, drop, hotbar slots, pick block, and perspective remain fair game.

---

## 11. Persistence

| Data | Location | Notes |
|---|---|---|
| Scheduler state, round counter, seed | `<world>/data/keybind_coup.dat` | `SavedData`; survives restart. |
| Active round + winner + acks | same file | Re-applied to reconnecting clients. |
| Player votes (per round) | same file, cleared after resolve | Not logged beyond current round. |
| Pool override | `data/keybind-coup/keybind_coup/pool.json` | Datapack. |
| Server config | `config/keybind-coup/server.json` | See §12. |
| Client restore point | `config/keybind-coup/restore-<uuid>.json` | Deleted after restore. |
| Client prefs | `config/keybind-coup/client.json` | HUD, sounds, auto-abstain. |

If the server stops mid-round, on next start the round is **cancelled**, clients
are told to restore, and the scheduler resumes from IDLE with a fresh countdown.

---

## 12. Configuration

`config/keybind-coup/server.json`:

```json
{
  "enabled": true,
  "min-players": 2,
  "interval-seconds": 300,
  "voting-seconds": 20,
  "nomination-seconds": 5,
  "active-seconds": 120,
  "ballot-size": 3,
  "quorum-fraction": 0.5,
  "majority": "plurality",
  "tie-break": "random",
  "tie-break-after-runoff": "random",
  "runoff-seconds": 10,
  "early-close": true,
  "allow-player-proposals": true,
  "allow-unbind": false,
  "unsafe-override": false,
  "restore-on-disconnect": true,
  "show-live-results": true,
  "announce-in-chat": true,
  "require-mod": false,
  "blacklist-actions": [
    "key.pause", "key.chat", "key.command",
    "key.screenshot", "key.togglePerspective", "key.fullscreen"
  ],
  "blacklist-keys": [
    "key.keyboard.escape", "key.keyboard.f1", "key.keyboard.f2",
    "key.keyboard.f3", "key.keyboard.f5", "key.keyboard.f11"
  ],
  "blacklist-mod-prefixes": ["key.keybind-coup."],
  "yieldable-mod-prefixes": ["key.essential."],
  "yieldable-mode": "on-claim"
}
```

`interval-seconds` is clamped to `[60, 86400]`. `require-mod=true` kicks or marks
vanilla clients instead of letting them spectate the round.

Client config (`client.json`): `hud-enabled`, `hud-position`, `sounds`,
`auto-abstain`, `persist-changes` (default `false`), `keyboard-mode`
(`toggle` \| `overlay` \| `off`, default `toggle`), `keyboard-show-original`
(default `true`), `keyboard-pressed-glow` (default `true`), and
`virtual-keyboard-key` (default `key.keyboard.k`, mirrored from the vanilla
controls screen).

All server values are also settable at runtime via `/coup config set <key> <value>`
(permission level 3) and `/coup config reload`.

---

## 13. Commands

All under `/coup` (aliases: `/keybindcoup`, `/kbc`).

| Command | Permission | Behaviour |
|---|---|---|
| `/coup vote [1..n]` | all | Cast or change a vote; no argument reprints the ballot and your current choice. |
| `/coup abstain` | all | Explicit abstain. |
| `/coup status` | all | Round number, phase, time left, your vote, current binding. |
| `/coup keyboard` | 0 | Open the virtual keyboard (modded clients only; inserts in vanilla). |
| `/coup timer start` | 2 | Start/resume the countdown and enable round scheduling. |
| `/coup timer stop` | 2 | Pause scheduling. An in-progress round still finishes and restores. |
| `/coup timer set <duration>` | 2 | Change the interval (see §13.1). |
| `/coup timer reset` | 2 | Restart the countdown at the full interval without changing it. |
| `/coup timer status` | all | Print interval, remaining time, and running/paused. |
| `/coup keys reset` | 2 | Restore every client's bindings now and cancel the active round. |
| `/coup keys reset <player>` | 2 | Restore one player only (useful for a broken client). |
| `/coup start` | 2 | Force a round now. |
| `/coup stop` | 2 | Cancel the current round and pause the scheduler. |
| `/coup skip` | 2 | Void the current round and reschedule. |
| `/coup revert` | 2 | Alias of `/coup keys reset`. |
| `/coup config get\|set\|reload` | 3 | Live configuration. |
| `/coup pool reload` | 3 | Reload the pool datapack. |
| `/coup history [n]` | 2 | Last `n` winners (default 5) from an in-memory ring buffer. |

### 13.1 Timer and reset semantics

**Duration format.** `<n>` is seconds; suffixes `s`, `m`, `h` are accepted and
combinable: `300`, `5m`, `1h30m`, `90s`. Clamped to `[60, 86400]` seconds. Invalid
input returns a usage error and changes nothing. Shorthand:
`/coup timer 5m` is equivalent to `/coup timer set 5m`.

**`timer start`**
- In IDLE: begins the countdown from the configured interval immediately.
- In any other phase: no effect on the current round; ensures the next one is
  scheduled.
- Idempotent: starting an already-running timer reports the remaining time.

**`timer stop`**
- Stops new rounds from starting. Does not interrupt the current round; an ACTIVE
  round still restores on schedule. Equivalent to `enabled=false` for the session
  (not persisted unless `timer stop --save` is given).

**`timer set <duration>`**
- Changes `interval-seconds` live and persists it to `server.json`.
- In IDLE: restarts the countdown using the new value.
- During a round: applies to the *next* interval, so it never truncates a vote.
- Does not start a paused timer.

**`timer reset`**
- In IDLE: restarts the countdown at the full (new) interval.
- During a round: schedules the next countdown from the full interval once the
  round ends.
- Does not change the interval and does not start a paused timer.

**`keys reset`**
- Sends `restore` to every connected modded client, cancels the active round, and
  clears its winner. The timer keeps its current mode; the next round starts on
  schedule.
- Idempotent: if no mutation is active, it still sends `restore` so a client with
  a stale restore point can recover, and reports `nothing to undo` to the caller.
- Targeted form restores one player; their ack is logged but other players are
  unaffected.

**Permissions in hosted worlds.** All level-2 commands require cheats. In a
singleplayer or Essential-hosted world created without cheats they are
unavailable; create the world with cheats on (§7.1, §7.3). Voting remains
available without cheats.

Chat feedback is localized and never spammy: one line on vote, one line per phase
change, one line on result, and a confirmation with the new remaining time after
any timer command.

---

## 14. Networking

Payloads (Fabric `CustomPayload`, versioned with a `protocol` int):

| Payload | Direction | Fields |
|---|---|---|
| `round_begin` | S→C | `roundId`, `ballot[]`, `deadlineMs`, labels |
| `round_state` | S→C | `phase`, `deadlineMs`, `yourVote` |
| `round_result` | S→C | `roundId`, `winnerId`, `mutation`, `tieBreak` |
| `apply_mutation` | S→C | `roundId`, `mutation`, `restoreToken` |
| `restore` | S→C | `roundId`, `reason` |
| `show_keyboard` | S→C | none (open the virtual keyboard screen) |
| `vote` | C→S | `roundId`, `proposalId` or `ABSTAIN` |
| `ack` | C→S | `roundId`, `applied` / `failed(reason)` |
| `hello` | C→S | `protocol`, `modVersion`, `reservedKeys[]` |

Rules: unknown fields ignored; unknown protocol → client treated as vanilla;
every S→C payload carries `roundId` so stale messages are dropped. Rate-limit
`vote` to 5/s per player; ignore votes outside VOTING.

---

## 15. UX Details

- **Chat**: colored header (`/coup vote` clickable), proposals as clickable
  `[Vote]` buttons, countdown in the header.
- **HUD**: compact widget top-right (below boss bar) with the winning mutation and
  remaining time; fades out after 5 s in IDLE.
- **Sounds**: soft `block.note_block.pling` on phase change; `ui.toast.challenge_complete`
  on result, unless `sounds=false`.
- **Toast**: on apply and on restore, with the affected binding and any unbinds.
- **Keybinds screen**: forced entries are locked with a tooltip explaining the
  round; clicking them opens a read-only explanation.
- **Accessibility**: all voting available via chat commands; proposal text uses
  key display names (e.g. "Q", "Right Mouse") not raw IDs; no reliance on color
  alone.

### 15.1 Virtual keyboard screen

A client-side screen that renders the **current** keybinds as an on-screen
keyboard, so players can see what a round actually did without opening vanilla
options.

**Opening it**

Access is layered so it never depends on a key the round could have moved:

1. **Automatic summary (primary).** On `apply_mutation` the client shows a compact
   8 s HUD card listing the changes, with the line `Type /coup keyboard or click
   [Show keyboard]` under it. Players learn the mapping without pressing anything.
2. **Clickable chat link (fallback).** The result message ends with
   `[Show keyboard]`. GUI clicks are processed by the screen layer, not by
   keybinds, so the link works even when every gameplay key has moved — including
   when LMB is rebound to something else.
3. **Command.** `/coup keyboard` (permission 0, no cheats). Works from chat, whose
   open key is protected (§10). This is the reliable manual path and the one to
   document.
4. **Keybind (shortcut).** `key.keybind-coup.virtual_keyboard`, default `K`,
   rebindable and clearable in vanilla controls. It is a convenience for repeat
   viewing, not the only way in, and may be left unbound.

The keybind and its physical key are both reserved: a proposal can neither
rebind it nor assign another action to `K` while it is in use (§9.2). If the
player clears the keybind, `K` returns to the pool.

- `/coup keyboard` replies with a `show_keyboard` payload to the requesting modded
  client; vanilla clients get a friendly "requires the mod" message. The round
  chat header also includes the link.
- Optional always-on compact overlay (`keyboard-mode: overlay`) — a 3-row
  mini-keyboard in a corner; off by default. `toggle` (default) opens the full
  screen; `off` disables both surfaces.
- Does not pause the world. Opening a `Screen` releases held keys
  (`KeyBinding.unpressAll`), so the player stops moving while it is open.

**What it shows**

- A compact ANSI/ISO 60 % layout: `1`–`0`, `Q`–`P`, `A`–`L`, `Z`–`M`, modifiers,
  Space, plus a mouse cluster (LMB / RMB / MMB / wheel up / wheel down) and a
  special strip for `Esc`, `Tab`, `F1`–`F12`. Keys outside the pool are drawn
  dimmed and empty.
- Each keycap shows the key name (from `InputUtil`, localized) and, underneath,
  up to two action labels bound to it. More than two collapse to `+n`.
- Bindings changed by the active round get an amber border; the previous binding
  is shown as a small struck-through ghost label when
  `keyboard-show-original=true`.
- Actions unbound by a conflict are shown in red on the key they *left*, with
  `unbound this round`.
- Keys currently pressed by the player light up, so the same key can be verified
  while the screen is open (input events still arrive; the screen does not consume
  them).
- A legend and a hover/click tooltip: action name, `original → current`, and
  `forced by round N`.
- Footer with the round number, phase, and remaining time, read from the same
  client state as the HUD.

**Rendering and layout**

- Drawn with `DrawContext` fills/borders and the vanilla font — no textures, so
  it works at any GUI scale and in any resource pack.
- Layout scales to the window with a minimum viewport of 320×180; below that the
  mouse cluster and special strip collapse into tooltips rather than clipping.
- QWERTY layout in v1; `keyboard-layout` is left as a future config value.

**Why client-side**

The screen reads the live `KeyBinding` map and the restore point directly; no
network traffic is needed, so it is always in sync and works in single-second
windows during a round. Vanilla clients cannot open it (§7).

---

## 16. Technical Design

### 16.1 Modules

```
src/main/java/.../keybindcoup/
  KeybindCoup.java              # mod init, scheduler
  RoundManager.java             # state machine, timer
  BallotGenerator.java          # seeded proposal generation
  Proposal.java                 # mutation model + validation
  VoteStore.java                # votes, quorum, tally, tie-break
  KeybindCoupSavedData.java     # persistence
  config/ServerConfig.java
  command/CoupCommands.java
  net/Payloads.java, ServerNet.java
src/client/java/.../keybindcoup/
  KeybindCoupClient.java        # entrypoint, HUD
  BindingApplier.java           # snapshot/apply/restore
  RestorePointStore.java
  gui/VoteHud.java
  gui/VirtualKeyboardScreen.java
  gui/VirtualKeyboardWidget.java   # keycap layout + hit testing
  gui/Keycap.java                  # label, action, state, bounds
  input/VirtualKeyboardKeybind.java
  net/ClientNet.java
  mixin/KeyBindingAccessor.java # @Mutable key field (or AW)
```

### 16.2 Key classes

**`Proposal`** — `id (int)`, `type`, `List<BindingChange> changes`, `displayLabel`.
`BindingChange` — `actionId`, `fromKey`, `toKey`.

**`RoundManager`** — owns `Phase`, `roundId`, `deadline`, `ballot`. Ticks on
`END_SERVER_TICK`; uses server tick time, not wall clock, so `/tick freeze` pauses
the game's timer too. Transitions are pure functions of `(now, deadline, votes)` to
keep them testable.

**`BindingApplier`** — `snapshot(): Map<String,Key>`; `apply(mutation)`; `restore()`;
`isApplied`. All operations run on the render thread (`MinecraftClient.execute`).

### 16.3 Mixin / Access Widener

```
accessible field net/minecraft/client/option/KeyBinding key Lnet/minecraft/client/util/InputUtil$Key;
```

(or an `@Mutable @Accessor` mixin), plus `updateKeysByCode()` call after mutation.
Verify the exact 26.3 signature at implementation time; do not hardcode obfuscated
names.

### 16.4 Testing

- Unit tests (no client): ballot generation determinism, distinctness, blacklist
  rejection, quorum/tie-break math, state machine transitions, saved-data
  round-trip.
- Client tests (headless where possible): snapshot/apply/restore identity,
  conflict unbinding, restore idempotence, restore on disconnect.
- Manual matrix: 1 player, 2 players tie, 10 players, vanilla client present,
  server restart mid-round, client crash mid-round, `/coup stop` during ACTIVE.

---

## 17. Acceptance Criteria

1. With defaults, a dedicated server starts a round every 5 minutes (±1 s) while
   players are online, without any command.
2. Every eligible player sees the ballot within 1 s of `round_begin` and can vote
   via chat click or `/coup vote`.
3. Exactly one winning mutation is applied to all modded clients within 1 s of
   resolve; tallies match the votes cast.
4. Bindings are restored bit-for-bit after ACTIVE, after `/coup revert`, and after
   a client reconnect; no keybind file corruption.
5. A vanilla client is never remapped, is excluded from quorum, and is told why.
6. A tie resolves per `tie-break` deterministically and the result is announced.
7. Stopping the server mid-ACTIVE and restarting restores clients and resumes the
   timer (no stuck remaps).
8. `/coup stop` cancels the round and restores everyone.
9. No mutation can make the pause menu or inventory unreachable.
10. The pool JSON reload takes effect on the next round without a restart.
11. A singleplayer world opened to LAN, with the mod installed on host and
    clients, runs the full loop with no dedicated server and restores bindings
    when the host quits.
12. `/coup timer set 90s` changes the interval, persists it, and the next countdown
    is 90 s (accepted forms: `90`, `90s`, `1m30s`, `2m`; invalid input changes
    nothing).
13. `/coup timer start` begins the countdown from IDLE; `/coup timer reset`
    restarts it at the full interval; neither interrupts an in-progress round.
14. `/coup keys reset` restores every modded client mid-round, cancels the round,
    and is safe to run when no mutation is active.
15. The virtual keyboard opens from its keybind and from `/coup keyboard`, shows
    the live binding of every key in the pool, and marks the round's changes
    within one frame of `apply_mutation`.
16. The keyboard never consumes gameplay input: movement stops while the screen is
    open, keys still glow when pressed, and closing it returns control normally.
17. The round cannot rebind `key.keybind-coup.virtual_keyboard`, and vanilla
    clients never see the screen.
18. On apply, a change summary appears within 1 s without any input, and the
    `[Show keyboard]` chat link opens the screen even when every gameplay key has
    been remapped.
19. No proposal can assign an action to the physical key reserved by the keyboard
    shortcut while that shortcut is bound.
20. A player can change their vote until the phase closes; the last valid action
    wins, and no individual vote is ever shown in chat or logs.
21. A player joining mid-vote is ineligible for that round, and a player who
    leaves after voting does not change the denominator or the tally.
22. A player can vote with one click or one command, without cheats, without
    opening a GUI, and can change the vote with the same gestures.
23. Protected bindings never appear in a ballot, and no proposal targets a key
    reserved by any eligible client — including a player who has rebound chat or
    the keyboard shortcut away from its default.
24. `Inventory` is a valid ballot target and can be moved, but no round leaves it
    unbound or unreachable.
25. Essential bindings never block ballot generation; when a proposal claims one
    of their keys, the binding is unbound for the round only and restored
    afterwards, with no permanent change.

---

## 18. Open Questions

1. **Meaning of "global keybind".** Confirm: one remap for everyone (this spec),
   or a new shared keybind whose *action* broadcasts to all players? The latter
   is a different design (e.g. "everyone presses G → global emote") and changes
   §5–§9 substantially.
2. **Duration of effect.** Activate only for the round (default) or persist until
   the next round / until reverted? Current spec restores after ACTIVE.
3. **Who can be targeted?** Should operators be immune (config has no such flag
   yet)?
4. **Mod name / ID.** "Keybind Coup" is a placeholder; package would be
   `keybindcoup` to match your existing `dndmc` style.
5. **Minimum player count** to start a round (suggest `2`; not yet in config).
6. **Do you want a menu GUI** for voting, or is chat-only fine for v1? Current
   spec has chat + HUD and defers a full screen.

---

## 19. Milestones

| Milestone | Scope |
|---|---|
| M1 — Skeleton | Mod boots on client + server, config loads, `/coup status` works. |
| M2 — Timer & state machine | Round phases, persistence, chat announcements, no mutations. |
| M3 — Ballot & voting | Generation, vote storage, quorum, tie-break, results. |
| M4 — Apply/restore | Snapshot, mutation, conflict handling, restore, re-sync, tests. |
| M5 — Polish | HUD, sounds, toasts, keybinds-screen lock, pool datapack, docs. |
| M6 — Release | Manual test matrix, Modrinth/CurseForge metadata, changelog. |

---

## 20. Risks

| Risk | Mitigation |
|---|---|
| Keybind internals change in 26.3 or later | Isolate in one accessor/AW; pin version; test on upgrade. |
| Clients desync after crash/reconnect | Server re-issues mutation on join if round is ACTIVE; idempotent restore. |
| Players grief via proposals | Pool is server-controlled; proposals are mutations of pool entries only. |
| `options.txt` corruption | Never write the file during a round; atomic temp-file write on restore. |
| Modded keybind conflicts | Snapshot all bindings, unbind losers, restore all. |
| "It's not fun after 3 rounds" | Configurable interval, pool weighting, `allow-unbind` for chaos servers. |

---

*End of specification.*
