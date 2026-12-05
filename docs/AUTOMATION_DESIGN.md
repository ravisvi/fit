# SimplyFit (`sf`) & `tinyteam` — Autonomous Repo Team Architecture & Rollout Design Doc

> **Status:** Approved & Locked (`D1–D13`) — Implementation Active  
> **App Name:** SimplyFit (`sf`, `applicationId = "com.ravi.simplyfit"`) — Public Consumer Repo (`https://github.com/ravisvi/fit`)  
> **Harness Repo:** **`tinyteam`** — Public MIT GitHub Repo & Antigravity/Jetski Plugin (`https://github.com/ravisvi/tinyteam`)  
> **Companion Specs:** [`docs/PRD.md`](PRD.md) · [`AGENTS.md`](../AGENTS.md)

---

## 1. Purpose, Split-Repo Philosophy & Goals

Build **`tinyteam`**—an open-source autonomous product & engineering team packaged as a native **Antigravity / Jetski Plugin** in its own public GitHub repository (`github.com/ravisvi/tinyteam`)—and deploy it immediately on **SimplyFit (`sf`)** AND on **`tinyteam` itself** (dogfooding).

### Design Tenet: Useful for SimplyFit Today, Ready for Any Repo Tomorrow
- **Pragmatic `v0.1`:** Ship the stack-agnostic core + the **Android Compose / Robolectric adapter** needed by SimplyFit right now, with clean adapter boundaries for Web/Playwright and iOS/XCUITest later.
- **Zero App Coupling:** `tinyteam` contains **zero** SimplyFit code, secrets, or PRD details. All repo-specific settings live in a single `.tinyteam.yml` file inside the target repo (standardized on `.yml` everywhere to match GitHub Actions).
- **One-Skill Onboarding:** On *any* repo, installing the `tinyteam` plugin in Antigravity/Jetski and activating its `tinyteam-setup` skill inspects the repo, writes `.tinyteam.yml`, bootstraps GitHub labels/milestones/project board, wires up workflows, and runs a dry check.

### The Core 5 Agents (+ Optional 6th Self-Improvement Agent)
1. **`code_qa`** — Scans recent commits and source slices for software, concurrency, persistence, and guardrail bugs; files reproducible GitHub Issues.
2. **`ux_qa`** — Audits rendered UI screens and semantics/accessibility trees for visual, layout, and interaction defects; files GitHub Issues with screenshot evidence.
3. **`pm`** — Syncs [`docs/PRD.md`](PRD.md) features onto GitHub and surfaces high-leverage usability improvements with strict low-noise discipline (allowed to file 0 issues).
4. **`triager`** — High-reasoning Staff Engineer + PM gatekeeper that independently verifies issues from `code_qa`, `ux_qa`, and `pm` against live code and PRD context, weeds out false positives / low-utility / out-of-scope requests, and approves valid work.
5. **`developer`** — Implements `triager`-approved issues in isolated branches (using a 2-stage Plan → Code flow for larger/FR changes), writes unit + regression + UI tests, attaches test reports and Before/After/Diff screenshots to Pull Requests, and flags oversized changes for explicit human approval.
6. **`team_tuner`** *(Optional, opt-in via `.tinyteam.yml`)* — Analyzes human pushbacks, PR review comments, and harness failures in a consumer repo and files sanitized improvement issues (or Draft PRs) back onto `ravisvi/tinyteam`, where `tinyteam`'s own agents triage and fix them.

### Hard Guardrails (Enforced Globally + Per-Repo)
- **Risk-Gated Merge Ownership (`v0.5` Evolution — `ravisvi/tinyteam#3`):** Never push directly to `main`. In `supervised` mode (default for new repos), humans merge every PR. On **SimplyFit** (local `.tinyteam/agents/*.md` overrides now, native `autonomy.mode: autonomous` once `ravisvi/tinyteam#3` ships), `developer` may squash-merge low-risk PRs (`gh pr merge --squash --delete-branch`) **only after** required reviews (`pm`, conditional `ux_qa`, and Staff-bar `LGTM`) + green CI checks—while all risky, protected-path, `scope:backlog`, `team_tuner`, and external PRs still halt at `state:needs-human-approval`.
- **Zero-Git Secret Policy:** Never commit, log, or leak API keys/tokens in code, tests, screenshots, telemetry, or PR bodies.
- **Target-Repo Rules Respected:** Every agent loads the consumer repo's `AGENTS.md` and PRD path from `.tinyteam.yml` (for SimplyFit: **Zero Audio Focus**, watch-native running / Strength-only `:wear` boundaries, and Room migration safety).

---

## 2. Two-Repo Architecture (`tinyteam` Plugin vs. Consumer Repo)

