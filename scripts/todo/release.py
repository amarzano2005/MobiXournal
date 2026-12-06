"""Freeze a release: separate the changes that shipped in a version from the
ones still pending, and draft that version's changelog from FINISHED.toml.

A finished task carries a ``release`` field once it has shipped. **Absent means
"pending the next version"**, which is the whole point: the pending set is what
the next changelog is drawn from, so it must contain exactly the work done since
the last tag and nothing already released.

``todo.py release --version X.Y.Z`` therefore:

1. selects every pending task (newest-first, as the archive holds them),
2. writes a draft ``docs/releases/vX.Y.Z.md`` grouped by category,
3. stamps those tasks with ``release = "X.Y.Z"`` and records ``latest_release``
   in the archive's meta — so the *next* release starts from an empty pending
   set, and the archive itself is the per-version separation,
4. optionally bumps ``versionName``/``versionCode`` in ``app/build.gradle.kts``.

The written changelog is a **draft**: it is never clobbered silently (see
:func:`write_changelog`) and a human curates it before the tag is pushed. Kept
out of ``todo.py`` so the command stays presentation-only and this logic —
selection, rendering, the version bump — is the only place that knows it.
"""

from __future__ import annotations

import datetime
import os
import re

import store

#: Where the per-version changelogs live, relative to the repo root.
CHANGELOG_DIR = ("docs", "releases")

#: One changelog section per category, in the order a release note reads best.
#: A category the archive holds that isn't listed falls into :data:`OTHER_SECTION`.
CATEGORY_SECTIONS = (
    ("feature", "✨ Features"),
    ("bug", "🐛 Fixes"),
    ("refactor", "♻️ Refactoring"),
    ("test", "🧪 Tests"),
    ("docs", "📚 Documentation"),
    ("chore", "🔧 Maintenance"),
)
OTHER_SECTION = "📦 Other"

#: Singular/plural nouns for the summary line, so "1 fix" never reads "1 fixes".
_CATEGORY_NOUNS = {
    "feature": ("feature", "features"),
    "bug": ("fix", "fixes"),
    "refactor": ("refactor", "refactors"),
    "test": ("test", "tests"),
    "docs": ("doc update", "doc updates"),
    "chore": ("chore", "chores"),
}

_VERSION_RE = re.compile(r"^\d+\.\d+\.\d+$")

_GRADLE_VERSION_CODE_RE = re.compile(r"^(\s*versionCode\s*=\s*)(\d+)(\s*)$", re.M)
_GRADLE_VERSION_NAME_RE = re.compile(r'^(\s*versionName\s*=\s*")([^"]*)("\s*)$', re.M)
_GRADLE_PACKAGE_VERSION_RE = re.compile(r'^(\s*packageVersion\s*=\s*")([^"]*)("\s*)$', re.M)
_BUILD_VERSIONS_DESKTOP_RE = re.compile(
    r'^(\s*const\s+val\s+DESKTOP\s*=\s*")([^"]*)("\s*)$', re.M
)


# --- version helpers -------------------------------------------------------

def is_version(text):
    """True when *text* looks like a ``X.Y.Z`` release version."""
    return bool(isinstance(text, str) and _VERSION_RE.match(text.strip()))


def version_key(text):
    """Sort key for a version string; :func:`is_version` must have passed."""
    return tuple(int(part) for part in text.strip().split("."))


def latest_version(doc):
    """The newest released version recorded in a FINISHED document, or None.

    Reads both sources — the meta's ``latest_release`` (written by a release)
    and the ``release`` stamp on each task — so a hand-stamped archive still
    reports its newest version.
    """
    versions = {t.get("release") for t in doc["tasks"] if t.get("release")}
    meta_version = doc.get("meta", {}).get("latest_release")
    if meta_version:
        versions.add(meta_version)
    clean = [v for v in versions if is_version(v)]
    return max(clean, key=version_key) if clean else None


