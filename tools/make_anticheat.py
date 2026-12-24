# -*- coding: utf-8 -*-
"""生成「防作弊版」变体源码：没有开发者选项 / 没有 sv_* 参数滑条。

从 src/main 复制一份到 _ac_build/src，并对副本做删除式改写：
  - CrosshairConfig.java 删掉 devOptions 字段
  - CsMovementScreen.java 删掉「开发者选项」开关行、sv_* 滑条块、底部 ternary 文案
  - resources/fabric.mod.json 的 version 加 -anticheat 后缀
任何一处找不到原文就报错退出（避免悄悄产出一个还带开发者选项的包）。
"""
import json
import os
import re
import shutil
import sys

W = r"D:\1sd_dt\mapsaimcore"
SRC = os.path.join(W, "src", "main")
BUILD = os.path.join(W, "_ac_build")
DST = os.path.join(BUILD, "src", "main")


def fail(msg):
    print("[anticheat] FAIL: " + msg)
    sys.exit(1)


def patch_java(path, repl):
    with open(path, "r", encoding="utf-8") as f:
        t = f.read()
    for name, old, new in repl:
        if old not in t:
            fail("%s: 未找到 %s 的原文，源码结构变了吗？" % (os.path.basename(path), name))
        t = t.replace(old, new, 1)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(t)
    print("[anticheat] patched %s" % os.path.basename(path))


def main():
    if os.path.exists(DST):
        shutil.rmtree(DST)
    shutil.copytree(SRC, DST)

    pkg = os.path.join(DST, "java", "dev", "sd_dt", "aimcore")

    # 1) CrosshairConfig：删掉 devOptions 字段
    cfg = os.path.join(pkg, "CrosshairConfig.java")
    patch_java(cfg, [
        ("devOptions 字段",
         "    /** 开发者选项：开启后在 CS 移动页显示 sv_* 参数滑条（默认隐藏） */\n"
         "    public boolean devOptions = false;\n",
         ""),
    ])

    # 2) CsMovementScreen：删掉开发者选项开关 + 滑条块 + 文案
    scr = os.path.join(pkg, "CsMovementScreen.java")
    with open(scr, "r", encoding="utf-8") as f:
        t = f.read()

    # 2a 开关行（含其后的空行）
    old_toggle = '        y = toggle(y, "开发者选项", cfg.devOptions, () -> cfg.devOptions = !cfg.devOptions);\n\n'
    if old_toggle not in t:
        fail("CsMovementScreen: 未找到「开发者选项」toggle 行")
    t = t.replace(old_toggle, "", 1)

    # 2b 参数滑条块：从注释行到 if 块收尾（后面紧跟 y += 4;）
    m = re.search(r'        // 参数调整默认隐藏，只在开发者选项打开时显示\n        if \(cfg\.devOptions\) \{\n.*?\n        \}\n\n(        y \+= 4;)', t, re.S)
    if not m:
        fail("CsMovementScreen: 未找到 sv_* 参数滑条 if 块")
    t = t[:m.start()] + m.group(1) + t[m.end():]

    # 2c 底部文案 ternary -> 固定文案
    old_footer = ('                Text.literal(cfg.devOptions\n'
                  '                        ? "开发者选项已开启：下方为 sv_* 参数调整（调完退出界面即保存）"\n'
                  '                        : "连跳: 原版自带（按住跳跃键即可）；急停: 反按方向键，约 1 tick 进精确区"),\n')
    new_footer = '                Text.literal("连跳: 原版自带（按住跳跃键即可）；急停: 反按方向键，约 1 tick 进精确区"),\n'
    if old_footer not in t:
        fail("CsMovementScreen: 未找到底部 devOptions 文案")
    t = t.replace(old_footer, new_footer, 1)

    if "devOptions" in t:
        fail("CsMovementScreen: 删除后仍残留 devOptions 引用")
    with open(scr, "w", encoding="utf-8", newline="\n") as f:
        f.write(t)
    print("[anticheat] patched CsMovementScreen.java")

    # 3) fabric.mod.json 版本加 -anticheat
    fj = os.path.join(DST, "resources", "fabric.mod.json")
    with open(fj, "r", encoding="utf-8") as f:
        j = json.load(f)
    v = j.get("version", "")
    if "-anticheat" not in v:
        j["version"] = v.replace("+", "-anticheat+", 1) if "+" in v else v + "-anticheat"
    with open(fj, "w", encoding="utf-8", newline="\n") as f:
        json.dump(j, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("[anticheat] version -> %s" % j["version"])

    # 4) 全局检查：还有没有漏网的 devOptions / 开发者字样
    for root, _, files in os.walk(DST):
        for fn in files:
            if not fn.endswith(".java"):
                continue
            p = os.path.join(root, fn)
            with open(p, "r", encoding="utf-8") as f:
                s = f.read()
            if "devOptions" in s or "开发者选项" in s:
                fail("%s 仍含 devOptions / 开发者选项" % os.path.relpath(p, DST))
    print("[anticheat] variant source ready: %s" % DST)


if __name__ == "__main__":
    main()
