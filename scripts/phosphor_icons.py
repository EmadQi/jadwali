#!/usr/bin/env python3
"""يطلّع سطر أيقونة Phosphor (MIT) جاهزًا لـ native/app/src/main/java/io/github/emadqi/jadwali/ui/Icons.kt
الاستخدام: npm pack @phosphor-icons/core && tar xzf phosphor-icons-core-*.tgz
          python3 scripts/phosphor_icons.py package/assets Pill=pill PillFill=pill-fill"""
import re, sys
root, *names = sys.argv[1:]
for item in names:
    ours, theirs = item.split("=")
    svg = open(f"{root}/{'fill' if theirs.endswith('-fill') else 'regular'}/{theirs}.svg", encoding="utf-8").read()
    paths = re.findall(r'<path[^>]*\bd="([^"]+)"', svg)
    if len(paths) != 1: sys.exit(f"{theirs}: فيها {len(paths)} مسارات، والمطلوب واحد")
    print(f'    val {ours} by lazy {{ icon("{theirs}", "{paths[0]}") }}')
