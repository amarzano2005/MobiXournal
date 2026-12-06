#!/usr/bin/env python3
"""Command-line front door to the TOML task list (TODO.toml / FINISHED.toml).

Run ``python3 todo.py <command> --help`` for any command. Typical use:

    todo.py list                      # active tasks, most urgent first
    todo.py stats                     # totals by status / category / urgency
    todo.py add --title "..." --description "..." --category feature
    todo.py edit <id> --urgency high
    todo.py done <id> --shipped "..."  # archive it, recording what it delivered
    todo.py list --finished --unreleased   # what the next version will ship
    todo.py release --version 1.2.0   # freeze a release + draft its changelog
    todo.py validate                  # lint both files

All logic lives in store.py / tomlio.py / release.py; this file is just argument
parsing and presentation.
"""

from __future__ import annotations

import argparse
import datetime
import io
import json
import os
import re
import subprocess
import sys

import design
import doctor
import operational
import plan_rules
import release
import store


# --- helpers ---------------------------------------------------------------

def _today():
    return datetime.date.today()


def _load_todo(root=None):
    path = store.todo_path(root)
    return path, store.load(path)


def _load_finished(root=None):
    path = store.finished_path(root)
    return path, store.load(path)


def _print_task(task, indent=""):
    urg = task.get("urgency", "-")
    cat = task.get("category", "-")
    status = task.get("status", "-")
    print(f"{indent}[{task.get('id','?')}] {task.get('title','')}")
    lvl = task.get("level", store.DEFAULT_LEVEL)
    meta = f"{indent}    level={lvl} status={status} category={cat} urgency={urg}"
    if "order" in task:
        meta += f" order={task['order']}"
    if "completed" in task:
        meta += f" completed={task['completed']}"
    if "release" in task:
        meta += f" release={task['release']}"
    if task.get("epic"):
        meta += f" epic={task['epic']}"
    if task.get("depends_on"):
        meta += f" depends_on=[{', '.join(task['depends_on'])}]"
    if task.get("targets"):
        meta += f" targets=[{', '.join(task['targets'])}]"
    if task.get("reviewed"):
        meta += f" reviewed={task['reviewed']}"
    if "rebuild" in task:
        meta += f" rebuild={'yes' if task['rebuild'] else 'no'}"
    if "emulator_debug" in task:
        meta += f" emulator-debug={'yes' if task['emulator_debug'] else 'no'}"
    print(meta)


def _description_text(args, required=False):
    if args.description is not None and args.description_file is not None:
        sys.exit("pass --description or --description-file, not both")
    text = args.description
    if args.description_file is not None:
        try:
            with io.open(args.description_file, encoding="utf-8") as fh:
                text = fh.read().replace("\r\n", "\n").strip()
        except OSError as exc:
            sys.exit(f"cannot read --description-file: {exc}")
    if required and not text:
        sys.exit("pass --description or --description-file")
    return text


def _dedupe(items):
    return list(dict.fromkeys(items))


def _unmet_deps(task, finished_ids):
    return [dep for dep in (task.get("depends_on") or []) if dep not in finished_ids]


def _is_ready(task, finished_ids):
    return (
        task.get("level", store.DEFAULT_LEVEL) != "epic"
        and task.get("status") != "blocked"
        and not _unmet_deps(task, finished_ids)
    )


def _plan_tag(task, finished_ids):
    unmet = _unmet_deps(task, finished_ids)
    if task.get("status") == "blocked":
        return f"[BLOCKED: {', '.join(unmet)}]" if unmet else "[BLOCKED]"
    if unmet:
        return f"[WAIT: {', '.join(unmet)}]"
    if task.get("level", store.DEFAULT_LEVEL) == "scope":
        return "[SCOPE]"
    return "[READY]"


# --- commands --------------------------------------------------------------

def cmd_list(args, root=None):
    _, doc = (_load_finished(root) if args.finished else _load_todo(root))
    tasks = doc["tasks"]
    if args.unreleased:
        if not args.finished:
            sys.exit("--unreleased filters the archive; pass --finished too")
        tasks = release.pending_tasks(tasks)
    if getattr(args, "ready", False):
        if args.finished:
            sys.exit("--ready filters active tasks; omit --finished")
        _, done = _load_finished(root)
        finished_ids = {t.get("id") for t in done["tasks"] if t.get("id")}
        tasks = [t for t in tasks if _is_ready(t, finished_ids)]
    if getattr(args, "epic", None):
        tasks = [t for t in tasks if t.get("epic") == args.epic]
    if args.status:
        tasks = [t for t in tasks if t.get("status") == args.status]
    if args.category:
        tasks = [t for t in tasks if t.get("category") == args.category]
    if args.level:
        tasks = [t for t in tasks
                 if t.get("level", store.DEFAULT_LEVEL) == args.level]
    if not args.finished:
        tasks = store.sort_active(tasks)
    if args.json:
        print(json.dumps(tasks, default=str, indent=2))
        return
    if not tasks:
        print("(no matching tasks)")
        return
    for task in tasks:
        _print_task(task)


