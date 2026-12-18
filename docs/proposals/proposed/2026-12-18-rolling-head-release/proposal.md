# Publish one rolling TailDroid prerelease from effective default-branch commits

Accepted: 2026-12-18

The owner authorized local implementation and offline verification only. Hosted activation, real credentials, remote writes and device operations require independent authorization.

## Problem

At `ad55a9f`, local `main` and `origin/main` agree. The only local tag, annotated `v1.0.0`, peels to `7b67e21`. [CI](../../../../.github/workflows/ci.yml) checks `main` pushes and pull requests. [Release](../../../../.github/workflows/release.yml) builds `v[0-9]*` tag pushes or a manually supplied tag with full history, signing secrets and `python3 scripts/orchestrate.py verify --profile=release`. It expects tag-derived filenames, uses per-ref concurrency and can overwrite individual assets. Branch pushes have no such publication path. Remote default-branch settings and published assets have not been inspected.

[Gradle](../../../../app/build.gradle.kts) uses `git describe` with a broad tag glob, fallback `0.1.0`, runtime dirty suffixes, total reachable commits for the Companion app and `1000 +` a path-limited history count for the Root module. Those counts at the tag and tip are respectively `113 → 116` and `1050 → 1051`. A clean build can still say `1.0.0`. [Orchestration](../../../../scripts/orchestrate.py) rejects shallow release builds. [Filename validation](../../../../scripts/toolchain.py) rejects `+` and is reused for module metadata in [packaging](../../../../scripts/package_two_in_one.py) and [verification](../../../../scripts/verify_release.py).

[About](../../../../app/src/main/java/moe/kmou424/taildroid/ui/screen/about/AboutUiState.kt) already adds `v` to the hero. [Module health](../../../../app/src/main/java/moe/kmou424/taildroid/core/ModuleProbe.kt) compares live and staged numeric codes against the bundled code. [Installation](../../../../module/customize.sh) checks `appVersionCode` for foreground self-reinstall with a legacy fallback. The inspected app and [module template](../../../../module/module.prop.in) expose no remote release feed. [Android daemon self-update](../../../../tailscaled/patches/06-disable-self-update.patch) is disabled. Automatic updates here mean refreshing the downloadable [Unified release package](../../../adr/0003-single-signed-two-in-one-release-apk.md). Device installation stays explicit.

## Proposal

### Resolve one source and label

On every non-deletion push to the repository's current default branch, reconcile the current remote tip using complete history and tags. Exclude PRs, forks, other branches and the publisher's own refs before granting privileges. Also reconcile after successful stable publication and on trusted manual recovery. Do not use a truncated webhook commit list, path filter or only the tip diff. A docs push may recover a missed code push but never creates an identity itself.

1. Walk first parents from the tip. Use the nearest commit with a canonical `vMAJOR.MINOR.PATCH` tag, decimal components without leading zeros, peeling both annotated and lightweight tags. Require one immutable, increasing stable version per tagged mainline commit. Reject conflicting tags, moved or deleted recorded bases, regressing versions and incomplete history before signing. Ignore side-branch tags, prereleases, malformed names and the reserved `rolling` tag regardless of timestamps. Keep explicit tagged prerelease builds separate. Require the base's stable publication to succeed before promoting its descendants. With no eligible tag, skip publication with a diagnostic. Keep the local development fallback.
2. From the base exclusive through the tip inclusive, compare each tree to its first parent using a full NUL-delimited changed-path list with rename detection disabled. Either endpoint of a move counts. Include additions, deletions and mode changes. Count each commit matching the table once, even across several categories. A merge contributes one if its resulting tree changes inputs relative to parent one, including conflict resolutions. Never recount side commits. Squashes count once, fast-forwards count each effective commit, empty merges count zero. A revert counts as another change even when the whole push has zero net diff.
3. Let `N` be that count and `S` the last matching mainline commit. Build once at detached `S` for the newest eligible snapshot. No trailing docs commit enters the build or label. With `N=0`, including the tag itself and subsequent docs, publish no `+0` APK. After stable success point the rolling notes to that stable version, clear the active rolling selection and retire its assets after verification. Do not create an empty first Release. A new stable tag behind the tip resets the range and recomputes the identity even if `S` is unchanged.

