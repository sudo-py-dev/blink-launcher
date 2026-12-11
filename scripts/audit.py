#!/usr/bin/env python3
"""Fast static audit for the Blink Kotlin/Compose codebase. Standard library only, no Gradle.

Finds dead code, unused imports and resources, Compose UI and accessibility problems, risky
concurrency/error-handling patterns and oversized code, then applies the fixes that are
mechanical and safe.

    scripts/audit.py                 report everything
    scripts/audit.py --fix           apply safe fixes, then format the touched files with ktlint
    scripts/audit.py --min warning   hide info-level hints
    scripts/audit.py --strict        exit 1 on any warning or error (for CI)
    scripts/audit.py --json out.json machine-readable report
    scripts/audit.py --only dead-code,unused-import

Put `audit:ignore` in a comment on a line to silence findings on that line.
"""

from __future__ import annotations

import argparse
import bisect
import json
import os
import re
import shutil
import subprocess
import sys
import time
from collections import Counter, defaultdict
from dataclasses import asdict, dataclass, field
from functools import cached_property
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SKIP_DIRS = {"build", ".gradle", ".kotlin", ".git", ".idea", "tools", "node_modules", "fastlane", "docs"}
SEVERITIES = ("info", "warning", "error")
IDENT = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
FIXABLE_RES = "string|plurals|color|dimen|integer|bool"

# Annotations that make a declaration reachable by a framework, a tool or the IDE.
ENTRY_ANNOTATIONS = {
    "Preview",
    "PreviewLightDark",
    "PreviewFontScale",
    "PreviewScreenSizes",
    "PreviewParameter",
    "Test",
    "Before",
    "After",
    "BeforeClass",
    "AfterClass",
    "Rule",
    "get:Rule",
    "Parameters",
    "Inject",
    "Provides",
    "Binds",
    "BindsInstance",
    "BindsOptionalOf",
    "IntoSet",
    "IntoMap",
    "ElementsIntoSet",
    "Module",
    "InstallIn",
    "EntryPoint",
    "HiltAndroidApp",
    "AndroidEntryPoint",
    "HiltViewModel",
    "HiltWorker",
    "AssistedInject",
    "AssistedFactory",
    "Keep",
    "JvmStatic",
    "JvmField",
    "JvmName",
    "Serializable",
    "SerialName",
    "Dao",
    "Database",
    "Entity",
    "Query",
    "Insert",
    "Update",
    "Delete",
    "Upsert",
    "Transaction",
    "TypeConverter",
    "TypeConverters",
    "PrimaryKey",
    "ColumnInfo",
    "Embedded",
    "Relation",
    "RawQuery",
    "BaselineProfileRule",
    "VisibleForTesting",
    "Suppress",
}
CONVENTION_NAMES = {
    "main",
    "invoke",
    "getValue",
    "setValue",
    "provideDelegate",
    "equals",
    "hashCode",
    "toString",
    "values",
    "valueOf",
    "serializer",
    "compareTo",
    "contains",
    "iterator",
    "next",
    "hasNext",
    "get",
    "set",
    "plus",
    "minus",
    "times",
    "div",
    "rem",
    "rangeTo",
    "rangeUntil",
    "unaryMinus",
    "unaryPlus",
    "not",
    "inc",
    "dec",
    "close",
}
OPERATOR_IMPORTS = CONVENTION_NAMES | {f"component{i}" for i in range(1, 10)} | {"plusAssign", "minusAssign"}
MODIFIERS = (
    "private|internal|public|protected|override|inline|suspend|operator|infix|tailrec|data|sealed|enum|abstract|"
    "open|const|lateinit|value|annotation|inner|external|actual|expect|final|companion|fun"
)
DECL = re.compile(
    rf"^\s*(?P<annos>(?:@[\w.:]+(?:\([^()]*\))?\s+)*)(?P<mods>(?:(?:{MODIFIERS})\s+)*)"
    r"(?P<kind>fun|val|var|class|object|interface|typealias)\b(?P<rest>.*)$"
)


@dataclass
class Finding:
    check: str
    severity: str
    path: str
    line: int
    message: str
    fixable: bool = False


@dataclass
class Source:
    path: Path
    rel: str
    text: str
    code: str  # comments and string contents blanked; line/column layout preserved
    comments: list[tuple[int, str]]
    strings: list[tuple[int, str]]  # (offset of opening quote, raw content)
    line_starts: list[int]
    is_test: bool
    module: str
    tokens: Counter = field(default_factory=Counter)

    def line_of(self, offset: int) -> int:
        return bisect.bisect_right(self.line_starts, offset)

    @cached_property
    def lines(self) -> list[str]:
        return self.text.split("\n")


# --------------------------------------------------------------------------------------------- lexing


