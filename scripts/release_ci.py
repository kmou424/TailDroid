"""Entrypoints for isolated official build, sign and publish jobs."""

from __future__ import annotations

import argparse
import base64
import json
import os
import tempfile
from pathlib import Path

from . import package_two_in_one as packaging, toolchain
from .release_version import PREVIEW, STABLE, git, mainline, module_snapshot
from .rolling_release import (GitHub, Ledger, Publisher, certificate, check, inspect, inspect_set, notes,
                              inventory, publish_tag, sidecars, validate)


def output(key: str, value: str) -> None:
    check("\n" not in value and "\r" not in value, "Invalid workflow output")
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as stream:
        print(f"{key}={value}", file=stream)


def sign(source: Path, record: dict) -> None:
    check(git(source, "rev-parse", "HEAD") == record["source"], "Unexpected signing source")
    with tempfile.TemporaryDirectory() as directory:
        key = Path(directory) / "release.keystore"
        key.write_bytes(base64.b64decode("".join(os.environ.pop("RELEASE_KEYSTORE_BASE64").split()), validate=True))
        credentials = (key, os.environ.pop("RELEASE_KEYSTORE_PASSWORD"), os.environ.pop("RELEASE_KEY_ALIAS"),
                       os.environ.pop("RELEASE_KEY_PASSWORD"))
        for abi in toolchain.ABIS:
            packaging.package_two_in_one(source, profile="release", abi=abi, credentials=credentials,
                                         app_apk=source / "build/unsigned.apk")
    inspect_set(source, source / "dist", record)


def publish_unmigrated(root: Path) -> None:
    tag = os.environ["RELEASE_TAG"]
    check(STABLE.fullmatch(tag) or PREVIEW.fullmatch(tag), "Invalid release tag")
    source = git(root, "rev-parse", "HEAD")
    check(git(root, "rev-parse", f"refs/tags/{tag}^{{commit}}") == source, "Release tag moved")
    directory = root / "dist"
    first = directory / toolchain.two_in_one_apk_name("release", tag[1:])
    app, name = packaging.read_apk_version(root, first)
    module, module_name = packaging.read_apk_module_version(root, first)
    check(name == module_name == tag[1:], "Package version differs from release tag")
    record = dict(tag=tag, channel=tag, source=source, base=source, name=name, module_name=module_name,
                  module=module, app=app, signer=certificate(root, first), abis=list(toolchain.ABIS), policy=1)
    record.update(inspect_set(root, directory, record))
    service = GitHub(os.environ["GITHUB_REPOSITORY"])
    body = notes(root, service.repo, record)
    refs = git(root, "ls-remote", "--refs", "origin", "refs/heads/release-state", "refs/tags/rolling", f"refs/tags/{tag}")
    check(refs == f"{git(root, 'rev-parse', 'refs/tags/' + tag)}\trefs/tags/{tag}", "Tag or migration state changed")
    publish_tag(service, directory, record, body)


def seed(root: Path, manifest: Path) -> None:
    """Validate operator-supplied historical artifacts locally. Never create or push refs."""
    config = json.loads(manifest.read_text())
    _, bases = mainline(root, config["tip"])
    check(bool(bases) and set(bases) == set(config["releases"]), "Incomplete migration inventory")
    published = {}
    for tag, oid in bases.items():
        item = config["releases"][tag]
        if "directory" in item:
            check("apk" not in item, "Ambiguous migration inventory")
            directory = manifest.parent / item["directory"]
            apk = directory / toolchain.two_in_one_apk_name("release", tag[1:])
        else:
            apk = manifest.parent / item["apk"]
        app, name = packaging.read_apk_version(root, apk)
        module, module_name = packaging.read_apk_module_version(root, apk)
        check(name == tag[1:], "Historical tag does not match APK")
        record = dict(tag=tag, channel=tag, source=oid, base=oid, name=name, module_name=module_name,
                      module=module, app=app, release_id=item["id"], signer=config["signer"],
                      snapshot=module_snapshot(root, oid, item["native"]))
        if "directory" in item:
            record["abis"] = list(toolchain.ABIS)
        detached = sidecars(inventory(record))
        apk_only = not any((apk.parent / name).exists() for name in detached)
        if "directory" in item:
            record.update(inspect_set(root, directory, record, apk_only=apk_only))
        else:
            record.update(inspect(root, apk, record, apk_only=apk_only))
        check(app <= config["app_floor"] and module <= config["module_floor"], "Migration floor too low")
        published[tag] = record
    state = dict(schema=1, tip=git(root, "rev-parse", config["tip"] + "^{commit}"), bases=bases,
                 published=published, current=published[next(reversed(bases))],
                 app_floor=config["app_floor"], module_floor=config["module_floor"])
    validate(state)
    with (manifest.parent / "state.json").open("x", encoding="utf-8") as output_file:
        json.dump(state, output_file, indent=2)


