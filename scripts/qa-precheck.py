"""Summarize existing local QA evidence without building or contacting services."""

import argparse
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
TASK_REPORTS = {
    ":bmap:test": "bmap/build/test-results/test",
    ":app:testGithubDebugUnitTest": "app/build/test-results/testGithubDebugUnitTest",
    ":app:testPlayDebugUnitTest": "app/build/test-results/testPlayDebugUnitTest",
}
COUNTERS = ("tests", "failures", "errors", "skipped")


def git(*args):
    return subprocess.check_output(
        ["git", "--no-optional-locks", *args], cwd=ROOT, stderr=subprocess.PIPE
    )


def version():
    source = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
    codes = re.findall(r"(?m)^\s*versionCode\s+(\d+)\s*$", source)
    names = re.findall(r"""(?m)^\s*versionName\s+['"]([^'"]+)['"]\s*$""", source)
    if len(codes) != 1 or len(names) != 1:
        raise ValueError("expected one literal versionCode and versionName in app/build.gradle")
    return f"{names[0]} ({codes[0]})"


def counts(path):
    suite = ET.parse(path).getroot()
    if suite.tag != "testsuite":
        raise ValueError("expected a Gradle testsuite")
    totals = tuple(int(suite.attrib[key]) for key in COUNTERS)
    tests, failures, errors, skipped = totals
    if min(totals) < 0 or failures + errors + skipped > tests:
        raise ValueError("inconsistent testsuite counters")
    return totals


def summarize(directory):
    if not directory.is_dir():
        return "MISSING", "no report directory"
    reports = sorted(directory.glob("TEST-*.xml"))
    if not reports:
        return "MISSING", "no TEST-*.xml files"
    suites = []
    for path in reports:
        try:
            suites.append(counts(path))
        except (ET.ParseError, KeyError, ValueError, OSError):
            return "INVALID", path.name
    totals = tuple(map(sum, zip(*suites)))
    tests, failures, errors, skipped = totals
    detail = ", ".join(f"{key}={value}" for key, value in zip(COUNTERS, totals))
    if failures or errors:
        return "FAIL", detail
    if tests == skipped:
        return "NO_EXECUTED_TESTS", detail
    return "PASS_IN_REPORT", detail


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--require-reports", action="store_true",
        help="exit 1 for absent, invalid, failed or entirely skipped report sets",
    )
    args = parser.parse_args()
    try:
        head = git("rev-parse", "--short=12", "HEAD").decode("ascii").strip()
        status = git("status", "--porcelain=v1", "-z", "--untracked-files=normal")
        print(f"HEAD {head} | worktree {'dirty' if status else 'clean'} | version {version()}")
    except (subprocess.CalledProcessError, OSError, ValueError) as error:
        print(f"Precheck error: {error}", file=sys.stderr)
        return 2

    print("Existing reports only. Verify build success and report provenance separately.")
    complete = True
    for task, directory in TASK_REPORTS.items():
        state, detail = summarize(ROOT / directory)
        print(f"{task}: {state} ({detail})")
        complete = complete and state == "PASS_IN_REPORT"
    return int(args.require_reports and not complete)


if __name__ == "__main__":
    sys.exit(main())
