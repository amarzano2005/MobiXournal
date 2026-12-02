#!/usr/bin/env python3
"""Regression checks for the release tooling (``release.py``).

There is no test runner for the scripts directory, so this is a plain,
dependency-free script: run it and it prints one line per check and exits
non-zero on any failure.

    python3 scripts/todo/test_release.py

It covers what the release automation must not get wrong — that the *pending*
set is exactly the unstamped tasks (the whole point of the version separation),
that the changelog renders grouped and readable, that a curated changelog is
never clobbered, and that the Gradle bump keeps the file's line endings.
"""

from __future__ import annotations

import datetime
import os
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import release  # noqa: E402  (path is set above, module lives beside this file

_FAILURES = []


def check(condition, label):
    status = "ok  " if condition else "FAIL"
    print(f"{status} {label}")
    if not condition:
        _FAILURES.append(label)


def task(task_id, category, title, description="", completed="2026-10-05",
         release_version=None):
    out = {
        "id": task_id,
        "category": category,
        "title": title,
        "description": description,
        "completed": datetime.date.fromisoformat(completed),
    }
    if release_version:
        out["release"] = release_version
    return out


# --- versions -------------------------------------------------------------

def test_versions():
    check(release.is_version("1.2.0"), "is_version accepts X.Y.Z")
    check(not release.is_version("1.2"), "is_version rejects X.Y")
    check(not release.is_version("v1.2.0"), "is_version rejects a leading v")
    check(not release.is_version(None), "is_version rejects None")
    check(release.version_key("1.10.0") > release.version_key("1.9.0"),
          "version_key orders numerically, not lexically")


def test_latest_version():
    doc = {"meta": {}, "tasks": [
        task("a", "feature", "A", release_version="1.0.0"),
        task("b", "feature", "B", release_version="1.1.0"),
        task("c", "feature", "C"),
    ]}
    check(release.latest_version(doc) == "1.1.0",
          "latest_version reads the newest task stamp")
    doc["meta"]["latest_release"] = "1.2.0"
    check(release.latest_version(doc) == "1.2.0",
          "latest_version also reads the meta stamp")
    check(release.latest_version({"meta": {}, "tasks": []}) is None,
          "latest_version is None on an unreleased archive")


# --- the pending set is the version separation ----------------------------

def test_pending_tasks():
    tasks = [
        task("shipped", "feature", "Shipped", completed="2026-10-05",
             release_version="1.1.0"),
        task("old", "feature", "Old", completed="2026-10-05"),
        task("new", "bug", "New", completed="2026-10-09"),
    ]
    pending = release.pending_tasks(tasks)
    check([t["id"] for t in pending] == ["old", "new"],
          "pending_tasks keeps only the unstamped tasks, in archive order")
    through = release.pending_tasks(tasks, datetime.date(2026, 10, 7))
    check([t["id"] for t in through] == ["old"],
          "pending_tasks --through narrows to tasks completed by a date")
    check(release.pending_tasks([t for t in tasks if t["id"] == "shipped"]) == [],
          "pending_tasks is empty once everything is stamped")


# --- changelog rendering --------------------------------------------------

def test_summary():
    check(
        release.summary("2026-10-09", [
            task("a", "feature", "A"), task("b", "feature", "B"),
            task("c", "bug", "C"), task("d", "refactor", "D"),
        ]) == "Released 2026-10-09 · 4 changes: 2 features, 1 fix, 1 refactor.",
        "summary counts per category with singular nouns where they belong",
    )
    check(release.summary("2026-10-09", [task("a", "bug", "A")])
          == "Released 2026-10-09 · 1 change: 1 fix.",
          "summary says '1 change', not '1 changes'")
    check(release.summary("2026-10-09", []) == "Released 2026-10-09 · 0 changes: no changes.",
          "summary is empty-safe")


def test_bullet():
    short = task("a", "feature", "Add a thing", "It does the thing. And more.")
    check(release.bullet(short) == "**Add a thing** — It does the thing.",
          "bullet is title plus the description's first sentence, one final period")
    long_desc = "Start " + ("word " * 80) + "ends."
    clipped = release.bullet(task("b", "feature", "Long", long_desc))
    check(clipped.endswith("…") and "…." not in clipped,
          "a long gist is clipped with a single ellipsis, never '….'")
    no_desc = release.bullet(task("c", "feature", "Bare"))
    check(no_desc == "**Bare**.", "a task with no description is just its title")


