# Resume the 3.3.x line and release 3.3.6

Issue: [#783](https://github.com/orphan-oss/ognl/issues/783). Related: [#778](https://github.com/orphan-oss/ognl/issues/778).

## Intent

Apache Struts 6.x depends on OGNL 3.3.5 and can't move to 3.4.x in a minor release, because 3.4.0 changed the
extension interfaces from `Map` to `OgnlContext`. `ognl-3-3-x` therefore gets releases again until 2027-06-30,
the planned end of life of Struts 6.x.

## Goals

- `ognl-3-3-x` can be released to Maven Central with the process used on `ognl-3-4-x`.
- 3.3.6 contains the fix for CVE-2026-113730 (GHSA-crwc-vw2r-qr6m) and what is already on the branch: version bumps,
  of which only javassist 3.29.0-GA to 3.30.2-GA reaches users.
- After 3.3.6 the line stays open for security fixes and for fixes Struts 6.x needs, each with its own issue.

## Non-goals

- Features, compiled-mode fixes, or any change to the public API or extension interfaces.
- Other fixes from 3.4.x in 3.3.6. In particular, exact property-name matching (#657) stays out: it can break
  expressions that work on 3.3.5.
- Optional javassist, JUnit 5 or build-time parser generation on 3.3.x.

3.3.6 fails its purpose if a 3.3.5 user has to change code, configuration or dependencies to adopt it.

## Constraints

- Java 8 bytecode; the release is built on JDK 8.
- The block list gains only `Method`, `Constructor` and `Field`, as in 3.4.13. `SECURITY.md` says it is not extended
  further.
- The maintainer runs the release. `autoPublish` is on, so `release:perform` publishes without a manual step.

## Approaches

1. **Add the publishing parts to the existing 3.3.x `pom.xml` (chosen).** Keeps the artifact close to 3.3.5. Costs
   two slightly different poms until June 2027.
2. **Take the whole 3.4.x `pom.xml`.** Aligns the lines, but brings optional javassist, JUnit 5 and generated
   parsers, so 3.3.6 would not be a drop-in replacement.
3. **Upload a hand-built bundle to Central.** Fastest once, but repeated by hand for every later release.

## Design

### PR 1, `ognl-3-3-x`: build and CI

- `pom.xml`: remove the `oss-parent` parent. Copy from 3.4.x the `central-publishing-maven-plugin`,
  `maven-release-plugin`, `maven-deploy-plugin` and the `release` profile with `maven-gpg-plugin`, at the same versions.
- `pom.xml`: point `url`, `scm` and `issueManagement` at `orphan-oss/ognl`. Declare the source encoding, which the
  removed parent used to set.
- Sources and javadoc jars stay attached, as they are today.
- Maven wrapper 3.10.0, which `central-publishing-maven-plugin` 0.12.0 supports.
- CI: same workflow as 3.4.x on JDK 8, 11, 17 and 21, with a snapshot deploy from the JDK 8 job on `ognl-3-3-x`.
- Dependencies, compiler settings, test selection and the checked-in parser don't change.

### PR 2, `ognl-3-3-x`: advisory fix

- Port the `OgnlRuntime.invokeMethod` change and its test from 3.4.x commit `f4c17f79`.
- Add a 3.3.6 entry to `docs/VersionNotes.md`.

### PR 3, `main`: policy

- `SECURITY.md`: 3.3.x is supported until 2027-06-30.
- `README.md`: add the 3.3.x row to "Release lines": Java 8, security fixes and fixes needed by Struts 6.x.
- `renovate.json`: add `ognl-3-3-x` for security updates only. If Renovate can't do that for a non-default branch,
  leave the branch out and update by hand.

### Maintainer steps

1. Add a ruleset for `ognl-3-3-x` like the one for `ognl-3-4-x`, once PR 1 has made `build (8)` pass.
2. Add the 3.3.x row to #778.
3. Release 3.3.6 on JDK 8 after PRs 1 and 2 are merged.
4. Once 3.3.6 is on Central, split the advisory's affected range into `<= 3.3.5` (fixed in 3.3.6) and
   `>= 3.4.0, <= 3.4.12` (fixed in 3.4.13). The global advisory needs a separate request to GitHub. Until both are
   changed, scanners keep flagging 3.3.6.

## Verification

- The full test suite passes on JDK 8, 11, 17 and 21, and the ported test fails without the fix.
- `verify` on JDK 8 produces the main, sources and javadoc jars. Signing is checked by the maintainer with the
  `release` profile.
- The main jar has the same class list as 3.3.5, and an API comparison shows no incompatible change.
- The effective pom has the same compile dependencies as 3.3.5, apart from the javassist version.
- The first snapshot deploy from `ognl-3-3-x` succeeds before the release starts.

## Left to the builder

- Plugin order and property names in `pom.xml`.
- The API comparison tool.