def cmd_plan(args, root=None):
    _, todo = _load_todo(root)
    _, done = _load_finished(root)
    active = todo["tasks"]
    finished_ids = {t.get("id") for t in done["tasks"] if t.get("id")}
    epics = store.sort_by_order([t for t in active if t.get("level") == "epic"])
    epic_filter = getattr(args, "epic", None)
    if epic_filter:
        if not any(e.get("id") == epic_filter for e in epics):
            sys.exit(f"no active epic with id {epic_filter!r}")
        epics = [e for e in epics if e.get("id") == epic_filter]
        scoped = [t for t in active if t.get("epic") == epic_filter]
    else:
        scoped = [t for t in active if t.get("level") != "epic"]
    ready = store.sort_active([t for t in scoped if _is_ready(t, finished_ids)])
    waiting = [
        t for t in scoped
        if t.get("level") != "epic" and t.get("status") != "blocked" and _unmet_deps(t, finished_ids)
    ]
    blocked = [t for t in scoped if t.get("status") == "blocked"]
    summary = {
        "tasks": sum(1 for t in scoped if t.get("level", store.DEFAULT_LEVEL) == "task"),
        "scopes": sum(1 for t in scoped if t.get("level") == "scope"),
        "epics": len(epics),
        "ready": len(ready),
        "waiting": len(waiting),
        "blocked": len(blocked),
    }
    standalone = store.sort_by_order([t for t in scoped if not t.get("epic")]) if not epic_filter else []
    if args.json:
        payload = {
            "summary": summary,
            "ready": [t["id"] for t in ready],
            "epics": [
                {
                    "id": e["id"],
                    "title": e["title"],
                    "items": [
                        {"id": c["id"], "tag": _plan_tag(c, finished_ids), "order": c.get("order")}
                        for c in store.sort_by_order([t for t in scoped if t.get("epic") == e["id"]])
                    ],
                }
                for e in epics
            ],
            "standalone": [
                {"id": t["id"], "tag": _plan_tag(t, finished_ids), "order": t.get("order")}
                for t in standalone
            ],
        }
        print(json.dumps(payload, indent=2))
        return
    print(
        f"Plan: {summary['tasks']} tasks, {summary['scopes']} scopes, {summary['epics']} epics | "
        f"ready={summary['ready']} waiting={summary['waiting']} blocked={summary['blocked']}"
    )
    print("\nReady Now:")
    if not ready:
        print("  (none)")
    for t in ready:
        print(f"  - [{t['id']}] ({t.get('urgency')}, ord={t.get('order')}) {t['title']}")
    for epic in epics:
        children = store.sort_by_order([t for t in scoped if t.get("epic") == epic["id"]])
        print(f"\nEpic [{epic['id']}] ({epic.get('urgency')}, ord={epic.get('order')}): {epic['title']}")
        if not children:
            print("  (no active children)")
        for child in children:
            print(f"  {_plan_tag(child, finished_ids)} [{child['id']}] (ord={child.get('order')}) {child['title']}")
    if standalone:
        print("\nStandalone:")
        for item in standalone:
            print(f"  {_plan_tag(item, finished_ids)} [{item['id']}] (ord={item.get('order')}) {item['title']}")


def cmd_show(args):
    for loader in (_load_todo, _load_finished):
        _, doc = loader()
        task = store.find(doc["tasks"], args.id)
        if task:
            if args.json:
                print(json.dumps(task, default=str, indent=2))
            else:
                _print_task(task)
                print(f"\n{task.get('description','')}")
            return
    sys.exit(f"no task with id {args.id!r}")


def cmd_stats(args):
    _, todo = _load_todo()
    _, done = _load_finished()
    active = todo["tasks"]
    payload = {
        "active_total": len(active),
        "finished_total": len(done["tasks"]),
        "active_by_status": store.counts_by(active, "status"),
        "active_by_category": store.counts_by(active, "category"),
        "active_by_urgency": store.counts_by(active, "urgency"),
        "active_by_level": store.counts_by(active, "level"),
        "finished_by_category": store.counts_by(done["tasks"], "category"),
        "finished_unreleased": len(release.pending_tasks(done["tasks"])),
        "finished_by_release": store.counts_by(
            [t for t in done["tasks"] if t.get("release")], "release"
        ),
        "latest_release": release.latest_version(done),
    }
    if args.json:
        print(json.dumps(payload, indent=2))
        return
    print(f"active tasks:   {payload['active_total']}")
    print(f"finished tasks: {payload['finished_total']}")
    for label, key in (
        ("active by status", "active_by_status"),
        ("active by category", "active_by_category"),
        ("active by urgency", "active_by_urgency"),
        ("active by level", "active_by_level"),
        ("finished by category", "finished_by_category"),
    ):
        print(f"\n{label}:")
        for name, n in payload[key].items():
            print(f"  {name:12} {n}")
    print("\nreleases:")
    print(f"  latest       {payload['latest_release'] or '(none recorded)'}")
    print(f"  unreleased   {payload['finished_unreleased']}")
    for version, n in payload["finished_by_release"].items():
        print(f"  in v{version:<9} {n}")


def cmd_count(args):
    _, doc = (_load_finished() if args.finished else _load_todo())
    tasks = doc["tasks"]
    if args.by:
        for name, n in store.counts_by(tasks, args.by).items():
            print(f"{name:14} {n}")
    else:
        print(len(tasks))


def cmd_brief(args, root=None):
    _, todo_doc = _load_todo(root)
    _, done_doc = _load_finished(root)
    task = store.find(todo_doc["tasks"], args.id)
    if not task:
        sys.exit(f"no active task with id {args.id!r}")
    repo_root = root or store.find_repo_root()
    payload = doctor.brief_task(task, todo_doc["tasks"], done_doc["tasks"], root=repo_root)
    if args.json:
        print(json.dumps(payload, default=str, indent=2))
        return
    print(doctor.format_brief(payload))


def cmd_doctor(args, root=None):
    _, todo_doc = _load_todo(root)
    _, done_doc = _load_finished(root)
    repo_root = root or store.find_repo_root()
    payload = doctor.diagnose_plan(
        todo_doc["tasks"], done_doc["tasks"], root=repo_root, include_all=args.all,
    )
    if args.json:
        print(json.dumps(payload, default=str, indent=2))
    else:
        print(doctor.format_diagnosis(payload))
    if args.strict and (payload["stale_tasks"] or payload["missing_paths"]):
        sys.exit(1)


def cmd_add(args):
    path, doc = _load_todo()
    _, done = _load_finished()
    description = _description_text(args, required=True)
    existing = [t.get("id") for t in doc["tasks"] + done["tasks"]]
    task = {
        "id": args.id or store.slugify(args.title, existing),
        "title": args.title,
        "description": description,
        "status": args.status,
        "level": args.level,
        "category": args.category,
        "urgency": args.urgency,
        "order": args.order if args.order is not None else store.next_order(doc["tasks"]),
        "created": _today(),
        "tags": _dedupe(args.tag or []),
        "rebuild": args.rebuild,
        "emulator_debug": args.emulator_debug,
    }
    if args.epic:
        task["epic"] = args.epic
    if args.depends_on:
        task["depends_on"] = _dedupe(args.depends_on)
    if args.target:
        task["targets"] = _dedupe(args.target)
    if args.reviewed:
        task["reviewed"] = datetime.date.fromisoformat(args.reviewed)
    doc["tasks"].append(task)
    store.save_todo(doc, path)
    print(f"added [{task['id']}] {task['title']}")