def lex(src: str) -> tuple[str, list[tuple[int, str]], list[tuple[int, str]]]:
    """Blank comments and string literal text in one pass.

    Quotes, newlines and template expressions (`$name`, `${...}`) stay, so offsets, line numbers
    and identifiers used inside templates survive. Returns (code, comments, strings), where both
    lists hold (offset, raw text).
    """
    out = list(src)
    comments: list[tuple[int, str]] = []
    strings: list[tuple[int, str]] = []
    n = len(src)
    i = 0
    # ("str", raw, opening offset) or ("tmpl", brace depth): strings and templates nest.
    stack: list[list] = []

    def blank(a: int, b: int) -> None:
        for k in range(a, min(b, n)):
            if out[k] != "\n":
                out[k] = " "

    while i < n:
        top = stack[-1] if stack else None
        c = src[i]
        if top is not None and top[0] == "str":
            raw, opened = top[1], top[2]
            if raw and src.startswith('"""', i):
                end = i + 3
                while end < n and src[end] == '"':  # """a"""" : extra quotes are content
                    end += 1
                blank(i, end - 3)
                strings.append((opened, src[opened + 3 : end - 3]))
                stack.pop()
                i = end
            elif not raw and c == '"':
                strings.append((opened, src[opened + 1 : i]))
                stack.pop()
                i += 1
            elif not raw and c == "\\":
                blank(i, i + 2)
                i += 2
            elif c == "$" and src.startswith("${", i):
                stack.append(["tmpl", 0])
                i += 2
            elif c == "$" and i + 1 < n and (src[i + 1].isalpha() or src[i + 1] == "_"):
                i += 1
                while i < n and (src[i].isalnum() or src[i] == "_"):
                    i += 1
            else:
                blank(i, i + 1)
                i += 1
            continue

        if src.startswith("//", i):
            j = src.find("\n", i)
            j = n if j < 0 else j
            comments.append((i, src[i:j]))
            blank(i, j)
            i = j
        elif src.startswith("/*", i):
            depth, j = 1, i + 2
            while j < n and depth:
                if src.startswith("/*", j):
                    depth, j = depth + 1, j + 2
                elif src.startswith("*/", j):
                    depth, j = depth - 1, j + 2
                else:
                    j += 1
            comments.append((i, src[i:j]))
            blank(i, j)
            i = j
        elif c == '"':
            raw = src.startswith('"""', i)
            stack.append(["str", raw, i])
            i += 3 if raw else 1
        elif c == "'":
            j = i + 1
            while j < n and src[j] not in "'\n":
                j += 2 if src[j] == "\\" else 1
            blank(i + 1, j)
            i = j + 1
        else:
            if top is not None:  # inside ${...}
                if c == "{":
                    top[1] += 1
                elif c == "}" and top[1] == 0:
                    stack.pop()
                elif c == "}":
                    top[1] -= 1
            i += 1
    return "".join(out), comments, strings


def load_source(path: Path) -> Source:
    text = path.read_text(encoding="utf-8")
    code, comments, strings = lex(text)
    starts = [0] + [m.end() for m in re.finditer("\n", text)]
    rel = path.relative_to(ROOT).as_posix()
    parts = rel.split("/")
    is_test = any(
        p in {"test", "androidTest", "testDebug", "testRelease"} or p.endswith("Test") for p in parts
    ) or rel.startswith("benchmark/")
    module = rel.split("/src/")[0] if "/src/" in rel else parts[0]
    src = Source(path, rel, text, code, comments, strings, starts, is_test, module)
    src.tokens = Counter(IDENT.findall(code))
    return src


def match_brace(code: str, open_at: int, open_ch: str = "{", close_ch: str = "}") -> int:
    depth = 0
    for k in range(open_at, len(code)):
        ch = code[k]
        if ch == open_ch:
            depth += 1
        elif ch == close_ch:
            depth -= 1
            if depth == 0:
                return k
    return len(code) - 1


# --------------------------------------------------------------------------------------------- model


@dataclass
class Decl:
    src: Source
    name: str
    kind: str
    line: int
    private: bool
    member_level: bool
    ctor_param: bool = False
    top_level: bool = False


SCOPE_KEYWORD = re.compile(r"\b(class|object|interface|fun|init|get|set|if|else|when|for|while|do|try|catch|finally)\b")


