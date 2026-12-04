# ADR-0001: Admin takedown from reports, and what key rotation means

**Status:** Proposed (implemented in the Kotlin backend; review welcome)
**Date:** 2026-12-03
**Deciders:** Project owner

## Context

Marketplace users can file abuse reports (`POST /api/v1/themes/{id}/report`).
On the Kotlin backend a report is only stored. Resolving it in the admin queue
changes the report record and writes an audit entry, but nothing can change the
listing itself. The only way a theme leaves the catalog today is the creator
withdrawing it, or an admin rejecting a root review.

Three gaps follow from that:

1. An admin has no way to hide or revoke a theme that a report proves unsafe.
2. A creator can withdraw a theme an admin revoked for security, which
   overwrites `REVOKED_SECURITY` with `WITHDRAWN` and loses the history.
3. Publishing a new version resets the listing to `PUBLISHED`, which would
   undo any admin hold once holds exist.

Separately, key rotation (`POST /keys/rotate`) registers a new key but leaves
the old one active. This was first logged as a bug.

## Decision

**Takedown.** An admin resolves a report with an optional `themeAction`:

| Action | Effect on the listing | Notes |
|---|---|---|
| `HOLD` | status becomes `UNDER_REVIEW` | Hidden from the catalog, creator can still publish fixes, which stay held. Refused for withdrawn or revoked listings |
| `REVOKE_SECURITY` | status becomes `REVOKED_SECURITY` | Permanent. Creator cannot withdraw or republish |
| `RESTORE` | status becomes `PUBLISHED` | Refused for withdrawn listings and for root packages without root review approval |

Actions apply only when the report is `RESOLVED`. Each action writes its own
audit entry next to the report audit entry. A report that is no longer `OPEN`
cannot be resolved a second time.

**Guards.** Withdraw returns 409 for a revoked listing. Publishing a new version
keeps a non-root listing in `UNDER_REVIEW` when an admin held it.

**Key rotation stays as it is.** Rotation does not revoke the previous key.
Published versions are verified against the key that signed them. Revoking the
old key on rotation would block every earlier version from importing. Revoking
a key remains an explicit action for a compromised key.

## Options Considered

### Option A: Admin action on report resolution (chosen)
| Dimension | Assessment |
|---|---|
| Complexity | Low: one optional field, one status write |
| Abuse risk | Low: only admins can change a listing |
| Reviewer effort | Same queue they already use |

### Option B: Auto-hold after N distinct reports
| Dimension | Assessment |
|---|---|
| Complexity | Medium: counting, thresholds, undo path |
| Abuse risk | High: a few accounts can take down a rival theme |
| Reviewer effort | Lower, but with false positives |

### Option C: Any single report holds the theme (dev server behaviour)
Simple, and the Node dev server already works this way. Rejected for production
because one account can hide any theme.

## Consequences

- Admins can act on a confirmed report in one step.
- Revocation cannot be undone by the creator.
- The Node dev server (`server.ts`) still holds a theme on any report. Its
  behaviour differs from the Kotlin backend on purpose and should not be used
  to judge production moderation.
- Reports from users still do not change a listing by themselves. If abuse
  volume grows, Option B can be added later with a high threshold and an
  admin override.

## Action Items

1. [x] Add `themeAction` to the report resolution endpoint
2. [x] Guard withdraw and republish
3. [x] Add admin panel control and integration test
4. [ ] Decide whether `REVOKE_SECURITY` should also mark every version revoked
5. [ ] Decide what happens to a theme whose root review was rejected: it is
       `WITHDRAWN`, so the package identifier cannot be reused