# --- selection -------------------------------------------------------------

def pending_tasks(tasks, through=None):
    """The finished tasks not yet shipped, in the archive's own order.

    *through* (a :class:`datetime.date`) narrows the set to tasks completed on or
    before that date. It exists for the one-shot backfill of a release that
    predates the ``release`` field, never for the normal path.
    """
    return [
        task for task in tasks
        if not task.get("release")
        and (through is None or _completed_on_or_before(task, through))
    ]


def _completed_on_or_before(task, through):
    raw = task.get("completed")
    if isinstance(raw, datetime.datetime):
        return raw.date() <= through
    if isinstance(raw, datetime.date):
        return raw <= through
    if isinstance(raw, str):
        try:
            return datetime.date.fromisoformat(raw) <= through
        except ValueError:
            return False
    return False


# --- changelog -------------------------------------------------------------

def changelog_path(root, version):
    """Absolute path of the changelog for *version* (its name must match the tag)."""
    return os.path.join(root, *CHANGELOG_DIR, f"v{version}.md")


def render_changelog(version, date, tasks, previous=None):
    """Render the draft changelog for *version* from its *tasks*.

    Grouped by category with one bullet per task, plus a summary line and — when
    the previous version is known — the compare link the earlier notes carry.
    """
    lines = [f"# MobiXournal v{version}", "", summary(date, tasks), ""]
    for category, heading in CATEGORY_SECTIONS:
        group = [t for t in tasks if t.get("category") == category]
        if group:
            lines += [f"## {heading}", ""]
            lines += [f"- {bullet(t)}" for t in group]
            lines.append("")
    other = [t for t in tasks if t.get("category") not in dict(CATEGORY_SECTIONS)]
    if other:
        lines += [f"## {OTHER_SECTION}", ""]
        lines += [f"- {bullet(t)}" for t in other]
        lines.append("")
    if previous:
        lines += [
            "---",
            "",
            f"**Full diff**: [`v{previous}...v{version}`]"
            f"(https://github.com/amarzano2005/MobiXournal/compare/v{previous}...v{version})",
            "",
        ]
    lines.append(_draft_note(version))
    return "\n".join(lines)


def summary(date, tasks):
    """One-line summary: the release date and how many changes of each kind."""
    counts = {}
    for task in tasks:
        counts[task.get("category")] = counts.get(task.get("category"), 0) + 1
    parts = []
    for category, _ in CATEGORY_SECTIONS:
        count = counts.pop(category, 0)
        if count:
            parts.append(f"{count} {_noun(category, count)}")
    other = sum(counts.values())
    if other:
        parts.append(f"{other} other")
    detail = ", ".join(parts) if parts else "no changes"
    label = "change" if len(tasks) == 1 else "changes"
    return f"Released {date} · {len(tasks)} {label}: {detail}."


def _noun(category, count):
    singular, plural = _CATEGORY_NOUNS.get(category, (category or "change", "changes"))
    return singular if count == 1 else plural


def bullet(task):
    """One changelog entry: the task's title, then the gist of its description.

    The title is the *what*, the first sentence of the description the *why*, so
    a draft reads as prose without anyone having to re-read the archive.
    """
    title = (task.get("title") or "").strip().rstrip(".")
    gist = _gist(task.get("description"))
    if not gist:
        return f"**{title}**."
    if gist.endswith(("…", "!", "?")):
        return f"**{title}** — {gist}"
    return f"**{title}** — {gist}."


def _gist(text, limit=200):
    """A task's first sentence, shortened at a clause boundary when it runs long.

    Cutting mid-word reads as broken prose, so a long sentence is clipped at the
    last ``;``/``,``/dash/space before the limit instead.
    """
    text = re.sub(r"\s+", " ", text or "").strip()
    if not text:
        return ""
    sentence = re.search(r"(?<=\.)\s", text)
    if sentence:
        text = text[:sentence.start()]
    text = text.rstrip(".")
    if len(text) <= limit:
        return text
    clipped = text[:limit]
    for separator in ("; ", ", ", " — ", " - ", " "):
        index = clipped.rfind(separator)
        if index >= limit // 2:
            return clipped[:index].rstrip(" ,;-") + "…"
    return clipped.rstrip() + "…"


