"""Fails when a part of the app is open to other apps without being expected: youtube-exported.py <aapt2 xmltree>"""
import re
import sys

parts = []
for line in open(sys.argv[1], encoding="utf-8"):
    if m := re.match(r"\s*E: (activity|activity-alias|service|receiver|provider)\b", line):
        parts.append({"kind": m[1]})
    elif re.match(r"\s*E: ", line) and parts:
        parts.append({})  # the attributes that follow belong to something else
    elif (m := re.search(r":(name|exported|permission)\(0x[0-9a-f]+\)=(?:\"([^\"]*)\"|(\S+))", line)) and parts:
        parts[-1][m[1]] = m[2] if m[2] is not None else m[3]

EXPECTED = {
    ("cz.antiscrol.shorts.MainActivity", None),
    ("cz.antiscrol.shorts.guard.ShortsService", "android.permission.BIND_ACCESSIBILITY_SERVICE"),
    ("cz.antiscrol.shorts.LockAdmin", "android.permission.BIND_DEVICE_ADMIN"),
    # From androidx, for the command line of a connected computer.
    ("androidx.profileinstaller.ProfileInstallReceiver", "android.permission.DUMP"),
}
found = {(p["name"], p.get("permission")) for p in parts if p.get("kind") and p.get("exported") == "true"}
print("open to others:", *sorted(map(str, found)), sep="\n  ")
if "cz.antiscrol.shorts.MainActivity" not in {name for name, _ in found} or found - EXPECTED:
    sys.exit(f"unexpected: {found - EXPECTED or found}")