```text
┌──────────────────────────────────────────────────────────────────────┐
│  PUBLIC REPO: github.com/ravisvi/tinyteam  (MIT, Open Source)        │
│  Installable directly as an Antigravity / Jetski Plugin              │
│  Also runs tinyteam on ITSELF (dogfooding!)                          │
├──────────────────────────────────────────────────────────────────────┤
│  plugin.json                       # Jetski/Antigravity manifest     │
│  README.md                         # Quickstart, architecture, badge │
│  LICENSE                           # MIT                             │
│  assets/logo.svg                   # Plugin card icon                │
│  skills/tinyteam-setup/SKILL.md    # Interactive setup for ANY repo  │
│  agents/                           # Role specs (code_qa, ux_qa, pm, │
│                                    #   triager, developer, team_tuner)    │
│  scripts/                                                            │
│    ├── bootstrap_github.sh         # Labels, milestones, board       │
│    ├── visual_diff.py              # Stack-agnostic PNG pixel diff   │
│    ├── summarize_test_report.py    # JUnit XML + diff -> PR Markdown │
│    ├── run_agent.py                # Cloud runner + failover + cost  │
│    └── update_metrics_dashboard.py # 0-token usage & feedback board  │
│  .github/workflows/                # Reusable GitHub Actions flows   │
│    ├── reusable-ci.yml                                               │
│    ├── reusable-agent.yml                                            │
│    ├── reusable-developer.yml                                        │
│    └── reusable-agent.yml                                            │
│  adapters/                                                           │
│    └── android-compose-robolectric/ # First adapter (for SimplyFit)  │
│  tests/                            # Unit tests for tinyteam scripts │
└──────────────────────────────────────────────────────────────────────┘
        │                                             ▲
        │ installs via plugin / reusable workflows    │ opt-in sanitized
        ▼                                             │ feedback (team_tuner)
┌──────────────────────────────────────────────────────────────────────┐
│  CONSUMER REPO: github.com/ravisvi/fit  (Public — SimplyFit `sf`)    │
├──────────────────────────────────────────────────────────────────────┤
│  .tinyteam.yml                     # App config (PRD, cmds, budgets) │
│  docs/PRD.md & AGENTS.md           # App vision & hard guardrails    │
│  app/src/test/snapshots/           # Golden UI PNGs (SimplyFit)      │
│  .github/workflows/tinyteam.yml    # Thin caller workflow            │
└──────────────────────────────────────────────────────────────────────┘
```

### What `.tinyteam.yml` Configures in Any Consumer Repo
- `project`: display name (`SimplyFit`), short prefix (`sf`), PRD path (`docs/PRD.md`), rules path (`AGENTS.md`).
- `adapter`: stack adapter (`android-compose-robolectric` for SimplyFit; `python-pytest` for `tinyteam` itself; pluggable for `web-playwright` later).
- `commands`: build command, test command, snapshot record/verify flags, JUnit XML path, screenshot output path.
- `scopes`: active buildable scope (`scope:current`) vs. future roadmap (`scope:backlog`).
- `security` thresholds: max PR files (`6`), max net LOC (`1,000`), `max_handoffs_per_thread` (`4`), `owner_only_comment_triggers` (`true`), `require_owner_approval_for_tuner_and_external` (`true`), and protected paths (`FitDatabase.kt`, `gradle/libs.versions.toml`, `AndroidManifest.xml`).
- `models`, `schedule`, and `token_budgets`: logical model role mappings, cron schedules, and monthly cost cap.
- `upstream_feedback`: `enabled: false` by default (`true` on SimplyFit), target repo (`ravisvi/tinyteam`), mode (`issue` or `issue_and_draft_pr`).

---

## 3. End-to-End State Machine (GitHub as the Coordination Bus)

Because scheduled and event-driven agents run statelessly on GitHub Actions, **GitHub Issues, Labels, Milestones, and a GitHub Project Board** serve as the durable handoff bus across all agents—requiring zero external database.

```mermaid
flowchart LR
  subgraph Discovery["Discovery Agents (Read-Only on main)"]
    A1["1. code_qa<br/>Software Bugs"]
    A2["2. ux_qa<br/>Visual & UX Bugs"]
    A3["3. pm<br/>PRD & Usability FRs"]
  end

  A1 --> NT["GitHub Issue<br/>state:needs-triage"]
  A2 --> NT
  A3 -- "Current Release" --> NT
  A3 -- "Future Roadmap" --> RM["GitHub Issue<br/>scope:backlog<br/>(Visible on Roadmap Board)"]

  NT --> A4["4. triager<br/>Verify & Weed Out False Positives"]

  A4 -- "Verified & High-Value (S/M)" --> AP["state:approved"]
  A4 -- "False Positive / Duplicate / Low ROI" --> PB["state:pushback"]
  A4 -- "Large / Architectural / Backlog" --> HA["state:needs-human-approval"]

  AP --> A5["5. developer<br/>Plan (M/L/FR) -> Code + Tests + Visual Diffs"]
  A5 -- "Normal Change" --> PR["Open PR<br/>(Test Report + Before/After Diffs)"]
  A5 -- "Oversized Change" --> DPR["Draft PR + Approval Banner<br/>(state:needs-human-approval)"]
  PR --> CI["GitHub Actions CI<br/>Build + Unit/UI Tests + Visual Diffs"]
  DPR --> CI
  PR -. "Human pushbacks & comments" .-> R["6. team_tuner (Opt-In)<br/>Sanitized Feedback -> ravisvi/tinyteam"]
```