def _draft_note(version):
    # An HTML comment, so it vanishes from the rendered release notes while still
    # telling whoever opens the file that it is a starting point, not the final word.
    return (
        "<!-- Draft generated from FINISHED.toml by "
        f"`scripts/todo.sh release --version {version}`.\n"
        "     Curate it — group, reword, add the highlights — then it is published\n"
        "     verbatim as the GitHub Release body (see docs/releasing.md). -->\n"
    )


def write_changelog(path, text, force=False):
    """Write a draft changelog, refusing to clobber a curated one unless *force*."""
    if os.path.exists(path) and not force:
        raise SystemExit(
            f"{path} already exists — curate it, or re-run with --force to overwrite"
        )
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(text)
    return path


# --- version bump ----------------------------------------------------------

def gradle_path(root):
    return os.path.join(root, "app", "build.gradle.kts")


def bump_gradle(root, version):
    """Point ``app/build.gradle.kts`` at *version*.

    ``versionName`` becomes *version* and ``versionCode`` is incremented — a
    monotonic counter, not derived from the name (see ``docs/releasing.md``). Returns
    ``(old_name, old_code, new_code)``. Read and written with ``newline=""`` so
    the file's existing line endings survive the edit untouched.
    """
    path = gradle_path(root)
    with open(path, encoding="utf-8", newline="") as fh:
        text = fh.read()
    code = _GRADLE_VERSION_CODE_RE.search(text)
    name = _GRADLE_VERSION_NAME_RE.search(text)
    if not code or not name:
        raise SystemExit(f"cannot find versionCode/versionName in {path}")
    old_name, old_code = name.group(2), int(code.group(2))
    new_code = old_code + 1
    text = _GRADLE_VERSION_CODE_RE.sub(
        lambda m: f"{m.group(1)}{new_code}{m.group(3)}", text, count=1,
    )
    text = _GRADLE_VERSION_NAME_RE.sub(
        lambda m: f"{m.group(1)}{version}{m.group(3)}", text, count=1,
    )
    with open(path, "w", encoding="utf-8", newline="") as fh:
        fh.write(text)
    return old_name, old_code, new_code


def gradle_version(root):
    """The ``(versionName, versionCode)`` currently in ``app/build.gradle.kts``."""
    with open(gradle_path(root), encoding="utf-8") as fh:
        text = fh.read()
    code = _GRADLE_VERSION_CODE_RE.search(text)
    name = _GRADLE_VERSION_NAME_RE.search(text)
    if not code or not name:
        return None, None
    return name.group(2), int(code.group(2))


# --- the second version line ------------------------------------------------
#
# The product ships as two artifacts, and each carries its **own** version: the
# Android app (`app/build.gradle.kts`) and the Windows window
# (`desktop/build.gradle.kts`). Neither is derived from the other — the tablet
# restarted its numbering at 2.0.0, the window starts at 1.0.0 — so a number
# belongs to the file that names it. Nothing here writes the app's version into
# the window's or the other way round; ``check_versions`` only says whether each
# one is a shape a release can use.

def desktop_gradle_path(root):
    return os.path.join(root, "desktop", "build.gradle.kts")


def desktop_version(root):
    """The ``packageVersion`` the Windows package is built with, or ``None``."""
    path = desktop_gradle_path(root)
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8") as fh:
        match = _GRADLE_PACKAGE_VERSION_RE.search(fh.read())
    return match.group(2) if match else None


_BUILD_VERSIONS_RELATIVE = os.path.join(
    "mobix-core", "src", "main", "java", "com", "mobixournal", "design", "BuildVersions.kt"
)


