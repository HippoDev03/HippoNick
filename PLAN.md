# Nick Plugin Plan

## Goal
Build a nickname + display-rank system that updates player nametags using NametagAPI without changing the player's real UUID or account identity.

## Scope
- Integrate with NametagAPI for visual nametag output.
- Integrate with LuckPerms for rank metadata and weight ordering.
- Provide player/admin commands for nickname and rank display control.
- Persist nickname/rank overrides across restarts.

Out of scope:
- Any mutation of Mojang/player UUID.
- Replacing core permission/group management in LuckPerms.

## Functional Requirements

### Command behavior
1. `/nick`
- Opens GUI flow:
  - Rank selection UI (filtered to allowed ranks).
  - Nickname input via anvil-style input.
- Applies selected rank + nickname as display-only identity.

2. `/nick clear`
- Clears nickname and rank override.
- Reverts nametag to default LuckPerms-derived rank + real player name.

3. `/realname <nickname|player>`
- Admin-only command.
- Resolves and shows the real player name behind a nickname/display name.
- Permission: `hipponick.realname`.

4. `/nickadmin setrank <player> <rank>`
- Admin-only command.
- Sets display rank override for target player (nametag purposes only).
- Permission: `hipponick.admin.setrank`.

### Rank rules
- Rank list source: LuckPerms groups.
- Ordering source: LuckPerms group `weight` (highest first).
- If no override exists, use player’s primary/default LuckPerms rank.
- Validate rank input against known LuckPerms groups.

### Identity guarantees
- Never modify UUID, username, or profile identity.
- Nickname/rank are presentation-layer overrides only.

## Data Model

### Stored per player (keyed by UUID)
- `nickname` (nullable string)
- `rankOverride` (nullable group name)
- `updatedAt` (timestamp)

### Storage
- Support two backends via config: `file` and `mariadb`.
- Keep repository interface-based (`NickRepository`) so both backends share domain logic.

`file` backend:
- Local YAML/JSON file under plugin data folder.
- Load on startup, save on change, and flush on shutdown.

`mariadb` backend:
- JDBC-based connection pool (e.g., HikariCP).
- Config fields: `host`, `port`, `database`, `username`, `password`, `ssl`, `poolSize`.
- Auto-create table + indexes on startup if missing.
- Use prepared statements for all reads/writes.
- Retry/backoff on transient connection failures.
- Fallback policy (configurable): fail startup or temporarily run read-only with warnings.

### MariaDB schema (initial)
- Table: `nick_profiles`
- Columns:
  - `uuid` `CHAR(36)` PRIMARY KEY
  - `nickname` `VARCHAR(32)` NULL
  - `rank_override` `VARCHAR(64)` NULL
  - `updated_at` `TIMESTAMP` NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
- Indexes:
  - `idx_rank_override` (`rank_override`)
  - `idx_updated_at` (`updated_at`)

## Integration Plan

### NametagAPI integration
- Create `NametagService` adapter.
- Apply computed display state on:
  - Player join
  - Nick/rank changes
  - Rank sync/reload events

### LuckPerms integration
- Create `RankService` adapter:
  - Fetch groups
  - Fetch weights
  - Resolve player base rank
- Cache group metadata with invalidation on reload.

## Implementation Phases

1. Foundation
- Plugin skeleton, config, permissions, command registration.
- Service interfaces (`NickRepository`, `RankService`, `DisplayService`).
- Add storage config model with backend selection (`file|mariadb`).

2. Core domain
- Implement nickname/rank override model and resolver:
  - `effectiveName = nickname ?? realName`
  - `effectiveRank = rankOverride ?? luckPermsBaseRank`

3. Command layer
- Implement `/nick`, `/nick clear`, `/realname`, `/nickadmin setrank`.
- Add argument validation and user-facing error messages.

4. GUI layer
- Rank selection inventory UI.
- Anvil nickname input UI.
- Confirm/cancel flow and timeout handling.

5. Integration + lifecycle
- Hook join/quit/reload events.
- Apply nametag updates and persistence writes safely.

6. MariaDB backend
- Implement `MariaDbNickRepository`.
- Add connection-pool lifecycle + health checks.
- Add startup schema migration/verification.
- Add file -> MariaDB one-time import command (`/nickadmin migratestorage`).

7. Hardening
- Add logging for failures (LuckPerms/NametagAPI unavailable, invalid rank).
- Add fallback behavior when dependencies are missing.
- Add clear DB connectivity/error logs without leaking credentials.

## Permissions
- `hipponick.use` for `/nick`, `/nick clear`
- `hipponick.realname` for `/realname`
- `hipponick.admin.setrank` for `/nickadmin setrank`

## Acceptance Criteria
- Player can set nickname + display rank via `/nick` GUI flow.
- `/nick clear` fully restores default display state.
- `/realname` resolves mapped identity for admins.
- `/nickadmin setrank` updates target display rank immediately.
- Rank ordering and validation are based on LuckPerms weight/groups.
- UUID/account identity remains unchanged in all cases.
- State persists correctly across restart.
- MariaDB backend persists and reads state correctly after restart.
- Switching from `file` to `mariadb` works via migration command.

## Test Checklist
- Happy-path command tests for all commands.
- Invalid rank input and permission-denied cases.
- Join/rejoin persistence verification.
- MariaDB connection drop/recovery test.
- MariaDB schema bootstrap test on empty database.
- Storage migration test (`file` -> `mariadb`).
- Dependency-missing behavior (LuckPerms or NametagAPI absent).
- Concurrency sanity check: rapid updates do not corrupt stored state.

## Risks and Mitigations
- API changes in NametagAPI/LuckPerms:
  - Mitigation: isolate adapters + versioned dependency checks.
- Nickname conflicts/spoof concerns:
  - Mitigation: `/realname` admin command + optional uniqueness check toggle.
- Data corruption on crash:
  - Mitigation: atomic file writes and backup copy rotation.
