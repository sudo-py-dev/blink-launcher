#!/usr/bin/env python3
"""Share identical Apache 2.0 terms without removing notices or other licenses."""

from pathlib import Path
import re

path = Path(__file__).resolve().parents[1] / "feature/launcher/src/main/assets/legal/third-party.txt"
original = path.read_text()
pattern = re.compile(
    r"^[ \t]*Apache License\s*\n[ \t]*Version 2\.0, January 2004\s*\n"
    r".*?^[ \t]*END OF TERMS AND CONDITIONS[^\n]*",
    re.MULTILINE | re.DOTALL,
)


def normalized(text):
    return re.sub(r"\s+", " ", text).strip()


seen = {}
replacements = []


def share(match):
    text = match.group()
    key = normalized(text)
    if key not in seen:
        seen[key] = text
        return text
    reference = f"[Repeated Apache License 2.0 terms — see full copy {list(seen).index(key) + 1} above.]"
    replacements.append((reference, seen[key]))
    return reference


# Label each unique full text so each reference has an unambiguous destination.
result = pattern.sub(share, original)
if replacements:
    index = 0

    def label(match):
        global index
        index += 1
        return f"[Apache License 2.0 full copy {index}]\n\n" + match.group()

    result = pattern.sub(label, result)
    expanded = re.sub(r"\[Apache License 2\.0 full copy \d+\]\n\n", "", result)
    for reference, text in replacements:
        expanded = expanded.replace(reference, text)
    # Every original word, copyright and attribution survives in its original order.
    assert normalized(expanded) == normalized(original)
    path.write_text(result)
print(f"Removed {len(replacements)} duplicate full license texts.")
print(f"{len(original.encode()):,} → {len(result.encode()):,} bytes; {len(result.splitlines()):,} lines.")