def test_render_changelog():
    tasks = [
        task("f", "feature", "Feature one", "Gist one."),
        task("b", "bug", "Fix one", "Gist two."),
        task("r", "refactor", "Refactor one", "Gist three."),
    ]
    text = release.render_changelog("1.2.0", "2026-10-09", tasks, previous="1.1.0")
    check(text.startswith("# MobiXournal v1.2.0\n"), "changelog leads with the version heading")
    check(text.index("## ✨ Features") < text.index("## 🐛 Fixes")
          < text.index("## ♻️ Refactoring"),
          "changelog sections follow the category order")
    check("- **Fix one** — Gist two." in text, "every task becomes a bullet")
    check("compare/v1.1.0...v1.2.0" in text, "the compare link uses the previous version")
    check("docs/releasing.md" in text, "the draft points at the release procedure")
    check("1.2.0" in text, "the draft names the version it belongs to")


# --- filesystem edges -----------------------------------------------------

def test_release_name():
    """The GitHub release's title names both builds — the tag alone names only the tablet's."""
    with tempfile.TemporaryDirectory() as tmp:
        gradle = os.path.join(tmp, "app")
        desktop = os.path.join(tmp, "desktop")
        os.makedirs(gradle)
        os.makedirs(desktop)
        with open(os.path.join(gradle, "build.gradle.kts"), "w", encoding="utf-8") as fh:
            fh.write('versionName = "2.3.0"\nversionCode = 17\n')
        with open(os.path.join(desktop, "build.gradle.kts"), "w", encoding="utf-8") as fh:
            fh.write('packageVersion = "1.3.0"\n')
        check(
            release.release_name(tmp) == "Release v2.3.0 (Android) and v1.3.0 (Desktop)",
            "release_name names both builds, each from its own Gradle line",
        )
        with open(os.path.join(desktop, "build.gradle.kts"), "w", encoding="utf-8") as fh:
            fh.write("// no packageVersion\n")
        raised = False
        try:
            release.release_name(tmp)
        except SystemExit:
            raised = True
        check(raised, "release_name refuses to title a release it cannot name")


def test_write_changelog_refuses_clobber():
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "v1.2.0.md")
        release.write_changelog(path, "first")
        with open(path, encoding="utf-8") as fh:
            check(fh.read() == "first", "write_changelog writes the text as UTF-8")
        raised = False
        try:
            release.write_changelog(path, "second")
        except SystemExit:
            raised = True
        check(raised, "write_changelog refuses to clobber a curated changelog")
        release.write_changelog(path, "second", force=True)
        with open(path, encoding="utf-8") as fh:
            check(fh.read() == "second", "write_changelog --force overwrites")


def test_write_changelog_keeps_unicode():
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "v1.2.0.md")
        release.write_changelog(path, "## ✨ Features\n")
        with open(path, "rb") as fh:
            raw = fh.read()
        check(raw.decode("utf-8") == "## ✨ Features\n",
              "changelog is written UTF-8, emoji and all")


GRADLE_SAMPLE = (
    "android {\r\n"
    "    defaultConfig {\r\n"
    '        versionCode = 3\r\n'
    '        versionName = "1.1.0"\r\n'
    "    }\r\n"
    "}\r\n"
)


def test_bump_gradle():
    with tempfile.TemporaryDirectory() as tmp:
        os.makedirs(os.path.join(tmp, "app"))
        path = os.path.join(tmp, "app", "build.gradle.kts")
        with open(path, "w", encoding="utf-8", newline="") as fh:
            fh.write(GRADLE_SAMPLE)
        old_name, old_code, new_code = release.bump_gradle(tmp, "1.2.0")
        check((old_name, old_code, new_code) == ("1.1.0", 3, 4),
              "bump_gradle reports the old name and the incremented counter")
        with open(path, encoding="utf-8", newline="") as fh:
            text = fh.read()
        check('versionName = "1.2.0"' in text, "bump_gradle sets versionName")
        check("versionCode = 4" in text, "bump_gradle increments versionCode")
        check(text.count("\r\n") == text.count("\n"),
              "bump_gradle leaves the file's CRLF line endings intact")


# The fixtures carry CRLF explicitly and are written with newline="" below: the guarantee under test is
# that a bump keeps the *file's* line endings, which a text-mode write would fake on Windows and lose on
# Linux, so the sample is the bytes and the platform never translates them.
DESKTOP_SAMPLE = (
    "compose.desktop {\r\n"
    "    application {\r\n"
    "        nativeDistributions {\r\n"
    '            packageName = "MobiXournal"\r\n'
    '            packageVersion = "1.0.0"\r\n'
    "        }\r\n"
    "    }\r\n"
    "}\r\n"
)


