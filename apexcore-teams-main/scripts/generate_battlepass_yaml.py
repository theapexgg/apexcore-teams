#!/usr/bin/env python3
"""Generate battlepass_rewards.yml tier blocks from BattlePassRewardTable formulas."""

MAX_LEVEL = 200

def milestone_key(level):
    cycle = level % 100 or 100
    mapping = {
        10: "vote", 30: "vote",
        20: "kill", 70: "kill",
        40: "event", 80: "event",
        50: "spring", 90: "spring",
        60: "koth",
    }
    return mapping.get(cycle, "vote")

def premium_milestone_extras(level):
    cycle = level % 100 or 100
    extras = {
        10: ["giveitem rename %player%", "giveitem stattrak %player%"],
        20: ["crate key %player% spring 1", "crate key %player% event 1"],
        30: ["giveitem set_blackbeard_random %player%"],
        40: ["giveitem set_barbossa_random %player%"],
        50: ["giveitem set_armando_random %player%", "giveitem vault_unlocker %player%"],
        60: ["giveitem set_aether_random %player%"],
        70: ["giveitem set_immortal_random %player%"],
        80: ["giveitem set_davy_jones_random %player%"],
        90: ["giveitem voucher_special_kit %player%", "giveitem voucher_apex_monthly %player%"],
    }
    return extras.get(cycle, [])

def premium_milestone_name(level):
    cycle = level % 100 or 100
    names = {
        10: "&6&lPremium Utility Pack",
        20: "&6&lPremium Key Bundle",
        30: "&6&lBlackbeard Set Piece",
        40: "&6&lBarbossa Set Piece",
        50: "&6&lArmando Set Piece",
        60: "&6&lAether Set Piece",
        70: "&6&lImmortal Set Piece",
        80: "&6&lDavy Jones Set Piece",
        90: "&6&lSpecial Loadout Pack",
    }
    return names.get(cycle, "&6&lPremium Milestone")

def premium_milestone_icon(level):
    cycle = level % 100 or 100
    icons = {
        10: "PAPER",
        20: "TRIPWIRE_HOOK",
        30: "DIAMOND_CHESTPLATE",
        40: "DIAMOND_CHESTPLATE",
        50: "DIAMOND_CHESTPLATE",
        60: "DIAMOND_CHESTPLATE",
        70: "DIAMOND_CHESTPLATE",
        80: "DIAMOND_CHESTPLATE",
        90: "PAPER",
    }
    return icons.get(cycle, "TRIPWIRE_HOOK")

