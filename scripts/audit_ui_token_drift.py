#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""UI token 漂移审计（方案 §1.3 / Phase 0）。

口径（写死，勿改）：
- 扫描根：app/src/main/java/com/nasmusic/tv/ui 下的全部 .kt（139 文件）
- 圆角：RoundedCornerShape(<n>.dp) 字面量；具名角参数/变量入参另计，percent=50 排除
- padding：.padding( 内首个 dp 字面量；无字面量单列
- spacedBy：spacedBy(<n>.dp) 首参（v1.10 的 129 是"调用内全部字面量"口径，勿混用）
- focusedScale / animationDurationMs：赋值号右侧字面量
- 焦点色：focusedContainerColor= / focusedContentColor= 赋值处
- 符号：Kotlin 字符串内的图标位符号（排除 → ⇒ 排版符）
输出：控制台全表 + --json 落盘（供门禁与手册复算）

实现注记（不改变上述计数口径）：
- 命中记录的 `f` 字段为**仓库根相对路径**（正斜杠），与
  `app/src/test/resources/flat_token_whitelist.txt` /
  `flat_symbol_whitelist.txt` 的白名单键 `<相对路径>|<key>|<行 trim 后文本>` 同一基准，
  便于由 --json 产物直接生成白名单条目。
- 每条 (文件, 行, key) 最多记 1 条；同一行可同时命中多个 key（各自独立计数）。
- 本脚本是**审计/复算**工具，判红由门禁测试负责：`FlatTokenLiteralGateTest` /
  `NoSymbolGlyphInTextTest`。
- JSON 的 `code` 字段截断到 120 字符（仅供阅读）；**白名单键里的文本是整行 trim 后全文**。
  生成 / 刷新白名单：`python scripts/audit_ui_token_drift.py --emit-whitelist <目录>`
  （写 `flat_token_whitelist.txt` + `flat_symbol_whitelist.txt`；键格式见两文件头部说明）。
- 控制台输出强制 UTF-8（Windows 控制台默认 cp936 会把 ✕ ✓ 等符号 print 崩）。
- `symbols_xml` 行 = 两份 strings.xml 里的图标位符号（§10.3 门禁同样扫它们），
  **单独计数**，不并入 §9 的 `symbols`（= Kotlin 字符串口径）；
  `--emit-whitelist` 产出的 `flat_symbol_whitelist.txt` 同时含这两类命中。
"""
import os
import sys
import re
import json
import argparse
import collections

ROOT = "app/src/main/java/com/nasmusic/tv/ui"
REPO_ROOT = os.path.dirname(os.path.abspath(__file__)) + os.sep + ".."
PATTERNS = {
    "rounded": re.compile(r"RoundedCornerShape\(\s*(\d+)\.dp"),
    "padding": re.compile(r"\.padding\(([^)]*)"),
    "spacedBy": re.compile(r"spacedBy\(\s*(\d+)\.dp"),
    "focusedScale": re.compile(r"focusedScale\s*=\s*([\d.]+)f?"),
    "animationDurationMs": re.compile(r"animationDurationMs\s*=\s*(\d+)"),
    "focusedContainerColor": re.compile(r"focusedContainerColor\s*="),
    "focusedContentColor": re.compile(r"focusedContentColor\s*="),
    "focusRing": re.compile(r"\.focusRing\("),
    "tween": re.compile(r"tween\(\s*(\d+)"),
}
SYMBOLS = list("♪♫▶⏮⏭⏸⏹♥♡☰⚠✓✗✕✅❌⬇⇣🔒📭🧠⚡🎤🎬🖼🔊🔁↻●") + ["📂", "🔍", "🔃", "Aa"]
GRID = {4, 8, 12, 16, 24, 32, 48, 64}


def rel(p):
    """仓库根相对路径（正斜杠）—— 与门禁白名单键同一基准。"""
    return os.path.relpath(os.path.abspath(p), os.path.abspath(REPO_ROOT)).replace("\\", "/")


SCANNED = []

# 字符串资源（图标位符号门禁同时在 strings.xml 上查 —— §10.3）：
# 只影响 `symbols_xml` 这一行（单独计数，不并入 §9 的 `symbols` = Kotlin 字符串口径）。
SYMBOL_FILES = [
    "app/src/main/res/values/strings.xml",
    "app/src/main/res/values-en/strings.xml",
]


def collect_xml_symbols():
    out = []
    for path in SYMBOL_FILES:
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as fh:
            for i, line in enumerate(fh, 1):
                for s in SYMBOLS:
                    if s in line:
                        out.append((rel(path), i, s, line.strip()))
    return out


def collect():
    out = collections.defaultdict(list)
    del SCANNED[:]
    for dp, _, fns in os.walk(ROOT):
        for fn in fns:
            if not fn.endswith(".kt"):
                continue
            path = os.path.join(dp, fn)
            SCANNED.append(rel(path))
            with open(path, encoding="utf-8") as fh:
                for i, line in enumerate(fh, 1):
                    for key, rx in PATTERNS.items():
                        m = rx.search(line)
                        if not m:
                            continue
                        if key == "padding":
                            d = re.search(r"(\d+(?:\.\d+)?)\.dp", m.group(1))
                            v = d.group(1) if d else None
                        else:
                            v = m.group(1) if m.groups() else None
                        out[key].append((rel(path), i, v, line.strip()))
                    for m in re.finditer(r'"([^"]*)"', line):  # 符号
                        for s in SYMBOLS:
                            if s in m.group(1):
                                out["symbols"].append((rel(path), i, s, line.strip()))
    return out


TOKEN_KEYS = ("rounded", "padding", "spacedBy", "focusedScale",
              "focusedContainerColor", "focusedContentColor")

# 与 app/src/test/.../FlatTokenLiteralGateTest.kt 的 RULES 同源：
# 白名单只登记**门禁真正会命中的行**（例如 .padding(horizontal = FlatSpace.s3) 这类
# 非字面量首参的 padding 调用不算违规，不应写进待办清单）。
GATE_PATTERNS = {
    "rounded": re.compile(r"RoundedCornerShape\(\s*\d+\.dp"),
    "padding": re.compile(r"\.padding\(\s*\d+\.dp"),
    "spacedBy": re.compile(r"spacedBy\(\s*(?!4|8|12|16|24|32|48|64)\d+\.dp"),
    "focusedScale": re.compile(r"focusedScale\s*=\s*[\d.]+f?"),
    "focusedContainerColor": re.compile(r"focusedContainerColor\s*="),
    "focusedContentColor": re.compile(r"focusedContentColor\s*="),
}

TOKEN_WL_HEADER = """# flat_token_whitelist.txt — 裸字面量门禁白名单（FlatTokenLiteralGateTest 读取）
#
# 键格式（每行一条，`|` 分隔，固定 3 段）：
#   <仓库根相对路径（正斜杠）>|<key>|<该行 trim 后全文>
#   key ∈ rounded / padding / spacedBy / focusedScale / focusedContainerColor / focusedContentColor
# 说明：
# - 键**不含行号**（内容稳定型）：Phase 1/2 减少或移动行不会让条目失效；
#   同一文件里两行文本完全相同时一条条目会同时覆盖两行 —— 改代码后重跑审计并复核。
# - `#` 开头的行与空行忽略；行尾不写注释（文本里可能含 `#`）。
# - ⛔ 这是"待办清单"不是"永久豁免"：Phase 1/2 改掉一处就删一条。
# - 由 `python scripts/audit_ui_token_drift.py --emit-whitelist <目录>` 生成，勿手改格式。
"""

SYMBOL_WL_HEADER = """# flat_symbol_whitelist.txt — 图标位符号门禁白名单（NoSymbolGlyphInTextTest 读取）
#
# 键格式（每行一条，`|` 分隔，固定 3 段）：
#   <仓库根相对路径（正斜杠）>|<图标位符号>|<该行 trim 后全文>
# 说明：
# - 键**不含行号**（内容稳定型）；`#` 开头的行与空行忽略。
# - 文案排版符（→ ⇒ ① ② − ·）**不是**图标位符号，无需登记。
# - ⛔ 这是"待办清单"不是"永久豁免"：改为矢量图标 / 文案后重跑审计并删条目。
# - 由 `python scripts/audit_ui_token_drift.py --emit-whitelist <目录>` 生成，勿手改格式。
"""


def emit_whitelist(out_dir, data):
    """把当前命中写成两份可直接使用的白名单（覆盖写）。"""
    os.makedirs(out_dir, exist_ok=True)
    token_keys = set()
    for key in TOKEN_KEYS:
        gate_rx = GATE_PATTERNS[key]
        for f, _, _, c in data[key]:
            if "RoundedCornerShape(percent = 50)" in c:
                continue
            if not gate_rx.search(c):
                continue
            token_keys.add(f"{f}|{key}|{c}")
    sym_keys = {(f, s, c) for f, _, s, c in data["symbols"]}
    sym_keys |= {(f, s, c) for f, _, s, c in data["symbols_xml"]}
    with open(os.path.join(out_dir, "flat_token_whitelist.txt"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write(TOKEN_WL_HEADER)
        fh.write("\n")
        for k in sorted(token_keys):
            fh.write(k + "\n")
    with open(os.path.join(out_dir, "flat_symbol_whitelist.txt"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write(SYMBOL_WL_HEADER)
        fh.write("\n")
        for f, s, c in sorted(sym_keys):
            fh.write(f"{f}|{s}|{c}\n")
    print(f"whitelist -> {out_dir}/flat_token_whitelist.txt ({len(token_keys)} 条), "
          f"{out_dir}/flat_symbol_whitelist.txt ({len(sym_keys)} 条)")


def main():
    # 控制台代码页可能是 GBK/cp936 ⇒ 符号（✕ ✓ …）直接 print 会 UnicodeEncodeError。
    # 统一按 UTF-8 输出（管道 / 重定向 / CI 日志都能读），无法编码的字符降级为转义。
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="backslashreplace")
    except Exception:
        pass
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", help="落盘 JSON 路径")
    ap.add_argument("--emit-whitelist", metavar="DIR",
                    help="把当前全部命中写成两份白名单（flat_token_whitelist.txt / "
                         "flat_symbol_whitelist.txt）覆盖写入 DIR；键 = <相对路径>|<key>|<行 trim 全文>")
    args = ap.parse_args()
    data = collect()
    data["symbols_xml"] = collect_xml_symbols()
    for key in PATTERNS:
        sites = data[key]
        dist = collections.Counter(v for _, _, v, _ in sites if v is not None)
        print(f"{key:22s} total={len(sites):5d}  dist={dict(dist)}")
    syms = data["symbols"]
    print(f"{'symbols':22s} total={len(syms):5d}  dist={dict(collections.Counter(v for _, _, v, _ in syms))}")
    sx = data["symbols_xml"]
    print(f"{'symbols_xml':22s} total={len(sx):5d}  dist={dict(collections.Counter(v for _, _, v, _ in sx))}")
    files = {f for vv in data.values() for f, _, _, _ in vv}
    print(f"{'files':22s} total={len(SCANNED):5d}  (扫描根 {ROOT}；有命中的文件 {len(files)})")
    if args.json:
        with open(args.json, "w", encoding="utf-8") as fh:
            json.dump({k: [{"f": f, "l": l, "v": v, "code": c[:120]} for f, l, v, c in vv]
                       for k, vv in data.items()}, fh, ensure_ascii=False, indent=1)
    if args.emit_whitelist:
        emit_whitelist(args.emit_whitelist, data)


if __name__ == "__main__":
    main()