### Standard GitHub Label Taxonomy (Auto-Created by `bootstrap_github.sh`)

| Category | Labels | Owner | Purpose |
| :--- | :--- | :--- | :--- |
| **Origin** | `agent:code-qa`, `agent:ux-qa`, `agent:pm`, `agent:team-tuner` | Filing agent | Identifies which agent filed the issue. |
| **Type** | `type:bug`, `type:ux`, `type:feature-request`, `type:harness-feedback` | Filing agent | Clean filtering by issue category. |
| **Scope** | `scope:current`, `scope:backlog` | `pm` / Human | `scope:current` = active release (buildable); `scope:backlog` = future roadmap (visible on board, held out of `developer`). |
| **Lifecycle** | `state:needs-triage`, `state:approved`, `state:pushback`, `state:needs-human-approval`, `state:in-progress`, `state:pr-open` | `triager` / `developer` | Strict event-driven handoff gates. |
| **Human Signal** | `human:pushback`, `human:override` | Human / Metrics | Explicit human rejection or override signal tracked in effectiveness metrics. |
| **Size** | `size:S`, `size:M`, `size:L` | `triager` | Drives 1-stage vs. 2-stage `developer` planning and oversized checks. |

### Anti-Duplication Mechanism
Every issue includes a machine-readable **Fingerprint** footer (e.g., `Fingerprint: code:StrengthViewModel.kt:startRestTimer` or `Fingerprint: prd:v1-strava-export`). Before creating any issue, discovery agents scan open and recently closed issues (`gh issue list --state all`) and skip matches.

---

## 4. Agent Specifications, Cadence, Cost-Optimized Models & Token Accounting

### Cost-Optimized Funnel Strategy ("Cheap Scanners → Strong Gatekeeper → Plan-Then-Code")
- **Broad Scanners (`code_qa`, `ux_qa`)** run on fast, economical models (**`Gemini Hydrogen (Medium)`** / **`Gemini Flash`**) to surface candidate issues cheaply—relying on **`triager`** (`Gemini Carbon (High)`) to independently verify each issue and weed out false positives before `developer` burns tokens writing code.
- **High-Leverage Product & Triage Thinkers (`pm`, `triager`)** run infrequently (once/week for `pm`; only on new issues for `triager`) and use flagship reasoning (**`Gemini Neon (High)`** for `pm`; **`Gemini Carbon (High)`** for `triager`).
- **Two-Stage `developer` (Plan → Code):**
  - **`size:S` bug / UX fixes:** Skip heavy planning and go straight to **`Gemini Hydrogen (High)`** → `Claude Opus (Medium)` → `Claude Sonnet` → `Gemini Flash`.
  - **`size:M` / `size:L` changes & Feature Requests (`type:feature-request`):** Run a concise **Stage 1 Planning Pass** on **`Gemini Neon (High)`** (writes a file-by-file + test plan and catches oversized scope *before* writing code), then execute **Stage 2 Coding & Tests** on **`Gemini Hydrogen (High)`** → `Claude Opus (Medium)` → `Claude Sonnet` → `Gemini Flash`.

