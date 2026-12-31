#!/usr/bin/env python3
"""Builds the app via gradlew, setting JAVA_HOME to Android Studio's bundled JBR
since there's no system JDK on this machine.
"""

import argparse
import datetime
import json
import os
import re
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent
APK_DIR = REPO_ROOT / "app/build/outputs/apk/fdroid/release"
SIGNED_DIR = REPO_ROOT / "app/build/outputs/apk/fdroid/signed"
GRADLE_FILE = REPO_ROOT / "app/build.gradle"
BASELINE_FILE = REPO_ROOT / ".apk-size-baseline.json"
DEFAULT_KEYSTORE = "~/.android/keystrokes/tui-release.jks"


def human_size(num_bytes: int) -> str:
    size = float(num_bytes)
    for unit in ("B", "KiB", "MiB", "GiB"):
        if size < 1024 or unit == "GiB":
            return f"{size:.1f}{unit}" if unit != "B" else f"{int(size)}{unit}"
        size /= 1024
    return f"{size:.1f}GiB"


def run_gradle(task: str, extra_args: list[str]) -> None:
    subprocess.run([str(REPO_ROOT / "gradlew"), task, *extra_args], check=True, cwd=REPO_ROOT)


def find_apk() -> Path:
    apks = list(APK_DIR.glob("**/*.apk"))
    if not apks:
        print(f"No APK found under {APK_DIR}", file=sys.stderr)
        sys.exit(1)

    # Gradle's up-to-date check already guarantees this file matches the
    # current source; pick the newest to disambiguate version-tagged subdirs.
    return max(apks, key=lambda p: p.stat().st_mtime)


def find_keystore() -> Path:
    keystore = Path(os.environ.get("TUI_KEYSTORE") or DEFAULT_KEYSTORE).expanduser()
    if not keystore.is_file():
        sys.exit(f"No signing key at {keystore} (set TUI_KEYSTORE if it's somewhere else)")
    return keystore


def find_apksigner() -> Path:
    sdk = Path(os.environ.get("ANDROID_HOME") or "~/Android/Sdk").expanduser()
    signers = list(sdk.glob("build-tools/*/apksigner"))
    if not signers:
        sys.exit(f"No apksigner under {sdk}/build-tools (set ANDROID_HOME if the SDK is somewhere else)")
    return max(signers, key=lambda p: [int(n) for n in re.findall(r"\d+", p.parent.name)])


def build_signed(gradle_args: list[str]) -> None:
    # Look these up first so a missing key doesn't cost a whole build.
    keystore = find_keystore()
    apksigner = find_apksigner()

    run_gradle("assembleFdroidRelease", gradle_args)

    apk = find_apk()
    SIGNED_DIR.mkdir(parents=True, exist_ok=True)
    signed = SIGNED_DIR / apk.name

    # apksigner asks for the password itself, so it never ends up in a file or in argv.
    subprocess.run(
        [str(apksigner), "sign", "--ks", str(keystore), "--v4-signing-enabled", "false",
         "--out", str(signed), str(apk)],
        check=True,
    )
    subprocess.run([str(apksigner), "verify", "--print-certs", str(signed)], check=True)
    print(f"Signed APK: {signed}")


def git(*args: str) -> str:
    return subprocess.run(["git", *args], check=True, cwd=REPO_ROOT, capture_output=True, text=True).stdout.strip()


def bump_version() -> None:
    if git("status", "--porcelain", "--untracked-files=no"):
        sys.exit("Commit or stash your changes first, so the tag matches what you build.")

    text = GRADLE_FILE.read_text()
    name = re.search(r'versionName "v(\d+)\.(\d+)([^"]*)"', text)
    code = re.search(r"versionCode (\d+)", text)
    if not name or not code:
        sys.exit(f"Couldn't find versionName and versionCode in {GRADLE_FILE}")

    major, minor, suffix = name.groups()
    if not re.fullmatch(r"(-.*)?", suffix):
        sys.exit(f"Don't know how to bump {name.group(0)}")
    tag = f"v{major}.{int(minor) + 1}"
    new_code = int(code.group(1)) + 1
    if git("tag", "--list", tag):
        sys.exit(f"Tag {tag} already exists")

    text = text.replace(name.group(0), f'versionName "{tag}{suffix}"', 1)
    text = text.replace(code.group(0), f"versionCode {new_code}", 1)
    GRADLE_FILE.write_text(text)
    git("commit", "-m", f"bump version to {tag}", "--", str(GRADLE_FILE))
    git("tag", tag)

    print(f"Now at {tag}{suffix} (code: {new_code}), committed and tagged {tag}.")
    print(f"After checking the release build: git push origin HEAD {tag}")