def cmd_edit(args):
    path, doc = _load_todo()
    task = store.find(doc["tasks"], args.id)
    if not task:
        sys.exit(f"no active task with id {args.id!r}")
    if args.epic and args.clear_epic:
        sys.exit("pass --epic or --clear-epic, not both")
    if args.clear_depends_on and (args.depends_on is not None or args.add_depends_on):
        sys.exit("pass --clear-depends-on alone, not with --depends-on/--add-depends-on")
    if args.depends_on is not None and args.add_depends_on:
        sys.exit("pass --depends-on or --add-depends-on, not both")
    if args.clear_targets and (args.target is not None or args.add_target):
        sys.exit("pass --clear-targets alone, not with --target/--add-target")
    if args.target is not None and args.add_target:
        sys.exit("pass --target or --add-target, not both")
    if args.reviewed and args.mark_reviewed:
        sys.exit("pass --reviewed or --mark-reviewed, not both")
    description = _description_text(args, required=False)
    if description is not None:
        task["description"] = description
    for field in ("title", "status", "level", "category", "urgency",
                  "order", "rebuild", "emulator_debug"):
        value = getattr(args, field)
        if value is not None:
            task[field] = value
    if args.epic is not None:
        task["epic"] = args.epic
    elif args.clear_epic:
        task.pop("epic", None)
    if args.depends_on is not None:
        deps = _dedupe(args.depends_on)
        if deps:
            task["depends_on"] = deps
        else:
            task.pop("depends_on", None)
    elif args.add_depends_on:
        task["depends_on"] = _dedupe(list(task.get("depends_on") or []) + args.add_depends_on)
    elif args.clear_depends_on:
        task.pop("depends_on", None)
    if args.target is not None:
        tgts = _dedupe(args.target)
        if tgts:
            task["targets"] = tgts
        else:
            task.pop("targets", None)
    elif args.add_target:
        task["targets"] = _dedupe(list(task.get("targets") or []) + args.add_target)
    elif args.clear_targets:
        task.pop("targets", None)
    if args.reviewed:
        task["reviewed"] = datetime.date.fromisoformat(args.reviewed)
    elif args.mark_reviewed:
        task["reviewed"] = _today()
    if args.add_tag:
        task.setdefault("tags", [])
        for tag in args.add_tag:
            if tag not in task["tags"]:
                task["tags"].append(tag)
    if args.remove_tag and "tags" in task:
        drop = set(args.remove_tag)
        task["tags"] = [t for t in task["tags"] if t not in drop]
    store.save_todo(doc, path)
    print(f"updated [{task['id']}]")


def _shipped_text(args):
    """What a finished task's archived description says: the **delivery**, never the plan.

    `FINISHED.toml` is the record of what shipped - files, behaviour, tests, docs, and what was
    deliberately left out. The plan a task was picked up from is already served by having been
    done, and keeping it in the archive made an entry read as if it were still pending ("will
    move the save point") long after the code had answered the question differently. So the
    summary is **required**: a caller who cannot say what was delivered has not finished the task,
    and one who can say it is the only one able to write it.
    """
    if args.shipped and args.shipped_file:
        sys.exit("pass --shipped or --shipped-file, not both")
    text = args.shipped
    if args.shipped_file:
        try:
            with io.open(args.shipped_file, encoding="utf-8") as fh:
                text = fh.read()
        except OSError as exc:
            sys.exit(f"cannot read --shipped-file: {exc}")
    if text is None:
        sys.exit(
            "done needs the SHIPPED summary: --shipped \"what shipped\" (or --shipped-file PATH). "
            "FINISHED.toml records what a task delivered, not the plan it was picked up from - "
            "name the files, the behaviour, the tests and the docs it produced, and anything it "
            "deliberately did not do."
        )
    text = " ".join(text.split())
    if not text:
        sys.exit("--shipped is empty: say what the task delivered")
    return text


def _design_text(args, root=None):
    """What the closed task declared about the interface checklist (see `design.py`).

    `docs/interface-contract.md` says what a new interface element must satisfy, and until this
    existed nothing asked anyone to answer it: a change closed without opening the checklist left
    the same trace as one that had been through every line. The declaration is that answer, written
    in the contract's own words, and it is **required** - a caller who cannot say which lines they
    verified has not finished a UI change - because the archive is the only place the answer outlives
    the session that made it. `none: why` is the escape for a task with no interface surface.
    """
    if args.design and args.design_file:
        sys.exit("pass --design or --design-file, not both")
    text = args.design
    if args.design_file:
        try:
            with io.open(args.design_file, encoding="utf-8") as fh:
                text = fh.read()
        except OSError as exc:
            sys.exit(f"cannot read --design-file: {exc}")
    if text is None:
        sys.exit(
            'done needs the DESIGN declaration: --design "material: ...; states: ..." '
            '(or --design-file PATH), or --design "none: why this task has no interface surface". '
            'docs/interface-contract.md is checked before a UI change lands - name the axes you '
            'verified, and cite the rule you checked when you can. Format: docs/tools.md, '
            '*Closing a UI change*.'
        )
    problems = design.problems(text, root=root)
    if problems:
        sys.exit("\n".join(problems))
    return design.normalise(text)