def premium_five_name(level):
    slot = (level // 5 - 1) % 10
    names = [
        "&6&lRename Item Token",
        "&6&lStatTrak Module",
        "&6&lTitan Stimulant",
        "&6&lAPEX Stim",
        "&6&lRage Serum",
        "&6&lPrivate Vault Unlocker",
        "&6&lSpring Set Box",
        "&6&lEaster Set Box",
        "&6&lEnhanced PvP Sword (+5%)",
        "&6&lP4U3 Random Piece",
    ]
    return names[slot]

def premium_five_icon(level):
    slot = (level // 5 - 1) % 10
    icons = [
        "PAPER", "NAME_TAG", "POTION", "POTION", "POTION",
        "PAPER", "CHEST", "CHEST", "DIAMOND_SWORD", "DIAMOND_CHESTPLATE",
    ]
    return icons[slot]

def premium_five_cmds(level):
    slot = (level // 5 - 1) % 10
    items = [
        "giveitem rename %player%",
        "giveitem stattrak %player%",
        "giveitem pot_strength2_burst %player%",
        "giveitem pot_hyper %player%",
        "giveitem pot_strength3 %player%",
        "giveitem vault_unlocker %player%",
        "giveitem setbox_spring %player%",
        "giveitem setbox_easter %player%",
        "giveitem damagesword %player%",
        "giveitem p4u3_piece %player%",
    ]
    cmds = [items[slot]]
    cmds.append(f"eco give %player% {1600 + level * 28}")
    cmds.append(f"mobcoins give %player% {30 + level // 3}")
    return cmds

def free_commands(level):
    if level == MAX_LEVEL:
        return [
            f"eco give %player% 12000",
            "crate key %player% event 2",
            "crate key %player% spring 2",
            "crate key %player% apex 1",
        ]
    if level == 100:
        return [
            f"eco give %player% 7000",
            "crate key %player% event 1",
            "crate key %player% spring 1",
        ]
    if level % 10 == 0:
        return [
            f"crate key %player% {milestone_key(level)} 1",
            f"eco give %player% {1500 + level * 30}",
        ]
    if level % 5 == 0:
        item = "giveitem xpbottle_5k %player%" if (level // 5) % 2 == 0 else "giveitem combatweb %player%"
        return [item, f"eco give %player% {700 + level * 18}"]
    return [f"eco give %player% {350 + level * 22}"]

def premium_commands(level):
    if level == MAX_LEVEL:
        return [
            "crate key %player% apex 3",
            "giveitem voucher_apex_monthly %player%",
            "giveitem set_immortal_random %player%",
            f"eco give %player% 25000",
            "mobcoins give %player% 500",
        ]
    if level == 100:
        return [
            "crate key %player% apex 2",
            "giveitem voucher_apex_monthly %player%",
            "giveitem set_immortal_random %player%",
            f"eco give %player% 15000",
            "mobcoins give %player% 250",
        ]
    if level % 10 == 0:
        cmds = list(premium_milestone_extras(level))
        cmds.append(f"eco give %player% {2200 + level * 35}")
        cmds.append(f"mobcoins give %player% {55 + level // 2}")
        return cmds
    if level % 5 == 0:
        return premium_five_cmds(level)
    return [
        f"eco give %player% {950 + level * 26}",
        f"mobcoins give %player% {14 + level // 6}",
    ]

def free_name(level):
    if level == MAX_LEVEL:
        return "&6&lUltimate Season Capstone"
    if level == 100:
        return "&6&lSeason Capstone"
    if level % 10 == 0:
        return f"&e&lTier {level} Milestone"
    if level % 5 == 0:
        return "&7&lXP Booster" if (level // 5) % 2 == 0 else "&7&lCombat Utility Bundle"
    return "&7&lProgress Reward"

def premium_name(level):
    if level == MAX_LEVEL:
        return "&6&lAPEX+ Ultimate Grand Prize"
    if level == 100:
        return "&6&lAPEX+ Grand Prize"
    if level % 10 == 0:
        return premium_milestone_name(level)
    if level % 5 == 0:
        return premium_five_name(level)
    return "&6&lAPEX+ Boost"

def free_icon(level):
    if level == MAX_LEVEL:
        return "EMERALD_BLOCK"
    if level == 100:
        return "EMERALD"
    if level % 10 == 0:
        return "TRIPWIRE_HOOK"
    if level % 5 == 0:
        return "EXP_BOTTLE" if (level // 5) % 2 == 0 else "WEB"
    return "INK_SACK"

def premium_icon(level):
    if level in (100, MAX_LEVEL):
        return "NETHER_STAR"
    if level % 10 == 0:
        return premium_milestone_icon(level)
    if level % 5 == 0:
        return premium_five_icon(level)
    return "GOLD_INGOT"

def yaml_quote(s):
    return '"' + s.replace('"', '\\"') + '"'

def render_level(level):
    lines = [f"  {level}:"]
    for track, cmds_fn, name_fn, icon_fn in [
        ("free", free_commands, free_name, free_icon),
        ("premium", premium_commands, premium_name, premium_icon),
    ]:
        lines.append(f"    {track}:")
        lines.append(f"      name: {yaml_quote(name_fn(level))}")
        lines.append(f"      icon: {icon_fn(level)}")
        lines.append("      commands:")
        for cmd in cmds_fn(level):
            lines.append(f"        - {yaml_quote(cmd)}")
    return "\n".join(lines)

def main():
    import sys
    start = int(sys.argv[1]) if len(sys.argv) > 1 else 1
    end = int(sys.argv[2]) if len(sys.argv) > 2 else MAX_LEVEL
    for level in range(start, end + 1):
        print(render_level(level))
        if level < end:
            print()

if __name__ == "__main__":
    main()