| Counted input | Root module impact |
| --- | --- |
| `app/src/main/**` including resources, translations, assets and Manifest, release source sets, `app/build.gradle.kts`, `app/proguard-rules.pro`, root Gradle build/settings/properties, `gradle/**`, `gradlew`, `gradlew.bat` | Companion app only |
| `ctl/src/**` except `ctl/src/tests.rs`, Cargo manifest, lock and `.cargo` config, `module/**`, `tailscaled/manifest.json`, `tailscaled/transforms.json`, `tailscaled/patches/**`, `scripts/build_ctl.py`, `scripts/build_tailscale.py` | Runtime inputs |
| `scripts/orchestrate.py`, `scripts/toolchain.py`, `scripts/package_two_in_one.py` | Shared build inputs, conservatively treat as module-affecting |

Use one versioned path policy for eligibility and module classification. Exclude dedicated tests, debug-only sources, verification-only scripts, docs, notices, changelogs, agent files, `justfile` and workflow-only edits. This measures production input paths. An inline Rust test edit in a production file counts. `LICENSE`, `NOTICE` and `THIRD_PARTY_NOTICES.md` are packaged text, so text-only corrections wait for the next qualifying build or stable tag. Review new source roots and toolchain pins alongside the policy. Track actual module payload changes separately as described below.

Use `v1.2.3+15.a1b2c3d` publicly and `1.2.3+15.a1b2c3d` as Android `versionName`. Use exactly the first seven lowercase hex digits of `S`, never an automatically lengthening abbreviation. Record full base and source object IDs, policy revision, codes, signer fingerprint and asset digests in the publication record and notes. Never deduplicate by short SHA. Flag collisions and disambiguate downloads by numeric code and full source link. Treat this as display text. SemVer ignores build metadata for precedence and a numeric hash with leading zeros needs no integer conversion.

**Local example.** `git log --first-parent --reverse --name-status v1.0.0..ad55a9f` shows `df58c4b` changing production `ctl/src/main.rs` alongside tests, `ce6615f` changing agent configuration and `ad55a9f` changing documentation. The proposed label is **`v1.0.0+1.df58c4b`** at all three tips, built from `df58c4b10b21244a5d2e90223f72a990416b7f17`. This is a history example, not a published APK.

### Keep upgrade order independent of Git labels

Retain one package ID, Root module ID and trusted release certificate. Stable tags retain plain names and filenames. Mark the single `rolling` GitHub Release as a prerelease with latest disabled, separate from stable notes, tag refs and downloads. No automatic channel switching, updater, parallel installation or signature change. Users can install a later stable build over rolling. An older stable APK may require waiting for a higher code. Never automate downgrades or data deletion.

Use one protected, append-only Git state branch outside the default branch for both official publishers. Serialize reservations and promotions through one publisher with compare-and-swap on the state ref. Seed once from the maximum verified existing official app and module codes and corresponding module source, including any previously distributed builds. Local `113/1050` at `v1.0.0` are evidence for the fixture only. Missing state after initialization, uncertain floors, counter exhaustion or an unexpected writer stop publication. Back up the ledger with the release records.

- Allocate `appVersionCode = max(previous reserved app code + 1, git rev-list --count S)` for every new publication, using the tagged commit for stable. Enforce `1..2100000000`. A stable tag on the rolling source gets a higher code. An exact retry resumes its reservation or returns the verified existing release. No reallocation for an unchanged current identity. Historical stable reruns verify existing assets only. Block stale stable promotion behind already published newer source until reviewed.
- Keep a separate positive signed 32-bit module counter. Compare module inputs to the preceding published module snapshot, including a pinned native toolchain identity. Increment above every reservation when changed, retain the prior module name and code for app-only changes. Detect unexpected differences in shipped runtime files before promotion and stop for investigation. Exclude generated `module.prop`, notices and signing metadata from that comparison. Normalize reproducibility-sensitive build inputs before comparing native digests. New module names use the source build's display version without `v`. A stable build with identical module inputs may still bundle a rolling module name. Numeric equality avoids a false reflash.
- For example, from a verified `113/1050` baseline the sample becomes `114/1051`. An app-only successor gives `115/1051` if its history count is 115. Tagging that same successor stable gives `116/1051`. Keep legacy local/debug computation and dirty markers for unofficial builds. Same-key local release builds outside the ledger have no guaranteed upgrade order.
- Reject automatic publication across non-fast-forward history or a lost recorded base. An operator must reconcile the new default tip and ledger explicitly. After approval, equal or smaller `N`, a rewritten SHA or returning to an older built commit uses a fresh publication generation and higher app code if replacing a different current build. Compare module inputs against the installed lineage's latest published snapshot, increment even for a runtime revert. The same public label can recur. A return to the still-current verified identity is a no-op. Never restore an old APK as an upgrade.