def cmd_done(args, root=None):
    """Archive a finished task with the summary of what it delivered.

    ``root`` exists so ``test_done.py`` can drive this against a temp directory instead of the
    repository's own two files; the command line never passes it.
    """
    todo_path, todo = _load_todo(root)
    fin_path, done = _load_finished(root)
    task = store.find(todo["tasks"], args.id)
    if not task:
        sys.exit(f"no active task with id {args.id!r}")
    shipped = _shipped_text(args)
    declaration = _design_text(args, root)
    todo["tasks"] = [t for t in todo["tasks"] if t.get("id") != args.id]
    task["status"] = store.STATUS_FINISHED
    task["completed"] = (
        datetime.date.fromisoformat(args.date) if args.date else _today()
    )
    for stray in ("order", "urgency", "epic", "depends_on", "targets", "reviewed",
                  "rebuild", "emulator_debug"):
        task.pop(stray, None)
    # The archive says what the task **delivered**; the plan it came from is not the record.
    task["description"] = shipped
    task["design"] = declaration
    done["tasks"].insert(0, task)  # newest first
    store.save_todo(todo, todo_path)
    store.save_finished(done, fin_path)
    print(f"finished [{task['id']}] on {task['completed']}")


def cmd_sort(args):
    """Rewrite TODO.toml in `order` sequence (what every write already does)."""
    path, doc = _load_todo()
    before = [t.get("id") for t in doc["tasks"]]
    store.save_todo(doc, path)
    after = [t.get("id") for t in doc["tasks"]]
    moved = sum(1 for a, b in zip(before, after) if a != b)
    print(f"sorted [{len(after)} tasks by order], {moved} moved")


def cmd_remove(args):
    path, doc = _load_todo()
    task = store.find(doc["tasks"], args.id)
    if not task:
        sys.exit(f"no active task with id {args.id!r}")
    doc["tasks"] = [t for t in doc["tasks"] if t.get("id") != args.id]
    store.save_todo(doc, path)
    why = f" ({args.reason})" if args.reason else ""
    print(f"removed [{args.id}]{why}")


def cmd_release(args):
    root = store.find_repo_root()
    fin_path, done = _load_finished()
    version = args.version.strip()
    if not release.is_version(version):
        sys.exit(f"not a X.Y.Z version: {version!r}")
    through = datetime.date.fromisoformat(args.through) if args.through else None
    pending = release.pending_tasks(done["tasks"], through)
    if not pending:
        sys.exit("nothing pending — every finished task already carries a release")
    previous = release.latest_version(done)
    if previous and release.version_key(version) <= release.version_key(previous):
        sys.exit(f"v{version} is not newer than the last released v{previous}")
    # The window's own line: never derived from the app's, but written by the same command that moves
    # the app's, so a release cannot move one number and leave the other a version behind.
    desktop_next = (args.desktop_version or "").strip() or None
    if desktop_next and not release.is_version(desktop_next):
        sys.exit(f"not a X.Y.Z version for the window: {args.desktop_version!r}")
    current_desktop = release.desktop_version(root)
    if (desktop_next and current_desktop
            and release.version_key(desktop_next) < release.version_key(current_desktop)):
        sys.exit(
            f"the window is already on {current_desktop}, so {desktop_next} would move it backwards"
        )
    date = datetime.date.fromisoformat(args.date)
    changelog = release.render_changelog(version, date, pending, previous)
    target = release.changelog_path(root, version)
    rel_target = os.path.relpath(target, root)

    if args.dry_run:
        print(changelog)
        shown = release.build_versions_desktop(root)
        desktop = release.desktop_version(root)
        follows = (
            f"; BuildVersions.DESKTOP would follow {shown} -> {desktop}"
            if shown is not None and desktop is not None and shown != desktop else ""
        )
        moved_desktop = (
            f"; desktop packageVersion {current_desktop} -> {desktop_next}"
            if desktop_next and desktop_next != current_desktop else ""
        )
        print(
            f"(dry run: {len(pending)} task(s) would be stamped {version}; "
            f"{rel_target} would be written{follows}{moved_desktop})"
        )
        return

    if not args.no_changelog:
        release.write_changelog(target, changelog, force=args.force)
    for task in pending:
        task["release"] = version
    done["meta"]["latest_release"] = version
    store.save_finished(done, fin_path)

    print(f"released v{version} on {date}: stamped {len(pending)} task(s)")
    if not args.no_changelog:
        print(f"  changelog draft: {rel_target}")
    if args.bump_gradle:
        old_name, old_code, new_code = release.bump_gradle(root, version)
        print(
            f"  app/build.gradle.kts: versionName {old_name} -> {version}, "
            f"versionCode {old_code} -> {new_code}"
        )
    if desktop_next:
        old_desktop, _ = release.set_desktop_version(root, desktop_next)
        print(
            f"  desktop/build.gradle.kts: packageVersion {old_desktop} -> {desktop_next}"
        )
    # The window numbers itself, but it *names* that number twice: `packageVersion` for the MSI and
    # `BuildVersions.DESKTOP` for its About row. Only the first is a decision, so the second follows it
    # here instead of being remembered — 1.2.0 shipped with 1.1.0 on its About page when it was not.
    moved = release.sync_build_versions(root)
    if moved:
        print(f"  BuildVersions.DESKTOP: {moved[0]} -> {moved[1]}")
    site_moved = release.sync_site_version(root, version) if args.bump_gradle else None
    if site_moved:
        print(f"  site/index.html: softwareVersion {site_moved[0]} -> {site_moved[1]}")
    saves_moved = release.sync_desktop_saves_version(root, version) if args.bump_gradle else None
    if saves_moved:
        print(f"  DesktopSaves.APP_VERSION: {saves_moved[0]} -> {saves_moved[1]}")
    remaining = len(release.pending_tasks(store.load(fin_path)["tasks"]))
    print(f"  pending after this release: {remaining}")
    # Every file this command wrote, named: 2.3.0 was committed from this output and the one file the
    # command had rewritten without printing it stayed behind, so the tag captured the older tree.
    touched = [rel_target] if not args.no_changelog else []
    touched.append(os.path.relpath(fin_path, root))
    if args.bump_gradle:
        touched.append(os.path.relpath(release.gradle_path(root), root))
    if site_moved:
        touched.append(os.path.relpath(release.site_index_path(root), root))
    if saves_moved:
        touched.append(os.path.relpath(release.desktop_saves_path(root), root))
    if desktop_next:
        touched.append(os.path.relpath(release.desktop_gradle_path(root), root))
    if moved or desktop_next:
        touched.append(os.path.relpath(release.build_versions_path(root), root))
    print("  files to commit: " + ", ".join(touched))
    print(f"  agent check: review site/index.html copy & screenshots against docs/releases/v{version}.md before tagging")
    if not args.no_changelog:
        print(
            "  next: curate the draft, review README.md & site/index.html storefront, "
            "commit them all, then push the v" + version + " tag"
        )