def scope_per_line(src: Source) -> tuple[list[bool], list[bool], list[bool], list[bool]]:
    """Per line: starts at top level or in a type body; starts inside parentheses; sits in a private type."""
    code = src.code
    size = len(src.line_starts) + 2
    member, in_parens, hidden, top = [True] * size, [False] * size, [False] * size, [True] * size
    stack: list[tuple[bool, bool]] = []  # (is type body, type is private)
    parens = 0
    boundary = 0
    line = 1
    for k, ch in enumerate(code):
        if ch == "(":
            parens += 1
        elif ch == ")":
            parens = max(0, parens - 1)
        elif ch == "\n":
            line += 1
            member[line] = all(t for t, _ in stack)
            in_parens[line] = parens > 0
            hidden[line] = any(p for _, p in stack)
            top[line] = not stack
        elif ch == "{":
            header = code[boundary:k]
            kw = None
            for m in SCOPE_KEYWORD.finditer(header):
                kw = m
            is_type = False
            if kw is not None and kw.group(1) in {"class", "object", "interface"}:
                tail = re.sub(r"\([^()]*\)", "", header[kw.end() :])
                is_type = "=" not in tail and "->" not in tail
            decl_line = header[header.rfind("\n", 0, kw.start()) + 1 : kw.end()] if kw is not None else ""
            private = is_type and re.search(r"\bprivate\s+(?:\w+\s+)*(class|object|interface)\b", decl_line) is not None
            stack.append((is_type, private))
            boundary = k + 1
        elif ch == "}":
            if stack:
                stack.pop()
            boundary = k + 1
        elif ch == ";":
            boundary = k + 1
    return member, in_parens, hidden, top


def collect_decls(src: Source) -> list[Decl]:
    decls: list[Decl] = []
    lines = src.code.split("\n")
    scopes, in_parens, hidden, top = scope_per_line(src)
    pending = ""
    depth = 0
    for idx, line in enumerate(lines, start=1):
        stripped = line.strip()
        if depth > 0:  # inside a multi-line annotation argument list
            pending += " " + stripped
            depth += stripped.count("(") - stripped.count(")")
            continue
        if stripped.startswith("@") and not DECL.match(line):
            pending += " " + stripped
            depth = stripped.count("(") - stripped.count(")")
            continue
        m = DECL.match(line)
        annos = pending + " " + (m.group("annos") if m else "")
        pending = ""
        if not m:
            continue
        if "audit:ignore" in src.lines[idx - 1]:
            continue
        mods = m.group("mods").split()
        kind, rest = m.group("kind"), m.group("rest")
        if kind == "fun" and rest.lstrip().startswith("interface"):
            kind, rest = "interface", rest.lstrip()[len("interface") :]
        if "override" in mods or "operator" in mods or "companion" in mods or "external" in mods or "actual" in mods:
            continue
        anno_names = {a.split("(")[0] for a in re.findall(r"@([\w.:]+(?:\([^()]*\))?)", annos)}
        anno_names = {a.split(".")[-1] for a in anno_names}
        if anno_names & ENTRY_ANNOTATIONS:
            continue
        name = _decl_name(kind, rest)
        if not name or name in CONVENTION_NAMES or name.startswith("component") or name == "_":
            continue
        decls.append(
            Decl(
                src,
                name,
                kind,
                idx,
                "private" in mods or hidden[idx],
                scopes[idx],
                in_parens[idx] and kind in {"val", "var"},
                top[idx],
            )
        )
    return decls


def _decl_name(kind: str, rest: str) -> str | None:
    rest = rest.strip()
    if kind == "fun":
        head = rest.split("(", 1)[0]
        names = IDENT.findall(head)
        return names[-1] if names else None
    if kind in {"val", "var"}:
        if rest.startswith("("):
            return None
        head = re.split(r"[:=]| by ", rest, maxsplit=1)[0]
        names = IDENT.findall(head)
        return names[-1] if names else None
    if rest.startswith(":") or not rest:
        return None
    m = IDENT.match(rest)
    return m.group(0) if m else None


# --------------------------------------------------------------------------------------------- checks


