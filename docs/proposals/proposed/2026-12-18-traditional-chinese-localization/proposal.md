# Proposal: Add Traditional Chinese to the Companion app

Accepted: 2026-12-18

Governing documents: [ADR 0004](../../../adr/0004-clean-room-dual-theme-companion-app.md), [UI Design System](../../../standards/ui-design-system.md), [Companion screen specifications](../../../design/ui-screens.md).

## Problem

At baseline `ad55a9f`, both English and Simplified Chinese catalogs contain 422 strings, four plurals, and the four-item `refresh_texts` array. All resource keys and the formatting tokens of 48 formatted strings match. The selectable app languages are System, `zh`, and `en`. `AppLanguage.current()` reads only the language subtag of the first application Locale on API 33+, which loses Chinese script and region. Android infers Hans for bare `values-zh`, so a Traditional Chinese system locale can display English or a subsequent preferred language. The build filters `en` and `zh`; the manual locale configuration and packaged four-navigation-string gate only cover those languages.

Android [multi-script resource matching](https://developer.android.com/guide/topics/resources/multilingual-support#multi-script) recommends script-level BCP 47 qualifiers. TailDroid's minimum API 31 supports them. [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages#use-localeconfig) use BCP 47 tags in the manifest-linked locale declaration and `LocaleManager`.

## Proposal

- Keep English in `values/strings.xml`, move the existing Simplified Chinese catalog to `values-b+zh+Hans/strings.xml`, and supply a complete `values-b+zh+Hant/strings.xml`. Preserve existing resource IDs and Simplified Chinese wording. Keep English as the ultimate fallback. Use `en`, `b+zh+Hans`, and `b+zh+Hant` in Gradle's locale filters and `en`, `zh-Hans`, `zh-Hant` in the manual `locales_config.xml`. Retain resource shrinking and release packaging checks.
- Both toolkits use the existing `AppLanguage` selection and shared catalogs. The choices are System, `简体中文`, `繁體中文`, and `English`; language autonyms stay fixed across locales. Provide one reviewed, general-purpose Traditional Chinese catalog for Taiwan, Hong Kong, and Macau, using consistent technical terminology (for example `設定`, `節點`, `裝置`, `網路`, `檔案`, `出口節點`). Preserve brand/protocol names, addresses, actual device names, file paths, accounts, user input, and raw upstream output. Keep the array order, XML escaping, newlines, format indexes, argument types, precision, escaped percent signs and repeated arguments; permit position-indexed arguments to be reordered. Traditional Chinese needs the `other` plural quantity.
- Continue using `LocaleManager` on API 33+ and the `taildroid_locale/language` SharedPreferences plus context wrapper on API 31–32. Read the full Locale, respect explicit script before inferred script/region and normalize bare legacy `zh` to Simplified Chinese. New explicit selections use `zh-Hans` and `zh-Hant`. Clearing an app override restores System and preserves the platform's preferred language list. Preserve existing explicit selections across same-API app upgrades; retain the existing API split for Android OS upgrades. Unknown stored language choices resolve to System. No separate language store or library is introduced.
- Verify both native toolkit pickers and settings summaries along with `MainActivity`, `ShareToTaildropActivity`, `TaildroidViewModel`, `ReceivedFiles`, `TaildropTransferService`, `TaildropArrivalProvider` (`:push`), and `TailscaleTileService` (`:tile`). Newly generated same-process text uses the current selection, and newly started independent processes read the stored choice. Existing independently running processes need not synchronize live on API 31–32. Previously posted notices need not be rewritten and changing language must not interrupt transfers. Android 33+ continues using system locale synchronization.
- Device-name functionality remains independent. When integrated, add Traditional Chinese `peer_machine_name` = `裝置名稱` and `peer_reported_hostname` = `回報的主機名稱` alongside the other branch's English and Simplified Chinese keys. Retain full resource parity in the standalone branch if those keys have not been introduced; at integration rerun the catalog parity, format and packaging gates. Apply the same parity rule to other concurrent changes. Preserve actual names without localization.
- Update living UI standards and architecture to describe the three locales, script qualifiers and packaging gates. Keep the binding dual-toolkit architecture and frozen historical proposals. Scope excludes device-name behavior, per-region catalogs, runtime transliteration, Root module, `tailscaled`, and real device or account changes.

## Alternatives

- `values-zh-rTW` alone: does not establish a script baseline for all three regions.
- Retain unqualified `values-zh` plus `values-b+zh+Hant`: relies on the implied Hans script and retains inconsistent resource conventions. Explicit script qualifiers are preferred with legacy preference compatibility.
- Separate full catalogs for Taiwan, Hong Kong, and Macau: duplicates translation and testing without a requirement for region-specific copy.
- AppCompat or a runtime translation dependency: the existing Android APIs already cover the supported versions.

## Acceptance criteria

### Locale selection and fallback

| App-selected or system locale | Expected catalog |
| --- | --- |
| `zh`, `zh-Hans`, `zh-CN`, `zh-SG`, `zh-Hans-MO` | Simplified Chinese |
| `zh-Hant`, `zh-TW`, `zh-HK`, `zh-MO`, `zh-Hant-TW`, `zh-Hant-HK`, `zh-Hant-MO`, `zh-Hant-CN` | Traditional Chinese |
| `en`, `en-US`, `en-GB` | English |
| Empty application locale | Follow System; ordered system language list |
| Unsupported system preference | Next supported preference, or default English |

- API 31–32 and API 33+ both retain the language selection after recreation and cold startup. API 33+ app and Android Settings choices agree in both directions. Existing explicit `zh` retains its Simplified Chinese meaning after installation upgrade. Explicit application choices override the system's opposite Chinese script and switching back to System restores platform matching. A single Chinese script must not fall back across scripts; in a multi-locale system list the platform's ordered fallback still applies.
- In both toolkits verify the choice, summary, representative pages, refresh array, peer details, long strings, formatted latency and percentages, Taildrop and split-tunnel counts 0/1/2. Confirm that sharing, toast, QS status and newly created transfer/arrival notifications respect the locale contract. Check the real SDK 31–32 and 33+ paths where a disposable test environment is available; explicitly record unverified runtime and upgrade cases. Actual device and account operations are excluded from this assignment.

### Source and package gates

- All three catalogs have the same typed keys, without duplicate or empty translations; array lengths and order match. Every plural includes `other` and branch formatting matches the corresponding default quantity (or default `other`). Test argument reorder, missing or extra arguments, type/precision changes, escaped percents, missing/duplicate entries, missing plural `other` and array length mismatches. Extend existing Taildrop arrival and settings summary tests to all three catalogs.
- `verify_locales` checks default, Hans and Hant on the four core navigation strings and the added language label in the actual packaged resource table; tests reject missing variants, bare/region-only substitutes and absent default resources. Confirm packaged locale declarations and representative retained arrays/plurals. Keep packaging/signature checks. Source parity guarantees complete app-owned catalogs independently of shrink removing unused resource IDs.

### Verification

```bash
python3 -m unittest scripts.test_build_scripts.VerifierTests
./gradlew :app:testDebugUnitTest --tests '*AppLanguageTest' --tests '*SettingsUiStateTest' --tests '*TaildropArrivalProviderTest'
./gradlew :app:testDebugUnitTest :app:ktlintCheck
just verify debug
just verify release
```

Inspect the actual APK with `aapt2 dump resources` and `aapt2 dump xmltree --file res/xml/locales_config.xml` (locate the compiled XML path if rewritten). Full Unified release package verification requires existing build inputs and signing configuration. Runtime tests require emulator images for the relevant SDK levels. No results are inferred from JVM tests for the actual Android UI, installation upgrade, or framework behavior.

## Risks

- Android may normalize or clear an existing legacy `zh` application override on package upgrade. Preserve compatibility in the app and check framework behavior with an install-upgrade test when a disposable device is available.
- API 31–32 SharedPreferences does not synchronize an independently running process's caches. New process startup is the accepted boundary, and changes must not interrupt Taildrop.
- Shared resource files can conflict with device-name and other concurrent changes. Keep standalone catalogs complete and check the integrated three-catalog keys and formatting before delivery.

## Checklist

- [x] Owner accepts general Traditional Chinese, existing API split, and the independent-process restart boundary.
- [x] Synchronize locale tags, resource qualifiers, filters and legacy preference handling.
- [x] Complete the three catalogs and verify affected language consumers; integrate any device-name keys when present.
- [x] Strengthen resource/format and APK locale gates, update existing tests and living documentation.
- [ ] Record static, JVM, debug/release and runtime verification, including explicit environment gaps.

## Progress

Implementation and self-review completed on the standalone Traditional Chinese branch. The release and remaining runtime verification gates are still open.

- **Source parity:** Each catalog contains 423 strings, four plurals and one four-item array (428 typed resources). The new language autonym is the only additional key on this branch. `peer_machine_name` and `peer_reported_hostname` are absent from the standalone English/Hans catalogs; add `裝置名稱` and `回報的主機名稱` in the Hant catalog when integrating their source keys. The parity gate prevents a partial merge.
- **Automated tests:** `python3 -m unittest scripts.test_build_scripts.VerifierTests` passed (11 tests, including format and locale failure fixtures); `python3 -m unittest scripts.test_build_scripts` passed (60 tests); targeted AppLanguage, SettingsUiState and TaildropArrivalProvider JVM tests, full `:app:testDebugUnitTest :app:ktlintCheck` (230 JVM tests), and `:app:assembleDebug :app:assembleRelease` passed. The complete `just verify debug` passed (59 Rust, 83 Python, JVM/ktlint, runtime dependencies, signed debug Unified release package and native payload audit). Direct `verify_locales` checks passed on both Companion app APKs, including the R8-shrunk unsigned release APK, and the signed debug Unified release package. Actual `aapt2` dumps contained the two script-qualified configurations, default English, all three compiled locale declarations, the four-entry refresh array and Traditional Chinese `other` plurals. Release signing configuration is absent in this worktree, so `just verify release` and a signed release audit remain unverified.
- **Disposable Android API 37 emulator:** Used `adb shell cmd locale set-device-locale` and `set-app-locales`, cold-launched the Companion app, and inspected actual Overview and Appearance labels. The raw app locales `zh-TW`, `zh-HK`, `zh-MO` selected Traditional Chinese and rendered `總覽`; the corresponding system `zh-Hant-TW`, `zh-Hant-HK`, `zh-Hant-MO` with empty app override showed `跟隨系統` and `總覽`. Explicit Hant over a Hans system and Hans, legacy `zh`, and English over a Hant system all rendered the expected catalog. In the actual Material 3 and Miuix Appearance pickers, choosing Traditional Chinese set `zh-Hant`, choosing Simplified Chinese set `zh-Hans`, and choosing System cleared the app LocaleList. A same-package, debug-signed installation-upgrade fixture with the legacy `en`/`zh` locale config preserved the `zh` application locale when replaced by the current app; the new app showed `概览`.
- **Disposable Android API 32 emulator:** Installed a debug-signed legacy locale config fixture, seeded its `shared_prefs/taildroid_locale.xml` with `language=zh`, then upgraded to the current app. It rendered Simplified Chinese with the correct selected label. The Material 3 picker wrote `zh-Hant`, recreated the Activity with the Traditional Chinese UI, and retained that language on cold launch. Miuix rendered Traditional Chinese, wrote `zh-Hans` on selection, and retained Simplified Chinese after emulator restart. Its System choice cleared the stored tag, recreated in English, and retained the system default on cold launch. UIAutomator could return a null root while the old dropdown window was exiting during recreation; screenshots showed the localized screens and cold launches confirmed persisted choices. The first API 32 emulator terminated and the checks resumed in the same disposable AVD after restart.
- **Android resource probe:** On API 32 and 37, a temporary instrumentation APK queried actual installed app resources using `createConfigurationContext` and real `Resources.getString`, `getStringArray`, and `getQuantityString`. Passed raw region tags and explicit script overrides in the table, unsupported locale fallback, ordered multi-locale fallback, positional arguments, floating-point latency, escaped percent, four refresh entries, and all four plurals at counts 0/1/2. A separate resource fixture with only English and Hans confirmed that a single Hant locale falls back to English, never Hans. This probe and the legacy fixture were local test artifacts.
- **Independent process and sharing checks (API 32):** With each persisted language seeded before a new process startup, synthetic local file arrivals through the actual `:push` provider returned `ok=true` and posted `收到來自 locale-test 的檔案 ...` and `收到来自 locale-test 的文件 ...` respectively. The actual `:tile` service bound by SystemUI after Hant process startup reported `secondaryLabel=無法使用`. The actual share overlay opened in Hant and rendered `傳送至裝置`, `沒有要傳送的檔案` and the corresponding guidance. No live Tailnet account, real device, or active external transfer was used. Active-transfer foreground notification changes and other root-dependent runtime screens still need end-to-end checks in an authorized test environment; API 32 covers the shared old API implementation branch, with no separate API 31 runtime run. Real device deployment and signed release publication have not been performed.