Feed one resolved record to Gradle, BuildConfig, Manifest, packaging and release notes. Preserve `module.prop` fields and independent `aapt2` checks. Add strict version-specific validation for the rolling grammar without relaxing arbitrary path/suffix validation. Map `+` to `-plus-` only in rolling filenames, for example `TailDroid-1.0.0-plus-1.df58c4b-c114.apk`. Use the final basename in `.sha256` and `.idsig` paths. Keep stable and debug naming compatible. Reject inconsistent metadata before upload.

Require the selected source to support this record before building. A return to a pre-migration tree requires a forward revert that retains the versioning contract. Never silently rebuild an old revision with today's scripts or credentials.

### Publish a consistent selection

1. Build and test pinned sources without write access. Require trusted protected default-branch inputs, isolated signing with the existing certificate, minimal permissions, clean workspaces, no secrets in artifacts or logs and unconditional key cleanup. Verify the signed arm64-v8a APK, 16 KB alignment, v2/v3/v4 signature, certificate, metadata, checksum and sidecar as one set. No privileged execution of arbitrary PR or stale dispatch code.
2. Use a common non-cancelling publication group across branch, tag and manual writers. Queue order is unreliable. Recover pending ledger transactions first, then fetch the authoritative refs again. Recompute the candidate immediately before promotion, allow trailing excluded commits, reject superseded generations and stale bases. A cancelled pending run cannot be the only record of work. Reconcile outstanding stable tags and the latest eligible default tip on the next invocation.
3. Create the first `rolling` Release as a draft. Keep its tag fixed as a channel anchor and explicitly link the actual source commit in the body. Warn that GitHub's automatic source archives reference the anchor. Stage uniquely named APK, checksum and v4 sidecar without clobbering active files. Read back names, sizes and digests. Resume only matching staged bytes. Quarantine inconsistent attempts and reserve a new generation before rebuilding exposed bytes.
4. Switch title, body, exact asset links and machine-readable generation in one Release edit, then read back and finalize the ledger. On ambiguous failure inspect the Release before retrying. If already promoted, finalize without another upload. Otherwise retain the previous selection. Remove obsolete or partial assets only after checking references. GitHub asset listing is not transactional. Multiple sets may briefly be visible, so consumers must follow the selected links and digest, never pick the first APK. A push racing the final edit triggers another reconciliation. Never let an older job overwrite a newer promotion.

## Alternatives and owner decisions

- Recommend first-parent integration counts and the input boundary above. Counting every reachable side commit gives larger jumps across merges. Source extensions alone miss translations and patches. Including packaged notices would also publish prose-only changes.
- Recommend the seven-digit source suffix over `+N` alone to distinguish rewritten histories. Keep the public identity separate from codes even when labels repeat.
- Confirm shared signing and package identity for manual in-place upgrades, including the trust expansion from tag releases to protected branch builds. A separate certificate prevents seamless upgrades. A fully parallel channel would also need distinct app, module and runtime identities.
- Confirm the protected state branch, shared stable counter migration, fixed channel tag and temporary visibility of staged assets. Pure history counts cost less but cannot preserve Android upgrade order across rewrites and same-source stable releases. A moving tag adds a second non-atomic public pointer. If mutable prereleases or protected state writes are unavailable, stop before enabling publication.

## Acceptance criteria

### Offline matrix for implementation

Run `python3 -m unittest -v scripts/test_release_version.py scripts/test_rolling_release.py scripts/test_build_scripts.py` after adding the first two suites. Use disposable full local repositories with fixed authors and timestamps, an isolated local bare state remote, a recorded Release transport with injected failures and disposable test keys. Block network access. Start each row from a fresh tagged `A` with known codes, unless specified. Assert the selected full SHA, label, counters, asset digests and exact attempted writes. Skips exit zero with a reason, unsafe state or verification failures exit nonzero without promotion.