class Audit:
    def __init__(self, sources: list[Source], extra_tokens: Counter, resources: Resources) -> None:
        self.sources = sources
        self.extra_tokens = extra_tokens
        self.res = resources
        self.findings: list[Finding] = []

    def add(self, check: str, severity: str, src: Source | str, line: int, msg: str, fixable: bool = False) -> None:
        rel = src.rel if isinstance(src, Source) else src
        if isinstance(src, Source) and 0 < line <= len(src.lines) and "audit:ignore" in src.lines[line - 1]:
            return
        self.findings.append(Finding(check, severity, rel, line, msg, fixable))

    # ---- dead code
    def dead_code(self) -> None:
        main_tokens: Counter = Counter(self.extra_tokens)
        test_tokens: Counter = Counter()
        for s in self.sources:
            (test_tokens if s.is_test else main_tokens).update(s.tokens)
        decls = [
            d for s in self.sources if not s.is_test and not s.rel.startswith("build-logic/") for d in collect_decls(s)
        ]
        narrow: dict[str, list[Decl]] = defaultdict(list)
        decl_count = Counter(d.name for d in decls)
        file_decl_count = Counter((d.src.rel, d.name) for d in decls)
        for d in decls:
            if not d.member_level:
                continue
            if d.private:
                uses = d.src.tokens[d.name] - file_decl_count[(d.src.rel, d.name)]
                if uses <= 0:
                    self.add("dead-code", "warning", d.src, d.line, f"private {d.kind} `{d.name}` is never used")
                continue
            main_uses = main_tokens[d.name] - decl_count[d.name]
            if d.ctor_param:
                # Public constructor properties may be persisted (Room, DataStore, JSON): never auto-delete.
                if main_uses <= 0 and test_tokens[d.name] == 0:
                    self.add(
                        "unused-property",
                        "info",
                        d.src,
                        d.line,
                        f"property `{d.name}` is never read (check storage before removing)",
                    )
                continue
            if main_uses <= 0 and test_tokens[d.name] == 0:
                self.add("dead-code", "warning", d.src, d.line, f"{d.kind} `{d.name}` is never referenced")
            elif main_uses <= 0:
                self.add("test-only", "info", d.src, d.line, f"{d.kind} `{d.name}` is only used by tests")
            elif (
                d.top_level
                and d.kind in {"fun", "val", "var"}
                and d.src.tokens[d.name] == main_tokens[d.name]
                and test_tokens[d.name] == 0
            ):
                narrow[d.src.rel].append(d)
        for items in narrow.values():
            names = ", ".join(d.name for d in items[:6]) + (", ..." if len(items) > 6 else "")
            self.add(
                "narrow-visibility",
                "info",
                items[0].src,
                items[0].line,
                f"{len(items)} declaration(s) only used in this file could be private: {names}",
            )

    # ---- imports
    def unused_imports(self) -> None:
        for s in self.sources:
            body_tokens = Counter(IDENT.findall(_without_imports(s.code)))
            seen: set[str] = set()
            for m in re.finditer(r"^import\s+([\w.`]+)(?:\s+as\s+(\w+))?\s*$", s.code, re.M):
                path, alias = m.group(1), m.group(2)
                line = s.line_of(m.start())
                if path in seen:
                    self.add("unused-import", "warning", s, line, f"duplicate import `{path}`", fixable=True)
                    continue
                seen.add(path)
                if path.endswith(".*"):
                    continue
                name = alias or path.rsplit(".", 1)[-1].strip("`")
                if name in OPERATOR_IMPORTS:
                    continue
                if body_tokens[name] == 0 and f"[{name}]" not in s.text and f"[{path}]" not in s.text:
                    self.add("unused-import", "warning", s, line, f"unused import `{path}`", fixable=True)

    # ---- resources
    def resources(self) -> None:
        refs = self.res.references(self.sources)
        for (rtype, name), (rel, line) in sorted(self.res.defined.items()):
            if (rtype, name) not in refs:
                self.add(
                    "unused-resource",
                    "warning",
                    rel,
                    line,
                    f"unused {rtype} resource `{name}`",
                    fixable=self.res.fixable(rtype),
                )
        for (rtype, name, locale), (rel, line) in sorted(self.res.translations.items()):
            if (rtype, name) not in self.res.defined:
                self.add(
                    "stale-translation",
                    "warning",
                    rel,
                    line,
                    f"`{name}` is translated ({locale}) but not defined",
                    fixable=True,
                )

    # ---- compose / ui
    def compose(self) -> None:
        for s in self.sources:
            if s.is_test:
                continue
            code = s.code
            preview_ranges = _annotated_body_ranges(s, "Preview")
            is_theme = "/core/ui/" in s.rel  # the design system owns raw colors and type

            for start, content in s.strings:
                words = re.sub(r"\\u[0-9A-Fa-f]{4}|\$\{[^}]*\}|\$\w+", "", content)
                if not re.search(r"[A-Za-z]{2}", words) or _inside(preview_ranges, start):
                    continue
                before = code[max(0, start - 60) : start]
                if re.search(
                    r"(\bText\(|\bcontentDescription\s*=|\btext\s*=|\bplaceholder\s*=|\bonClickLabel\s*=)\s*$", before
                ):
                    self.add(
                        "hardcoded-text",
                        "warning",
                        s,
                        s.line_of(start),
                        f'user-facing text "{content[:40]}" should be a string resource',
                    )

            for m in re.finditer(
                r"\b(IconButton|FilledIconButton|FloatingActionButton|SmallFloatingActionButton)\s*\(", code
            ):
                if _inside(preview_ranges, m.start()):
                    continue
                paren_end = match_brace(code, m.end() - 1, "(", ")")
                brace = code.find("{", paren_end)
                inside = code[m.end() : paren_end]
                if brace >= 0 and code[paren_end + 1 : brace].strip() == "":
                    inside += code[brace : match_brace(code, brace)]
                if re.search(r"contentDescription\s*=\s*null", inside) and "semantics" not in inside:
                    self.add(
                        "a11y",
                        "error",
                        s,
                        s.line_of(m.start()),
                        f"{m.group(1)} icon has no contentDescription: TalkBack reads nothing",
                    )

            for m in re.finditer(r"\.collectAsState\(\s*\)", code):
                self.add(
                    "compose-lifecycle",
                    "warning",
                    s,
                    s.line_of(m.start()),
                    "collectAsState() keeps collecting in the background; use collectAsStateWithLifecycle()",
                    fixable=self._has_lifecycle_compose(s),
                )
            for m in re.finditer(r"\bmutableStateOf\(\s*(-?\d+(?:\.\d+)?[fFL]?)\s*\)", code):
                lit = m.group(1)
                kind = "Long" if lit.endswith("L") else "Float" if lit[-1] in "fF" else None if "." in lit else "Int"
                if kind:
                    self.add(
                        "compose-boxing",
                        "warning",
                        s,
                        s.line_of(m.start()),
                        f"mutableStateOf({lit}) boxes; use mutable{kind}StateOf",
                        fixable=True,
                    )
            if not is_theme:
                for m in re.finditer(r"\bColor\(\s*0x[0-9A-Fa-f]{6,8}\s*\)", code):
                    if not _inside(preview_ranges, m.start()):
                        self.add(
                            "hardcoded-color",
                            "info",
                            s,
                            s.line_of(m.start()),
                            "color literal outside the theme; use a MaterialTheme color",
                        )
                for m in re.finditer(r"fontSize\s*=\s*\d+(?:\.\d+)?\.sp", code):
                    self.add(
                        "hardcoded-type",
                        "info",
                        s,
                        s.line_of(m.start()),
                        "font size literal; prefer MaterialTheme.typography",
                    )
            for m in re.finditer(r"\b(items|itemsIndexed)\(\s*([\w.]+)\s*\)\s*\{", code):
                self.add(
                    "lazy-key",
                    "info",
                    s,
                    s.line_of(m.start()),
                    f"{m.group(1)}({m.group(2)}) has no key; reorders lose state and animate wrongly",
                )
            self._composable_signatures(s)

    def _composable_signatures(self, s: Source) -> None:
        for m in re.finditer(r"@Composable\s+((?:(?:internal|public|private)\s+)?)fun\s+([A-Z]\w*)\s*\(", s.code):
            name = m.group(2)
            line = s.line_of(m.start())
            pre = s.code[max(0, m.start() - 200) : m.start()]
            if re.search(r"@Preview\w*(\([^)]*\))?\s*$", pre) or "Preview" in name:
                continue
            close = match_brace(s.code, m.end() - 1, "(", ")")
            params = s.code[m.end() : close]
            after = s.code[close + 1 : close + 40].lstrip()
            if after.startswith(":"):
                continue  # returns a value: not a UI emitter
            private = "private" in m.group(1)
            if name.endswith(("Theme", "Route", "App")):
                continue  # roots fill the window; they take no modifier by convention
            if not re.search(r"\bmodifier\s*:\s*Modifier", params):
                if not private:
                    self.add(
                        "compose-api", "info", s, line, f"@Composable {name} takes no `modifier: Modifier` parameter"
                    )
            elif not re.search(r"\bmodifier\s*:\s*Modifier\s*=\s*Modifier\b", params):
                self.add("compose-api", "info", s, line, f"@Composable {name}: `modifier` should default to `Modifier`")
            if not private and re.search(r":\s*(List|Map|Set|MutableList|ArrayList)<", params):
                self.add(
                    "compose-stability",
                    "info",
                    s,
                    line,
                    f"@Composable {name} takes a plain collection; ImmutableList keeps it skippable",
                )

    def _has_lifecycle_compose(self, s: Source) -> bool:
        gradle = ROOT / s.module / "build.gradle.kts"
        return gradle.exists() and "lifecycle.runtime.compose" in gradle.read_text()

    # ---- safety / quality
    def safety(self) -> None:
        rules = [
            (r"\bGlobalScope\b", "error", "GlobalScope leaks work past its owner; use an injected scope"),
            (r"\brunBlocking\b", "warning", "runBlocking blocks the calling thread"),
            (r"\bThread\.sleep\(", "warning", "Thread.sleep blocks a thread; use delay()"),
            (r"\.printStackTrace\(\)", "warning", "printStackTrace bypasses logging; use Timber"),
            (r"(?<![\w.])println\(", "warning", "println in app code; use Timber"),
            (r"\bLog\.[vdiwe]\(", "info", "android.util.Log; Timber is the project logger"),
            (r"\bcatch\s*\([^)]*\)\s*\{\s*\}", "warning", "empty catch swallows the error silently"),
            (
                r"\bcatch\s*\(\s*\w+\s*:\s*Throwable\s*\)",
                "info",
                "catching Throwable also catches OOM and CancellationException",
            ),
            (r"@SuppressLint\(", "info", "lint suppression; check it is still needed"),
        ]
        for s in self.sources:
            if s.is_test or s.rel.startswith("build-logic/"):
                continue
            for pattern, sev, msg in rules:
                for m in re.finditer(pattern, s.code):
                    if "empty catch" in msg and re.search(r"//|/\*", s.text[m.start() : m.end()]):
                        continue  # an explained, deliberate fallthrough
                    self.add("safety", sev, s, s.line_of(m.start()), msg)
            for m in re.finditer(r"!!(?!=)", s.code):
                self.add("null-assert", "info", s, s.line_of(m.start()), "`!!` crashes on null; handle the null case")
            for m in re.finditer(r"catch\s*\(\s*(\w+)\s*:\s*(?:Exception|Throwable)\s*\)\s*\{", s.code):
                body = s.code[m.end() - 1 : match_brace(s.code, m.end() - 1)]
                if "CancellationException" not in s.code and re.search(r"\bsuspend\b", s.code) and "throw" not in body:
                    self.add(
                        "coroutines",
                        "warning",
                        s,
                        s.line_of(m.start()),
                        "broad catch in suspending code swallows CancellationException; rethrow it",
                    )
                    break
            for off, text in s.comments:
                for m in re.finditer(r"\b(TODO|FIXME|HACK|XXX)\b", text):
                    self.add("todo", "info", s, s.line_of(off + m.start()), text.strip()[:80])

    # ---- size
    def size(self) -> None:
        for s in self.sources:
            if s.is_test:
                continue
            total = len(s.line_starts)
            if total > 700:
                self.add("size", "info", s, 1, f"file has {total} lines; split it by responsibility")
            for m in re.finditer(r"\bfun\s+(?:<[^>]*>\s*)?[\w.<>?, ]*?(\w+)\s*\(", s.code):
                close = match_brace(s.code, m.end() - 1, "(", ")")
                nxt = re.match(r"[ \t]*(?::[^{=\n]+)?\{", s.code[close + 1 :])
                if not nxt:
                    continue
                body_open = close + 1 + nxt.end() - 1
                body_close = match_brace(s.code, body_open)
                length = s.line_of(body_close) - s.line_of(body_open)
                if length > 120:
                    self.add("size", "info", s, s.line_of(m.start()), f"fun {m.group(1)} is {length} lines long")