def release_route(root: Path, env: dict[str, str]) -> tuple[str, str]:
    """Only a never-migrated repository can publish using history counts."""
    pushed_tag = env["GITHUB_EVENT_NAME"] == "push" and env["GITHUB_REF_TYPE"] == "tag"
    default_ref = f"refs/heads/{env['DEFAULT_BRANCH']}"
    tag = env["GITHUB_REF_NAME"] if pushed_tag else env.get("REQUEST_TAG", "")
    if not pushed_tag and env["GITHUB_REF"] != default_ref:
        check(not tag, "Manual releases must run on the default branch")
        return "skip", ""
    enabled = env.get("RELEASE_ENABLED", "")
    migrated = env.get("RELEASE_MIGRATED", "")
    if enabled == "true":
        check(migrated == "true", "Set the permanent migration marker before enabling publication")
        check(env["GITHUB_REF_PROTECTED"] == "true", "Publication requires a protected ref")
        return "ledger", ""
    if not tag:
        return "skip", ""
    check(not enabled and not migrated, "Publication disabled or migrated. Resume with the shared ledger")
    check(not env.get("RECOVERY"), "Recovery requires the shared ledger")
    check(STABLE.fullmatch(tag) or PREVIEW.fullmatch(tag), "Invalid release tag")
    refs = git(root, "ls-remote", "--refs", "origin", default_ref, "refs/heads/release-state", "refs/tags/rolling")
    check(refs == f"{git(root, 'rev-parse', 'HEAD')}\t{default_ref}",
          "Migration detected or default tip uncertain. Check release-state before publishing")
    source = git(root, "rev-parse", f"refs/tags/{tag}^{{commit}}")
    check(git(root, "merge-base", source, "HEAD") == source, "Release tag is outside default history")
    check(not pushed_tag or source == env["GITHUB_SHA"], "Release tag moved")
    return "legacy", source


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("seed", "route", "tag", "plan", "sign", "publish"))
    parser.add_argument("--inventory", type=Path)
    args = parser.parse_args()
    if args.action == "tag":
        publish_unmigrated(Path.cwd())
        return
    if args.action == "route":
        route, source = release_route(Path.cwd(), dict(os.environ))
        output("route", route)
        output("controller", git(Path.cwd(), "rev-parse", "HEAD"))
        output("source", source)
        return
    if args.action == "seed":
        if args.inventory is None:
            parser.error("seed requires --inventory")
        seed(Path.cwd(), args.inventory)
        return
    if args.action == "sign":
        sign(Path("source").resolve(), json.loads(os.environ["RECORD"]))
        return
    root = Path.cwd()
    branch = os.environ["DEFAULT_BRANCH"]
    requested = os.environ.get("REQUEST_TAG", "")
    if os.environ.get("GITHUB_REF_TYPE") == "tag" and PREVIEW.fullmatch(os.environ["GITHUB_REF_NAME"]):
        requested = os.environ["GITHUB_REF_NAME"]
    ledger = Ledger(root, branch)
    publisher = Publisher(ledger, GitHub(os.environ["GITHUB_REPOSITORY"]), os.environ["NATIVE_ID"],
                          requested, os.environ.get("RECOVERY", ""))
    if args.action == "plan":
        check(git(root, "rev-parse", "HEAD") == publisher.tip, "Controller is stale, rerun at default tip")
        record = publisher.plan()
        if not record:
            print("No new effective release. Existing selection reconciled.")
            return
        output("revision", ledger.rev)
        output("controller", publisher.tip)
        output("source", record["source"])
        output("record", json.dumps(record))
        output("version", "{name} {app} {module_name} {module}".format(**record))
    else:
        check(ledger.rev == os.environ["REVISION"], "Superseded publication")
        record = publisher.state["pending"]
        directory = root / "dist"
        evidence = inspect_set(root, directory, record)
        publisher.promote(ledger.rev, directory, evidence)
        output("reconcile", "false" if record["channel"] == "rolling" else "true")


if __name__ == "__main__":
    main()
