#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""UI token 漂移审计（方案 §1.3 / Phase 0）。

口径（写死，勿改）：
- 扫描根：app/src/main/java/com/nasmusic/tv/ui 下的全部 .kt（基于脚本位置的绝对路径，不依赖 CWD）
- 圆角：RoundedCornerShape(<arg>)；含 .dp 字面量（位置参数或具名角参数 topStart = 16.dp）
  或变量入参（RoundedCornerShape(cornerRadius)）均计；percent=50 / 整数 50 百分比重载排除
- padding：.padding( 内首个 dp 字面量；无字面量单列
- spacedBy：spacedBy(<n>.dp) 首参；栅格判定**先捕获数值再判集合**（4/8/12/16/24/32/48/64），
  ⛔ 不用负向前瞻按前缀判（40.dp / 120.dp 会被前缀放行 —— 审查 H9）
- focusedScale / animationDurationMs：赋值号右侧字面量
- 焦点色：focusedContainerColor= / focusedContentColor= 赋值处
- 符号：Kotlin 字符串内的图标位符号（排除 → ⇒ 排版符）；ASCII 符号（Aa）按词边界匹配
输出：控制台全表 + --json 落盘（供门禁与手册复算）

实现注记（不改变上述计数口径）：
- 扫描前统一**剥注释**（行注释 + 块注释，保留字符串字面量；审查 M8）。
- 命中记录的 `f` 字段为**仓库根相对路径**（正斜杠），与
  `app/src/test/resources/flat_token_whitelist.txt` /
  `flat_symbol_whitelist.txt` 的白名单键 `<相对路径>|<key>|<行 trim 后文本>` 同一基准，
  便于由 --json 产物直接生成白名单条目。
- 同一行同一 key 的多处命中**全量计数**（finditer；审查 L11）；白名单键仍按整行文本去重。
- 本脚本是**审计/复算**工具，判红由门禁测试负责：`FlatTokenLiteralGateTest` /
  `NoSymbolGlyphInTextTest`；脚本自身也会在「存在未登记漂移」时以退出码 1 结束（审查 M7），
  扫描根不存在时以退出码 2 结束（防止错误 CWD 下得到假绿）。
- JSON 同时给出 `raw`（整行 trim 后全文，可直接还原白名单键）与 `code`
  （剥注释后的代码，截断到 120 字符仅供阅读）。M8/L6（第二轮）：`symbols_xml` 是四元组，
  ⛔ 不能与其余五元组一起按五变量解包，否则一有符号 `--json` 就抛 ValueError。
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

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROOT = os.path.join(REPO_ROOT, "app", "src", "main", "java", "com", "nasmusic", "tv", "ui")
WHITELIST_DIR = os.path.join(REPO_ROOT, "app", "src", "test", "resources")

GRID = {4, 8, 12, 16, 24, 32, 48, 64}
DP_LITERAL = re.compile(r"\d+(?:\.\d+)?\.dp")
PURE_INT = re.compile(r"\d+")
BARE_IDENT = re.compile(r"[A-Za-z_][A-Za-z0-9_.]*")

PATTERNS = {
    "rounded": re.compile(r"RoundedCornerShape\(([^)]*)\)"),
    "padding": re.compile(r"\.padding\(([^)]*)"),
    "spacedBy": re.compile(r"spacedBy\(\s*(\d+)\.dp"),
    "focusedScale": re.compile(r"focusedScale\s*=\s*([\d.]+)f?"),
    "animationDurationMs": re.compile(r"animationDurationMs\s*=\s*(\d+)"),
    "focusedContainerColor": re.compile(r"focusedContainerColor\s*="),
    "focusedContentColor": re.compile(r"focusedContentColor\s*="),
    "focusRing": re.compile(r"\.focusRing\("),
    "tween": re.compile(r"tween\(\s*(\d+)"),
}
SYMBOLS = list("♪♫▶⏮⏭⏸⏹♥♡☰⚠✓✗✕✅❌⬇⇣⏳🔒📭🧠⚡🎤🎬🖼🔊🔁↻●") + ["📂", "🔍", "🔃", "Aa"]


def rel(p):
    """仓库根相对路径（正斜杠）—— 与门禁白名单键同一基准。"""
    return os.path.relpath(os.path.abspath(p), REPO_ROOT).replace("\\", "/")


SCANNED = []

# 字符串资源（图标位符号门禁同时在 strings.xml 上查 —— §10.3）：
# 只影响 `symbols_xml` 这一行（单独计数，不并入 §9 的 `symbols` = Kotlin 字符串口径）。
SYMBOL_FILES = [
    os.path.join(REPO_ROOT, "app", "src", "main", "res", "values", "strings.xml"),
    os.path.join(REPO_ROOT, "app", "src", "main", "res", "values-en", "strings.xml"),
]


def strip_comments(src):
    """剥 Kotlin 行注释 / 块注释，保留字符串字面量；换行保留（行号不变）。

    与 Kotlin 侧 `com.nasmusic.tv.testutil.SourceText.stripComments` 同口径（审查 M8）。
    """
    out = []
    i, n = 0, len(src)
    in_str = in_line = in_block = False
    while i < n:
        c = src[i]
        nxt = src[i + 1] if i + 1 < n else "\0"
        if in_line:
            if c == "\n":
                in_line = False
                out.append(c)
            i += 1
        elif in_block:
            if c == "*" and nxt == "/":
                in_block = False
                i += 2
            else:
                if c == "\n":
                    out.append(c)
                i += 1
        elif in_str:
            out.append(c)
            if c == "\\" and i + 1 < n:
                out.append(nxt)
                i += 2
            else:
                if c == '"':
                    in_str = False
                i += 1
        elif c == '"':
            in_str = True
            out.append(c)
            i += 1
        elif c == "/" and nxt == "/":
            in_line = True
            i += 2
        elif c == "/" and nxt == "*":
            in_block = True
            i += 2
        else:
            out.append(c)
            i += 1
    return "".join(out)


def glyph_in(content, glyph):
    """符号是否出现在字符串内容里；ASCII 符号按词边界匹配（Aa 不得命中 Aac）。"""
    if all(ord(ch) < 128 for ch in glyph):
        return re.search(r"(?<![A-Za-z0-9])" + re.escape(glyph) + r"(?![A-Za-z0-9])", content) is not None
    return glyph in content


def rounded_drift_arg(raw_arg):
    """RoundedCornerShape(<arg>) 的参数是否属于漂移（与 Kotlin 门禁 isRoundedDriftArg 同口径）。"""
    arg = raw_arg.strip()
    if not arg:
        return False
    if arg.startswith("percent"):
        return False
    if PURE_INT.fullmatch(arg):
        return False
    if DP_LITERAL.search(arg):
        return True
    return BARE_IDENT.fullmatch(arg) is not None


def collect_xml_symbols():
    out = []
    for path in SYMBOL_FILES:
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as fh:
            for i, line in enumerate(fh, 1):
                for s in SYMBOLS:
                    if glyph_in(line, s):
                        out.append((rel(path), i, s, line.strip()))
    return out


def json_row(key, row):
    """M8/L6：按 key 分别解包；JSON 保留完整 raw 与剥注释后的截断 code。"""
    if key == "symbols_xml":
        f, l, v, raw = row
        return {"f": f, "l": l, "v": v, "raw": raw, "code": raw[:120]}
    f, l, v, raw, code = row
    return {"f": f, "l": l, "v": v, "raw": raw, "code": code[:120]}


def collect():
    """返回 {key: [(相对路径, 行号, 值, 原始行 trim, 剥注释后行)]}。"""
    out = collections.defaultdict(list)
    del SCANNED[:]
    for dp, _, fns in os.walk(ROOT):
        for fn in sorted(fns):
            if not fn.endswith(".kt"):
                continue
            path = os.path.join(dp, fn)
            SCANNED.append(rel(path))
            with open(path, encoding="utf-8") as fh:
                raw_lines = fh.read().splitlines()
            code_lines = strip_comments("\n".join(raw_lines)).split("\n")
            for i, raw in enumerate(raw_lines, 1):
                code = code_lines[i - 1] if i - 1 < len(code_lines) else ""
                raw_t = raw.strip()
                for key, rx in PATTERNS.items():
                    for m in rx.finditer(code):
                        if key == "rounded":
                            arg = m.group(1)
                            if not rounded_drift_arg(arg):
                                continue
                            d = DP_LITERAL.search(arg)
                            v = d.group(0)[:-3] if d else arg.strip()
                        elif key == "padding":
                            d = re.search(r"(\d+(?:\.\d+)?)\.dp", m.group(1))
                            v = d.group(1) if d else None
                        else:
                            v = m.group(1) if m.groups() else None
                        out[key].append((rel(path), i, v, raw_t, code))
                for m in re.finditer(r'"([^"]*)"', code):  # 符号
                    for s in SYMBOLS:
                        if glyph_in(m.group(1), s):
                            out["symbols"].append((rel(path), i, s, raw_t, code))
    return out


TOKEN_KEYS = ("rounded", "padding", "spacedBy", "focusedScale",
              "focusedContainerColor", "focusedContentColor")

# 与 app/src/test/.../FlatTokenLiteralGateTest.kt 的 RULES / matchesRule 同源：
# 白名单只登记**门禁真正会命中的行**（例如 .padding(horizontal = FlatSpace.s3) 这类
# 非字面量首参的 padding 调用不算违规，不应写进待办清单）。
GATE_PATTERNS = {
    "rounded": re.compile(r"RoundedCornerShape\(([^)]*)\)"),
    "padding": re.compile(r"\.padding\(\s*\d+\.dp"),
    "spacedBy": re.compile(r"spacedBy\(\s*(\d+)\.dp"),
    "focusedScale": re.compile(r"focusedScale\s*=\s*[\d.]+f?"),
    "focusedContainerColor": re.compile(r"focusedContainerColor\s*="),
    "focusedContentColor": re.compile(r"focusedContentColor\s*="),
}


def gate_hit(key, code):
    """单行门禁判据（输入为剥注释后的代码行）—— 与 Kotlin 门禁 matchesRule 同口径。"""
    if key == "rounded":
        return any(rounded_drift_arg(m.group(1)) for m in GATE_PATTERNS[key].finditer(code))
    if key == "spacedBy":
        return any(int(m.group(1)) not in GRID for m in GATE_PATTERNS[key].finditer(code))
    return GATE_PATTERNS[key].search(code) is not None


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


def expected_whitelist(data):
    """当前扫描口径下应登记的白名单键集合（token, symbol）。"""
    token_keys = set()
    for key in TOKEN_KEYS:
        for f, _, _, raw_t, code in data[key]:
            if gate_hit(key, code):
                token_keys.add(f"{f}|{key}|{raw_t}")
    sym_keys = {(f, s, raw_t) for f, _, s, raw_t, _ in data["symbols"]}
    sym_keys |= {(f, s, raw_t) for f, _, s, raw_t in data["symbols_xml"]}
    return token_keys, {f"{f}|{s}|{c}" for f, s, c in sym_keys}


def read_whitelist(path):
    keys = set()
    if not os.path.isfile(path):
        return keys
    with open(path, encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            keys.add(line)
    return keys


def emit_whitelist(out_dir, data):
    """把当前命中写成两份可直接使用的白名单（覆盖写）。"""
    os.makedirs(out_dir, exist_ok=True)
    token_keys, sym_keys = expected_whitelist(data)
    with open(os.path.join(out_dir, "flat_token_whitelist.txt"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write(TOKEN_WL_HEADER)
        fh.write("\n")
        for k in sorted(token_keys):
            fh.write(k + "\n")
    with open(os.path.join(out_dir, "flat_symbol_whitelist.txt"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write(SYMBOL_WL_HEADER)
        fh.write("\n")
        for k in sorted(sym_keys):
            fh.write(k + "\n")
    print(f"whitelist -> {out_dir}/flat_token_whitelist.txt ({len(token_keys)} 条), "
          f"{out_dir}/flat_symbol_whitelist.txt ({len(sym_keys)} 条)")


def check_whitelist(data, wl_dir):
    """对比当前命中与白名单文件：返回（未登记漂移, 过期条目）。"""
    exp_token, exp_sym = expected_whitelist(data)
    cur_token = read_whitelist(os.path.join(wl_dir, "flat_token_whitelist.txt"))
    cur_sym = read_whitelist(os.path.join(wl_dir, "flat_symbol_whitelist.txt"))
    uncovered = (exp_token - cur_token) | (exp_sym - cur_sym)
    stale = (cur_token - exp_token) | (cur_sym - exp_sym)
    return uncovered, stale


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
    if not os.path.isdir(ROOT):
        print(f"扫描根不存在：{ROOT}（脚本按自身位置定位仓库，不依赖 CWD）", file=sys.stderr)
        sys.exit(2)
    data = collect()
    data["symbols_xml"] = collect_xml_symbols()
    if not SCANNED:
        print(f"扫描根下没有 .kt 文件：{ROOT}", file=sys.stderr)
        sys.exit(2)
    for key in PATTERNS:
        sites = data[key]
        dist = collections.Counter(v for _, _, v, _, _ in sites if v is not None)
        print(f"{key:22s} total={len(sites):5d}  dist={dict(dist)}")
    syms = data["symbols"]
    print(f"{'symbols':22s} total={len(syms):5d}  dist={dict(collections.Counter(v for _, _, v, _, _ in syms))}")
    sx = data["symbols_xml"]
    print(f"{'symbols_xml':22s} total={len(sx):5d}  dist={dict(collections.Counter(v for _, _, v, _ in sx))}")
    files = {f for vv in data.values() for f, *_ in vv}
    print(f"{'files':22s} total={len(SCANNED):5d}  (扫描根 {rel(ROOT)}；有命中的文件 {len(files)})")
    if args.json:
        with open(args.json, "w", encoding="utf-8") as fh:
            json.dump({k: [json_row(k, row) for row in vv]
                       for k, vv in data.items()}, fh, ensure_ascii=False, indent=1)
    if args.emit_whitelist:
        emit_whitelist(args.emit_whitelist, data)
    uncovered, stale = check_whitelist(data, WHITELIST_DIR)
    if uncovered:
        print(f"\n未登记漂移 {len(uncovered)} 条（门禁会判红）：")
        for k in sorted(uncovered)[:20]:
            print("  " + k[:160])
    if stale:
        print(f"\n白名单过期条目 {len(stale)} 条（当前扫描已无命中，应删除）：")
        for k in sorted(stale)[:20]:
            print("  " + k[:160])
    if uncovered:
        sys.exit(1)


if __name__ == "__main__":
    main()