def _inside(ranges: list[tuple[int, int]], offset: int) -> bool:
    return any(a <= offset <= b for a, b in ranges)


def _without_imports(code: str) -> str:
    return re.sub(r"^(import|package)\s+.*$", "", code, flags=re.M)


def _annotated_body_ranges(s: Source, anno: str) -> list[tuple[int, int]]:
    ranges = []
    for m in re.finditer(rf"@{anno}\w*\b", s.code):
        fun = re.compile(r"\bfun\s+\w+\s*\(").search(s.code, m.end())
        if not fun:
            continue
        close = match_brace(s.code, fun.end() - 1, "(", ")")
        brace = s.code.find("{", close)
        if brace >= 0:
            ranges.append((m.start(), match_brace(s.code, brace)))
    return ranges


# --------------------------------------------------------------------------------------------- resources


class Resources:
    def __init__(self, xml_files: list[Path]) -> None:
        self.defined: dict[tuple[str, str], tuple[str, int]] = {}
        self.translations: dict[tuple[str, str, str], tuple[str, int]] = {}
        self.files: dict[str, list[Path]] = defaultdict(list)
        self.xml_text: dict[Path, str] = {}
        for p in xml_files:
            text = p.read_text(encoding="utf-8")
            self.xml_text[p] = text
            rel = p.relative_to(ROOT).as_posix()
            folder = p.parent.name
            if folder.startswith("values"):
                locale = folder[len("values-") :] if "-" in folder else ""
                for m in re.finditer(
                    r"<(string-array|string|plurals|color|dimen|integer|bool|array|style)\s+name=\"([\w.]+)\"([^>]*)>",
                    text,
                ):
                    rtype = {"string-array": "array"}.get(m.group(1), m.group(1))
                    if 'translatable="false"' in m.group(3) and locale:
                        continue
                    line = text.count("\n", 0, m.start()) + 1
                    if rtype == "style":
                        continue  # styles are referenced through parents and themes
                    if locale and rtype in {"string", "plurals", "array"}:
                        self.translations[(rtype, m.group(2), locale)] = (rel, line)
                    else:
                        self.defined.setdefault((rtype, m.group(2)), (rel, line))
                        self.files[rtype].append(p)
            elif "/res/" in rel and folder.split("-")[0] in {
                "drawable",
                "mipmap",
                "layout",
                "xml",
                "raw",
                "font",
                "anim",
            }:
                self.defined.setdefault((folder.split("-")[0], p.stem), (rel, 1))

    def references(self, sources: list[Source]) -> set[tuple[str, str]]:
        refs: set[tuple[str, str]] = set()
        corpus = [s.text for s in sources] + list(self.xml_text.values())
        for gradle in ROOT.glob("**/build.gradle.kts"):
            if "build" not in gradle.relative_to(ROOT).parts[:-1]:
                corpus.append(gradle.read_text())
        for text in corpus:
            for m in re.finditer(r"\bR\.(\w+)\.(\w+)", text):
                refs.add(({"stringArray": "array"}.get(m.group(1), m.group(1)), m.group(2)))
            for m in re.finditer(r"@(?:\+)?(\w+)/([\w.]+)", text):
                rtype = {"string-array": "array"}.get(m.group(1), m.group(1))
                refs.add((rtype, m.group(2)))
                refs.add((rtype, m.group(2).replace(".", "_")))
        # Launcher icons and app names are referenced by the manifest through mipmap/drawable names.
        return refs

    def fixable(self, rtype: str) -> bool:
        return rtype in FIXABLE_RES.split("|")


