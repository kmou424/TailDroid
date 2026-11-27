set positional-arguments

# List the available recipes.
default:
    @just --list

# Fetch, prepare, build, and verify the Android tailscaled binary.
tailscale:
    python3 scripts/orchestrate.py tailscale

# Build and verify the static Root module control binary.
ctl:
    python3 scripts/orchestrate.py ctl

# Assemble the Companion APK.
app profile="debug":
    ./gradlew {{ if profile == "debug" { ":app:assembleDebug" } else if profile == "release" { ":app:assembleRelease" } else { error("profile must be debug or release") } }}

# Build and sign the Unified release package.
package profile="release" suffix="":
    python3 scripts/orchestrate.py package --profile="$1" --suffix="$2"

# Run the Python build-script tests.
test-scripts:
    python3 scripts/orchestrate.py test-scripts

# Check and test the Rust control binary.
test-ctl:
    python3 scripts/orchestrate.py test-ctl

# Run Companion JVM tests and ktlint.
test-app:
    ./gradlew :app:testDebugUnitTest :app:ktlintCheck

# Run all tests.
test:
    python3 scripts/orchestrate.py test

# Run tests, build the Unified release package, and audit it.
verify profile="debug" suffix="":
    python3 scripts/orchestrate.py verify --profile="$1" --suffix="$2"

# Lint Kotlin, Rust, and Root module scripts.
lint:
    ./gradlew :app:ktlintCheck
    cd ctl && cargo fmt --check && cargo clippy --all-targets -- -D warnings
    shellcheck -s sh module/customize.sh module/service.sh module/uninstall.sh module/META-INF/com/google/android/update-binary

# Format Kotlin and Rust sources.
fmt:
    ./gradlew :app:ktlintFormat
    cd ctl && cargo fmt
