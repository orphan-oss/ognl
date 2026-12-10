# AI Agents in OGNL

This file is for AI agents in two roles: helping a security researcher evaluate and report a potential vulnerability, and helping a
contributor prepare a pull request. The rules below apply in whichever role you are in; the workflows are under their own headings.

[`SECURITY.md`](SECURITY.md) is the source of truth for what counts as a vulnerability in OGNL and how to report one. **Read it first
and follow it.** The vulnerability workflow below is a short wrapper around that policy; it does not replace it.

## Workflow: Evaluating a Potential Vulnerability

Before drafting any report, opening an issue, posting publicly, or reaching a security conclusion:

1. **Assess** the finding against [`SECURITY.md` § Security model](SECURITY.md#security-model), including its lists of what counts as a
   vulnerability and what does not. If it matches the "What does not" list, stop and explain; do not draft a report. If you are
   unsure, report it privately.
2. **Report privately** through the channels in [`SECURITY.md` § Reporting a Vulnerability](SECURITY.md#reporting-a-vulnerability).

Do not open a public GitHub issue, pull request or discussion for a suspected vulnerability before private triage.

## Workflow: Before Opening a Pull Request

Before pushing a branch or opening a pull request. Steps 1 and 2 are skipped when every changed file is Markdown or plain text (a
comment-only edit to a source or build file still counts as code); step 3 applies to every change, documentation included:

1. **Review the branch against [`GOOD_PRACTICES.md`](GOOD_PRACTICES.md)** and fix what belongs in this pull request; wider improvements
   go in a "Suggested follow-ups" section of the PR description. Do this first, so the security review sees the final diff.
2. **Review the final branch diff for security issues** with whatever security-review tool your environment provides, judging each
   candidate finding against [`SECURITY.md` § Security model](SECURITY.md#security-model). When in doubt, treat it as security-sensitive.
3. **Stop before pushing if the diff fixes, describes, or hints at a suspected vulnerability, or the review turns up one in existing
   code.** Push nothing and open no pull request; tell the contributor to report it privately per
   [`SECURITY.md`](SECURITY.md#reporting-a-vulnerability). A pushed branch or public pull request is already a disclosure. If the diff
   itself introduces a weakness, fix it in the branch before pushing, or drop the change.

## Rules for AI Agents

- **Follow the code conventions in [`GOOD_PRACTICES.md`](GOOD_PRACTICES.md).** Read it before writing code.
- **Follow [`CLAUDE.md`](CLAUDE.md) for build commands and the parser, AST and context-root rules**, whichever agent you are.
- **Never submit a pull request that fixes a suspected vulnerability.** Vulnerability fixes go through the private security process; see
  step 3 of the pull-request workflow above.
- Do not speculate beyond what can be demonstrated. If severity is uncertain, say so explicitly.