def _git(root, *args):
    """git's answer, or None when the command is unavailable or fails."""
    try:
        done = subprocess.run(
            ["git", *args], cwd=root, capture_output=True, text=True, timeout=30,
        )
    except (OSError, subprocess.SubprocessError):
        return None
    return done.stdout if done.returncode == 0 else None


def _git_release_problems(root, version):
    """A tag means nothing when it names a tree that does not carry the freeze.

    2.3.0 was tagged with ``BuildVersions.kt`` rewritten and unstaged: the commit the tag pointed at
    still said 1.2.0, so the window's About row lied, the desktop suite failed and the MSI never
    built. ``git status`` sees that in a second, and the tag comparison catches a tag made before its
    commit. Mode-only differences are ignored, because CI's ``chmod +x gradlew`` is not a change.
    """
    if not os.path.isdir(os.path.join(root, ".git")):
        return []
    problems = []
    status = _git(root, "-c", "core.fileMode=false", "status", "--porcelain")
    if status is None:
        return []
    lines = [line for line in status.splitlines() if line.strip()]
    if lines:
        named = ", ".join(line[3:].strip() for line in lines[:5])
        more = " …" if len(lines) > 5 else ""
        problems.append(
            f"the working tree has uncommitted changes ({named}{more}) — commit them first, "
            "or the tag captures an older tree"
        )
    head = _git(root, "rev-parse", "HEAD")
    tagged = _git(root, "rev-list", "-n1", f"refs/tags/v{version}")
    if tagged and head and tagged.strip() != head.strip():
        problems.append(
            f"tag v{version} points at {tagged.strip()[:8]}, not HEAD {head.strip()[:8]} — "
            "commit the freeze, then move the tag"
        )
    return problems


def _release_problems(root, version):
    """Everything that says *version* was not frozen cleanly, and the archive it was read from.

    Shared by ``verify-release`` (CI's gate on a tag) and ``tag`` (the command that makes one), so the
    sentence a reader sees before tagging is the sentence CI would print after it.
    """
    problems = []
    _, done = _load_finished()
    recorded = release.latest_version(done)
    if recorded != version:
        problems.append(
            f"FINISHED.toml records {recorded or 'no release'} as the latest, not {version} — "
            f"run `scripts/todo.sh release --version {version}` before tagging"
        )
    if not os.path.exists(release.changelog_path(root, version)):
        problems.append(
            f"docs/releases/v{version}.md is missing — the release step reads it as "
            "the Release body and its absence fails the publish"
        )
    gradle_name, _ = release.gradle_version(root)
    if gradle_name != version:
        problems.append(
            f"app/build.gradle.kts has versionName {gradle_name!r}, not {version!r} — "
            "re-run the release with --bump-gradle"
        )
    problems += release.check_versions(root)
    problems += release.site_problems(root, version)
    problems += release.changelog_problems(root, version)
    problems += _git_release_problems(root, version)
    return problems, done


def cmd_verify_release(args):
    """Check that *version* was actually frozen by `release` before it is tagged.

    The CI workflow runs this on a ``vX.Y.Z`` tag so a version can never ship
    with an unfrozen archive: the tag must match ``versionName``, the changelog
    must exist, and the archive must record the version as released. Work
    finished after the freeze is fine — it belongs to the next version.

    It also refuses a tree that does not carry the freeze — uncommitted changes,
    or a tag that points somewhere other than HEAD — and a window whose two
    numbers disagree with each other, which is the shape the 2.3.0 tag was made
    in before the mistake was caught.
    """
    root = store.find_repo_root()
    version = args.version.strip().lstrip("v")
    problems, done = _release_problems(root, version)
    if problems:
        print("\n".join(f"- {p}" for p in problems))
        sys.exit(f"release v{version} was not frozen cleanly")
    pending = len(release.pending_tasks(done["tasks"]))
    print(
        f"v{version} frozen: valid, changelog present, versionName matches, "
        "tree committed, both version lines agree"
    )
    print(f"  pending for the next release: {pending}")


def cmd_tag(args):
    """Create the release tag — and push it — for a tree ``verify-release`` accepts.

    The tag is the one step that publishes, and 2.3.0 was tagged by hand from a tree whose freeze was
    not committed. The checks existed; what was missing was a command that makes the tag *after* them,
    so nobody has to remember the order. Moving an existing tag is not something this command does: a
    moved tag is a decision made in the open, not a retry.
    """
    root = store.find_repo_root()
    version = args.version.strip().lstrip("v")
    if not release.is_version(version):
        sys.exit(f"not a X.Y.Z version: {version!r}")
    problems, _ = _release_problems(root, version)
    if problems:
        print("\n".join(f"- {p}" for p in problems))
        sys.exit(f"not tagging v{version}: the tree does not carry the freeze")
    branch = (_git(root, "rev-parse", "--abbrev-ref", "HEAD") or "").strip()
    if branch and branch != "main":
        sys.exit(f"HEAD is on {branch}, not main: a tag publishes what main carries")
    tag_name = "v" + version
    if _git(root, "rev-parse", "-q", "--verify", "refs/tags/" + tag_name):
        sys.exit(f"{tag_name} already exists — moving a tag is a decision, not a command")
    # `_git` hands back stdout, and a command that prints nothing on success (`git tag`) would read as a
    # refusal — so these two ask only whether git failed at all.
    if _git(root, "tag", "-a", tag_name, "-m", f"MobiXournal v{version}") is None:
        sys.exit(f"git refused to create {tag_name}")
    head = (_git(root, "rev-parse", "--short", "HEAD") or "").strip()
    print(f"tagged {tag_name} at {head}")
    if args.no_push:
        print(f"  push it with: git push origin {tag_name}")
        return
    if _git(root, "push", "origin", tag_name) is None:
        sys.exit(f"{tag_name} was created locally; the push failed — retry `git push origin {tag_name}`")
    print(f"pushed {tag_name}: CI builds both installers and creates the release")