| Fixture or transition | Required result |
| --- | --- |
| Replay `7b67e21..ad55a9f` with base `v1.0.0` | One candidate at `df58c4b`, `+1.df58c4b`, one module increment |
| No tag, exact tag, docs only, excluded files only, PR, fork, deleted or non-default branch | No new build or signing. Shallow or incomplete history fails closed |
| Single push `A → resource B → docs C → patch D → tests E` | `+2.<D7>` at D once. Replaying the push does nothing |
| Mixed app/module/docs commit, delete, cross-boundary rename, executable bit change, revert pair | One per qualifying commit, both revert commits counted |
| Two effective side commits merged, empty merge, conflict-only production resolution, squash, fast-forward | Respectively 1, 0, 1, 1, 2 additions |
| Each table category alone, dedicated tests, inline Rust tests, packaged notices, workflow change | Exact classification and module impact above |
| New stable at S, stable between base and S, side tag, `rolling`, RC, moved tag, two stable tags on one commit | Plain stable and no `+0`, recomputed range, ignored non-bases, rejected ambiguity or mutation |
| App-only, runtime change, stable on identical source, live/staged newer or pending, wrong signer, code overflow | Independent counters, no spurious flash or downgrade, unsafe packages blocked |
| Seven numeric digits, colliding short IDs, `+9` to `+10`, malformed version or path traversal | Full-ID comparison and numeric upgrade order, safe filenames, invalid input rejected |
| Rebase with equal N, force push with lower N, return to old source, unchanged current source | Halt divergence, explicit recovery assigns increasing codes, current retry is inert |
| Older build finishes last, docs arrive mid-build, stable races rolling, reservation conflict, pending run dropped | No regression, duplicate or missed effective head after reconciliation |
| Interrupt before or after each upload, corrupt sidecar, lose edit response, crash before ledger finalization, cleanup fails | Last complete selection remains verifiable, retry converges to one selected set without clobbering |

### Integration evidence required before rollout

Run `./gradlew :app:testDebugUnitTest` for module health, pending reboot and display regressions. With dependencies pre-cached and disposable signing configuration, run `just verify release` for rolling and stable fixtures. Check About, live and staged versions, foreground reinstall, reboot and rolling-to-stable upgrades on a disposable rooted device. Separately validate actual repository protections, signing isolation, mutable prerelease behavior, latest stable visibility and interruption recovery in an authorized sandbox. Offline tests cannot establish hosted behavior. None of these implementation checks has run for this draft.

## Risks and rollback

Protect the signer and state branch before enabling unattended builds. Freeze publication on drift, missing history, ref races or signer mismatch. Disable the rolling trigger and withdraw its active links if needed, preserving stable releases, state history and allocated high-water marks. Resume stable publication with the shared counters. For a bad installed build publish a reviewed forward fix with higher codes. Restoring the old counting formula could strand installed devices.

## Checklist

- [x] Verify the history policy and label against the local example and synthetic DAGs.
- [ ] Establish trusted signing boundaries, verified migration floors and recoverable shared reservations.
- [ ] Prove packaging, version display and app/module upgrade compatibility.
- [x] Exercise stale writers, interruptions and recovery offline before any hosted trial.
- [ ] Verify the single prerelease and stable isolation in an authorized sandbox and document recovery before rollout.

## Progress

2026-12-18 — Local implementation and offline verification only. [Operator prerequisites and recovery](../../../design/architecture.md#operator-prerequisites-and-recovery) describe activation and the independent migration review. The enable variable remains an external prerequisite.

- Replayed the local `v1.0.0..ad55a9f` graph in an isolated Git fixture. The planner selected `df58c4b` and `1.0.0+1.df58c4b`. A simulated Release transport accepted the three verified files and a repeated plan performed no new publication. The APK was compiled from the changed working sources with fixture metadata. The historical tree supplied the graph only.
- The three Python suites in the offline matrix passed 75 tests. Parsed the workflow, checked filter cases locally and ran ShellCheck on all shell steps. GitHub Actions expression evaluation and the live Release API remain unverified.
- `just verify release` passed for both disposable-key fixtures with Gradle offline, Cargo offline and the Go proxy disabled. The rolling `114/1051` and stable `115/1051` packages shared the same runtime digest. The isolated unsigned build, sign, certificate check and migration seed also passed. Debug JVM results showed 228 tests with zero failures, errors or skips. Local Go was 1.27.5. Hosted toolchain parity remains unverified.
- Production floors, signer custody, branch protections, mutable Release behavior, actual upgrade/reboot on a rooted device and rollout remain outside the offline authorization. Keep this record open pending that evidence.
