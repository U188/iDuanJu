#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${SIMULATOR_ID:?Set SIMULATOR_ID to your own booted iOS simulator UUID}"
ROOT="$(pwd -P)"
mkdir -p "$ROOT/artifacts/source-compat"
export TEST_RUNNER_STV_COMPAT_COLLECTION="$ROOT/android/app/src/androidTest/assets/source-compat/filter-sources.json"
export TEST_RUNNER_STV_COMPAT_BOOK="$ROOT/examples/source-compat/classic-source.json"
export TEST_RUNNER_STV_COMPAT_BUNDLE="$ROOT/examples/source-compat/legal-animation.idjplugin"
export TEST_RUNNER_STV_COMPAT_AI="${STV_COMPAT_AI:-0}"
export TEST_RUNNER_STV_SHOT_DIR="$ROOT/artifacts/source-compat"
packages=()
if [[ -n "${SOURCE_PACKAGES:-}" ]]; then packages=(-clonedSourcePackagesDirPath "$SOURCE_PACKAGES"); fi
xcodebuild -project Jiebudiao.xcodeproj -scheme Jiebudiao -destination "platform=iOS Simulator,id=$SIMULATOR_ID" \
 -derivedDataPath "${DERIVED_DATA:-/tmp/idj-source-compat-dd}" \
 "${packages[@]}" test \
 -only-testing:JiebudiaoTests/PluginTests/testInstallerRejectsUnsafeRedirectsAndHeaders \
 -only-testing:JiebudiaoTests/PluginTests/testAIMirrorRequiresCatalogNotLandingPage \
 -only-testing:JiebudiaoTests/PluginTests/testOptInHuangguoAIReadOnlyPipeline \
 -only-testing:JiebudiaoTests/PluginTests/testOptInM3UBundleThroughNativeRuntime \
 -only-testing:JiebudiaoTests/PluginTests/testSubscriptionRejectsForeignWithoutClobberingCache \
 -only-testing:JiebudiaoTests/PluginTests/testSubscriptionRefreshPersistsAndRejectsForeignUpdate \
 -only-testing:JiebudiaoTests/RealRankRegressionTests/testUnsupportedFormatsAreNotBadSources \
 -only-testing:JiebudiaoTests/RealRankRegressionTests/testMultilinePostBookURLPreservesIdentity \
 -only-testing:JiebudiaoTests/RealRankRegressionTests/testDependentFiltersRegenerateUrlsAndStayScoped \
 -only-testing:JiebudiaoTests/RealRankRegressionTests/testOptInTwoRealSourcesFilterRequests \
 -only-testing:JiebudiaoTests/RealRankRegressionTests/testOptInPublicDomainClassicFlow \
 -only-testing:JiebudiaoUITests/NovelUITests/testUnsupportedImportsShowHonestNativeFeedback \
 -only-testing:JiebudiaoUITests/NovelUITests/testOptInPublicDomainClassicNativeReader \
 -only-testing:JiebudiaoUITests/NovelUITests/testOptInTwoRealSourceFilterControls \
 -only-testing:JiebudiaoUITests/PluginUITests/testOptInReviewedM3UNativePlayback CODE_SIGNING_ALLOWED=NO
