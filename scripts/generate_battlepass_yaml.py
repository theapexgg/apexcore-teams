#!/usr/bin/env python3
"""
DEPRECATED for S3 — do not use.

Regenerate battle pass YAML with:
  node scripts/generate_battlepass_yaml.mjs

Logic lives in battlepass_reward_logic.mjs (keep in sync with BattlePassRewardTable.java).
This file still contains legacy P5 set_* / monthly formulas and will write a bad table.
"""

raise SystemExit(
    "Use: node scripts/generate_battlepass_yaml.mjs\n"
    "(generate_battlepass_yaml.py is deprecated — legacy P5/monthly formulas)"
)