# --------------------------------------------------------------------------------------------- fixes


def apply_fixes(audit: Audit) -> list[Path]:
    touched: set[Path] = set()
    by_file: dict[str, list[Finding]] = defaultdict(list)
    for f in audit.findings:
        if f.fixable:
            by_file[f.path].append(f)

    for rel, items in by_file.items():
        path = ROOT / rel
        text = path.read_text(encoding="utf-8")
        original = text
        if rel.endswith(".kt"):
            drop = {f.line for f in items if f.check == "unused-import"}
            if drop:
                lines = text.split("\n")
                text = "\n".join(line for i, line in enumerate(lines, 1) if i not in drop)
            if any(f.check == "compose-lifecycle" for f in items):
                text = re.sub(r"\.collectAsState\(\s*\)", ".collectAsStateWithLifecycle()", text)
                text = _ensure_import(text, "androidx.lifecycle.compose.collectAsStateWithLifecycle")
            for f in items:
                if f.check == "compose-boxing":
                    kind = re.search(r"mutable(\w+)StateOf", f.message).group(1)
                    lines = text.split("\n")
                    # Line numbers shift once imports are dropped; locate by content near the line.
                    for i in range(max(0, f.line - 1 - len(drop)), min(len(lines), f.line + 1)):
                        new = re.sub(
                            r"\bmutableStateOf\((\s*-?[\d.]+[fFL]?\s*)\)",
                            rf"mutable{kind}StateOf(\1)",
                            lines[i],
                            count=1,
                        )
                        if new != lines[i]:
                            lines[i] = new
                            break
                    text = "\n".join(lines)
                    text = _ensure_import(text, f"androidx.compose.runtime.mutable{kind}StateOf")
            text = _drop_unused_import(text, "androidx.compose.runtime.collectAsState", "collectAsState")
            text = _drop_unused_import(text, "androidx.compose.runtime.mutableStateOf", "mutableStateOf")
        else:
            for f in items:
                name = re.search(r"`([\w.]+)`", f.message).group(1)
                targets = [path] if f.check == "stale-translation" else _all_locales(path)
                for target in targets:
                    t = target.read_text(encoding="utf-8")
                    t2 = re.sub(
                        rf"\n[ \t]*<({FIXABLE_RES})\s+name=\"{re.escape(name)}\"[^>]*?(?:/>|>.*?</\1>)",
                        "",
                        t,
                        count=1,
                        flags=re.S,
                    )
                    if t2 != t:
                        target.write_text(t2, encoding="utf-8")
                        touched.add(target)
            continue
        if text != original:
            path.write_text(text, encoding="utf-8")
            touched.add(path)
    return sorted(touched)


