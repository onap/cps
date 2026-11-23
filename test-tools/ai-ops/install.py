#!/usr/bin/env python3
"""Install the CPS standup report agent into the Kiro folder.

Usage:
    python install.py
    python install.py --kiro-home /path/to/.kiro

The script copies the files in scripts, prompts and agents to the Kiro folder.
It writes the real file paths into the files in place of the {{...}} markers.
If a file exists with other content, the script keeps the old file as <name>.bak.
"""
import argparse
import json
import os
import shutil
import sys
from pathlib import Path

SOURCE_FOLDER = Path(__file__).resolve().parent
FOLDERS_TO_INSTALL = ("scripts", "prompts", "agents")


def build_markers(kiro_home):
    return {
        "{{SCRIPT_PATH}}": str(kiro_home / "scripts" / "cps_standup.py"),
        "{{PROMPT_PATH}}": str(kiro_home / "prompts" / "cps-standup-report.md"),
        "{{FALLBACK_PATH}}": str(kiro_home / "prompts" / "cps-standup-report.manual-fallback.md"),
    }


def fill_markers(text, markers, is_json):
    for marker, value in markers.items():
        text = text.replace(marker, json.dumps(value)[1:-1] if is_json else value)
    return text


def install_file(source_file, target_file, markers):
    text = fill_markers(source_file.read_text(encoding="utf-8"), markers, source_file.suffix == ".json")
    target_file.parent.mkdir(parents=True, exist_ok=True)
    if target_file.exists() and target_file.read_text(encoding="utf-8") != text:
        shutil.copy2(target_file, target_file.with_name(target_file.name + ".bak"))
        print(f"kept the old file as {target_file.name}.bak")
    target_file.write_text(text, encoding="utf-8", newline="\n")
    print(f"installed {target_file}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--kiro-home", default=os.path.join(os.path.expanduser("~"), ".kiro"),
                        help="the Kiro folder (default: .kiro in your home folder)")
    arguments = parser.parse_args()
    kiro_home = Path(arguments.kiro_home).expanduser().resolve()
    markers = build_markers(kiro_home)

    for folder in FOLDERS_TO_INSTALL:
        for source_file in sorted((SOURCE_FOLDER / folder).iterdir()):
            if source_file.is_file():
                install_file(source_file, kiro_home / folder / source_file.name, markers)

    print("\nDone. Start Kiro and select the agent 'cps-standup-report'.")
    if sys.version_info < (3, 8):
        print("Warning: use Python 3.8 or newer to run the script.")


if __name__ == "__main__":
    main()