def cmd_release_name(args):
    """Print the GitHub release's title as the workflow's ``$GITHUB_OUTPUT`` line.

    One ``name=`` line on stdout and nothing else: a released page names both builds, so the title is
    read from the two Gradle files (``release.release_name``) instead of written into the workflow.
    """
    print("name=" + release.release_name(store.find_repo_root()))


def cmd_versions(args):
    """Print **both** version lines and check that each one is releasable.

    The Android app and the Windows window version themselves independently
    (`docs/releasing.md` owns the rule and the reasoning): the tablet restarted its
    numbering at 2.0.0, the window starts at 1.0.0, and neither is derived from
    the other. This reads the two Gradle files — the single source for each
    number, never a copy in a doc — and fails when one of them is not a shape a
    release can use (a missing `versionCode`, an MSI version that is not numeric).
    """
    root = store.find_repo_root()
    name, code = release.gradle_version(root)
    print(f"android  {name}  (versionCode {code})   app/build.gradle.kts")
    print(f"desktop  {release.desktop_version(root)}   desktop/build.gradle.kts")
    problems = release.check_versions(root)
    if problems:
        print("\n".join(f"- {p}" for p in problems))
        sys.exit("these versions are not releasable")


def cmd_validate(args, root=None):
    """Lint both files; ``root`` lets ``test_design.py`` drive a temp checkout (the CLI never passes it)."""
    problems = []
    seen = {}
    _, todo_doc = _load_todo(root)
    _, done_doc = _load_finished(root)
    for label, doc, finished in (
        ("TODO", todo_doc, False),
        ("FINISHED", done_doc, True),
    ):
        for task in doc["tasks"]:
            problems += _validate_task(label, task, finished, seen)
    repo_root = root or store.find_repo_root()
    problems += plan_rules.validate_plan(todo_doc["tasks"], done_doc["tasks"], root=repo_root)
    if problems:
        print("\n".join(problems))
        sys.exit(1)
    print("ok — both files validate")


def _validate_task(label, task, finished, seen):
    out = []
    tid = task.get("id")
    where = f"{label} [{tid or '?'}]"
    for field in ("id", "title", "description", "status"):
        if not task.get(field):
            out.append(f"{where}: missing {field}")
    if task.get("design"):
        out += [f"{where}: {problem}" for problem in design.problems(task["design"])]
    if tid in seen:
        out.append(f"{where}: duplicate id (also in {seen[tid]})")
    elif tid:
        seen[tid] = label
    if "level" in task and task["level"] not in store.LEVELS:
        out.append(f"{where}: unknown level {task['level']!r}")
    if "category" in task and task["category"] not in store.CATEGORIES:
        out.append(f"{where}: unknown category {task['category']!r}")
    if finished:
        if task.get("status") != store.STATUS_FINISHED:
            out.append(f"{where}: archive task not marked finished")
        if not task.get("completed"):
            out.append(f"{where}: missing completed date")
        shipped = task.get("release")
        if shipped is not None and not release.is_version(shipped):
            out.append(f"{where}: release must be an X.Y.Z version, got {shipped!r}")
    else:
        out += [f"{where}: {problem}" for problem in operational.problems(task)]
        if "release" in task:
            out.append(f"{where}: release is archive-only (set by `todo.py release`)")
        if task.get("status") not in store.STATUSES_ACTIVE:
            out.append(f"{where}: status not one of {store.STATUSES_ACTIVE}")
        if task.get("urgency") and task["urgency"] not in store.URGENCIES:
            out.append(f"{where}: unknown urgency {task['urgency']!r}")
        for flag in ("rebuild", "emulator_debug"):
            if flag in task and not isinstance(task[flag], bool):
                out.append(f"{where}: {flag} must be true or false")
    return out


# --- migrate (one-shot markdown/rough-TOML cleanup) ------------------------

def _norm(text):
    return re.sub(r"\s+", " ", text or "").strip()


def _strip_date(text):
    return re.sub(r"^\d{4}-\d{2}-\d{2}\s*[—–-]\s*", "", text).strip()


def _strip_md(text):
    return text.replace("**", "").replace("`", "").strip()


def _guess_category(text):
    """Best-effort category from a task's title. Deliberately keyed on the
    title, not the body — words like "fixed palette" or "long document" in a
    description otherwise misclassify a feature as a bug/docs task."""
    low = text.lower()
    if re.search(r"\b(fix|fixed|bug)\b", low):
        return "bug"
    if re.search(r"\b(test|smoke|drift)\b", low):
        return "test"
    if re.search(r"document(ed|ation)|readme|agents\.md|scaffold|pinned|survey"
                 r"|toolchain|harness|architecture", low):
        return "docs"
    return "feature"


def _clean_completed(task):
    if task.get("date"):
        return datetime.date.fromisoformat(str(task["date"]))
    m = re.search(r"(\d{4}-\d{2}-\d{2})", (task.get("title", "") + " "
                                           + task.get("description", "")))
    return datetime.date.fromisoformat(m.group(1)) if m else None


def _clean_title(task):
    raw = _strip_md(_strip_date(_norm(task.get("title", ""))))
    if raw and raw.endswith(".") and len(raw) <= 120:
        return raw
    desc = _strip_md(_strip_date(_norm(task.get("description", ""))))
    first = re.split(r"(?<=\.)\s", desc, maxsplit=1)[0]
    return (first[:100]).strip() or raw or "(untitled)"


def _clean_description(task):
    desc = _strip_date(_norm(task.get("description", "")))
    desc = re.sub(r"^\*\*.*?\*\*\s*", "", desc)  # drop repeated bold title
    return desc.replace("**", "").strip()


def cmd_migrate(args):
    created = datetime.date.fromisoformat(args.created)
    _migrate_todo(created)
    _migrate_finished()
    print("migrated TODO.toml and FINISHED.toml to schema v"
          f"{store.SCHEMA_VERSION}; run `todo.py validate`")