def _all_locales(path: Path) -> list[Path]:
    res = path.parent.parent
    return [p for p in res.glob(f"values*/{path.name}")] or [path]


def _ensure_import(text: str, fqn: str) -> str:
    if re.search(rf"^import\s+{re.escape(fqn)}\s*$", text, re.M):
        return text
    imports = list(re.finditer(r"^import\s+([\w.`]+).*$", text, re.M))
    line = f"import {fqn}"
    if not imports:
        pkg = re.search(r"^package\s+.*$", text, re.M)
        at = pkg.end() if pkg else 0
        return text[:at] + "\n\n" + line + text[at:]
    for m in imports:
        if m.group(1) > fqn and not m.group(1).startswith(("java.", "javax.", "kotlin.")):
            return text[: m.start()] + line + "\n" + text[m.start() :]
    last = imports[-1]
    return text[: last.end()] + "\n" + line + text[last.end() :]


def _drop_unused_import(text: str, fqn: str, name: str) -> str:
    pattern = rf"^import\s+{re.escape(fqn)}\s*\n"
    if not re.search(pattern, text, re.M):
        return text
    code, _, _ = lex(text)
    if re.search(rf"\b{name}\b", _without_imports(code)):
        return text
    return re.sub(pattern, "", text, count=1, flags=re.M)


