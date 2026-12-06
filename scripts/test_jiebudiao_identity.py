#!/usr/bin/env python3
"""Static acceptance checks for the JieBuDiao application identity."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


def test_android_identity() -> None:
    gradle = read("android/app/build.gradle.kts")
    manifest = read("android/app/src/main/AndroidManifest.xml")
    strings = read("android/app/src/main/res/values/strings.xml")
    launcher = ROOT / "android/app/src/main/res/mipmap-mdpi/ic_launcher.png"
    assert 'namespace = "com.iduanju.jiebudiao"' in gradle
    assert 'applicationId = "com.iduanju.jiebudiao"' in gradle
    assert 'android:label="${appLabel}"' in manifest
    assert "<string name=\"app_name\">戒不掉</string>" in strings
    assert launcher.is_file() and launcher.stat().st_size > 0


def test_cross_platform_identity() -> None:
    project = read("project.yml")
    desktop = read("desktop/pubspec.yaml")
    linux = read("desktop/linux/CMakeLists.txt")
    assert "PRODUCT_BUNDLE_IDENTIFIER: com.iduanju.jiebudiao" in project
    assert "CFBundleDisplayName: 戒不掉" in project
    assert "name: jiebudiao_desktop" in desktop
    assert 'set(BINARY_NAME "jiebudiao_desktop")' in linux
    assert 'set(APPLICATION_ID "com.iduanju.jiebudiao.desktop")' in linux


def test_android_data_and_sync_identity() -> None:
    webdav = read("android/app/src/main/java/com/iduanju/jiebudiao/data/WebDAVSync.kt")
    desktop = read("desktop/rust/src/models.rs")
    assert '"JieBuDiao"' in webdav
    assert '"JieBuDiao/sync.idjbackup"' in desktop


def test_no_legacy_active_android_identity() -> None:
    roots = [ROOT / "android/app/src", ROOT / "android/core/src"]
    legacy = []
    for root in roots:
        for path in root.rglob("*"):
            if path.is_file() and path.suffix in {".kt", ".java", ".xml"}:
                text = path.read_text(encoding="utf-8")
                if "app.iduanju" in text:
                    legacy.append(str(path.relative_to(ROOT)))
    assert not legacy, "legacy Android identity remains in: " + ", ".join(legacy)


if __name__ == "__main__":
    failures = []
    for name, test in sorted(globals().items()):
        if name.startswith("test_"):
            try:
                test()
            except AssertionError as exc:
                failures.append(f"{name}: {exc}")
    if failures:
        raise SystemExit("\n".join(failures))
