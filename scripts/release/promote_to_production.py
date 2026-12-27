"""Promotes a release from the internal testing track of the Play Store to production, or increases its rollout.

Used by .github/workflows/promote-release.yml, which describes the environment variables.
"""

import json
import os
import re
import sys
from pathlib import Path

API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
# Limit of the Play Store for each language
MAX_NOTES_LENGTH = 500


class PromotionError(Exception):
    pass


def read_notes(directory):
    """Reads the release notes, one file per language, for example en-US.txt."""
    files = sorted(directory.glob("*.txt"))
    if not files:
        raise PromotionError(f"No release notes found in {directory}.")
    notes = []
    for file in files:
        text = file.read_text(encoding="utf-8").strip()
        if not 0 < len(text) <= MAX_NOTES_LENGTH:
            raise PromotionError(f"{file} has {len(text)} characters, allowed are 1 to {MAX_NOTES_LENGTH}.")
        notes.append({"language": file.stem, "text": text})
    return notes


def build_releases(internal, production, version, version_code, percentage, notes):
    """Returns the releases of the production track after the promotion."""
    if not 1 <= percentage <= 100:
        raise PromotionError("The rollout percentage has to be between 1 and 100.")

    code = str(version_code)
    tested = next((release for release in internal if code in release.get("versionCodes", [])), None)
    if tested is None:
        raise PromotionError(f"Version code {code} is not in the internal testing track.")
    name = tested.get("name", "")
    if not re.search(rf"(?<![\d.]){re.escape(version)}(?![\d.])", name):
        raise PromotionError(f"Version code {code} belongs to the release '{name}' and not to {version}.")

    for release in production:
        codes = [int(value) for value in release.get("versionCodes", [])]
        if any(value > version_code for value in codes) and release["status"] != "draft":
            raise PromotionError(f"Production already has a newer release: {release.get('name')}.")
        if version_code in codes:
            if release["status"] == "completed":
                raise PromotionError(f"{version} is already available to all users.")
            if release["status"] == "inProgress" and release["userFraction"] * 100 > percentage:
                raise PromotionError("A rollout cannot be reduced, only halted in the Play Console.")

    promoted = {"name": name, "versionCodes": [code], "releaseNotes": notes}
    if percentage == 100:
        return [{**promoted, "status": "completed"}]
    # The other users keep the release that is currently available to everyone.
    current = [release for release in production if release["status"] == "completed"]
    return [{**promoted, "status": "inProgress", "userFraction": percentage / 100}, *current]


def call(session, method, url, **arguments):
    response = session.request(method, url, timeout=60, **arguments)
    if not response.ok:
        raise PromotionError(f"The Play Store answered {response.status_code}: {response.text}")
    return response.json() if response.content else {}


def describe(releases):
    return [
        f"{release.get('name')}: {release['status']}"
        + (f", {release['userFraction']:.0%} of users" if "userFraction" in release else "")
        for release in releases
    ]


def promote(session, package, version, version_code, percentage, notes, dry_run):
    edits = f"{API}/{package}/edits"
    edit = f"{edits}/{call(session, 'POST', edits)['id']}"
    committed = False
    try:
        internal = call(session, "GET", f"{edit}/tracks/internal").get("releases", [])
        production = call(session, "GET", f"{edit}/tracks/production").get("releases", [])
        print("Production before:", *describe(production), sep="\n  ")

        releases = build_releases(internal, production, version, version_code, percentage, notes)
        call(session, "PUT", f"{edit}/tracks/production", json={"track": "production", "releases": releases})
        print("Production after:", *describe(releases), sep="\n  ")

        call(session, "POST", f"{edit}:validate")
        if dry_run:
            print("Dry run: the Play Store accepted the changes, nothing was published.")
            return
        # By default, the Play Store would cancel a review that is in progress.
        call(session, "POST", f"{edit}:commit", params={"changesInReviewBehavior": "ERROR_IF_IN_REVIEW"})
        committed = True
        print(f"Sent {version} ({version_code}) to production for {percentage}% of the users.")
    finally:
        if not committed:
            session.request("DELETE", edit, timeout=60)


def main():
    from google.auth.transport.requests import AuthorizedSession
    from google.oauth2 import service_account

    version = os.environ["VERSION"].strip()
    if not re.fullmatch(r"\d+\.\d+\.\d+", version):
        raise PromotionError(f"'{version}' is not a version like 3.2.3.")
    try:
        version_code, percentage = int(os.environ["VERSION_CODE"]), int(os.environ["ROLLOUT_PERCENTAGE"])
    except ValueError as error:
        raise PromotionError("The version code and the rollout percentage have to be whole numbers.") from error

    notes = read_notes(Path("playStoreReleaseNotes") / version)
    credentials = service_account.Credentials.from_service_account_info(
        json.loads(os.environ["SERVICE_ACCOUNT_JSON"]), scopes=[SCOPE]
    )
    # Only an explicit "false" publishes anything.
    dry_run = os.environ["DRY_RUN"] != "false"
    promote(
        AuthorizedSession(credentials), os.environ["PACKAGE_NAME"], version, version_code, percentage, notes, dry_run
    )


if __name__ == "__main__":
    try:
        main()
    except PromotionError as error:
        sys.exit(f"::error::{error}")
