#!/usr/bin/env python3
"""Check every launcher activity and alias in the compiled preview APK manifest."""

import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

HOME_ACTIVITY = "com.blink.launcher.HomeActivity"
MAIN = "android.intent.action.MAIN"
CATEGORY = "android.intent.category."
REMOVED = {"androidx.compose.ui.tooling.PreviewActivity", "androidx.activity.ComponentActivity"}
DISABLED = {
    "com.blink.launcher.nlu.CommandModelDebugActivity",
    "com.blink.launcher.voice.SpokenVoiceDebugActivity",
    "com.blink.launcher.voice.SpeakReceiver",
}


@dataclass
class Element:
    tag: str
    attrs: dict = field(default_factory=dict)
    children: list = field(default_factory=list)

    @property
    def name(self):
        match = re.match(r'"([^"]*)"', self.attrs.get("name", ""))
        return match[1] if match else ""


def parse(text):
    root = Element("root")
    stack = [(-1, root)]
    for line in text.splitlines():
        depth = len(line) - len(line.lstrip())
        if match := re.match(r"\s*E: ([\w-]+)\b", line):
            while stack[-1][0] >= depth:
                stack.pop()
            item = Element(match[1])
            stack[-1][1].children.append(item)
            stack.append((depth, item))
        elif match := re.match(r"\s*A: android:(\w+)(?:\(0x[0-9a-f]+\))?=(.*)", line):
            stack[-1][1].attrs[match[1]] = match[2]
    manifests = [m for m in root.children if m.tag == "manifest"]
    apps = [app for manifest in manifests for app in manifest.children if app.tag == "application"]
    if len(manifests) != 1 or len(apps) != 1:
        raise SystemExit("Expected one Android manifest application")
    return apps[0]


def check(app):
    errors = []
    entries = []
    for component in app.children:
        name = component.name
        if name in REMOVED or name.startswith("leakcanary."):
            errors.append(f"Unexpected developer component: {name}")
        if name in DISABLED and component.attrs.get("enabled") != "(type 0x12)0x0":
            errors.append(f"Developer component is not disabled: {name}")
        if component.tag not in {"activity", "activity-alias"}:
            continue
        for intent in component.children:
            if intent.tag != "intent-filter":
                continue
            actions = {item.name for item in intent.children if item.tag == "action"}
            categories = {item.name for item in intent.children if item.tag == "category"}
            checked = categories & {CATEGORY + category for category in ("HOME", "LAUNCHER", "LEANBACK_LAUNCHER")}
            if not checked:
                continue
            if (
                component.tag != "activity"
                or name != HOME_ACTIVITY
                or component.attrs.get("exported") != "(type 0x12)0xffffffff"
                or component.attrs.get("enabled", "(type 0x12)0xffffffff") != "(type 0x12)0xffffffff"
                or MAIN not in actions
                or checked != {CATEGORY + "HOME", CATEGORY + "LAUNCHER"}
                or CATEGORY + "DEFAULT" not in categories
            ):
                errors.append(f"Unexpected launcher declaration: {name}, {', '.join(sorted(checked))}")
            entries.append(name)
    if entries != [HOME_ACTIVITY]:
        errors.append("Expected exactly one Home/app-drawer declaration")
    return errors


def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: check-preview-manifest.py path/to/aapt-xmltree.txt")
    errors = check(parse(Path(sys.argv[1]).read_text()))
    if errors:
        raise SystemExit("\n".join(errors))
    print("Preview manifest has only the Blink Home/app-drawer entry and no enabled developer screens")


if __name__ == "__main__":
    main()
