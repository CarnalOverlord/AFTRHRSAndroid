#!/usr/bin/env python3
"""Best-effort Codemagic Android build reporting for the AFTRHRS tracker."""
import json
import os
import sys
import urllib.error
import urllib.request


def main():
    status = sys.argv[1] if len(sys.argv) > 1 else ""
    token = os.environ.get("RELEASE_TRACKER_TOKEN", "")
    build_id = os.environ.get("CM_BUILD_ID", "")
    if status not in {"Running", "Succeeded", "Failed", "Canceled"} or not token or not build_id:
        return 0
    payload = {
        "platform": "Android",
        "buildId": build_id,
        "status": status,
        "version": os.environ.get("TRACKER_VERSION", ""),
        "build": os.environ.get("TRACKER_BUILD_NUMBER", ""),
        "channel": os.environ.get("TRACKER_CHANNEL", "Google Play"),
        "workflow": os.environ.get("CM_WORKFLOW_NAME", "AFTRHRS Android release"),
        "branch": os.environ.get("CM_BRANCH", ""),
        "commit": os.environ.get("CM_COMMIT", ""),
        "projectId": os.environ.get("CM_PROJECT_ID", ""),
        "url": os.environ.get("CM_BUILD_URL", ""),
    }
    request = urllib.request.Request(
        "https://releases.aftrhrs.co.za/api/integrations/codemagic",
        data=json.dumps(payload).encode(),
        headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            if response.status >= 300:
                print(f"Release tracker returned HTTP {response.status}")
    except (urllib.error.URLError, TimeoutError) as error:
        print(f"Release tracker update was not delivered: {error}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