BUILD_VERSIONS_SAMPLE = (
    "package com.mobixournal.design\r\n"
    "\r\n"
    "object BuildVersions {\r\n"
    "\r\n"
    '    const val DESKTOP = "1.0.0"\r\n'
    "}\r\n"
)


def _build_versions_file(tmp):
    return os.path.join(tmp, release._BUILD_VERSIONS_RELATIVE)


def _two_line_repo(tmp, app_text=GRADLE_SAMPLE, desktop_text=DESKTOP_SAMPLE,
                   build_versions_text=BUILD_VERSIONS_SAMPLE):
    """A repository with both Gradle files and, when given, the window's About constant."""
    os.makedirs(os.path.join(tmp, "app"), exist_ok=True)
    os.makedirs(os.path.join(tmp, "desktop"), exist_ok=True)
    with open(os.path.join(tmp, "app", "build.gradle.kts"), "w", encoding="utf-8", newline="") as fh:
        fh.write(app_text)
    with open(os.path.join(tmp, "desktop", "build.gradle.kts"), "w", encoding="utf-8", newline="") as fh:
        fh.write(desktop_text)
    if build_versions_text is not None:
        path = _build_versions_file(tmp)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8", newline="") as fh:
            fh.write(build_versions_text)


def test_desktop_version():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp)
        check(release.desktop_version(tmp) == "1.0.0",
              "desktop_version reads packageVersion, not the app's versionName")


def test_the_two_lines_are_independent():
    with tempfile.TemporaryDirectory() as tmp:
        # The app is on 2.x while the window starts at 1.0.0: neither number is
        # derived from the other, so a different pair is still releasable.
        _two_line_repo(tmp)
        problems = release.check_versions(tmp)
        check(problems == [], f"two independent, well-formed versions are fine: {problems}")


def test_check_versions_rejects_an_msi_suffix():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp, desktop_text=DESKTOP_SAMPLE.replace("1.0.0", "1.0.0-rc1"))
        problems = release.check_versions(tmp)
        check(any("not numeric" in p for p in problems),
              "a non-numeric MSI version is reported, because Windows reads it as a number")


def test_check_versions_rejects_a_missing_desktop_version():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp, desktop_text="compose.desktop { }\n")
        problems = release.check_versions(tmp)
        check(any("no packageVersion" in p for p in problems),
              "a missing packageVersion is reported rather than defaulted")


def test_check_versions_rejects_a_bad_app_line():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp, app_text=GRADLE_SAMPLE.replace('"1.1.0"', '"1.2"'))
        problems = release.check_versions(tmp)
        check(any("not X.Y.Z" in p for p in problems),
              "an app versionName that is not X.Y.Z is reported")


def test_build_versions_desktop():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp)
        check(release.build_versions_desktop(tmp) == "1.0.0",
              "build_versions_desktop reads the About row's constant")
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp, build_versions_text=None)
        check(release.build_versions_desktop(tmp) is None,
              "a repository without the constant reports nothing rather than a guess")


def test_sync_build_versions():
    with tempfile.TemporaryDirectory() as tmp:
        # The window is on 1.2.0 while its About row still says 1.0.0: the case 1.2.0 shipped with.
        _two_line_repo(tmp, desktop_text=DESKTOP_SAMPLE.replace("1.0.0", "1.2.0"))
        moved = release.sync_build_versions(tmp)
        check(moved == ("1.0.0", "1.2.0"),
              f"sync_build_versions reports the move it made: {moved}")
        check(release.build_versions_desktop(tmp) == "1.2.0",
              "the About row follows the packaged version")
        with open(_build_versions_file(tmp), "rb") as fh:
            raw = fh.read()
        check(b"\r\n" in raw and b"\n" not in raw.replace(b"\r\n", b""),
              "the constant is rewritten without touching the file's line endings")
        check(b"package com.mobixournal.design" in raw,
              "and nothing else in the file is rewritten")