| # | Agent ID | Role & Scope | Cadence / Trigger | Primary Model → Failover Pool | Noise & Cost Limits |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | `code_qa` | Audits commits since last run + rotating slices of source code for logic bugs, concurrency races, persistence edge cases, timer drift, and guardrail violations. | **3×/week** (Mon/Wed/Fri 1:00 AM PT) | **`Gemini Hydrogen (Medium)`** → `Claude Sonnet` → `Gemini Flash` | **0-token skip** if no source files changed since last run (except 1 weekly deep slice); max **3** issues/run. |
| **2** | `ux_qa` | Runs Robolectric UI screenshot + semantics suite first (0 tokens). Only invokes LLM on visual diffs, semantics failures, or a scheduled visual audit of changed screens. | **2×/week** (Tue/Thu 2:00 AM PT) | **`Gemini Hydrogen (Medium)`** → `Gemini Flash` → `Claude Sonnet` | **0-token skip** if no UI files changed since last run (except 1 weekly sweep); max **3** issues/run. |
| **3** | `pm` | Syncs features from `docs/PRD.md` into GitHub Issues and evaluates real athlete usability gaps. Explicitly low-noise: files **0** issues if nothing clears the high-utility bar. | **Weekly** (Sun 3:00 AM PT) + **1-time PRD backfill** | **`Gemini Neon (High)`** → `Gemini Carbon (High)` → `Gemini Argon (High)` → `Claude Opus 5.5 (High)` | Max **1–2** new non-PRD FRs/week; mandatory 4-point utility rubric; future items tagged `scope:backlog`. |
| **4** | `triager` | Skeptical Staff Engineer + PM gatekeeper. Reads actual code, tests, screenshots, and PRD for every `state:needs-triage` issue to **weed out false positives**, duplicates, and low-ROI FRs. | **Event-driven** on `state:needs-triage` | **`Gemini Carbon (High)`** → `Gemini Neon (High)` → `Gemini Argon (High)` → `Claude Opus 5.5 (High)` | Never edits app code; only runs when a real issue exists (0 tokens when idle). |
| **5** | `developer` | Picks up `state:approved` issues, creates clean branch (`sf/issue-<N>-<slug>`), plans complex/FR work, writes fix + unit/regression/UI tests, runs build + tests + visual diffs, and opens PR. | **Event-driven** on `state:approved` | **Plan (`size:M/L` or FR):** **`Gemini Neon (High)`** → `Gemini Carbon (High)` → `Claude Opus 5.5 (High)`<br/>**Code & Tests (all):** **`Gemini Hydrogen (High)`** → `Claude Opus (Medium)` → `Claude Sonnet` → `Gemini Flash` | Max **2** PRs/run; skips Stage 1 plan on `size:S` fixes; never pushes to `main`; switches to **Draft PR + Approval Banner** if oversized. |
| **6** | `team_tuner` *(opt-in)* | Reviews recent human pushbacks, PR review comments, and harness failures; synthesizes sanitized harness/playbook improvements for `ravisvi/tinyteam`. | **Weekly** (Sun 6:00 AM PT, only if new pushbacks/comments exist) | **`Gemini Neon (High)`** → `Gemini Carbon (High)` → `Claude Opus 5.5 (High)` | **Off by default** for external repos (`upstream_feedback.enabled: false`); **0-token skip** if no human pushbacks/comments occurred; max **2** upstream issues/week. |

> **Local vs. Cloud Model ID Mapping:** In `.tinyteam.yml`, agents reference **logical model roles** (`scanner`, `planner`, `triager`, `coder`, `team_tuner`). Locally in Antigravity/Jetski these map to the internal model names above (`Neon`, `Carbon`, `Argon`, `Hydrogen`, `Opus`); inside GitHub Actions runners (`GEMINI_API_KEY` / `ANTHROPIC_API_KEY`), `.tinyteam.yml` maps each role to the exact published API model IDs your key supports, keeping `tinyteam` portable for every open-source user.

### Zero-Waste Rules & Token Counter
1. **Diff-Aware Short-Circuit (0 Tokens When Idle):** Before calling any LLM, `code_qa` and `ux_qa` compare `HEAD` against the last audited SHA on `tinyteam-artifacts`. If nothing changed in their file globs, the job exits in 5 seconds with **0 tokens consumed**.
2. **Deterministic Checks Before LLM:** `ux_qa` executes Robolectric semantics checks and `visual_diff.py` *first* (pure JVM/Python, $0), invoking the LLM only on changed/failing screens.
3. **Automatic Token & Cost Counter (`scripts/run_agent.py`):** Every LLM call logs `{timestamp, agent, model, issue_or_pr, input_tokens, cached_tokens, output_tokens, estimated_usd, outcome}` to `.tinyteam-metrics/usage.jsonl` (on the orphan `tinyteam-artifacts` branch) and displays it in:
   - Collapsible telemetry footers on every agent issue, comment, and PR.
   - GitHub Actions Job Summaries (`$GITHUB_STEP_SUMMARY`).
   - The pinned **`📊 TinyTeam Telemetry & Effectiveness Dashboard`** GitHub Issue.
4. **Hard Budget Caps:** Per-run token ceiling + monthly soft budget cap (**`$0/mo` default** in `tinyteam` template so adopters opt in explicitly; **`$5/mo`** configured on SimplyFit) that pauses discovery scanners if exceeded.

### Oversized Change Guardrail (`triager` & `developer`)
Automatically escalates to `state:needs-human-approval` (and opens as a **Draft PR** with a prominent `⚠️ Explicit Human Approval Required` callout) if **any** threshold in `.tinyteam.yml` is exceeded:
- Touches **> 6 source files** or **> 1,000 net lines of production code**.
- Touches any protected path (for SimplyFit: `FitDatabase.kt` schema bumps/migrations, `AndroidManifest.xml` permissions, `gradle/libs.versions.toml` dependencies).
- Changes navigation architecture or global design tokens, or touches `scope:backlog`.

---

## 5. Human Feedback Tracker, Opt-In `team_tuner` & Dogfooding Flywheel

This makes `tinyteam` a **self-improving system** while protecting user privacy and preventing public-repo abuse:

### 5.1 Human Pushback & Comment Effectiveness Tracker (0-Token Script)
Every week (and on issue/PR close), `scripts/update_metrics_dashboard.py` queries the GitHub API for every `tinyteam`-authored issue and PR (pure Python + `gh`, **0 LLM tokens**) and computes per-agent metrics on the pinned **`📊 TinyTeam Telemetry & Effectiveness Dashboard`** issue:

| Metric Tracked (Per Agent) | How It's Measured Automatically | Why It Matters |
| :--- | :--- | :--- |
| **Filed / Opened** | Count of issues/PRs with `agent:*` label | Baseline activity volume. |
| **Triager Approval Rate** | `state:approved ÷ (approved + pushback)` | Measures `code_qa` / `ux_qa` / `pm` precision. |
| **Human Pushbacks** | Issues/PRs closed as `not planned` / unmerged, labeled `human:pushback`, or where a human overruled `triager` | Surfaces blind spots where even `triager` missed context. |
| **Human-Commented Rate** | Count & `%` of agent issues/PRs that received non-bot human comments (plus avg comments/PR) | High comment counts on PRs reveal recurring style, testing, or rubric friction. |
| **Merge Rate** | `merged PRs ÷ total PRs` | True end-to-end usefulness of `tinyteam`. |
| **Tokens & Est. Cost** | Summed from `.tinyteam-metrics/usage.jsonl` | Cost per merged PR & per verified bug. |

### 5.2 Opt-In Upstream Reporter (`team_tuner` Agent)
- **Strict Opt-In Privacy:** `upstream_feedback.enabled` defaults to **`false`** in `.tinyteam.yml` so external teams never send data anywhere unexpectedly. On **SimplyFit**, we set `upstream_feedback.enabled: true`.
- **When It Runs:** Weekly (only if new human pushbacks, high-comment PRs, or harness workflow errors occurred since the last run).
- **What It Reports:** Reads the human pushback reasons and review comments, strips all repo-specific code/secrets/proprietary domain text, and identifies **generalizable `tinyteam` improvements** (e.g., better false-positive rules for `code_qa`, better visual-diff tolerance in `ux_qa`, missing test-parser edge cases in `summarize_test_report.py`).
- **Upstream Action on `ravisvi/tinyteam`:**
  - Files a structured GitHub Issue on `ravisvi/tinyteam` labeled `agent:team-tuner`, `type:harness-feedback`, `state:needs-triage` (with deduplication fingerprint).
  - If `upstream_feedback.mode: issue_and_draft_pr` is enabled and the fix is a small, self-contained playbook or script tweak (e.g., `scripts/` or `agents/`), `team_tuner` can also open a **Draft PR** directly against `ravisvi/tinyteam`.

### 5.3 Dogfooding `tinyteam` on `ravisvi/tinyteam` Itself (With Public Security Guardrail)
- `ravisvi/tinyteam` has its own `.tinyteam.yml` (`adapter: python-pytest` + shell/workflow tests) running the exact same `code_qa`, `pm`, `triager`, and `developer` agents on `tinyteam`'s own scripts, workflows, and docs!
- When SimplyFit's `team_tuner` agent (or an opted-in community repo's `team_tuner` agent) files a `type:harness-feedback` issue on `ravisvi/tinyteam`:
  1. `tinyteam`'s own **`triager`** evaluates whether the reported pattern is genuine, broadly beneficial (not hyper-specific to one app), and safe.
  2. Once approved, `tinyteam`'s own **`developer`** implements the harness/script/playbook fix, adds unit tests in `tinyteam/tests/`, and opens a PR on `ravisvi/tinyteam`.
- **Strict Prompt-Injection Security Guardrail (Zero Auto-Execution on `team_tuner` / External Issues):**
  - Because `ravisvi/tinyteam` is **public** and `team_tuner` issues summarize external review comments, **no `team_tuner` or external issue may ever trigger `developer` automatically**—even if `triager` thinks it looks valid!
  - On `ravisvi/tinyteam`, `triager` runs read-only on `type:harness-feedback` / `agent:team-tuner` / external issues, posts its analysis, and transitions the issue strictly to **`state:needs-human-approval`**.
  - `developer` on `ravisvi/tinyteam` ONLY triggers when the repository owner (`github.actor == github.repository_owner`) explicitly applies **`state:approved`**.

---

## 6. Feature Request Visibility & PRD Sync on GitHub

To make **all Feature Requests (both PRD items and newly discovered usability ideas) clearly visible in one place on GitHub**:

1. **PRD-to-GitHub Synchronization (`pm`):**
   - On initial setup (and whenever `docs/PRD.md` changes), `pm` extracts remaining `v0` polish goals and `v1+` roadmap features from the PRD and files one canonical GitHub Issue per feature with a `Fingerprint: prd:<slug>` footer.
   - Weekly runs skip already-tracked PRD items and only file genuinely high-utility usability improvements (max 1–2/week; 0 is valid and encouraged).