def build_versions_path(root):
    return os.path.join(root, _BUILD_VERSIONS_RELATIVE)


def build_versions_desktop(root):
    """``BuildVersions.DESKTOP`` — the number the window's About row shows, or ``None``."""
    path = build_versions_path(root)
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8") as fh:
        match = _BUILD_VERSIONS_DESKTOP_RE.search(fh.read())
    return match.group(2) if match else None


def sync_build_versions(root):
    """Point ``BuildVersions.DESKTOP`` at ``desktop/build.gradle.kts``'s ``packageVersion``.

    The window's number is written in two files that a release has to keep in step: the
    Gradle line that names the MSI, and the constant the About row reads (and the tablet
    names as the build it speaks to). Only the first is a version decision — the second
    follows it — so a release copies it over instead of asking again.

    Returns ``(old, new)`` when the constant moved, ``None`` when the two already agree or
    either file is not there. Read and written with ``newline=""`` so the file's line
    endings survive the edit.
    """
    desktop = desktop_version(root)
    path = build_versions_path(root)
    if desktop is None or not os.path.exists(path):
        return None
    with open(path, encoding="utf-8", newline="") as fh:
        text = fh.read()
    match = _BUILD_VERSIONS_DESKTOP_RE.search(text)
    if not match:
        return None
    old = match.group(2)
    if old == desktop:
        return None
    text = _BUILD_VERSIONS_DESKTOP_RE.sub(
        lambda m: f"{m.group(1)}{desktop}{m.group(3)}", text, count=1,
    )
    with open(path, "w", encoding="utf-8", newline="") as fh:
        fh.write(text)
    return old, desktop


_SITE_INDEX_RELATIVE = os.path.join("site", "index.html")
_SITE_VERSION_RE = re.compile(r'("softwareVersion"\s*:\s*")([^"]*)(")')
_SITE_VISIBLE_VERSION_RE = re.compile(r'\bv(\d+\.\d+\.\d+)\b')
_SITE_ASSET_RE = re.compile(r'assets/([A-Za-z0-9._-]+)')
_PAGES_WORKFLOW_RELATIVE = os.path.join(".github", "workflows", "pages.yml")
_SITE_CANONICAL_URL = "https://amarzano2005.github.io/MobiXournal/"
_DESKTOP_SAVES_RELATIVE = os.path.join(
    "desktop", "src", "main", "java", "com", "mobixournal", "desktop", "io", "DesktopSaves.kt"
)
_DESKTOP_SAVES_APP_VERSION_RE = re.compile(r'^(\s*const\s+val\s+APP_VERSION\s*=\s*")([^"]*)("\s*)$', re.M)

MAX_CURATED_CHANGELOG_LINES = 55
_CURATED_MIN_VERSION = (2, 6, 0)
_DRAFT_MARKER = "<!-- Draft generated from FINISHED.toml"


def desktop_saves_path(root):
    return os.path.join(root, _DESKTOP_SAVES_RELATIVE)


def desktop_saves_app_version(root):
    """``DesktopSaves.APP_VERSION`` — the app version the window writes into ``.mobix`` files."""
    path = desktop_saves_path(root)
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8") as fh:
        match = _DESKTOP_SAVES_APP_VERSION_RE.search(fh.read())
    return match.group(2) if match else None


def sync_desktop_saves_version(root, version):
    """Point ``DesktopSaves.APP_VERSION`` at *version* (``app/build.gradle.kts``'s ``versionName``)."""
    path = desktop_saves_path(root)
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8", newline="") as fh:
        text = fh.read()
    match = _DESKTOP_SAVES_APP_VERSION_RE.search(text)
    if not match:
        return None
    old = match.group(2)
    if old == version:
        return None
    text = _DESKTOP_SAVES_APP_VERSION_RE.sub(
        lambda m: f"{m.group(1)}{version}{m.group(3)}", text, count=1,
    )
    with open(path, "w", encoding="utf-8", newline="") as fh:
        fh.write(text)
    return old, version


