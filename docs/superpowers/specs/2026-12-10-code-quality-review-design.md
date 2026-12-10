# Code Quality Review Skill + GOOD_PRACTICES.md for OGNL — Design

Date: 2026-12-10 · Status: draft for approval · Reference: apache/struts #2234, #2243, #2247

## Intent

1. Contributors, and their agents, can't see the conventions the maintainer enforces in review.
   Writing them down lets them follow them before opening a PR.
2. The maintainer's own changes should fix the problem and leave the touched code better
   (boy-scout rule), without small fixes turning into sprawling ones.

## Goals / non-goals / anti-goals

- **Goals:** a tool-neutral `GOOD_PRACTICES.md` at the repo root; the `reviewing-code-quality`
  skill committed in `.claude/skills/`; wiring so contributors find both.
- **Non-goals:** bug hunting (`/code-review`), applying fixes, security review, CI, filing issues
  automatically, the license check (deferred to #773, so no license headers are added here).
- **Anti-goals:** scope creep in small PRs; style-nit noise with no rule behind it; anything
  security-sensitive in the rules or examples; duplicating `CLAUDE.md`.

## Approaches

| # | Approach | Verdict |
|---|----------|---------|
| 1 | Copy the project-neutral Struts skill unchanged + OGNL rules in `GOOD_PRACTICES.md` | **Chosen** (maintainer's call in the request) |
| 2 | User-level skill in `~/.claude/skills` | Rejected: contributors don't get it |
| 3 | No skill; point `/code-review` at `GOOD_PRACTICES.md` | Rejected: no two-bucket triage |

## Decided design

### The skill

Copied byte-for-byte from apache/struts `main` (after #2247): forks a subagent, report holds
only **Fix in this PR** and **Follow-ups**. *Call made:* #2247 removed the verdict, the
paste-ready block and the ticket drafts on purpose; this design follows the current version.
The skill's Follow-up line (title — area — why — rule) is what goes into an issue. The issue
format in `GOOD_PRACTICES.md` guides whoever files it. Changed only if a GREEN scenario shows a gap.

### `GOOD_PRACTICES.md`

Same rule shape as Struts (Rule / Why / In this PR / Follow-up / Example), then "General
principles", "Rules kept in CLAUDE.md" and "Follow-up issues". Rules and their evidence:

| Rule | Evidence |
|------|----------|
| Exception tests use `assertThrows`, never assertions in a `catch` | #772 |
| A test fails when the fix is reverted; cover the boundaries | #644, #682, #688, #753, #590 |
| Test names read as sentences; value ranges are `@ParameterizedTest` | #590, suite |
| Code that may be backported to `ognl-3-4-x` compiles on Java 8, tests included (compiled-mode changes exempt: frozen there); deprecations there use a bare `@Deprecated` | #682, #644, README |
| SonarCloud findings on new code are fixed in the PR; pre-existing ones are follow-ups | #590, #656, #725/#726 |
| No boolean flag arguments | maintainer's call (A) |
| Don't reassign method parameters | maintainer's call (A) |
| Deprecations: Javadoc `@deprecated` + `@Deprecated(since, forRemoval = true)` + a removal issue for the next major. Follow-up: existing deprecations lacking `since`/`forRemoval` | maintainer's call (A); current code lacks `since` |
| `@since` on new types, not their members (e.g. `PropertyResolver`) | maintainer's call (A) |
| No TODOs pointing at unfiled issues; the 10 old TODOs on `main` are follow-ups when touched | maintainer's call (A) |
| Default to no comment; Javadoc claims no more than the code does | #762, #644, #656, #765 |

General principles add: typed fields over raw `Object` (#656), names that say what a method
gates (#682), no memory/class-loader retention in caches (#656, #682, #765).

"Rules kept in CLAUDE.md" points, without restating, to: grammar edited only in `ognl.jjt`,
hand-maintained AST classes, context-root preservation, `Ognl` public API stability.

"Follow-up issues": GitHub issues in orphan-oss/ognl. Plain imperative title; a `[3.4.x]`
prefix for work on `ognl-3-4-x` only; `Compiled mode:` prefix for compiled-mode divergences.
Labels: `improvement` for a code change, `bug` for a defect, `breaking` for a removal in the next
major; never the Renovate labels, never new ones. Body: what, which files, why, the PR it came
from. Contributors put the same in a "Suggested follow-ups" section of their PR description. PR
titles are conventional commits (`feat:`, `fix:`, `test:`, `docs:` …).

### Wiring

- `CLAUDE.md`: a "Code Quality" section — read `GOOD_PRACTICES.md`; run the skill before
  pushing; follow-ups go in the PR description; then the security review routed through
  `SECURITY.md`.
- `CONTRIBUTING.md` (new, short; GitHub links it when a PR or issue is opened): conventions in
  `GOOD_PRACTICES.md`, conventional-commit titles, fix `main` first, vulnerabilities per
  `SECURITY.md` and never in a public issue.
- `README.md` Contributing section: one line linking `CONTRIBUTING.md`.

## Verification

Three GREEN scenarios, sonnet subagents running the skill on realistic OGNL diffs:
1. A test added to a class that still has try/catch exception tests → `assertThrows` in this
   PR; converting the old ones is a follow-up.
2. A `src/main` change adding a boolean flag and a deprecation without `since` → both fix
   items, plus a removal follow-up with the `breaking` label.
3. An interpreted-mode fix using `List.of` near an old TODO → Java 8 fix item, TODO follow-up.

Then a fresh reviewer on the whole diff, then a draft PR titled `docs: ...`.

## Left to the builder

Exact rule wording and examples (from OGNL code, nothing security-related); scenario diffs.