def test_sync_build_versions_leaves_an_agreed_pair_alone():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp, desktop_text=DESKTOP_SAMPLE.replace("1.0.0", "1.2.0"),
                       build_versions_text=BUILD_VERSIONS_SAMPLE.replace('"1.0.0"', '"1.2.0"'))
        before = os.stat(_build_versions_file(tmp)).st_mtime_ns
        moved = release.sync_build_versions(tmp)
        check(moved is None and os.stat(_build_versions_file(tmp)).st_mtime_ns == before,
              "a pair that already agrees is not rewritten")


def test_set_desktop_version():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp)
        moved = release.set_desktop_version(tmp, "1.3.0")
        check(moved == ("1.0.0", "1.3.0"),
              f"set_desktop_version reports the move it made: {moved}")
        check(release.desktop_version(tmp) == "1.3.0",
              "set_desktop_version writes the window's own line")
        check(release.gradle_version(tmp)[0] == "1.1.0",
              "and leaves the app's versionName alone")
        with open(release.desktop_gradle_path(tmp), "rb") as fh:
            raw = fh.read()
        check(b"\r\n" in raw, "the Gradle file keeps its line endings")
        again = release.set_desktop_version(tmp, "1.3.0")
        check(again == ("1.3.0", "1.3.0"),
              f"asking for the number already there is not an error: {again}")


def test_check_versions_rejects_a_stale_about_row():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp, desktop_text=DESKTOP_SAMPLE.replace("1.0.0", "1.2.0"))
        problems = release.check_versions(tmp)
        check(any("BuildVersions.DESKTOP" in p for p in problems),
              "an About row left behind by a bump is reported")


def test_sync_desktop_saves_version_and_check():
    with tempfile.TemporaryDirectory() as tmp:
        _two_line_repo(tmp)
        saves = release.desktop_saves_path(tmp)
        os.makedirs(os.path.dirname(saves), exist_ok=True)
        with open(saves, "w", encoding="utf-8") as fh:
            fh.write('object DesktopSaves {\n    const val APP_VERSION = "1.0.0"\n}\n')
        problems = release.check_versions(tmp)
        check(any("DesktopSaves.APP_VERSION" in p for p in problems),
              "stale DesktopSaves.APP_VERSION is reported")
        moved = release.sync_desktop_saves_version(tmp, "1.1.0")
        check(moved == ("1.0.0", "1.1.0"), f"sync_desktop_saves_version moves 1.0.0 -> 1.1.0: {moved}")
        check(not any("DesktopSaves.APP_VERSION" in p for p in release.check_versions(tmp)),
              "synced DesktopSaves.APP_VERSION passes check_versions")


def test_changelog_problems_enforces_compact_curated_notes():
    with tempfile.TemporaryDirectory() as tmp:
        notes_dir = os.path.join(tmp, "docs", "releases")
        os.makedirs(notes_dir, exist_ok=True)
        path = os.path.join(notes_dir, "v2.7.0.md")
        with open(path, "w", encoding="utf-8") as fh:
            fh.write("# MobiXournal v2.7.0\n<!-- Draft generated from FINISHED.toml -->\n")
        problems = release.changelog_problems(tmp, "2.7.0")
        check(len(problems) >= 3, f"uncurated draft missing sections is rejected: {problems}")
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(
                "# MobiXournal v2.7.0\n\n## Highlights\n\n- Crisp.\n\n## Downloads\n\n"
                "| Platform | Asset | Version |\n|---|---|---|\n\n"
                "**Full diff**: [`v2.6.0...v2.7.0`](https://example.com)\n"
            )
        check(release.changelog_problems(tmp, "2.7.0") == [],
              "compact curated changelog passes")


def main():
    test_versions()
    test_latest_version()
    test_pending_tasks()
    test_summary()
    test_bullet()
    test_render_changelog()
    test_write_changelog_refuses_clobber()
    test_write_changelog_keeps_unicode()
    test_bump_gradle()
    test_desktop_version()
    test_the_two_lines_are_independent()
    test_check_versions_rejects_an_msi_suffix()
    test_check_versions_rejects_a_missing_desktop_version()
    test_check_versions_rejects_a_bad_app_line()
    test_build_versions_desktop()
    test_sync_build_versions()
    test_sync_build_versions_leaves_an_agreed_pair_alone()
    test_set_desktop_version()
    test_check_versions_rejects_a_stale_about_row()
    test_sync_desktop_saves_version_and_check()
    test_changelog_problems_enforces_compact_curated_notes()
    test_release_name()
    if _FAILURES:
        print(f"\n{len(_FAILURES)} check(s) failed")
        return 1
    print("\nall release-tooling checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
