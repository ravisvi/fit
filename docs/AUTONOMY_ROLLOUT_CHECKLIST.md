# SimplyFit & `tinyteam` — Autonomous Loop Implementation Checklist

> **Tracking Upstream Issue:** [`ravisvi/tinyteam#3`](https://github.com/ravisvi/tinyteam/issues/3)  
> **Related Docs:** [`docs/AUTOMATION_DESIGN.md`](AUTOMATION_DESIGN.md) · [`.tinyteam.yml`](../.tinyteam.yml)

This checklist splits the transition from **human-stopped PRs** to a **continuous, risk-gated autonomous engineering loop** into 5 incremental milestones, detailing both **what to implement** and **exactly what capability unlocks after each milestone**.

---

## Target End-State Loop (`autonomy.mode: autonomous`)

```mermaid
flowchart LR
  O["Owner Issue"] -->|fast-track| D["developer<br/>Plan -> Code -> Tests -> PR"]
  Q["code_qa / ux_qa / pm<br/>or External Issue"] --> T["triager<br/>Verify & Prioritize"]
  T -->|approved| D
  D --> CI["GitHub CI<br/>Build + Tests + Roborazzi Diffs"]
  D --> S1["Stage 1 Review<br/>pm + ux_qa (UI PRs only)"]
  S1 -->|changes requested| D
  S1 -->|Stage 1 approved| SE["Stage 2 Review<br/>staff_eng (Package & Design Bar)"]
  SE -->|over-engineered / changes| D
  SE -->|risky / architectural| HA["state:needs-human-approval<br/>(Human Gate)"]
  SE -->|LGTM + Green CI| M["developer<br/>Rebase + Squash Merge + Next Issue"]
```

---

## Milestone 1 — Local SimplyFit Quick Wins (`ravisvi/fit`, Immediate)

**Goal:** Stop PRs from stalling prematurely today using local `.tinyteam.yml` and `.tinyteam/agents/` overrides—without waiting on upstream harness releases.

### Checklist
- [x] **Raise handoff & interim file ceilings** in [`.tinyteam.yml`](../.tinyteam.yml):
  - `security.max_handoffs_per_thread: 4` → `12`
  - `security.max_pr_files: 6` → `16` (interim until upstream excludes tests/PNGs)
  - Expand `security.protected_paths` to protect `SecureApiKeyStore.kt`, `SecureGitHubTokenStore.kt`, and `wear/src/main/AndroidManifest.xml` alongside `FitDatabase.kt`, `app/src/main/AndroidManifest.xml`, and `gradle/libs.versions.toml`.
- [x] **Add local [`.tinyteam/agents/triager.md`](../.tinyteam/agents/triager.md):**
  - Fast-track non-risky owner-raised issues (`author == ravisvi`) straight to `state:approved` + `/developer`.
  - Enforce an **interim Staff-Engineer package-wide PR review bar** (no over-engineering, clean layer boundaries, long-term maintainability).
  - Emit structured `Verdict: LGTM | CHANGES_REQUESTED | NEEDS_HUMAN_APPROVAL` and hand off `/developer` to merge when all reviews pass.
- [x] **Update [`.tinyteam/agents/pm.md`](../.tinyteam/agents/pm.md):**
  - Explicitly tag `/developer` on `CHANGES_REQUESTED` so PRs iterate automatically.
  - Hand off `/developer` to merge if `pm` approves *after* `triager` has already posted `LGTM` (plus `ux_qa` on UI PRs).
- [x] **Update [`.tinyteam/agents/developer.md`](../.tinyteam/agents/developer.md):**
  - Route UI/snapshot PRs to `/pm /ux-qa /triager`, non-UI user-facing PRs to `/pm /triager`, and pure internal/test PRs to `/triager`.
  - Count `<= 6` files / `<= 1,000` LOC against **production source files only** (stop false-positive Draft/human-approval escalations from tests & Roborazzi PNGs like PR `#64`).
  - Authorize `developer` to verify green CI, rebase onto `origin/main` if needed, squash-merge (`gh pr merge --squash --delete-branch`), and continue to the next `state:approved` issue.
- [x] **Update [`docs/AUTOMATION_DESIGN.md`](AUTOMATION_DESIGN.md)** to remove contradictory "humans merge every PR" instructions.
- [ ] **Merge this SimplyFit PR** into `main` so all detached agent worktrees pull the updated rules.
- [ ] *(Optional local desktop step)* Add `command(gh pr merge)`, `command(gh pr ready)`, and `command(git rebase)` to `~/.gemini/config/sidecars/simplyfit-developer/sidecar.json` so `developer` can execute merges immediately before Milestone 4 regenerates sidecars automatically.
- [ ] *(Optional housekeeping)* Review open `team_tuner` Issue `#26` (`.tinyteam/agents/code_qa.md`) and comment `/developer` if you want it merged.

### What Gets Enabled After Milestone 1
- Multi-round `developer ↔ pm / ux_qa / triager` review cycles **stop dying silently at comment #4**.
- Routine UI PRs with unit tests + Roborazzi golden PNGs **stop falsely escalating to Draft + `state:needs-human-approval`**.
- `ux_qa` catches layout / `1.3x` font-scale / touch-target defects **on the PR before merge** instead of days later.
- Owner-raised issues get fast-tracked to `developer`, and `triager` applies a **Staff-Engineer anti-over-engineering bar** on PRs right away.
- Once local sidecar grants include `gh pr merge`, `developer` can **squash-merge approved, CI-green, low-risk PRs** automatically.

---

## Milestone 2 — Harness Config, Smart Risk Limits & Cadences (`ravisvi/tinyteam#3`, Phase A)

**Goal:** Eliminate hardcoded schedules, raw-file false positives, and brittle comment-count loop limits inside the core `tinyteam` harness.

### Checklist
- [ ] Extend `scripts/tinyteam_config.py` to parse:
  - `autonomy:` (`mode: supervised | auto_iterate | autonomous`, `owner_issues_skip_pre_triage`, `developer_owns_merge`, `continue_queue_after_merge`, `max_review_cycles`)
  - `pr_review:` (`pm_on_user_facing`, `ux_qa_paths`, `code_qa_on_pr_paths`, `require_staff_lgtm_before_merge`)
  - `security.pr_limit_exclude_globs` (e.g., `**/test/**`, `**/snapshots/**`, `**/*.png`)
  - `schedules:` per-role cron overrides + mode presets
- [ ] Update `scripts/setup_antigravity_automations.py` to read `schedules:` from `.tinyteam.yml` instead of hardcoded weekly/daily `AGENT_SPECS` crons (e.g., `pm` 2×/day, `triager`/`developer`/`staff_eng` every 3–4h in `autonomous` mode).
- [ ] Upgrade `scripts/route_comment_event.py` so parallel reviewers (`pm` + `ux_qa`) in one review round don’t burn multiple handoff slots, while still enforcing `max_review_cycles` + hard ceiling.
- [ ] Add unit tests in `tests/test_tinyteam_config.py`, `tests/test_event_routing.py`, and `tests/test_antigravity_setup.py`.

### What Gets Enabled After Milestone 2
- **Higher autonomous cadence** for `pm`, `triager`, and `developer` configured declaratively per repo in `.tinyteam.yml` (no manual sidecar edits).
- **Zero false-positive size escalations** enforced deterministically by the harness (SimplyFit can drop `max_pr_files` back from `16` to `6–8` production files).
- **Predictable loop budgets** that allow 2–3 real revision rounds without runaway infinite loops.

---

## Milestone 3 — Split `triager` vs. First-Class `staff_eng` (`/staff`) + Conditional QA (`ravisvi/tinyteam#3`, Phase B)

**Goal:** Give architectural & long-term code review a dedicated high-reasoning teammate (`staff_eng`) and keep `triager` focused purely on issue intake.

### Checklist
- [ ] Register `staff_eng` (aliases `/staff`, `/staff-eng`, `/staff_eng`) across:
  - `scripts/route_comment_event.py` (`ROLE_ALIASES`, `MENTION_PATTERN`, `ROLE_BANNERS`)
  - `scripts/setup_antigravity_automations.py` (`AGENT_SPECS`, `build_access_grants`, dedicated worktree)
  - `scripts/dispatch_events.py` (`DEFAULT_ROLE_TASK_TITLES`)
  - `templates/tinyteam.yml` (`models.staff_eng`)
- [ ] Author `agents/staff_eng.md`:
  - Reviews PRs (and optionally `size:M/L` Stage 1 design plans) with **full package & module context**.
  - Explicitly audits over-engineering, premature abstraction, layer leakage, and long-term maintainability.
  - Emits structured `Verdict: LGTM | CHANGES_REQUESTED | NEEDS_HUMAN_APPROVAL` bound to `headRefOid`.
- [ ] Narrow `agents/triager.md` to **Issue Intake & Prioritization only** when `staff_eng` is enabled (zero duplicate PR comments).
- [ ] Implement **path-aware PR routing** in `scripts/dispatch_events.py`:
  - Auto-dispatch `pm` on user-facing PRs.
  - Auto-dispatch `ux_qa` **only** when PR diff matches `pr_review.ux_qa_paths`.
  - Keep `code_qa` focused on scheduled `main` sweeps (only trigger on PRs if diff matches opt-in `code_qa_on_pr_paths` or explicit `/code-qa`).

### What Gets Enabled After Milestone 3
- **Dedicated Staff-Engineer reviewer (`/staff`)** with its own top-tier model, worktree, and sidebar conversations—protecting codebase health and preventing over-engineering as autonomous volume increases.
- **Clean role boundaries:** `triager` owns intake; `pm` + conditional `ux_qa` own product/visual sign-off; `staff_eng` owns architecture/code LGTM; `code_qa` hunts deep cross-commit bugs on `main`.
- **Lower token waste & lower PR noise** (no `ux_qa` on backend PRs, no redundant `code_qa` + `triager` + `staff_eng` pile-ons).

---

## Milestone 4 — Deterministic PR State Machine & Full Autonomous Merge Loop (`ravisvi/tinyteam#3`, Phase C)

**Goal:** Move handoff sequencing, owner fast-tracking, CI checking, and merge authorization into deterministic Python code in `dispatch_events.py` so the loop runs end-to-end without prompt races or manual babysitting.

### Checklist
- [ ] In `scripts/dispatch_events.py`:
  - **Owner fast-track:** When `autonomy.owner_issues_skip_pre_triage: true`, dispatch newly opened owner-authored non-backlog issues straight to `developer`.
  - **Deterministic Stage 1 → Stage 2 join:** Parse per-`headRefOid` verdicts; auto-dispatch `staff_eng` only once **all** required Stage 1 reviewers (`pm` + conditional `ux_qa`) have approved the current commit.
  - **CI-aware merge dispatch:** Once `staff_eng` posts `LGTM` on the current `headRefOid` AND `statusCheckRollup` is green AND no `state:needs-human-approval` / Draft / protected-path trigger is active, dispatch `developer` with a **merge** directive.
  - **Auto-escalation on thrash:** If revision rounds exceed `autonomy.max_review_cycles`, apply `state:needs-human-approval` and notify the owner instead of looping forever.
- [ ] In `scripts/setup_antigravity_automations.py`:
  - Grant `developer` `command(gh pr merge)`, `command(gh pr ready)`, and `command(git rebase)` when `autonomy.developer_owns_merge: true`.
- [ ] Update `agents/developer.md` to execute merge + post-merge queue continuation (`continue_queue_after_merge: true`) while preserving hard owner gates on `team_tuner` / `type:team-tuning` / `scope:backlog` / external issues.
- [ ] Add end-to-end state-machine tests in `tests/test_event_routing.py`.

### What Gets Enabled After Milestone 4
- **True hands-off continuous loop:** Raise an issue → `developer` implements → `pm` + conditional `ux_qa` review & iterate → `staff_eng` reviews package design & LGTMs → CI passes → `developer` rebases, squash-merges, deletes branch, and starts the next issue.
- **Zero prompt-race stalls** between parallel reviewers (`pm` vs. `ux_qa` vs. `staff_eng`).
- **Human attention reserved exclusively for real risk** (DB migrations, KeyStore/security, manifests/permissions, new dependencies, large production refactors, `scope:backlog`, `team_tuner`/external issues, or `staff_eng` risk escalations).

---

## Milestone 5 — `team_tuner` Loop-Health Diagnostics & SimplyFit Cleanup (Both Repos)

**Goal:** Make the team self-diagnosing on throughput/stalls and remove SimplyFit’s temporary Milestone 1 workarounds once upstream ships.

### Checklist
- [ ] **Upstream (`ravisvi/tinyteam#3`, Phase D):**
  - Expand `agents/team_tuner.md` & `scripts/update_metrics_dashboard.py` to track **loop health**: PRs stalled > 24h after approvals, handoff/cycle-cap hits, false-positive human escalations, and average revision cycles per PR.
  - Keep `team_tuner` strictly owner-gated (`require_owner_approval_for_tuner_and_external: true`).
- [ ] **Local (`ravisvi/fit` cutover):**
  - Enable `autonomy.mode: autonomous`, `pr_review:`, `schedules:`, and `security.pr_limit_exclude_globs` in [`.tinyteam.yml`](../.tinyteam.yml) (and reset `max_pr_files` back to `6–8` production files).
  - Re-run `setup_antigravity_automations.py` to provision the dedicated `staff_eng` worktree, updated schedules, and `developer` merge grants.
  - Slim down `.tinyteam/agents/{triager,developer,pm}.md` to keep only SimplyFit-specific invariants (hotspot files, `origin/main` doc sync, Android/Roborazzi quirks).

### What Gets Enabled After Milestone 5
- Weekly **`team_tuner` health digest** telling you *why* any PR stalled or bounced across review rounds, with owner-approved playbook/harness tuning recommendations.
- **Minimal, clean per-repo config** in `ravisvi/fit` with zero interim prompt hacks, and every future repo you onboard to `tinyteam` can opt into `supervised`, `auto_iterate`, or `autonomous` mode with one config flag.