def format_files(paths: list[Path]) -> None:
    kts = [p for p in paths if p.suffix in {".kt", ".kts"}]
    if not kts:
        return
    ktlint = shutil.which("ktlint")
    if ktlint:
        subprocess.run([ktlint, "-F", "--relative", *[str(p.relative_to(ROOT)) for p in kts]], cwd=ROOT, check=False)
    else:
        print("ktlint not on PATH; run ./gradlew spotlessApply", file=sys.stderr)


# --------------------------------------------------------------------------------------------- driver


def discover() -> tuple[list[Path], list[Path], list[Path]]:
    kt, xml, other = [], [], []
    for dirpath, dirnames, filenames in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS and not d.startswith(".")]
        for fn in filenames:
            p = Path(dirpath) / fn
            if fn.endswith(".kt"):
                kt.append(p)
            elif fn.endswith(".xml") and "/src/" in p.as_posix():
                xml.append(p)
            elif fn.endswith((".kts", ".pro", ".toml", ".properties")):
                other.append(p)
    return sorted(kt), sorted(xml), sorted(other)


COLORS = {"error": "\033[31m", "warning": "\033[33m", "info": "\033[36m"}


def report(findings: list[Finding], color: bool) -> None:
    grouped: dict[str, list[Finding]] = defaultdict(list)
    for f in findings:
        grouped[f.check].append(f)
    order = sorted(grouped, key=lambda c: (-max(SEVERITIES.index(f.severity) for f in grouped[c]), c))
    for check in order:
        items = sorted(grouped[check], key=lambda f: (f.path, f.line))
        print(f"\n== {check} ({len(items)})")
        for f in items:
            sev = f"{COLORS[f.severity]}{f.severity:<7}\033[0m" if color else f"{f.severity:<7}"
            fix = " [fixable]" if f.fixable else ""
            print(f"  {sev} {f.path}:{f.line}  {f.message}{fix}")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--fix", action="store_true", help="apply safe fixes and format touched files")
    ap.add_argument("--strict", action="store_true", help="exit 1 on any warning or error")
    ap.add_argument("--min", choices=SEVERITIES, default="info", help="lowest severity to show")
    ap.add_argument("--only", help="comma-separated checks to show")
    ap.add_argument("--json", metavar="FILE", help="also write the findings as JSON")
    args = ap.parse_args()

    t0 = time.perf_counter()
    kt_paths, xml_paths, other_paths = discover()
    sources = [load_source(p) for p in kt_paths]
    extra = Counter()
    for p in xml_paths + other_paths:
        extra.update(IDENT.findall(p.read_text(encoding="utf-8", errors="replace")))
    audit = Audit(sources, extra, Resources(xml_paths))
    for check in (audit.dead_code, audit.unused_imports, audit.resources, audit.compose, audit.safety, audit.size):
        check()

    findings = [f for f in audit.findings if SEVERITIES.index(f.severity) >= SEVERITIES.index(args.min)]
    if args.only:
        wanted = set(args.only.split(","))
        findings = [f for f in findings if f.check in wanted]

    if args.fix:
        audit.findings = findings
        touched = apply_fixes(audit)
        format_files(touched)
        print(f"fixed {sum(f.fixable for f in findings)} finding(s) in {len(touched)} file(s)")
        for p in touched:
            print(f"  {p.relative_to(ROOT)}")
        findings = [f for f in findings if not f.fixable]

    report(findings, color=sys.stdout.isatty())
    counts = Counter(f.severity for f in findings)
    elapsed = time.perf_counter() - t0
    print(
        f"\n{len(sources)} Kotlin files, {len(xml_paths)} XML files in {elapsed:.2f}s: "
        f"{counts['error']} error, {counts['warning']} warning, {counts['info']} info"
    )
    if args.json:
        Path(args.json).write_text(json.dumps([asdict(f) for f in findings], indent=2))
    if args.strict and (counts["error"] or counts["warning"]):
        return 1
    return 1 if counts["error"] else 0


if __name__ == "__main__":
    sys.exit(main())