def site_index_path(root):
    return os.path.join(root, _SITE_INDEX_RELATIVE)


def sync_site_version(root, version):
    """Point ``site/index.html`` JSON-LD ``softwareVersion`` and visible ``vX.Y.Z`` tags at *version*.

    Returns ``(old, version)`` when updated, or ``None`` when the file is absent or already matches.
    """
    path = site_index_path(root)
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8", newline="") as fh:
        text = fh.read()
    match = _SITE_VERSION_RE.search(text)
    old = match.group(2) if match else None
    updated = _SITE_VERSION_RE.sub(lambda m: f"{m.group(1)}{version}{m.group(3)}", text, count=1)
    updated = _SITE_VISIBLE_VERSION_RE.sub(f"v{version}", updated)
    if updated == text:
        return None
    with open(path, "w", encoding="utf-8", newline="") as fh:
        fh.write(updated)
    return (old or version), version


def site_problems(root, version):
    """Return problems if ``site/`` is stale relative to *version* or missing published assets."""
    path = site_index_path(root)
    if not os.path.exists(path):
        return []
    problems = []
    with open(path, encoding="utf-8") as fh:
        text = fh.read()
    match = _SITE_VERSION_RE.search(text)
    if not match or match.group(2) != version:
        found = match.group(2) if match else "missing"
        problems.append(
            f"site/index.html JSON-LD softwareVersion is {found!r}, not {version!r} — "
            f"update site/index.html (or re-run release with --bump-gradle)"
        )
    visible = _SITE_VISIBLE_VERSION_RE.findall(text)
    if not visible or any(v != version for v in visible):
        problems.append(
            f"site/index.html visible vX.Y.Z labels {sorted(set(visible))!r} do not all match {version!r}"
        )
    pages_path = os.path.join(root, _PAGES_WORKFLOW_RELATIVE)
    pages_text = ""
    if os.path.exists(pages_path):
        with open(pages_path, encoding="utf-8") as fh:
            pages_text = fh.read()
    for asset in sorted(set(_SITE_ASSET_RE.findall(text))):
        asset_src = os.path.join(root, "docs", "assets", asset)
        if not os.path.exists(asset_src):
            problems.append(f"site/index.html references missing docs/assets/{asset}")
        elif pages_text and asset not in pages_text:
            problems.append(f".github/workflows/pages.yml does not copy docs/assets/{asset}")
    for meta_file in ("sitemap.xml", "robots.txt"):
        meta_path = os.path.join(root, "site", meta_file)
        if not os.path.exists(meta_path):
            problems.append(f"site/{meta_file} is missing")
        else:
            with open(meta_path, encoding="utf-8") as fh:
                if _SITE_CANONICAL_URL not in fh.read():
                    problems.append(f"site/{meta_file} does not reference {_SITE_CANONICAL_URL}")
    return problems


def set_desktop_version(root, version):
    """Point ``desktop/build.gradle.kts``'s ``packageVersion`` at *version*.

    The window numbers itself, and this one line names the MSI, so moving the window is a decision a
    release passes once (``release --desktop-version``) instead of a Gradle line edited by hand while
    the app's line is written by the command. :func:`sync_build_versions` then copies it into the About
    row. Returns ``(old, new)``, and writes nothing when the file already says it. Read and written with
    ``newline=""`` so the file's line endings survive the edit.
    """
    path = desktop_gradle_path(root)
    if not os.path.exists(path):
        raise SystemExit(f"{path} is missing, so the window has no version to move")
    with open(path, encoding="utf-8", newline="") as fh:
        text = fh.read()
    match = _GRADLE_PACKAGE_VERSION_RE.search(text)
    if not match:
        raise SystemExit(f"cannot find packageVersion in {path}")
    old = match.group(2)
    if old == version:
        return old, version
    text = _GRADLE_PACKAGE_VERSION_RE.sub(
        lambda m: f"{m.group(1)}{version}{m.group(3)}", text, count=1,
    )
    with open(path, "w", encoding="utf-8", newline="") as fh:
        fh.write(text)
    return old, version