def _migrate_todo(created):
    root = store.find_repo_root()
    raw = tomlio_load(store.todo_path(root))
    meta = dict(raw.get("todo", {}))
    meta.pop("source_of_truth", None)
    meta["kind"] = "todo"
    meta["archive"] = "FINISHED.toml"
    rules = dict(raw.get("rules", {}))
    rules["finish_work"] = ("When a task is fully finished (built, tested, "
                            "documented), run `todo.py done <id> --shipped` to move "
                            "it to FINISHED.toml; the archive records what the task "
                            "delivered, not the plan it was picked up from.")
    meta["rules"] = rules
    tasks = []
    for i, old in enumerate(raw.get("tasks", []), start=1):
        text = old.get("title", "") + " " + old.get("description", "")
        tasks.append({
            "id": old["id"],
            "title": _strip_md(_norm(old.get("title", ""))),
            "description": _norm(old.get("description", "")),
            "status": "active",
            "category": _guess_category(text),
            "urgency": "medium",
            "order": i * 10,
            "created": created,
            "tags": [],
        })
    store.save_todo({"meta": meta, "tasks": tasks}, store.todo_path(root))
    dropped = len(raw.get("notes", []))
    if dropped:
        print(f"  todo: dropped {dropped} informational note(s) "
              "(already captured in FINISHED.toml)")


def _migrate_finished():
    root = store.find_repo_root()
    raw = tomlio_load(store.finished_path(root))
    meta = dict(raw.get("finished", {}))
    meta.pop("source_markdown", None)
    meta.pop("append_only", None)
    meta["kind"] = "finished"
    rules = dict(raw.get("rules", {}))
    rules["finish_work"] = ("Tasks arrive here via `todo.py done <id> --shipped`, "
                            "which replaces the plan with what actually shipped; "
                            "newest first, append-only.")
    meta["rules"] = rules
    tasks = []
    for old in raw.get("tasks", []):
        tasks.append({
            "id": old["id"],
            "title": _clean_title(old),
            "description": _clean_description(old),
            "status": store.STATUS_FINISHED,
            "category": _guess_category(_clean_title(old)),
            "completed": _clean_completed(old),
        })
    store.save_finished({"meta": meta, "tasks": tasks},
                        store.finished_path(root))


def tomlio_load(path):
    import tomlio
    return tomlio.load(path)


# --- argument parser -------------------------------------------------------