2. **Scope Separation (`scope:current` vs. `scope:backlog`):**
   - `scope:current`: Fits SimplyFit's active local-first `v0` scope → enters `state:needs-triage` → eligible for `triager` → `developer` PRs.
   - `scope:backlog`: Future `v1+` PRD items (cloud sync, export, wearables, etc.) → visible on your GitHub Board and `v1-roadmap` Milestone, but **excluded from `developer`** until you explicitly move the issue to `scope:current` + `state:approved`.
3. **One-Click GitHub Surfaces (Auto-Created by `bootstrap_github.sh`):**
   - **GitHub Project Board (`SimplyFit Roadmap & QA`):**
     1. **All Feature Requests** — `label:type:feature-request`, grouped by `Scope` (`scope:current` vs. `scope:backlog`) and `State`.
     2. **Triage Queue** — `label:state:needs-triage`.
     3. **Approved & In-Flight PRs** — `label:state:approved,state:in-progress,state:pr-open`.
     4. **Needs Your Approval** — `label:state:needs-human-approval`.
   - **GitHub Milestones:** `v0-polish`, `v1-roadmap`, `v2-future`.
   - **Direct Filter Link:** `https://github.com/ravisvi/fit/issues?q=is%3Aissue+label%3Atype%3Afeature-request`

---

## 7. Testing, Regression & Visual Diff Infrastructure

### What Is Robolectric (and Why It Unlocks Free Cloud UI Diffs)?
> **Robolectric** is an open-source Android testing framework that runs real Android code—including Jetpack Compose UI, Room databases, and ViewModels—**directly inside a normal Java (JVM) unit test** on macOS or Linux, **without booting a slow Android Emulator or needing a physical phone**.
>
> SimplyFit already uses Robolectric with hardware-accelerated Compose rendering (`robolectric.pixelCopyRenderMode = "hardware"` in [`app/build.gradle.kts`](../app/build.gradle.kts)) to run **216 tests across 29 suites** and render PNG screenshots in ~23 seconds. Because it needs **no KVM, GPU, or emulator**, it runs seamlessly on free GitHub Actions `ubuntu-latest` cloud runners!

### Components Built in `tinyteam`
1. **Stack-Agnostic Visual Diff Engine (`scripts/visual_diff.py`)**
   - Compares golden PNGs against freshly rendered PNGs (from Robolectric, Playwright, or any renderer), computes `% pixel diff`, and emits side-by-side **Before | After | Highlighted Pixel-Diff** composite PNGs plus `summary.json`.
2. **JUnit & Visual-Diff PR Report Generator (`scripts/summarize_test_report.py`)**
   - Parses standard JUnit XML (`TEST-*.xml`) and `summary.json` into a clean Markdown report attached to every PR.
3. **Artifact & Metrics Hosting (`tinyteam-artifacts` Orphan Branch)**
   - Stores Before/After/Diff PNGs (for inline PR screenshots) and `.tinyteam-metrics/usage.jsonl` on an orphan `tinyteam-artifacts` branch—keeping `main` clean of binary images and telemetry logs.
4. **Android Compose + Robolectric Adapter (`adapters/android-compose-robolectric/`) & Roborazzi Dual-Output Contract**
   - `SimplyFitGoldenScreenshotTest` uses **Roborazzi (`io.github.takahirom.roborazzi`)** (`captureScreenRoboImage`) on Robolectric Native Graphics to cover all **9 core screens** (`Today`, `Runs`, `RunDetail`, `Strength`, `ActiveWorkout`, `CircuitPlayer`, `TailorSheet`, `TemplateStudio`, `Settings`) at default (`1.0x`, dark theme) and `1.3x` accessibility font scale (light theme) — **18 golden PNGs** in `app/src/test/snapshots/` (`sf_<screen>_dark.png` and `sf_<screen>_light_130font.png`) — capturing both full-screen Compose layouts and secondary overlay windows (`ModalBottomSheet`, `AlertDialog`, `Popup`) without manual `View.draw(Canvas)` or `ShadowDialog` hacks, while enforcing deterministic semantics invariants (`≥ 48dp` interactive touch targets, non-overlapping bounds, and non-clipped labels).
   - **Dual-Output Parity for TinyTeam CI:** Plain `./gradlew testDebugUnitTest --no-daemon` always emits freshly rendered 8-bit PNG actuals into `app/build/outputs/snapshots/` so `visual_diff.py` and `summarize_test_report.py` build `Before | After | Pixel Diff` PR composites without prematurely failing JUnit on intentional UI edits.
   - **Native Roborazzi Tasks & Tolerance:** `roborazzi.outputDir` points to `app/src/test/snapshots/`, enabling `./gradlew recordRoborazziDebug` (also bridged via `-PrecordSnapshots=true`) to update goldens and `./gradlew verifyRoborazziDebug` to verify them using `RoborazziOptions.CompareOptions` (`changeThreshold = 0.0025f`, `SimpleImageComparator(maxDistance = 0.01f, hShift = 1, vShift = 1)`) for cross-OS anti-aliasing stability.

---

## 8. Execution Topology: Serverless GitHub Actions Cloud (Locked: Option B)