def print_size(save: bool) -> None:
    run_gradle("assembleFdroidRelease", [])

    apk = find_apk()
    num_bytes = apk.stat().st_size

    print(f"APK: {apk}")
    print(f"Size: {human_size(num_bytes)} ({num_bytes} bytes)")

    history = json.loads(BASELINE_FILE.read_text()) if BASELINE_FILE.exists() else []
    baseline_bytes = history[-1]["bytes"] if history else None

    if baseline_bytes is not None:
        diff = num_bytes - baseline_bytes
        if diff < 0:
            print(f"Change: -{human_size(-diff)} vs baseline")
        elif diff > 0:
            print(f"Change: +{human_size(diff)} vs baseline")
        else:
            print("Change: no change vs baseline")
    else:
        print("No baseline saved yet (run with --save to set one).")

    if save:
        if num_bytes == baseline_bytes:
            print("Size unchanged, baseline not updated.")
            return

        history.append(
            {
                "bytes": num_bytes,
                "human": human_size(num_bytes),
                "apk": str(apk.relative_to(REPO_ROOT)),
                "saved_at": datetime.datetime.now(datetime.timezone.utc)
                .isoformat(timespec="seconds"),
            }
        )
        BASELINE_FILE.write_text(json.dumps(history, indent=2) + "\n")
        print(f"Saved {num_bytes} bytes as new baseline entry.")


TASK_ALIASES = {
    "debug": "assembleFdroidDebug",
    "check": "compileFdroidDebugKotlin",
    "release": "assembleFdroidRelease",
}


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)

    task_group = parser.add_mutually_exclusive_group()
    task_group.add_argument("--debug", action="store_const", dest="task", const="debug", help="assembleFdroidDebug (default)")
    task_group.add_argument("--check", action="store_const", dest="task", const="check", help="compileFdroidDebugKotlin (fast type-check, no packaging)")
    task_group.add_argument("--release", action="store_const", dest="task", const="release", help="assembleFdroidRelease")
    task_group.add_argument("--size", action="store_const", dest="task", const="size", help="build release, print APK size + diff vs saved baseline")
    task_group.add_argument("task_positional", nargs="?", metavar="task", help="any gradle task, passed through as-is")
    task_group.add_argument("--bump", action="store_const", dest="task", const="bump", help="raise versionName and versionCode, commit and tag (doesn't build or push)")

    parser.add_argument(
        "--save",
        action="store_true",
        help="with --size, save the current APK size as a new baseline entry",
    )
    parser.add_argument(
        "--sign",
        action="store_true",
        help=f"with --release, sign the APK with the key in $TUI_KEYSTORE (default {DEFAULT_KEYSTORE})",
    )
    parser.add_argument(
        "gradle_args",
        nargs=argparse.REMAINDER,
        help="extra arguments passed through to gradlew",
    )

    args = parser.parse_args()
    if args.task is None:
        args.task = args.task_positional or "debug"
    # Options after the task can land in gradle_args.
    if "--sign" in args.gradle_args:
        args.gradle_args.remove("--sign")
        args.sign = True
    if args.sign and args.task != "release":
        parser.error("--sign only works with --release")
    return args


def main() -> None:
    os.environ.setdefault("JAVA_HOME", "/opt/android-studio/jbr")

    args = parse_args()

    if args.task == "size":
        print_size(save=args.save or "--save" in args.gradle_args)
    elif args.task == "bump":
        bump_version()
    elif args.sign:
        build_signed(args.gradle_args)
    else:
        task = TASK_ALIASES.get(args.task, args.task)
        run_gradle(task, args.gradle_args)


if __name__ == "__main__":
    main()