def build_parser():
    p = argparse.ArgumentParser(description="TOML task-list manager")
    sub = p.add_subparsers(dest="command", required=True)

    ls = sub.add_parser("list", help="list tasks")
    ls.add_argument("--finished", action="store_true", help="list the archive")
    ls.add_argument("--unreleased", action="store_true",
                    help="archive only: the finished tasks the next version will ship")
    ls.add_argument("--ready", action="store_true",
                    help="active only: tasks/scopes with all depends_on finished and not blocked")
    ls.add_argument("--epic", help="filter by epic id")
    ls.add_argument("--status")
    ls.add_argument("--category")
    ls.add_argument("--level", choices=store.LEVELS)
    ls.add_argument("--json", action="store_true")
    ls.set_defaults(func=cmd_list)

    pl = sub.add_parser("plan", help="show the orchestrated execution plan and DAG readiness")
    pl.add_argument("--epic", help="focus on one epic id")
    pl.add_argument("--json", action="store_true")
    pl.set_defaults(func=cmd_plan)

    sh = sub.add_parser("show", help="show one task by id")
    sh.add_argument("id")
    sh.add_argument("--json", action="store_true")
    sh.set_defaults(func=cmd_show)

    br = sub.add_parser("brief", help="print a task context packet (deps, file sizes, verify)")
    br.add_argument("id")
    br.add_argument("--json", action="store_true")
    br.set_defaults(func=cmd_brief)

    dr = sub.add_parser("doctor", help="check ready/active tasks for staleness, missing paths, and ceilings")
    dr.add_argument("--all", action="store_true", help="inspect all active non-epic tasks (default: ready only)")
    dr.add_argument("--strict", action="store_true", help="exit non-zero when stale tasks or missing paths are found")
    dr.add_argument("--json", action="store_true")
    dr.set_defaults(func=cmd_doctor)

    st = sub.add_parser("stats", help="summary counts")
    st.add_argument("--json", action="store_true")
    st.set_defaults(func=cmd_stats)

    ct = sub.add_parser("count", help="count tasks, optionally grouped")
    ct.add_argument("--finished", action="store_true")
    ct.add_argument("--by", choices=("status", "category", "urgency", "level"))
    ct.set_defaults(func=cmd_count)

    ad = sub.add_parser("add", help="add an active task")
    ad.add_argument("--title", required=True)
    ad.add_argument("--description")
    ad.add_argument("--description-file", metavar="PATH",
                    help="read UTF-8 description from file")
    ad.add_argument("--category", choices=store.CATEGORIES, default="feature")
    ad.add_argument("--level", choices=store.LEVELS, default=store.DEFAULT_LEVEL,
                    help="task (atomic) | scope (investigate, then add tasks) | "
                         "epic (large; break into scope/task children)")
    ad.add_argument("--urgency", choices=store.URGENCIES, default="normal")
    ad.add_argument("--status", choices=store.STATUSES_ACTIVE, default="active")
    ad.add_argument("--order", type=int, help="explicit order (default: next after max)")
    ad.add_argument("--id", help="explicit id (default: slug of title)")
    ad.add_argument("--epic", help="parent active epic id")
    ad.add_argument("--depends-on", action="append", metavar="ID",
                    help="prerequisite task or scope id (repeatable)")
    ad.add_argument("--target", action="append", metavar="PATH",
                    help="existing repository file path touched by this task (repeatable)")
    ad.add_argument("--reviewed", metavar="YYYY-MM-DD",
                    help="last date the task plan was verified against the codebase")
    ad.add_argument("--tag", action="append")
    ad.add_argument("--rebuild", action=argparse.BooleanOptionalAction, default=True,
                    help="rebuild the Android app for this task (default: yes)")
    ad.add_argument("--emulator-debug", action=argparse.BooleanOptionalAction,
                    default=False,
                    help="run the full emulator verify loop for this task (default: no)")
    ad.set_defaults(func=cmd_add)

    ed = sub.add_parser("edit", help="edit an active task")
    ed.add_argument("id")
    ed.add_argument("--title")
    ed.add_argument("--description")
    ed.add_argument("--description-file", metavar="PATH",
                    help="read UTF-8 description from file")
    ed.add_argument("--status", choices=store.STATUSES_ACTIVE)
    ed.add_argument("--category", choices=store.CATEGORIES)
    ed.add_argument("--level", choices=store.LEVELS)
    ed.add_argument("--urgency", choices=store.URGENCIES)
    ed.add_argument("--order", type=int)
    ed.add_argument("--epic", help="set parent active epic id")
    ed.add_argument("--clear-epic", action="store_true", help="remove parent epic")
    ed.add_argument("--depends-on", action="append", metavar="ID",
                    help="replace depends_on list (repeatable)")
    ed.add_argument("--add-depends-on", action="append", metavar="ID",
                    help="append prerequisite id (repeatable)")
    ed.add_argument("--clear-depends-on", action="store_true",
                    help="remove all depends_on entries")
    ed.add_argument("--target", action="append", metavar="PATH",
                    help="replace targets list (repeatable)")
    ed.add_argument("--add-target", action="append", metavar="PATH",
                    help="append target path (repeatable)")
    ed.add_argument("--clear-targets", action="store_true",
                    help="remove all targets entries")
    ed.add_argument("--reviewed", metavar="YYYY-MM-DD",
                    help="set reviewed date")
    ed.add_argument("--mark-reviewed", action="store_true",
                    help="stamp reviewed with today's date")
    ed.add_argument("--add-tag", action="append")
    ed.add_argument("--remove-tag", action="append")
    ed.add_argument("--rebuild", action=argparse.BooleanOptionalAction, default=None,
                    help="set whether this task rebuilds the Android app")
    ed.add_argument("--emulator-debug", action=argparse.BooleanOptionalAction,
                    default=None,
                    help="set whether this task runs the full emulator verify loop")
    ed.set_defaults(func=cmd_edit)

    dn = sub.add_parser("done", help="archive a finished task with what it delivered")
    dn.add_argument("id")
    dn.add_argument("--shipped", metavar="TEXT",
                    help="what the task delivered (required): files, behaviour, tests, docs")
    dn.add_argument("--shipped-file", metavar="PATH",
                    help="read that summary from a file instead of the command line")
    dn.add_argument("--design", metavar="TEXT",
                    help="what the change verified against docs/interface-contract.md "
                         "(required): `axis: answer` clauses, or `none: why` for a task with no "
                         "interface surface")
    dn.add_argument("--design-file", metavar="PATH",
                    help="read that declaration from a file instead of the command line")
    dn.add_argument("--date", help="completion date YYYY-MM-DD (default: today)")
    dn.set_defaults(func=cmd_done)

    rm = sub.add_parser("remove", help="drop an active task")
    rm.add_argument("id")
    rm.add_argument("--reason")
    rm.set_defaults(func=cmd_remove)

    rl = sub.add_parser("release",
                        help="freeze a release: stamp the pending archive tasks "
                             "and draft their changelog")
    rl.add_argument("--version", required=True,
                    help="release version, X.Y.Z (matches the git tag without its v)")
    rl.add_argument("--date", default=datetime.date.today().isoformat(),
                    help="release date for the changelog (YYYY-MM-DD, default: today)")
    rl.add_argument("--through",
                    help="backfill only: stamp pending tasks completed on or before "
                         "this date (YYYY-MM-DD)")
    rl.add_argument("--no-changelog", action="store_true",
                    help="stamp the tasks without writing docs/releases/vX.Y.Z.md")
    rl.add_argument("--bump-gradle", action="store_true",
                    help="also set versionName and increment versionCode in "
                         "app/build.gradle.kts")
    rl.add_argument("--desktop-version",
                    help="also set desktop/build.gradle.kts's packageVersion, the "
                         "window's own line, to this X.Y.Z")
    rl.add_argument("--force", action="store_true",
                    help="overwrite an existing changelog file")
    rl.add_argument("--dry-run", action="store_true",
                    help="print the changelog and the plan, change nothing")
    rl.set_defaults(func=cmd_release)

    vr = sub.add_parser("verify-release",
                        help="check a version was frozen before it is tagged"
                             " (run by CI on a v* tag)")
    vr.add_argument("--version", required=True,
                    help="release version, X.Y.Z or the vX.Y.Z tag")
    vr.set_defaults(func=cmd_verify_release)

    tg = sub.add_parser("tag",
                        help="create and push the release tag, but only for a tree "
                             "verify-release accepts")
    tg.add_argument("--version", required=True,
                    help="release version, X.Y.Z or the vX.Y.Z tag")
    tg.add_argument("--no-push", action="store_true",
                    help="create the tag locally without pushing it")
    tg.set_defaults(func=cmd_tag)

    rn = sub.add_parser("release-name",
                        help="print the GitHub release's title, naming both builds")
    rn.set_defaults(func=cmd_release_name)

    vs = sub.add_parser("versions",
                        help="print both version lines (app and window) and check them")
    vs.set_defaults(func=cmd_versions)

    so = sub.add_parser("sort", help="rewrite TODO.toml in `order` sequence")
    so.set_defaults(func=cmd_sort)

    va = sub.add_parser("validate", help="lint both task files")
    va.set_defaults(func=cmd_validate)

    mg = sub.add_parser("migrate", help="one-shot: clean rough TOML to schema v1")
    mg.add_argument("--created", default=datetime.date.today().isoformat(),
                    help="created date for active tasks (YYYY-MM-DD)")
    mg.set_defaults(func=cmd_migrate)

    return p


def main(argv=None):
    # A release changelog carries emoji, and on a non-UTF-8 console (Windows cp1252) echoing it
    # would crash the command. The files are always written UTF-8; only the console needs the
    # unencodable handful replaced rather than fatal.
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(errors="replace")
        except (AttributeError, ValueError):  # not a TextIOWrapper, or already detached
            pass
    args = build_parser().parse_args(argv)
    args.func(args)


if __name__ == "__main__":
    main()