def check_versions(root):
    """Both version lines, as the problems a release would trip over.

    Empty means both artifacts can be named. The window's version has to be
    **numeric** ``X.Y.Z`` and nothing else: Compose writes it into the MSI's
    version resource, which Windows reads as a number, so ``1.0.0-rc1`` fails at
    packaging time — a check here catches it in a second instead.
    """
    problems = []
    name, code = gradle_version(root)
    if not name or not is_version(name):
        problems.append(
            f"app/build.gradle.kts has versionName {name!r}, which is not X.Y.Z"
        )
    if not isinstance(code, int) or code <= 0:
        problems.append(
            f"app/build.gradle.kts has versionCode {code!r}, which is not a positive integer"
        )
    desktop = desktop_version(root)
    if desktop is None:
        problems.append(
            "desktop/build.gradle.kts has no packageVersion, so the Windows package has no version"
        )
    elif not is_version(desktop):
        problems.append(
            f"desktop packageVersion {desktop!r} is not numeric X.Y.Z — Windows reads the MSI "
            "version as a number, so a suffix such as -rc1 fails at packaging"
        )
    shown = build_versions_desktop(root)
    if shown is not None and desktop is not None and shown != desktop:
        problems.append(
            f"BuildVersions.DESKTOP is {shown!r} while desktop packageVersion is {desktop!r}: "
            "the window would name the wrong build in its About row"
        )
    saves_ver = desktop_saves_app_version(root)
    if saves_ver is not None and name is not None and saves_ver != name:
        problems.append(
            f"DesktopSaves.APP_VERSION is {saves_ver!r} while app versionName is {name!r}: "
            "DesktopSaveTest will fail unless both agree"
        )
    return problems


def changelog_problems(root, version):
    """Enforce the compact curated release-note format for versions >= 2.6.0."""
    if not is_version(version) or version_key(version) < _CURATED_MIN_VERSION:
        return []
    path = changelog_path(root, version)
    if not os.path.exists(path):
        return []
    with open(path, encoding="utf-8") as fh:
        text = fh.read()
    lines = text.splitlines()
    problems = []
    if _DRAFT_MARKER in text:
        problems.append(
            f"docs/releases/v{version}.md still contains the raw draft comment — "
            "curate it into compact thematic sections and remove the draft marker"
        )
    if len(lines) > MAX_CURATED_CHANGELOG_LINES:
        problems.append(
            f"docs/releases/v{version}.md has {len(lines)} lines "
            f"(max {MAX_CURATED_CHANGELOG_LINES}) — condense it into thematic highlights"
        )
    if "## Downloads" not in text:
        problems.append(
            f"docs/releases/v{version}.md is missing the `## Downloads` table"
        )
    if "**Full diff**:" not in text:
        problems.append(
            f"docs/releases/v{version}.md is missing the `**Full diff**:` compare link"
        )
    return problems


def release_name(root):
    """The GitHub release's title, naming **both** builds.

    The tag names the tablet's build, so the workflow called every release ``Release v2.3.0`` while
    the same page shipped 1.3.0 for the window — and 2.3.0's title had to be corrected by hand through
    the API. Both numbers already live in the Gradle file that owns each one, so the title is read from
    them: a release cannot announce one shell's version as the whole story.
    """
    android, _ = gradle_version(root)
    desktop = desktop_version(root)
    if not android or not desktop:
        raise SystemExit(
            "cannot name the release: "
            + (", ".join(
                label for label, value in (
                    ("app/build.gradle.kts versionName", android),
                    ("desktop/build.gradle.kts packageVersion", desktop),
                ) if not value
            ))
            + " is missing"
        )
    return f"Release v{android} (Android) and v{desktop} (Desktop)"