With **Option B (GitHub Actions Serverless Cloud)** and **both repos public**:
- **Runs 24/7 even when your laptop is closed** on GitHub-hosted `ubuntu-latest` runners (4 vCPU, 16 GB RAM, JDK 17 + Android SDK).
- **$0/month cloud compute:** Public GitHub repositories receive **unlimited free GitHub Actions minutes** (zero VM provisioning or OS patching).
- **Instant event-driven handoffs:** `triager` runs seconds after `state:needs-triage` is added; `developer` runs seconds after `state:approved` is added.
- **Zero-infra portability:** Anyone installing `tinyteam` gets the exact same laptop-closed serverless cloud pipeline automatically.

### Required Cloud Setup Checklist (on `ravisvi/fit` & `ravisvi/tinyteam`)
1. **Pre-Public Privacy Audit (Before Flipping `ravisvi/fit` to Public):**
   - Verify `ZeroGitSecretPolicyTest` passes and scan full git history (`git log --all`) to confirm zero API keys or `local.properties` were ever committed; review `docs/PRD.md` for anything you'd rather keep private.
2. **GitHub Repository Secrets (`Settings → Secrets and variables → Actions`):**
   - `GEMINI_API_KEY` — Powers all Gemini agent roles (`Neon`, `Carbon`, `Argon`, `Hydrogen`, `Flash` via mapped API IDs).
   - `ANTHROPIC_API_KEY` *(optional)* — Only if enabling Claude Opus/Sonnet failover in cloud.
   - `TINYTEAM_PAT` *(fine-grained PAT scoped to the repo: Issues, Pull Requests, Contents, Workflows)* — Allows agent-applied labels to trigger downstream workflows and agent PRs to trigger CI.
   - `TINYTEAM_UPSTREAM_PAT` *(optional, only when `upstream_feedback.enabled: true`)* — Fine-grained PAT scoped to `ravisvi/tinyteam` (Issues + Pull Requests) so `team_tuner` can report harness feedback upstream.
3. **Branch Protection & Circuit Breakers:**
   - Protect `main` on both repos: require PR + passing CI check; disable force push.
   - Hard `timeout-minutes: 25`, workflow `concurrency` locks, diff-aware 0-token skips, and monthly cost caps.

---

## 9. SimplyFit (`sf`) App Rename & Data Migration Plan

- **Visible Name & Branding:** Update Android launcher/app name (`strings.xml`), UI branding, [`docs/PRD.md`](PRD.md), and [`AGENTS.md`](../AGENTS.md) to **SimplyFit** (short code **`sf`**).
- **Android `applicationId` (`com.ravi.simplyfit`) + Pixel DB Copy:** Update `applicationId` to `com.ravi.simplyfit` (keeping Kotlin source `namespace = "com.ravi.fit"` for clean zero-churn diffs) and provide `scripts/migrate_fit_to_simplyfit_db.sh` to copy your local Room DB (`fit_database*`) and DataStore settings from `com.ravi.fit` → `com.ravi.simplyfit` over `adb` once your Pixel phone is connected.

---

## 10. Consolidated Rollout Decisions Register (All Locked)

