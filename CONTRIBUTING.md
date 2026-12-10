# Contributing to OGNL

Thanks for helping. A few things make a pull request easy to review and merge.

## Before you write code

- Read [`GOOD_PRACTICES.md`](GOOD_PRACTICES.md): the code and test conventions checked in review.
  If you use Claude Code, run the `reviewing-code-quality` skill on your branch before opening the
  pull request and fix its "Fix in this PR" items.
- Build and test commands are in [`CLAUDE.md`](CLAUDE.md).
- If an AI agent helps you, point it at [`AGENTS.md`](AGENTS.md); most agents read it on their own.

## Pull requests

- Target `main`. Fixes land on `main` first; a backport to the `ognl-3-4-x` maintenance branch is a
  separate pull request titled `[3.4.x] fix: ...`.
- Title the pull request as a conventional commit: `fix: ...`, `feat: ...`, `test: ...`, `docs: ...`.
- Improvements that reach beyond your change go in a "Suggested follow-ups" section of the pull
  request description, not in the pull request itself.

## Security

Never report a vulnerability in a public issue or pull request. Follow [`SECURITY.md`](SECURITY.md).
