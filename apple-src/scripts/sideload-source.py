#!/usr/bin/env python3
"""Writes the source of the sideloaded iOS app (ADR-0083): the JSON in the AltStore format, which SideStore, AltStore
and SideInstaller read. Everything about the app comes from the Info.plist inside the IPA, so the two cannot differ.
The IPA and the icon are expected as assets of the same GitHub release as the source.
Run by scripts/sideload.sh."""

import argparse
import hashlib
import json
import plistlib
import re
import sys
import zipfile
from pathlib import Path

SUBTITLE = "Handheld ham radio over Bluetooth"
DESCRIPTION = (
    "Pocket Ham is an app for the kv4p HT, an open source handheld ham radio. This build is for sideloading: it has no "
    "iCloud sync, and it is signed with your own Apple ID by the sideloading tool."
)


def fail(message):
    sys.exit(f"sideload-source: {message}")


def read_app(ipa):
    """The Info.plist of the one app in the IPA."""
    with zipfile.ZipFile(ipa) as archive:
        names = archive.namelist()
        plists = [name for name in names if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist", name)]
        if len(plists) != 1:
            fail(f"{ipa} holds {len(plists)} apps, not one")
        info = plistlib.loads(archive.read(plists[0]))
    provisioned = plists[0].removesuffix("Info.plist") + "embedded.mobileprovision"
    if provisioned in names:
        fail(f"{ipa} holds embedded.mobileprovision: it must not be signed for a team")
    if info.get("KV4PICloud") != "NO":
        fail(f"KV4PICloud in {ipa} is not NO: this is not the sideload build")
    return info


def source(info, ipa, repository, tag, date, notes):
    address = re.fullmatch(r"https://[A-Za-z0-9.-]+/([A-Za-z0-9_-]+)/([A-Za-z0-9._-]+)", repository)
    if not address:
        fail(f"\"{repository}\" is not https://<host>/<owner>/<name>")
    owner, name = address.groups()
    base = f"{repository}/releases/download/{tag}"
    icon = f"{base}/icon.png"
    app_name = info["CFBundleDisplayName"]
    data = ipa.read_bytes()
    return {
        "name": f"{app_name} ({owner})",
        "identifier": f"io.github.{owner}.{name}.source".lower(),
        "iconURL": icon,
        "website": repository,
        "apps": [{
            "name": app_name,
            "bundleIdentifier": info["CFBundleIdentifier"],
            "developerName": owner,
            "subtitle": SUBTITLE,
            "localizedDescription": DESCRIPTION,
            "iconURL": icon,
            "appPermissions": {
                # The unsigned app has none; the privacy texts are those iOS shows.
                "entitlements": [],
                "privacy": {key: info[key] for key in sorted(info) if re.fullmatch(r"NS\w+UsageDescription", key)},
            },
            "versions": [{
                "version": info["CFBundleShortVersionString"],
                "buildVersion": info["CFBundleVersion"],
                "date": date,
                "localizedDescription": notes,
                "downloadURL": f"{base}/{ipa.name}",
                "size": len(data),
                "sha256": hashlib.sha256(data).hexdigest(),
                "minOSVersion": info["MinimumOSVersion"],
            }],
        }],
        "news": [],
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ipa", type=Path, required=True)
    parser.add_argument("--repository-url", required=True, help="https://<host>/<owner>/<name>")
    parser.add_argument("--tag", required=True, help="the release that holds the IPA, the icon and the source")
    parser.add_argument("--date", required=True, help="ISO 8601")
    parser.add_argument("--notes", type=Path, required=True, help="what is new in this build")
    parser.add_argument("--output", type=Path, required=True)
    options = parser.parse_args()
    result = source(read_app(options.ipa), options.ipa, options.repository_url, options.tag, options.date,
                    options.notes.read_text(encoding="utf-8").strip())
    options.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(f"sideload-source: {options.output}")


if __name__ == "__main__":
    main()
