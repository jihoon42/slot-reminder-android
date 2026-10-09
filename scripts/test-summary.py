#!/usr/bin/env python3
"""Prints the failures of the last JVM unit test run (app/build/test-results/testDebugUnitTest/*.xml), briefly."""
import glob
import sys
import xml.etree.ElementTree as ET

total = failed = 0
for path in sorted(glob.glob("app/build/test-results/testDebugUnitTest/*.xml")):
    suite = ET.parse(path).getroot()
    total += int(suite.get("tests", 0))
    for case in suite.findall("testcase"):
        for kind in ("failure", "error"):
            problem = case.find(kind)
            if problem is not None:
                failed += 1
                message = (problem.get("message") or problem.text or "").strip().splitlines()
                print(f"FAIL {case.get('classname').rsplit('.', 1)[-1]}.{case.get('name')}: {message[0][:300] if message else ''}")
print(f"{total} tests, {failed} failed")
sys.exit(1 if failed else 0)