| ID | Decision | Locked Setting | Notes | Status |
| :--- | :--- | :--- | :--- | :--- |
| **D1** | **Public harness repo & plugin name** | **`tinyteam`** (`github.com/ravisvi/tinyteam`, public MIT repo, `.tinyteam.yml`) | Clean, paradigm-proof, viral-friendly team brand. | **Locked** |
| **D2** | **Agent roles** | Core 5: `code_qa`, `ux_qa`, `pm`, `triager`, `developer` + Optional 6th: `team_tuner` | Covers QA, UX, PRD/PM, Triage, Dev, and self-improvement. | **Locked** |
| **D3** | **Execution platform & repo visibility** | **Option B: GitHub Actions Serverless Cloud** (`ubuntu-latest`); **both** `ravisvi/tinyteam` and `ravisvi/fit` **public** | Runs when laptop is closed; unlimited free Actions minutes; pre-public secret scan before flipping `fit` public. | **Locked** |
| **D4** | **Cadence** | `code_qa` **3×/wk** · `ux_qa` **2×/wk** · `pm` **Weekly** · `team_tuner` **Weekly (if feedback exists)** · `triager` & `developer` **Event-driven** | Diff-aware 0-token short-circuit when idle. | **Locked** |
| **D5** | **Model routing & token tracking** | Scanners (`code_qa`, `ux_qa`): `Hydrogen (Med)` · `pm`: `Neon (High)` · `triager`: `Carbon (High)` · `developer`: 2-Stage (`Neon` plan for `M/L`/FR → `Hydrogen High`/`Opus Med` code) · `team_tuner`: `Neon (High)` → `Carbon (High)` + built-in token counter & pinned dashboard | Cheap scanners + strong `triager` + Neon planning on complex/FR tasks. | **Locked** |
| **D6** | **Human feedback tracker & dogfooding (`team_tuner`)** | Track `human:pushback` + human-commented rates automatically; opt-in `team_tuner` (`enabled: false` default, `true` on SimplyFit); **NEVER act on `team_tuner` / external issues without explicit human maintainer approval** (`github.actor == repository_owner` adding `state:approved`) | Prevents prompt injection while closing the self-improvement flywheel. | **Locked** |
| **D7** | **Monthly soft token/cost cap** | **`$0/month` default** in `tinyteam` template (explicit opt-in); **`$5/month`** on SimplyFit | Safety valve tracked in `.tinyteam-metrics/usage.jsonl`. | **Locked** |
| **D8** | **Scope label naming** | **`scope:current`** vs. **`scope:backlog`** | Intuitive across any open-source repo. | **Locked** |
| **D9** | **Workflow consumption** | **GitHub Reusable Workflows** (`uses: ravisvi/tinyteam/.github/workflows/...@v0`) + thin caller `.yml` | Like importing a library function: updates to `tinyteam` propagate cleanly without copy-pasting YAML. | **Locked** |
| **D10** | **SimplyFit `applicationId`** | Change `applicationId` to **`com.ravi.simplyfit`** + include safe `adb` DB migration script (`scripts/migrate_fit_to_simplyfit_db.sh`) to copy existing Pixel DB data | Keeps Kotlin `namespace = "com.ravi.fit"` so code stays clean. | **Locked** |
| **D11** | **Oversized PR threshold** | Flag `state:needs-human-approval` + Draft PR if **> 6 files**, **> 1,000 net LOC**, **Room migration**, **new dependency**, or **`scope:backlog`** | Prevents surprise sprawling overnight refactors. | **Locked** |
| **D12** | **PR screenshot & metrics storage** | Orphan **`tinyteam-artifacts`** branch (inline PR images + `usage.jsonl` metrics) | Keeps `main` binary-free while rendering inline Before/After/Diff images in PRs. | **Locked** |
| **D13** | **Initial adapter scope (`v0.1`) & pushback window** | Ship **stack-agnostic core + `android-compose-robolectric` + `python-pytest`**; `triager` pushbacks stay open **7 days** for human override | Immediately powers both SimplyFit (Android) and `tinyteam` itself (Python/shell). | **Locked** |

---

## 11. Phased Implementation Plan (Starts After Your Approval)

1. **Phase A — Build `ravisvi/tinyteam` Public Repo & Antigravity/Jetski Plugin (`v0.1`)**
   - Create public repo `github.com/ravisvi/tinyteam` with `plugin.json`, `README.md`, `LICENSE` (MIT), `assets/logo.svg`, `skills/tinyteam-setup/SKILL.md`, all 6 agent role definitions (`code_qa`, `ux_qa`, `pm`, `triager`, `developer`, `team_tuner`), core scripts (`bootstrap_github.sh`, `visual_diff.py`, `summarize_test_report.py`, `run_agent.py`, `update_metrics_dashboard.py`), reusable GitHub Actions workflows, unit tests (`tests/`), and the `android-compose-robolectric` + `python-pytest` adapters.
   - Dogfood `tinyteam` on `ravisvi/tinyteam` itself (`.tinyteam.yml` + labels + CI + maintainer-gated external triage).
   - Install/link the `tinyteam` plugin locally in Antigravity/Jetski.
2. **Phase B — SimplyFit (`sf`) Pre-Public Audit, Rename & Onboarding**
   - Run full git-history secret scan + rename visible app/docs to **SimplyFit (`sf`)** (and flip `ravisvi/fit` public once confirmed).
   - Run our own `tinyteam-setup` skill on `ravisvi/fit` to generate `.tinyteam.yml` (with `upstream_feedback.enabled: true`), thin `.github/workflows/tinyteam.yml`, golden Robolectric screenshots (`app/src/test/snapshots/`), GitHub labels, Milestones, the **SimplyFit Roadmap & QA** Project Board, and the pinned **TinyTeam Telemetry & Effectiveness Dashboard** issue.
3. **Phase C — PRD Sync & Cloud End-to-End Verification**
   - Configure GitHub Secrets (`GEMINI_API_KEY`, optional `ANTHROPIC_API_KEY`, `TINYTEAM_PAT`, `TINYTEAM_UPSTREAM_PAT`) and branch protection on `main`.
   - Trigger one manual `workflow_dispatch` full loop (`pm` PRD backfill + `code_qa` + `ux_qa` → `triager` → `developer` PR with JUnit report, Before/After/Diff screenshots, and telemetry) + verify `team_tuner` reporting cleanly into `ravisvi/tinyteam`.
4. **Phase D — Enable Schedules & Polish Public `tinyteam` README**
   - Turn on the 3×/2×/1× weekly crons, verify an unattended laptop-closed run, and showcase real anonymized PR/visual-diff/dashboard screenshots in `ravisvi/tinyteam`'s `README.md`.
