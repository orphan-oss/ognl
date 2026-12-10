# Code Quality Review for OGNL Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Commit the project-neutral `reviewing-code-quality` skill, an OGNL `GOOD_PRACTICES.md`, and the wiring that points contributors at both.

**Architecture:** The skill is copied unchanged from apache/struts `main`; everything OGNL-specific lives in `GOOD_PRACTICES.md`. GREEN scenarios run the skill on synthetic OGNL diffs to prove the rules drive the right buckets.

**Tech Stack:** Markdown, Claude Code skills, `gh`.

**Spec:** `docs/superpowers/specs/2026-12-10-code-quality-review-design.md`

## Global Constraints

- Work only in `.worktrees/code-quality-review` (branch `docs/code-quality-review`); never edit `/Users/lukaszlenart/Projects/Apache/struts`.
- No license headers (deferred to #773).
- Nothing security-sensitive in rules or examples; security routes to `SECURITY.md`.
- Labels: only `improvement`, `bug`, `breaking` for follow-ups; never new ones.
- Maintenance branch is `ognl-3-4-x`; title prefix `[3.4.x]`.
- Rules that `CLAUDE.md` already states are pointed to, not restated.
- Commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

- A diff touching only `GOOD_PRACTICES.md`/`CLAUDE.md` → skill says documentation-only and stops (skill behaviour, unchanged; checked by reading).
- A compiled-mode-only change using Java 17 APIs → must NOT get the Java 8 finding (compiled mode is frozen on 3.4.x). Covered in Task 3 scenario 3's variant.
- A finding that touches `MemberAccess` → tripwire withholds it, not written as a rule example. Checked in Task 4 review.
- Old deprecations without `since` in an untouched method → Follow-up, never Fix in this PR. Scenario 2.
- Old TODOs in an untouched method → Follow-up. Scenario 3.

---

### Task 1: Copy the skill and write GOOD_PRACTICES.md

**Files:**
- Create: `.claude/skills/reviewing-code-quality/SKILL.md` (copy of struts `main`)
- Create: `GOOD_PRACTICES.md`
- Add: spec and this plan

- [ ] **Step 1:** `mkdir -p .claude/skills/reviewing-code-quality && git -C /Users/lukaszlenart/Projects/Apache/struts show main:.claude/skills/reviewing-code-quality/SKILL.md > .claude/skills/reviewing-code-quality/SKILL.md`; verify `grep -ci struts` returns 0.
- [ ] **Step 2:** Check that `.gitignore` doesn't ignore `.claude/skills/` (`git check-ignore -v`); if it does, add a negation.
- [ ] **Step 3:** Write `GOOD_PRACTICES.md`: intro (as in Struts, with links to `CLAUDE.md`, `CONTRIBUTING.md`, `SECURITY.md`), the eleven rules in the spec's table order, each with Rule / Why / In this PR / Follow-up / Example; examples drawn from OGNL code (`OgnlContextTest` #772 diff, `PropertyResolver` `@since 3.5.0`, `OgnlContext` deprecations, `ListPropertyAccessor` TODO). Then "General principles", "Rules kept in CLAUDE.md", "Follow-up issues" exactly as the spec words them. `since` = root `pom.xml` version without `-SNAPSHOT`; next major = 4.0.
- [ ] **Step 4:** Commit: `docs: add GOOD_PRACTICES.md and a reviewing-code-quality skill`.

### Task 2: Wiring

**Files:**
- Modify: `CLAUDE.md` (new "Code Quality" section after "SonarCloud")
- Create: `CONTRIBUTING.md`
- Modify: `README.md` Contributing section

- [ ] **Step 1:** `CLAUDE.md` "Code Quality": read `GOOD_PRACTICES.md` before writing code; before pushing, run `reviewing-code-quality` and resolve "Fix in this PR"; follow-ups go in the PR description; then the security review routed through `SECURITY.md`.
- [ ] **Step 2:** `CONTRIBUTING.md` (≤ 30 lines): conventions in `GOOD_PRACTICES.md` (Claude users run the skill); conventional-commit PR titles; fix on `main` first, backports to `ognl-3-4-x` are titled `[3.4.x] …`; "Suggested follow-ups" section in the PR description; vulnerabilities go per `SECURITY.md`, never a public issue.
- [ ] **Step 3:** README Contributing: one line linking `CONTRIBUTING.md`.
- [ ] **Step 4:** Commit: `docs: point contributors at GOOD_PRACTICES.md`.

### Task 3: GREEN scenarios

Each scenario: write a synthetic diff to the scratchpad (never committed), dispatch a sonnet subagent with the skill text, `GOOD_PRACTICES.md` and `CLAUDE.md` paths, and the diff file in place of `git diff`. The prompt does not name the expected findings.

- [ ] **Scenario 1:** add a test method to `OgnlExceptionTest`-like class that still has try/catch-assert tests, and the new test itself uses try/catch. Expected: Fix — new test uses `assertThrows`; Follow-up — convert the remaining try/catch tests (`improvement`).
- [ ] **Scenario 2:** `src/main` change adding `boolean` flag to a public method and a new `@Deprecated(forRemoval = true)` without `since`, in a class whose other deprecations lack `since`. Expected: Fix — split the flag, add `since`; Follow-ups — removal issue for 4.0 (`breaking`), `since` on old deprecations.
- [ ] **Scenario 3:** interpreted-mode fix in `ListPropertyAccessor` using `List.of` in the method next to an existing TODO, plus a variant touching only `ognl.enhance`. Expected: Fix — Java 8 replacement; Follow-up — old TODO; variant gets no Java 8 finding.
- [ ] **Step:** For any miss, fix `GOOD_PRACTICES.md` wording (skill only if the gap is in the skill), rerun that scenario, commit `docs: tighten ...`.

### Task 4: Review and draft PR

- [ ] **Step 1:** Fresh reviewer agent (main model) on `git diff origin/main...HEAD` with the spec: accuracy of every cited PR, no security content, no duplication of `CLAUDE.md`, rule consistency with the code.
- [ ] **Step 2:** Apply accepted findings; commit.
- [ ] **Step 3:** Docs-only diff → `/security-review` not required by the code-only rule; state that in the hand-off.
- [ ] **Step 4:** Push and `gh pr create --draft --title "docs: add GOOD_PRACTICES.md and a reviewing-code-quality skill"`, body: summary, scenario results, "Refs #773" not used (unrelated); no session links; ends with the attribution line.
